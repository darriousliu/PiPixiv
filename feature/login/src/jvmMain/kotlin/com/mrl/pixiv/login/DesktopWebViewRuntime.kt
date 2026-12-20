package com.mrl.pixiv.login

import co.touchlab.kermit.Logger
import com.mrl.pixiv.common.util.Platform
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.platform
import com.mrl.pixiv.strings.webview_runtime_required
import com.mrl.pixiv.strings.webview_runtime_required_linux
import dev.nucleusframework.webview.web.NativeWebView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout
import java.lang.invoke.MethodHandle
import java.nio.charset.StandardCharsets
import java.util.Collections
import java.util.IdentityHashMap

private const val WEBVIEW2_REGISTRY_SUBKEY =
    "SOFTWARE\\Microsoft\\EdgeUpdate\\Clients\\{F3017226-FE2A-4295-8BDF-00C3A9A7E4C5}"
private const val WEBVIEW2_VERSION_VALUE_NAME = "pv"
private const val ERROR_SUCCESS = 0
private const val REG_VALUE_BUFFER_BYTES = 512

internal const val RRF_RT_REG_SZ = 0x00000002
internal const val RRF_SUBKEY_WOW6464KEY = 0x00010000
internal const val RRF_SUBKEY_WOW6432KEY = 0x00020000
internal const val LINUX_WEBKIT_LIBRARY_NAME = "libwebkit2gtk-4.1.so.0"

private val REG_GET_VALUE_W_DESCRIPTOR = FunctionDescriptor.of(
    ValueLayout.JAVA_INT,
    ValueLayout.ADDRESS,
    ValueLayout.ADDRESS,
    ValueLayout.ADDRESS,
    ValueLayout.JAVA_INT,
    ValueLayout.ADDRESS,
    ValueLayout.ADDRESS,
    ValueLayout.ADDRESS,
)

private val expectedRuntimeCreationTokens = listOf(
    "Failed to create WebView2",
    "Failed to create WebKitWebView",
    "nucleus_webview native library is not available",
)

private val expectedNativeLinkTokens = listOf(
    "WebView2",
    "WebKit",
    "nucleus_webview",
)

internal enum class WindowsRegistryHive(val nativeHandle: Int) {
    LOCAL_MACHINE(0x80000002.toInt()),
    CURRENT_USER(0x80000001.toInt()),
}

internal data class WebViewRuntimeRegistryLocation(
    val hive: WindowsRegistryHive,
    val subKey: String,
    val view: Int,
)

internal val webViewRuntimeRegistryLocations = listOf(
    WebViewRuntimeRegistryLocation(WindowsRegistryHive.LOCAL_MACHINE, WEBVIEW2_REGISTRY_SUBKEY, 32),
    WebViewRuntimeRegistryLocation(WindowsRegistryHive.CURRENT_USER, WEBVIEW2_REGISTRY_SUBKEY, 32),
    WebViewRuntimeRegistryLocation(WindowsRegistryHive.LOCAL_MACHINE, WEBVIEW2_REGISTRY_SUBKEY, 64),
    WebViewRuntimeRegistryLocation(WindowsRegistryHive.CURRENT_USER, WEBVIEW2_REGISTRY_SUBKEY, 64),
)

/**
 * 进程内桌面 WebView 运行时可用性缓存。
 * 仅缓存已确认可用的正结果，避免页面切换时重复查询注册表或动态库；
 * 未安装或探测失败时不缓存，允许用户安装运行时后切回窗口立即重检。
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
        if (result is WebLoginAvailability.Available) {
            confirmedAvailable = true
        }
        return result
    }
}

private val windowsRegistryReader: Win32RegGetValueReader? by lazy {
    loadWindowsRegistryReader()
}

private val desktopWebViewAvailabilityCache = DesktopWebViewAvailabilityCache {
    when (platform) {
        Platform.Desktop.Windows -> probeWindowsWebViewRuntime()
        Platform.Desktop.Linux -> detectLinuxWebViewRuntime(::canLoadLinuxSharedLibrary)
        else -> WebLoginAvailability.Available
    }
}

internal actual fun initialWebLoginAvailability(): WebLoginAvailability =
    when (platform) {
        Platform.Desktop.Windows,
        Platform.Desktop.Linux -> {
            if (desktopWebViewAvailabilityCache.isConfirmedAvailable) {
                WebLoginAvailability.Available
            } else {
                WebLoginAvailability.Checking
            }
        }

        else -> WebLoginAvailability.Available
    }

internal actual suspend fun checkWebLoginAvailability(): WebLoginAvailability =
    when (platform) {
        Platform.Desktop.Windows,
        Platform.Desktop.Linux -> {
            if (desktopWebViewAvailabilityCache.isConfirmedAvailable) {
                WebLoginAvailability.Available
            } else {
                runInterruptible(Dispatchers.IO) {
                    desktopWebViewAvailabilityCache.check()
                }
            }
        }

        else -> WebLoginAvailability.Available
    }

internal class WebViewRuntimeUnavailableException(
    message: String = webViewRuntimeUnavailableMessage(),
    cause: Throwable? = null,
) : IllegalStateException(message, cause)

private fun webViewRuntimeUnavailableMessage(targetPlatform: Platform = platform): String =
    when (targetPlatform) {
        Platform.Desktop.Linux ->
            "WebKitGTK 4.1 runtime ($LINUX_WEBKIT_LIBRARY_NAME) is unavailable"

        Platform.Desktop.Windows ->
            "Microsoft Edge WebView2 Runtime is unavailable"

        else ->
            "Desktop WebView runtime is unavailable"
    }

/**
 * 默认工厂在原生后端不可用时返回空视图。仅 Windows 首次组合可能还在等待父窗口句柄，
 * 此时由 Nucleus 在句柄就绪后重新创建视图。
 */
internal fun validateDesktopLoginNativeWebView(
    targetPlatform: Platform,
    parentHwnd: Long,
    nativeWebView: NativeWebView,
): NativeWebView {
    if (targetPlatform == Platform.Desktop.Windows && parentHwnd == 0L) return nativeWebView
    if (!nativeWebView.isReady()) {
        nativeWebView.destroy()
        throw WebViewRuntimeUnavailableException(webViewRuntimeUnavailableMessage(targetPlatform))
    }
    return nativeWebView
}

/**
 * 桌面端原生 WebView 运行时缺失、无法加载或初始化失败时，页面会优雅降级到备用登录方式，
 * 这类已知环境问题无需再作为异常上报 Sentry。
 */
internal actual fun Throwable.isExpectedWebViewRuntimeFailure(): Boolean {
    val visited = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
    var current: Throwable? = this
    while (current != null && visited.add(current)) {
        if (current.isSingleExpectedWebViewRuntimeFailure()) return true
        current = current.cause
    }
    return false
}

/** 按目标桌面平台区分运行时缺失失败类型，确保 Windows 与 Linux 展示各自的安装指引。 */
internal fun resolveDesktopLoginPageFailure(
    targetPlatform: Platform,
    error: Throwable,
): LoginPageFailure {
    if (!error.isExpectedWebViewRuntimeFailure()) return LoginPageFailure.WebViewUnavailable
    return when (targetPlatform) {
        Platform.Desktop.Windows -> LoginPageFailure.WindowsWebViewRuntimeUnavailable
        Platform.Desktop.Linux -> LoginPageFailure.LinuxWebViewRuntimeUnavailable
        else -> LoginPageFailure.WebViewUnavailable
    }
}

internal actual fun Throwable.toLoginPageFailure(): LoginPageFailure =
    resolveDesktopLoginPageFailure(platform, this)

private fun Throwable.isSingleExpectedWebViewRuntimeFailure(): Boolean {
    if (this is WebViewRuntimeUnavailableException) return true
    val msg = message.orEmpty()
    return when (this) {
        is IllegalStateException ->
            msg.contains("unavailable", ignoreCase = true) &&
                (msg.contains("WebView2", ignoreCase = true) || msg.contains("WebKit", ignoreCase = true))

        is IllegalArgumentException ->
            expectedRuntimeCreationTokens.any { msg.contains(it, ignoreCase = true) }

        is UnsatisfiedLinkError,
        is NoClassDefFoundError ->
            expectedNativeLinkTokens.any { msg.contains(it, ignoreCase = true) }

        else -> false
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
        WebLoginAvailability.Unavailable(RStrings.webview_runtime_required)
    }

internal fun isInstalledWebViewRuntimeVersion(version: String): Boolean {
    val parts = version.trim().split('.')
    if (parts.size != 4) return false
    val numbers = parts.map { it.toLongOrNull() ?: return false }
    return numbers.all { it >= 0 } && numbers.any { it > 0 }
}

/** 通过 FFM 直接调用 Win32 `advapi32.dll` 的单接口 `RegGetValueW` 查询注册表字符串值。 */
internal class Win32RegGetValueReader(
    private val regGetValueW: MethodHandle,
) {
    fun readStringValue(
        location: WebViewRuntimeRegistryLocation,
        valueName: String,
    ): String? {
        val viewFlag = when (location.view) {
            32 -> RRF_SUBKEY_WOW6432KEY
            64 -> RRF_SUBKEY_WOW6464KEY
            else -> return null
        }
        val flags = RRF_RT_REG_SZ or viewFlag
        val rootKey = predefinedHKey(location.hive.nativeHandle)

        return Arena.ofConfined().use { arena ->
            val subKeySegment = arena.allocateFrom(location.subKey, StandardCharsets.UTF_16LE)
            val valueNameSegment = arena.allocateFrom(valueName, StandardCharsets.UTF_16LE)
            val dataBuffer = arena.allocate(REG_VALUE_BUFFER_BYTES.toLong())
            val dataSizeOut = arena.allocate(ValueLayout.JAVA_INT)
            dataSizeOut.set(ValueLayout.JAVA_INT, 0L, REG_VALUE_BUFFER_BYTES)

            val status = regGetValueW.invokeExact(
                rootKey,
                subKeySegment,
                valueNameSegment,
                flags,
                MemorySegment.NULL,
                dataBuffer,
                dataSizeOut,
            ) as Int
            if (status != ERROR_SUCCESS) return@use null

            val actualBytes = dataSizeOut.get(ValueLayout.JAVA_INT, 0L)
                .coerceIn(0, REG_VALUE_BUFFER_BYTES)
            decodeUtf16LeRegistryString(dataBuffer, actualBytes)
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

/** 将 `RegGetValueW` 返回的 UTF-16LE 字节缓冲解码为字符串，并安全截断空终止符。 */
internal fun decodeUtf16LeRegistryString(segment: MemorySegment, byteLength: Int): String? {
    val evenByteLength = byteLength and 1.inv()
    if (evenByteLength <= 0) return null
    val bytes = ByteArray(evenByteLength)
    MemorySegment.copy(segment, ValueLayout.JAVA_BYTE, 0L, bytes, 0, evenByteLength)
    return String(bytes, StandardCharsets.UTF_16LE).substringBefore('\u0000')
}

private fun probeWindowsWebViewRuntime(): WebLoginAvailability {
    val reader = windowsRegistryReader ?: return WebLoginAvailability.Available
    return try {
        detectWindowsWebViewRuntime { location ->
            reader.readStringValue(location, WEBVIEW2_VERSION_VALUE_NAME)
        }
    } catch (error: Throwable) {
        if (error is VirtualMachineError) throw error
        // 若 FFM 被拒绝或查询异常，交由实际创建 WebView 时兜底降级，避免误拦截已安装环境。
        Logger.w(error, tag = "DesktopWebViewRuntime") {
            "查询 Windows WebView2 注册表失败，交由创建 WebView 时兜底检测"
        }
        WebLoginAvailability.Available
    }
}

internal fun loadWindowsRegistryReader(): Win32RegGetValueReader? =
    try {
        val linker = Linker.nativeLinker()
        val lookup = SymbolLookup.libraryLookup("advapi32.dll", Arena.global())
        val symbol = lookup.find("RegGetValueW").orElse(null) ?: return null
        Win32RegGetValueReader(linker.downcallHandle(symbol, REG_GET_VALUE_W_DESCRIPTOR))
    } catch (error: Throwable) {
        if (error is VirtualMachineError) throw error
        Logger.w(error, tag = "DesktopWebViewRuntime") {
            "无法加载 Win32 RegGetValueW，交由创建 WebView 时兜底检测"
        }
        null
    }

/** 根据共享库探测结果返回 Linux 网页登录可用性。 */
internal fun detectLinuxWebViewRuntime(
    canLoadLibrary: (String) -> Boolean,
): WebLoginAvailability =
    if (canLoadLibrary(LINUX_WEBKIT_LIBRARY_NAME)) {
        WebLoginAvailability.Available
    } else {
        WebLoginAvailability.Unavailable(RStrings.webview_runtime_required_linux)
    }

/**
 * 尝试通过系统动态链接器加载指定共享库。
 *
 * 使用 [Arena.global] 避免在探测成功后对依赖 GLib/GObject/GTK 的 WebKitGTK 执行 `dlclose()`
 * （卸载带静态 GType 注册的库可能导致后续真实加载不稳定）；库缺失时 [SymbolLookup.libraryLookup]
 * 会在绑定到 Arena 前直接抛出 [IllegalArgumentException]，不会产生资源泄漏或进程崩溃。
 */
internal fun canLoadLinuxSharedLibrary(libraryName: String): Boolean =
    try {
        SymbolLookup.libraryLookup(libraryName, Arena.global())
        true
    } catch (_: IllegalArgumentException) {
        false
    } catch (_: UnsatisfiedLinkError) {
        false
    } catch (_: IllegalCallerException) {
        // 若当前 JVM 策略拒绝 FFM 原生访问，无法仅据此判定缺库，交由实际创建 WebView 时兜底降级。
        true
    }
