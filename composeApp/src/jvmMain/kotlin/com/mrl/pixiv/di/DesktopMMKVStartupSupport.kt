package com.mrl.pixiv.di

import com.mrl.pixiv.common.util.isRtlLanguageTag
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemoryLayout
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import java.util.Properties

/** 桌面端 MMKV 启动失败归类，用于结构化上报与用户提示文案选择。 */
internal enum class MMKVStartupFailureKind(val tagValue: String) {
    MISSING_LIBRARY("library_missing"),
    BLOCKED_BY_SECURITY("blocked_by_security"),
    PATH_ENCODING_OR_ANSI_LOAD("path_encoding_or_ansi_load"),
    LIBRARY_OPEN_FAILED("library_open"),
    INITIALIZATION_FAILED("init_error"),
}

/**
 * 原生库加载失败后的脱敏诊断信息。
 * 仅保留错误码、系统错误说明与文件特征，不包含用户本机目录路径。
 */
internal data class NativeLibraryLoadDiagnostic(
    val libraryName: String,
    val win32ErrorCode: Int? = null,
    val osErrorMessage: String? = null,
    val wideLoadSucceeded: Boolean = false,
    val fileExists: Boolean = false,
    val fileReadable: Boolean = false,
    val fileSize: Long? = null,
    val pathAscii: Boolean = true,
    val pathLength: Int = 0,
    val nativeEncoding: String? = null,
) {
    /** 生成用于 stderr 和本地崩溃日志的简洁脱敏摘要。 */
    fun toLogSummary(failureKind: MMKVStartupFailureKind): String =
        toSentryExtra(failureKind).entries.joinToString(", ") { (key, value) -> "$key=$value" }

    /** 生成用于 Sentry 的脱敏标签。 */
    fun toSentryTags(failureKind: MMKVStartupFailureKind): Map<String, String> = buildMap {
        put("mmkv.failure_kind", failureKind.tagValue)
        put("mmkv.library_name", libraryName)
        win32ErrorCode?.let { put("mmkv.win32_error_code", it.toString()) }
        if (wideLoadSucceeded) put("mmkv.wide_load_succeeded", "true")
    }

    /** 生成用于 Sentry 的脱敏附加字段（不含原始文件路径）。 */
    fun toSentryExtra(failureKind: MMKVStartupFailureKind): Map<String, Any> = buildMap {
        put("failure_kind", failureKind.tagValue)
        put("library_name", libraryName)
        win32ErrorCode?.let { put("win32_error_code", it) }
        osErrorMessage?.takeIf { it.isNotBlank() }?.let { put("os_error_message", it) }
        put("wide_load_succeeded", wideLoadSucceeded)
        put("file_exists", fileExists)
        put("file_readable", fileReadable)
        fileSize?.let { put("file_size", it) }
        put("path_ascii", pathAscii)
        put("path_length", pathLength)
        nativeEncoding?.takeIf { it.isNotBlank() }?.let { put("native_encoding", it) }
    }
}

/** 面向桌面用户的启动错误弹窗内容。 */
internal data class DesktopStartupErrorDialogContent(
    val title: String,
    val message: String,
)

private val WINDOWS_SECURITY_BLOCK_ERROR_CODES = setOf(
    5, // ERROR_ACCESS_DENIED
    225, // ERROR_VIRUS_INFECTED
    226, // ERROR_VIRUS_DELETED
    1260, // ERROR_ACCESS_DISABLED_BY_POLICY
    4551, // ERROR_SYSTEM_INTEGRITY_POLICY_VIOLATION（Windows 11 智能应用控制 / WDAC）
)

private val CI_ENVIRONMENT_KEYS = listOf(
    "CI",
    "GITHUB_ACTIONS",
    "GITLAB_CI",
    "JENKINS_URL",
    "BUILDKITE",
    "TF_BUILD",
    "TEAMCITY_VERSION",
)

internal val SUPPORTED_STARTUP_LANGUAGES = setOf(
    "zh-Hans", "zh-Hant", "en", "ja", "ko", "de", "fr", "es", "pt", "ru", "ar", "hi", "tr",
)

private const val STARTUP_COPY_RESOURCE_DIR = "desktop_startup"

/** 资源文件缺失或损坏时使用的内置英文保底文案。 */
private val FALLBACK_ENGLISH_COPY = mapOf(
    "title" to "PiPixiv Could Not Start",
    "security_blocked" to "The local storage library ({lib}) was blocked by Windows security policy or antivirus software. Please check Windows Security or your antivirus quarantine, allow the PiPixiv installation folder, or reinstall PiPixiv.",
    "missing_library" to "The local storage library ({lib}) is missing. Please reinstall PiPixiv.",
    "path_encoding" to "The local storage library ({lib}) could not be loaded from the current installation path. Please try reinstalling PiPixiv to a shorter ASCII path.",
    "generic_failure" to "Failed to initialize the local storage library ({lib}). Please check antivirus logs or try reinstalling PiPixiv.",
    "error_code" to "System error code: {code}",
    "os_reason" to "System message: {reason}",
)

private const val MB_OK = 0x00000000
private const val MB_ICONERROR = 0x00000010
private const val MB_SETFOREGROUND = 0x00010000
private const val MB_RIGHT = 0x00080000
private const val MB_RTLREADING = 0x00100000

/** 判断异常链是否来自原生库打开失败（例如 `SymbolLookup.libraryLookup`）。 */
internal fun isNativeLibraryOpenFailure(error: Throwable): Boolean =
    errorChain(error).any { current ->
        current is UnsatisfiedLinkError ||
            current.message.orEmpty().let { msg ->
                msg.contains("Cannot open MMKV native library", ignoreCase = true) ||
                    msg.contains("Cannot open library:", ignoreCase = true)
            }
    }

/** 根据异常链与系统探测结果归类启动失败原因。 */
internal fun classifyMMKVStartupFailure(
    error: Throwable,
    diagnostic: NativeLibraryLoadDiagnostic?,
): MMKVStartupFailureKind {
    if (diagnostic?.wideLoadSucceeded == true) return MMKVStartupFailureKind.PATH_ENCODING_OR_ANSI_LOAD
    if (diagnostic?.win32ErrorCode in WINDOWS_SECURITY_BLOCK_ERROR_CODES) {
        return MMKVStartupFailureKind.BLOCKED_BY_SECURITY
    }
    val hasMissingMessage = errorChain(error).any { current ->
        val msg = current.message.orEmpty()
        msg.contains("MMKV native library is missing", ignoreCase = true) ||
            msg.contains("MMKV native library does not exist", ignoreCase = true) ||
            msg.contains("Compose application resources directory is unavailable", ignoreCase = true)
    }
    if (hasMissingMessage || (diagnostic != null && !diagnostic.fileExists)) {
        return MMKVStartupFailureKind.MISSING_LIBRARY
    }
    return if (isNativeLibraryOpenFailure(error)) {
        MMKVStartupFailureKind.LIBRARY_OPEN_FAILED
    } else {
        MMKVStartupFailureKind.INITIALIZATION_FAILED
    }
}

/**
 * 探测原生库加载失败的底层操作系统原因。
 *
 * OpenJDK 的 `SymbolLookup.libraryLookup` 会丢弃 Windows `GetLastError()` 与 POSIX `dlerror()`，
 * 此处仅在目标文件存在且属于原生库打开失败时做一次只读探测以补齐错误码与系统说明。
 */
internal fun probeNativeLibraryLoadFailure(
    libraryPath: Path,
    error: Throwable,
    osName: String = System.getProperty("os.name").orEmpty(),
): NativeLibraryLoadDiagnostic {
    val pathString = libraryPath.toString()
    val libraryName = libraryPath.fileName?.toString().orEmpty().ifBlank { expectedMMKVLibraryName(osName) }
    val fileExists = runCatching { Files.isRegularFile(libraryPath) }.getOrDefault(false)
    val fileReadable = fileExists && runCatching { Files.isReadable(libraryPath) }.getOrDefault(false)
    val fileSize = if (fileExists) runCatching { Files.size(libraryPath) }.getOrNull() else null
    val base = NativeLibraryLoadDiagnostic(
        libraryName = libraryName,
        fileExists = fileExists,
        fileReadable = fileReadable,
        fileSize = fileSize,
        pathAscii = pathString.all { it.code in 0x20..0x7E },
        pathLength = pathString.length,
        nativeEncoding = System.getProperty("native.encoding"),
    )

    if (!fileExists || !isNativeLibraryOpenFailure(error)) return base

    if (osName.startsWith("Windows")) {
        val windowsProbe = runCatching { probeWindowsLibraryLoad(pathString) }.getOrNull()
        if (windowsProbe != null) {
            val rawMessage = if (windowsProbe.wideLoadSucceeded) {
                "LoadLibraryExW succeeded while SymbolLookup.libraryLookup failed"
            } else {
                probeViaSystemLoad(libraryPath)
            }
            return base.copy(
                win32ErrorCode = windowsProbe.win32ErrorCode,
                osErrorMessage = sanitizeOsLoadErrorMessage(rawMessage, libraryPath),
                wideLoadSucceeded = windowsProbe.wideLoadSucceeded,
            )
        }
    }

    return base.copy(
        osErrorMessage = sanitizeOsLoadErrorMessage(probeViaSystemLoad(libraryPath), libraryPath),
    )
}

/** 清理系统错误说明中可能包含的用户本地路径，避免在脱敏日志或 Sentry 中泄露。 */
internal fun sanitizeOsLoadErrorMessage(rawMessage: String?, libraryPath: Path?): String? {
    val normalized = rawMessage
        ?.replace("\r\n", " ")
        ?.replace('\n', ' ')
        ?.replace('\r', ' ')
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: return null
    val pathText = libraryPath?.toString()?.takeIf { it.isNotEmpty() } ?: return normalized
    val fileName = libraryPath.fileName?.toString()?.takeIf { it.isNotEmpty() } ?: "mmkv"
    val stripped = normalized
        .replace(pathText, fileName, ignoreCase = true)
        .replace(pathText.replace('\\', '/'), fileName, ignoreCase = true)
    // 移除形如 `mmkvc.dll: ` 的冗余前缀。
    return stripped.removePrefix("$fileName:").trim().ifEmpty { stripped }
}

/** 根据操作系统名称返回预期的 MMKV 原生库文件名。 */
internal fun expectedMMKVLibraryName(osName: String = System.getProperty("os.name").orEmpty()): String =
    when {
        osName == "Mac OS X" -> "libmmkvc.dylib"
        osName.startsWith("Windows") -> "mmkvc.dll"
        osName.startsWith("Linux") -> "libmmkvc.so"
        else -> "mmkv"
    }

/**
 * 判断当前进程是否适合弹出阻塞式原生错误提示框。
 * 在无头环境、CI、AOT 训练或显式关闭弹窗属性时返回 `false`，避免挂起自动化任务。
 */
internal fun shouldShowStartupErrorDialog(
    osName: String = System.getProperty("os.name").orEmpty(),
    properties: Map<String, String?> = mapOf(
        "nucleus.tao.fatalErrorDialog" to System.getProperty("nucleus.tao.fatalErrorDialog"),
        "pipixiv.startupErrorDialog" to System.getProperty("pipixiv.startupErrorDialog"),
        "nucleus.aot.mode" to System.getProperty("nucleus.aot.mode"),
        "java.awt.headless" to System.getProperty("java.awt.headless"),
    ),
    env: Map<String, String?> = System.getenv(),
): Boolean {
    if (properties["nucleus.tao.fatalErrorDialog"]?.equals("false", ignoreCase = true) == true) return false
    if (properties["pipixiv.startupErrorDialog"]?.equals("false", ignoreCase = true) == true) return false
    if (properties["nucleus.aot.mode"] == "training") return false
    if (properties["java.awt.headless"]?.equals("true", ignoreCase = true) == true) return false
    if (CI_ENVIRONMENT_KEYS.any { key -> isTruthyEnvValue(env[key]) }) return false
    if (osName.startsWith("Linux")) {
        val hasDisplay = !env["DISPLAY"].isNullOrBlank() || !env["WAYLAND_DISPLAY"].isNullOrBlank()
        if (!hasDisplay) return false
    }
    return true
}

/**
 * 在交互式桌面环境中展示原生错误弹窗。
 * Windows 使用 FFM 调用 `user32.dll` `MessageBoxW`；
 * macOS 使用 `osascript` 规避 `-XstartOnFirstThread` 下 AWT/Swing 死锁；
 * Linux 依次尝试 `zenity`、`kdialog` 与 `xmessage`。
 */
internal fun showDesktopStartupErrorDialogIfInteractive(
    title: String,
    message: String,
    osName: String = System.getProperty("os.name").orEmpty(),
    locale: Locale = Locale.getDefault(),
) {
    if (!shouldShowStartupErrorDialog(osName = osName)) return
    try {
        when {
            osName.startsWith("Windows") -> showWindowsMessageBox(title, message, locale)
            osName == "Mac OS X" -> showMacOsAlert(title, message)
            osName.startsWith("Linux") -> showLinuxAlert(title, message)
        }
    } catch (_: Throwable) {
        // 弹窗失败不得遮盖启动崩溃日志或阻断进程退出。
    }
}

/**
 * 在 Koin、Compose Resources 与 `SettingRepository` 尚未初始化前，
 * 从纯 JVM classpath UTF-8 `.properties` 资源读取对应语言文案，避免触发 AWT 或 Skiko 原生库。
 */
internal fun formatDesktopStorageStartupError(
    failureKind: MMKVStartupFailureKind,
    libraryName: String,
    diagnostic: NativeLibraryLoadDiagnostic?,
    locale: Locale = Locale.getDefault(),
): DesktopStartupErrorDialogContent {
    val lang = resolveStartupLanguage(locale)
    val properties = loadStartupCopyProperties(lang)
        ?: if (lang != "en") loadStartupCopyProperties("en") else null
    fun copyValue(key: String): String =
        properties?.getProperty(key)?.takeIf { it.isNotBlank() } ?: FALLBACK_ENGLISH_COPY.getValue(key)

    val bodyKey = when (failureKind) {
        MMKVStartupFailureKind.BLOCKED_BY_SECURITY -> "security_blocked"
        MMKVStartupFailureKind.MISSING_LIBRARY -> "missing_library"
        MMKVStartupFailureKind.PATH_ENCODING_OR_ANSI_LOAD -> "path_encoding"
        MMKVStartupFailureKind.LIBRARY_OPEN_FAILED,
        MMKVStartupFailureKind.INITIALIZATION_FAILED,
        -> "generic_failure"
    }
    val body = copyValue(bodyKey).replace("{lib}", libraryName)
    val details = buildList {
        diagnostic?.win32ErrorCode?.let { code ->
            add(copyValue("error_code").replace("{code}", code.toString()))
        }
        diagnostic?.osErrorMessage?.takeIf { it.isNotBlank() }?.let { reason ->
            add(copyValue("os_reason").replace("{reason}", reason))
        }
    }
    val fullMessage = if (details.isEmpty()) body else "$body\n\n${details.joinToString("\n")}"
    return DesktopStartupErrorDialogContent(title = copyValue("title"), message = fullMessage)
}

private fun errorChain(error: Throwable): Sequence<Throwable> =
    generateSequence(error) { it.cause }.take(10)

private fun isTruthyEnvValue(value: String?): Boolean {
    val trimmed = value?.trim()?.takeIf { it.isNotEmpty() } ?: return false
    return !trimmed.equals("false", ignoreCase = true) && trimmed != "0"
}

private data class WindowsLibraryProbeResult(
    val win32ErrorCode: Int? = null,
    val wideLoadSucceeded: Boolean = false,
)

private fun probeWindowsLibraryLoad(pathString: String): WindowsLibraryProbeResult {
    Arena.ofConfined().use { arena ->
        val linker = Linker.nativeLinker()
        val kernel32 = SymbolLookup.libraryLookup("kernel32.dll", arena)
        val captureStateLayout = Linker.Option.captureStateLayout()
        val lastErrorOffset = captureStateLayout.byteOffset(MemoryLayout.PathElement.groupElement("GetLastError"))

        val loadLibraryExW = linker.downcallHandle(
            kernel32.find("LoadLibraryExW").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.ADDRESS,
                ValueLayout.ADDRESS,
                ValueLayout.ADDRESS,
                ValueLayout.JAVA_INT,
            ),
            Linker.Option.captureCallState("GetLastError"),
        )
        val freeLibrary = linker.downcallHandle(
            kernel32.find("FreeLibrary").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS),
        )

        val capturedState = arena.allocate(captureStateLayout)
        val widePath = arena.allocateFrom(pathString, StandardCharsets.UTF_16LE)
        val handle = loadLibraryExW.invoke(capturedState, widePath, MemorySegment.NULL, 0) as MemorySegment

        if (handle.address() != 0L) {
            try {
                freeLibrary.invoke(handle)
            } catch (_: Throwable) {
                // 释放失败不影响诊断返回。
            }
            return WindowsLibraryProbeResult(wideLoadSucceeded = true)
        }
        return WindowsLibraryProbeResult(
            win32ErrorCode = capturedState.get(ValueLayout.JAVA_INT, lastErrorOffset),
        )
    }
}

private fun probeViaSystemLoad(libraryPath: Path): String? =
    try {
        System.load(libraryPath.toString())
        null
    } catch (error: UnsatisfiedLinkError) {
        error.message
    } catch (_: Throwable) {
        null
    }

private fun showWindowsMessageBox(title: String, message: String, locale: Locale) {
    Arena.ofConfined().use { arena ->
        val user32 = SymbolLookup.libraryLookup("user32.dll", arena)
        val messageBoxW = Linker.nativeLinker().downcallHandle(
            user32.find("MessageBoxW").orElseThrow(),
            FunctionDescriptor.of(
                ValueLayout.JAVA_INT,
                ValueLayout.ADDRESS,
                ValueLayout.ADDRESS,
                ValueLayout.ADDRESS,
                ValueLayout.JAVA_INT,
            ),
        )
        val wideText = arena.allocateFrom(message, StandardCharsets.UTF_16LE)
        val wideTitle = arena.allocateFrom(title, StandardCharsets.UTF_16LE)
        var flags = MB_OK or MB_ICONERROR or MB_SETFOREGROUND
        if (isRtlLanguageTag(locale.toLanguageTag())) {
            flags = flags or MB_RIGHT or MB_RTLREADING
        }
        messageBoxW.invoke(MemorySegment.NULL, wideText, wideTitle, flags)
    }
}

private fun showMacOsAlert(title: String, message: String) {
    val script = """
        on run argv
            display alert (item 1 of argv) message (item 2 of argv) as critical buttons {"OK"} default button 1
        end run
    """.trimIndent()
    ProcessBuilder("/usr/bin/osascript", "-e", script, title, message)
        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
        .redirectError(ProcessBuilder.Redirect.DISCARD)
        .start()
        .waitFor()
}

private fun showLinuxAlert(title: String, message: String) {
    val commands = listOf(
        listOf("zenity", "--error", "--no-markup", "--title=$title", "--text=$message"),
        listOf("kdialog", "--title", title, "--error", message),
        listOf("xmessage", "-center", "$title\n\n$message"),
    )
    for (command in commands) {
        val completed = runCatching {
            ProcessBuilder(command)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
                .waitFor()
            true
        }.getOrDefault(false)
        if (completed) return
    }
}

private fun resolveStartupLanguage(locale: Locale): String {
    val language = locale.language.lowercase(Locale.ROOT)
    if (language == "zh") {
        val script = locale.script.lowercase(Locale.ROOT)
        val country = locale.country.uppercase(Locale.ROOT)
        return if (script == "hant" || country in setOf("TW", "HK", "MO")) "zh-Hant" else "zh-Hans"
    }
    return if (language in SUPPORTED_STARTUP_LANGUAGES) language else "en"
}

internal fun loadStartupCopyProperties(lang: String): Properties? {
    val resourcePath = "$STARTUP_COPY_RESOURCE_DIR/$lang.properties"
    val classLoader = NativeLibraryLoadDiagnostic::class.java.classLoader
        ?: Thread.currentThread().contextClassLoader
        ?: ClassLoader.getSystemClassLoader()
    val stream = classLoader.getResourceAsStream(resourcePath) ?: return null
    return runCatching {
        Properties().apply {
            stream.bufferedReader(StandardCharsets.UTF_8).use(::load)
        }
    }.getOrNull()
}
