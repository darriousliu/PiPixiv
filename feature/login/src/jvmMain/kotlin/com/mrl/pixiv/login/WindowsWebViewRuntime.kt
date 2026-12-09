package com.mrl.pixiv.login

import co.touchlab.kermit.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import java.io.IOException
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout
import java.lang.invoke.MethodHandle
import java.nio.charset.StandardCharsets
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

private const val WEBVIEW_RUNTIME_KEY =
    "SOFTWARE\\Microsoft\\EdgeUpdate\\Clients\\{F3017226-FE2A-4295-8BDF-00C3A9A7E4C5}"
private const val WEBVIEW_RUNTIME_VALUE_NAME = "pv"

private const val ERROR_SUCCESS = 0
private const val ERROR_MORE_DATA = 234
private const val REG_SZ = 1
internal const val KEY_QUERY_VALUE = 0x0001
internal const val KEY_WOW64_64KEY = 0x0100
internal const val KEY_WOW64_32KEY = 0x0200

private const val MAX_REGISTRY_VALUE_BYTES = 4096
private const val MAX_QUERY_VALUE_ATTEMPTS = 2
private const val REG_EXE_TIMEOUT_SECONDS = 5L
private const val REG_EXE_OUTPUT_WAIT_MILLIS = 1000L

private val REG_WHITESPACE_REGEX = Regex("\\s+")

private val REG_OPEN_KEY_EX_W_DESCRIPTOR = FunctionDescriptor.of(
    ValueLayout.JAVA_INT,
    ValueLayout.ADDRESS,
    ValueLayout.ADDRESS,
    ValueLayout.JAVA_INT,
    ValueLayout.JAVA_INT,
    ValueLayout.ADDRESS,
)

private val REG_QUERY_VALUE_EX_W_DESCRIPTOR = FunctionDescriptor.of(
    ValueLayout.JAVA_INT,
    ValueLayout.ADDRESS,
    ValueLayout.ADDRESS,
    ValueLayout.ADDRESS,
    ValueLayout.ADDRESS,
    ValueLayout.ADDRESS,
    ValueLayout.ADDRESS,
)

private val REG_CLOSE_KEY_DESCRIPTOR = FunctionDescriptor.of(
    ValueLayout.JAVA_INT,
    ValueLayout.ADDRESS,
)

internal enum class WindowsRegistryHive(
    val regExePrefix: String,
    val nativeHandle: Int,
) {
    LOCAL_MACHINE("HKEY_LOCAL_MACHINE", 0x80000002.toInt()),
    CURRENT_USER("HKEY_CURRENT_USER", 0x80000001.toInt()),
}

internal data class WebViewRuntimeRegistryLocation(
    val hive: WindowsRegistryHive,
    val subKey: String,
    val view: Int,
) {
    val key: String
        get() = "${hive.regExePrefix}\\$subKey"
}

internal val webViewRuntimeRegistryLocations = listOf(
    WebViewRuntimeRegistryLocation(WindowsRegistryHive.LOCAL_MACHINE, WEBVIEW_RUNTIME_KEY, 32),
    WebViewRuntimeRegistryLocation(WindowsRegistryHive.CURRENT_USER, WEBVIEW_RUNTIME_KEY, 32),
    WebViewRuntimeRegistryLocation(WindowsRegistryHive.LOCAL_MACHINE, WEBVIEW_RUNTIME_KEY, 64),
    WebViewRuntimeRegistryLocation(WindowsRegistryHive.CURRENT_USER, WEBVIEW_RUNTIME_KEY, 64),
)

/**
 * 进程内桌面 WebView 运行时可用性缓存。
 * 仅缓存已确认可用的正结果，避免页面跳转时重复查询系统注册表或动态库；
 * 未安装或探测失败时不缓存，允许用户安装运行时后切回窗口立即重新检测。
 */
internal class DesktopWebViewAvailabilityCache(
    private val detect: () -> WebLoginAvailability,
) {
    @Volatile
    private var confirmedAvailable: Boolean = false

    val isConfirmedAvailable: Boolean
        get() = confirmedAvailable

    fun check(): WebLoginAvailability {
        if (confirmedAvailable) return WebLoginAvailability.Available
        val result = detect()
        if (result == WebLoginAvailability.Available) {
            confirmedAvailable = true
        }
        return result
    }
}

private val windowsWebViewAvailabilityCache = DesktopWebViewAvailabilityCache {
    detectWindowsWebViewRuntime(::readWebViewRuntimeRegistry)
}

private val windowsRegistryClient: FfmWindowsRegistryClient? by lazy {
    loadWindowsRegistryClient()
}

internal actual suspend fun checkWebLoginAvailability(): WebLoginAvailability =
    when (detectDesktopWebViewPlatform()) {
        DesktopWebViewPlatform.Windows -> checkWindowsWebLoginAvailability()
        DesktopWebViewPlatform.Linux -> checkLinuxWebLoginAvailability()
        DesktopWebViewPlatform.MacOS,
        DesktopWebViewPlatform.Other -> WebLoginAvailability.Available
    }

private suspend fun checkWindowsWebLoginAvailability(): WebLoginAvailability {
    if (windowsWebViewAvailabilityCache.isConfirmedAvailable) {
        return WebLoginAvailability.Available
    }
    return runInterruptible(Dispatchers.IO) {
        windowsWebViewAvailabilityCache.check()
    }
}

/** 检测 Microsoft Evergreen WebView2 Runtime 注册表项，涵盖当前用户/本机安装及 32/64 位视图。 */
internal fun detectWindowsWebViewRuntime(
    readVersion: (WebViewRuntimeRegistryLocation) -> String?,
): WebLoginAvailability =
    if (webViewRuntimeRegistryLocations.any { location ->
            readVersion(location)?.let(::isInstalledWebViewRuntimeVersion) == true
        }
    ) {
        WebLoginAvailability.Available
    } else {
        WebLoginAvailability.Unavailable
    }

internal fun isInstalledWebViewRuntimeVersion(version: String): Boolean {
    val parts = version.trim().split('.')
    if (parts.size != 4) return false
    val numbers = parts.map { it.toLongOrNull() ?: return false }
    return numbers.all { it >= 0 } && numbers.any { it > 0 }
}

/** 通过 FFM 直接调用 Win32 `advapi32.dll` 注册表 API，避免启动 `reg.exe` 子进程带来的延迟与超时。 */
internal class FfmWindowsRegistryClient(
    private val regOpenKeyExW: MethodHandle,
    private val regQueryValueExW: MethodHandle,
    private val regCloseKey: MethodHandle,
) {
    fun readStringValue(
        location: WebViewRuntimeRegistryLocation,
        valueName: String,
    ): String? {
        val viewFlag = when (location.view) {
            32 -> KEY_WOW64_32KEY
            64 -> KEY_WOW64_64KEY
            else -> return null
        }
        val samDesired = KEY_QUERY_VALUE or viewFlag
        val rootKey = predefinedHKey(location.hive.nativeHandle)

        return Arena.ofConfined().use { arena ->
            val subKeySegment = arena.allocateFrom(location.subKey, StandardCharsets.UTF_16LE)
            val openedKeyOut = arena.allocate(ValueLayout.ADDRESS)
            val openStatus = regOpenKeyExW.invokeExact(
                rootKey,
                subKeySegment,
                0,
                samDesired,
                openedKeyOut,
            ) as Int
            if (openStatus != ERROR_SUCCESS) return@use null

            val openedKey = openedKeyOut.get(ValueLayout.ADDRESS, 0L)
            if (openedKey.address() == 0L) return@use null
            try {
                val valueNameSegment = arena.allocateFrom(valueName, StandardCharsets.UTF_16LE)
                val valueTypeOut = arena.allocate(ValueLayout.JAVA_INT)
                val dataSizeOut = arena.allocate(ValueLayout.JAVA_INT)
                dataSizeOut.set(ValueLayout.JAVA_INT, 0L, 0)

                val probeStatus = regQueryValueExW.invokeExact(
                    openedKey,
                    valueNameSegment,
                    MemorySegment.NULL,
                    valueTypeOut,
                    MemorySegment.NULL,
                    dataSizeOut,
                ) as Int
                if (probeStatus != ERROR_SUCCESS) return@use null
                if (valueTypeOut.get(ValueLayout.JAVA_INT, 0L) != REG_SZ) return@use null

                var bufferSize = dataSizeOut.get(ValueLayout.JAVA_INT, 0L)
                repeat(MAX_QUERY_VALUE_ATTEMPTS) {
                    if (bufferSize <= 0 || bufferSize > MAX_REGISTRY_VALUE_BYTES) return@use null
                    val dataBuffer = arena.allocate(bufferSize.toLong())
                    dataSizeOut.set(ValueLayout.JAVA_INT, 0L, bufferSize)
                    val queryStatus = regQueryValueExW.invokeExact(
                        openedKey,
                        valueNameSegment,
                        MemorySegment.NULL,
                        valueTypeOut,
                        dataBuffer,
                        dataSizeOut,
                    ) as Int
                    when (queryStatus) {
                        ERROR_SUCCESS -> {
                            if (valueTypeOut.get(ValueLayout.JAVA_INT, 0L) != REG_SZ) return@use null
                            val actualBytes = dataSizeOut.get(ValueLayout.JAVA_INT, 0L)
                                .coerceIn(0, bufferSize)
                            return@use decodeUtf16LeRegistryString(dataBuffer, actualBytes)
                        }

                        ERROR_MORE_DATA -> {
                            val requiredBytes = dataSizeOut.get(ValueLayout.JAVA_INT, 0L)
                            if (requiredBytes <= bufferSize) return@use null
                            bufferSize = requiredBytes
                        }

                        else -> return@use null
                    }
                }
                null
            } finally {
                try {
                    regCloseKey.invokeExact(openedKey) as Int
                } catch (error: Throwable) {
                    if (error is VirtualMachineError) throw error
                }
            }
        }
    }
}

/**
 * 构造 Win32 预定义注册表根键伪句柄。
 * 在 64 位 Windows 上，`winreg.h` 将 32 位有符号 `LONG` 符号扩展为 64 位 `HKEY`（高 32 位全为 1）。
 */
internal fun predefinedHKey(rawHandle: Int): MemorySegment {
    val address = if (ValueLayout.ADDRESS.byteSize() == 8L) {
        rawHandle.toLong()
    } else {
        Integer.toUnsignedLong(rawHandle)
    }
    return MemorySegment.ofAddress(address)
}

/** 将 `RegQueryValueExW` 返回的 UTF-16LE 字节缓冲解码为字符串，并安全截断空终止符。 */
internal fun decodeUtf16LeRegistryString(segment: MemorySegment, byteLength: Int): String? {
    val evenByteLength = byteLength and 1.inv()
    if (evenByteLength <= 0) return null
    val bytes = ByteArray(evenByteLength)
    MemorySegment.copy(segment, ValueLayout.JAVA_BYTE, 0L, bytes, 0, evenByteLength)
    return String(bytes, StandardCharsets.UTF_16LE).substringBefore('\u0000')
}

private fun loadWindowsRegistryClient(): FfmWindowsRegistryClient? {
    return try {
        val linker = Linker.nativeLinker()
        val lookup = SymbolLookup.libraryLookup("advapi32.dll", Arena.global())
        val openSymbol = lookup.find("RegOpenKeyExW").orElse(null) ?: return null
        val querySymbol = lookup.find("RegQueryValueExW").orElse(null) ?: return null
        val closeSymbol = lookup.find("RegCloseKey").orElse(null) ?: return null
        FfmWindowsRegistryClient(
            regOpenKeyExW = linker.downcallHandle(openSymbol, REG_OPEN_KEY_EX_W_DESCRIPTOR),
            regQueryValueExW = linker.downcallHandle(querySymbol, REG_QUERY_VALUE_EX_W_DESCRIPTOR),
            regCloseKey = linker.downcallHandle(closeSymbol, REG_CLOSE_KEY_DESCRIPTOR),
        )
    } catch (error: Throwable) {
        if (error is VirtualMachineError) throw error
        Logger.w(error, tag = "WindowsWebViewRuntime") {
            "无法加载 Win32 注册表 FFM 接口，将回退到 reg.exe"
        }
        null
    }
}

private fun readWebViewRuntimeRegistry(location: WebViewRuntimeRegistryLocation): String? {
    val client = windowsRegistryClient
    if (client != null) {
        try {
            return client.readStringValue(location, WEBVIEW_RUNTIME_VALUE_NAME)
        } catch (error: Throwable) {
            if (error is VirtualMachineError) throw error
            Logger.w(error, tag = "WindowsWebViewRuntime") {
                "通过 Win32 API 查询注册表失败，将回退到 reg.exe：${location.key}"
            }
        }
    }
    return readWebViewRuntimeRegistryWithRegExe(location)
}

internal fun parseRegQueryVersion(output: String): String? =
    output.lineSequence()
        .map { it.trim().split(REG_WHITESPACE_REGEX, limit = 3) }
        .firstOrNull {
            it.size == 3 &&
                it[0].equals(WEBVIEW_RUNTIME_VALUE_NAME, ignoreCase = true) &&
                it[1].equals("REG_SZ", ignoreCase = true)
        }
        ?.get(2)

private fun readWebViewRuntimeRegistryWithRegExe(location: WebViewRuntimeRegistryLocation): String? {
    val process = try {
        ProcessBuilder(
            "reg.exe",
            "query",
            location.key,
            "/v",
            WEBVIEW_RUNTIME_VALUE_NAME,
            "/reg:${location.view}",
        )
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
    } catch (_: IOException) {
        return null
    } catch (_: SecurityException) {
        return null
    }
    val outputFuture = CompletableFuture<String>()
    // 并发排空标准输出，避免子进程因管道缓冲区写满而阻塞至超时。
    val readerThread = Thread.ofVirtual().start {
        try {
            outputFuture.complete(process.inputStream.bufferedReader().use { it.readText() })
        } catch (error: Throwable) {
            outputFuture.completeExceptionally(error)
        }
    }
    try {
        if (!process.waitFor(REG_EXE_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            return null
        }
        if (process.exitValue() != 0) return null
        val output = outputFuture.get(REG_EXE_OUTPUT_WAIT_MILLIS, TimeUnit.MILLISECONDS)
        return parseRegQueryVersion(output)
    } catch (_: TimeoutException) {
        return null
    } catch (_: ExecutionException) {
        return null
    } finally {
        if (process.isAlive) {
            process.destroyForcibly()
        }
        try {
            process.inputStream.close()
        } catch (_: IOException) {
            // 关闭子进程输出流失败不影响回退逻辑。
        }
        readerThread.interrupt()
    }
}
