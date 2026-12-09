package com.mrl.pixiv.di

import com.mrl.pixiv.common.util.isRtlLanguageTag
import java.io.File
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
    /** 生成用于 stderr 和本地崩溃日志的简洁摘要。 */
    fun toLogSummary(failureKind: MMKVStartupFailureKind): String = buildList {
        add("kind=${failureKind.tagValue}")
        add("library=$libraryName")
        win32ErrorCode?.let { add("win32ErrorCode=$it") }
        osErrorMessage?.takeIf { it.isNotBlank() }?.let { add("osError=$it") }
        if (wideLoadSucceeded) add("wideLoadSucceeded=true")
        add("exists=$fileExists")
        add("readable=$fileReadable")
        fileSize?.let { add("size=$it") }
        add("pathAscii=$pathAscii")
        add("pathLength=$pathLength")
        nativeEncoding?.takeIf { it.isNotBlank() }?.let { add("nativeEncoding=$it") }
    }.joinToString(", ")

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

private const val FORMAT_MESSAGE_FROM_SYSTEM = 0x00001000
private const val FORMAT_MESSAGE_IGNORE_INSERTS = 0x00000200
private const val LANG_ID_EN_US = 0x0409
private const val FORMAT_MESSAGE_BUFFER_CHARS = 1024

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
    if (diagnostic?.wideLoadSucceeded == true) {
        return MMKVStartupFailureKind.PATH_ENCODING_OR_ANSI_LOAD
    }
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
    if (isNativeLibraryOpenFailure(error)) {
        return MMKVStartupFailureKind.LIBRARY_OPEN_FAILED
    }
    return MMKVStartupFailureKind.INITIALIZATION_FAILED
}

/**
 * 探测原生库加载失败的底层操作系统原因。
 *
 * OpenJDK 的 `SymbolLookup.libraryLookup` 在内部以 `throwException = JNI_FALSE`
 * 调用 `JVM_LoadLibrary`，会丢弃 Windows `GetLastError()` 与 POSIX `dlerror()`；
 * 此处仅在打开失败时做一次只读探测以补齐真实错误码和系统错误说明。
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

    if (!fileExists || !isNativeLibraryOpenFailure(error)) {
        return base
    }

    if (osName.startsWith("Windows")) {
        val windowsProbe = runCatching { probeWindowsLibraryLoad(pathString) }.getOrNull()
        if (windowsProbe != null) {
            return base.copy(
                win32ErrorCode = windowsProbe.win32ErrorCode,
                osErrorMessage = sanitizeOsLoadErrorMessage(windowsProbe.osErrorMessage, libraryPath),
                wideLoadSucceeded = windowsProbe.wideLoadSucceeded,
            )
        }
    }

    val systemLoadMessage = probeViaSystemLoad(libraryPath)
    return base.copy(
        osErrorMessage = sanitizeOsLoadErrorMessage(systemLoadMessage, libraryPath),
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
    if (properties["nucleus.tao.fatalErrorDialog"]?.equals("false", ignoreCase = true) == true) {
        return false
    }
    if (properties["pipixiv.startupErrorDialog"]?.equals("false", ignoreCase = true) == true) {
        return false
    }
    if (properties["nucleus.aot.mode"] == "training") {
        return false
    }
    if (properties["java.awt.headless"]?.equals("true", ignoreCase = true) == true) {
        return false
    }
    if (CI_ENVIRONMENT_KEYS.any { key -> isTruthyEnvValue(env[key]) }) {
        return false
    }
    if (osName.startsWith("Linux")) {
        val hasDisplay = !env["DISPLAY"].isNullOrBlank() || !env["WAYLAND_DISPLAY"].isNullOrBlank()
        if (!hasDisplay) return false
    }
    return true
}

/**
 * 在交互式桌面环境中展示原生错误弹窗。
 * Windows 使用 FFM 调用系统签名库 `user32.dll` 的 `MessageBoxW`；
 * macOS 使用独立进程 `osascript` 避免 `-XstartOnFirstThread` 下调用 AWT/Swing 死锁；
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
 * 根据系统默认 [Locale] 生成覆盖项目全部 13 种语言的启动失败提示文案。
 */
internal fun formatDesktopStorageStartupError(
    failureKind: MMKVStartupFailureKind,
    libraryName: String,
    diagnostic: NativeLibraryLoadDiagnostic?,
    locale: Locale = Locale.getDefault(),
): DesktopStartupErrorDialogContent {
    val lang = resolveStartupLanguage(locale)
    val template = STARTUP_ERROR_COPY[lang] ?: STARTUP_ERROR_COPY.getValue("en")
    val body = when (failureKind) {
        MMKVStartupFailureKind.BLOCKED_BY_SECURITY -> template.securityBlocked
        MMKVStartupFailureKind.MISSING_LIBRARY -> template.missingLibrary
        MMKVStartupFailureKind.PATH_ENCODING_OR_ANSI_LOAD -> template.pathEncoding
        MMKVStartupFailureKind.LIBRARY_OPEN_FAILED,
        MMKVStartupFailureKind.INITIALIZATION_FAILED,
        -> template.genericFailure
    }.replace("{lib}", libraryName)

    val details = buildList {
        diagnostic?.win32ErrorCode?.let { code ->
            add(template.errorCodeFormat.replace("{code}", code.toString()))
        }
        diagnostic?.osErrorMessage?.takeIf { it.isNotBlank() }?.let { reason ->
            add(template.osReasonFormat.replace("{reason}", reason))
        }
    }

    val fullMessage = if (details.isEmpty()) {
        body
    } else {
        "$body\n\n${details.joinToString("\n")}"
    }
    return DesktopStartupErrorDialogContent(title = template.title, message = fullMessage)
}

private fun errorChain(error: Throwable): Sequence<Throwable> =
    generateSequence(error) { it.cause }.take(10)

private fun isTruthyEnvValue(value: String?): Boolean {
    val trimmed = value?.trim()?.takeIf { it.isNotEmpty() } ?: return false
    return !trimmed.equals("false", ignoreCase = true) && trimmed != "0"
}

private data class WindowsLibraryProbeResult(
    val win32ErrorCode: Int?,
    val osErrorMessage: String?,
    val wideLoadSucceeded: Boolean,
)

private fun probeWindowsLibraryLoad(pathString: String): WindowsLibraryProbeResult {
    Arena.ofConfined().use { arena ->
        val linker = Linker.nativeLinker()
        val kernel32 = SymbolLookup.libraryLookup("kernel32.dll", arena)

        val loadLibraryExWSymbol = kernel32.find("LoadLibraryExW").orElseThrow()
        val freeLibrarySymbol = kernel32.find("FreeLibrary").orElseThrow()
        val formatMessageWSymbol = kernel32.find("FormatMessageW").orElse(null)

        val captureStateLayout = Linker.Option.captureStateLayout()
        val lastErrorOffset = captureStateLayout.byteOffset(MemoryLayout.PathElement.groupElement("GetLastError"))

        val loadLibraryExW = linker.downcallHandle(
            loadLibraryExWSymbol,
            FunctionDescriptor.of(
                ValueLayout.ADDRESS,
                ValueLayout.ADDRESS,
                ValueLayout.ADDRESS,
                ValueLayout.JAVA_INT,
            ),
            Linker.Option.captureCallState("GetLastError"),
        )
        val freeLibrary = linker.downcallHandle(
            freeLibrarySymbol,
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
            return WindowsLibraryProbeResult(
                win32ErrorCode = null,
                osErrorMessage = "LoadLibraryExW succeeded while SymbolLookup.libraryLookup failed",
                wideLoadSucceeded = true,
            )
        }

        val errorCode = capturedState.get(ValueLayout.JAVA_INT, lastErrorOffset)
        val formattedMessage = formatMessageWSymbol?.let { symbol ->
            runCatching { formatWindowsErrorMessage(arena, linker, symbol, errorCode) }.getOrNull()
        }
        return WindowsLibraryProbeResult(
            win32ErrorCode = errorCode,
            osErrorMessage = formattedMessage,
            wideLoadSucceeded = false,
        )
    }
}

private fun formatWindowsErrorMessage(
    arena: Arena,
    linker: Linker,
    formatMessageWSymbol: MemorySegment,
    errorCode: Int,
): String? {
    val formatMessageW = linker.downcallHandle(
        formatMessageWSymbol,
        FunctionDescriptor.of(
            ValueLayout.JAVA_INT,
            ValueLayout.JAVA_INT,
            ValueLayout.ADDRESS,
            ValueLayout.JAVA_INT,
            ValueLayout.JAVA_INT,
            ValueLayout.ADDRESS,
            ValueLayout.JAVA_INT,
            ValueLayout.ADDRESS,
        ),
    )
    val flags = FORMAT_MESSAGE_FROM_SYSTEM or FORMAT_MESSAGE_IGNORE_INSERTS
    val buffer = arena.allocate(FORMAT_MESSAGE_BUFFER_CHARS.toLong() * 2L, 2L)

    // 优先请求英文错误描述便于排查和统一分析，缺失英文语言包时回退系统默认语言。
    var charsWritten = formatMessageW.invoke(
        flags,
        MemorySegment.NULL,
        errorCode,
        LANG_ID_EN_US,
        buffer,
        FORMAT_MESSAGE_BUFFER_CHARS,
        MemorySegment.NULL,
    ) as Int
    if (charsWritten <= 0) {
        charsWritten = formatMessageW.invoke(
            flags,
            MemorySegment.NULL,
            errorCode,
            0,
            buffer,
            FORMAT_MESSAGE_BUFFER_CHARS,
            MemorySegment.NULL,
        ) as Int
    }
    if (charsWritten <= 0) return null

    val bytes = buffer.asSlice(0, charsWritten.toLong() * 2L).toArray(ValueLayout.JAVA_BYTE)
    return String(bytes, StandardCharsets.UTF_16LE).trim().takeIf { it.isNotEmpty() }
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
        val messageBoxWSymbol = user32.find("MessageBoxW").orElseThrow()
        val messageBoxW = Linker.nativeLinker().downcallHandle(
            messageBoxWSymbol,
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
        val executable = findExecutableInPath(command.first()) ?: continue
        val resolvedCommand = listOf(executable.absolutePath) + command.drop(1)
        val completed = runCatching {
            ProcessBuilder(resolvedCommand)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
                .waitFor()
            true
        }.getOrDefault(false)
        if (completed) return
    }
}

private fun findExecutableInPath(name: String): File? {
    val pathEnv = System.getenv("PATH").orEmpty()
    val candidates = pathEnv.split(File.pathSeparatorChar)
        .filter { it.isNotBlank() }
        .ifEmpty { listOf("/usr/bin", "/bin", "/usr/local/bin") }
    return candidates
        .asSequence()
        .map { File(it, name) }
        .firstOrNull { it.isFile && it.canExecute() }
}

private fun resolveStartupLanguage(locale: Locale): String {
    val language = locale.language.lowercase(Locale.ROOT)
    if (language == "zh") {
        val script = locale.script.lowercase(Locale.ROOT)
        val country = locale.country.uppercase(Locale.ROOT)
        return if (script == "hant" || country in setOf("TW", "HK", "MO")) "zh-Hant" else "zh-Hans"
    }
    return if (language in STARTUP_ERROR_COPY) language else "en"
}

private data class StartupErrorCopy(
    val title: String,
    val securityBlocked: String,
    val missingLibrary: String,
    val pathEncoding: String,
    val genericFailure: String,
    val errorCodeFormat: String,
    val osReasonFormat: String,
)

/** 覆盖项目全部 13 种受支持语言的早期启动错误文案。 */
private val STARTUP_ERROR_COPY: Map<String, StartupErrorCopy> = mapOf(
    "zh-Hans" to StartupErrorCopy(
        title = "PiPixiv 无法启动",
        securityBlocked = "本地存储组件（{lib}）被系统安全策略或安全软件阻止加载，应用无法启动。请检查 Windows 安全中心（智能应用控制 / 防病毒保护历史记录）或安全软件拦截记录，放行 PiPixiv 安装目录或重新安装应用。",
        missingLibrary = "缺少本地存储组件（{lib}），应用无法启动。该文件可能已被安全软件隔离或安装不完整，请重新安装 PiPixiv。",
        pathEncoding = "无法从当前安装路径加载本地存储组件（{lib}），可能是路径包含特殊字符或路径过长。请尝试将 PiPixiv 重新安装到较短的纯英文路径。",
        genericFailure = "本地存储组件（{lib}）初始化失败，应用无法启动。请检查安全软件拦截记录或尝试重新安装 PiPixiv。",
        errorCodeFormat = "系统错误码：{code}",
        osReasonFormat = "系统信息：{reason}",
    ),
    "zh-Hant" to StartupErrorCopy(
        title = "PiPixiv 無法啟動",
        securityBlocked = "本機儲存元件（{lib}）遭到系統安全性原則或防毒軟體封鎖載入，應用程式無法啟動。請檢查 Windows 安全性（智慧型應用程式控制 / 保護歷程記錄）或防毒軟體封鎖記錄，允許 PiPixiv 安裝目錄或重新安裝應用程式。",
        missingLibrary = "缺少本機儲存元件（{lib}），應用程式無法啟動。該檔案可能已被防毒軟體隔離或安裝不完整，請重新安裝 PiPixiv。",
        pathEncoding = "無法從目前安裝路徑載入本機儲存元件（{lib}），可能是路徑包含特殊字元或路徑過長。請嘗試將 PiPixiv 重新安裝到較短的純英文路徑。",
        genericFailure = "本機儲存元件（{lib}）初始化失敗，應用程式無法啟動。請檢查防毒軟體封鎖記錄或嘗試重新安裝 PiPixiv。",
        errorCodeFormat = "系統錯誤碼：{code}",
        osReasonFormat = "系統訊息：{reason}",
    ),
    "en" to StartupErrorCopy(
        title = "PiPixiv Could Not Start",
        securityBlocked = "The local storage library ({lib}) was blocked by Windows security policy or antivirus software. Please check Windows Security (Smart App Control / Protection history) or your antivirus quarantine, allow the PiPixiv installation folder, or reinstall PiPixiv.",
        missingLibrary = "The local storage library ({lib}) is missing. It may have been quarantined by antivirus software or the installation is incomplete. Please reinstall PiPixiv.",
        pathEncoding = "The local storage library ({lib}) could not be loaded from the current installation path, possibly due to special characters or path length. Please try reinstalling PiPixiv to a shorter ASCII path.",
        genericFailure = "Failed to initialize the local storage library ({lib}). Please check antivirus or security software logs, or try reinstalling PiPixiv.",
        errorCodeFormat = "System error code: {code}",
        osReasonFormat = "System message: {reason}",
    ),
    "ja" to StartupErrorCopy(
        title = "PiPixivを起動できません",
        securityBlocked = "ローカルストレージライブラリ（{lib}）の読み込みがWindowsのセキュリティポリシーまたはセキュリティソフトによってブロックされました。Windowsセキュリティ（スマートアプリコントロール／保護の履歴）やウイルス対策ソフトの隔離履歴を確認し、PiPixivのインストールフォルダーを許可するか再インストールしてください。",
        missingLibrary = "ローカルストレージライブラリ（{lib}）が見つかりません。セキュリティソフトによって隔離されたか、インストールが不完全な可能性があります。PiPixivを再インストールしてください。",
        pathEncoding = "現在のインストールパスからローカルストレージライブラリ（{lib}）を読み込めませんでした。パスに特殊文字が含まれているか長すぎる可能性があります。短い半角英数字のパスにPiPixivを再インストールしてください。",
        genericFailure = "ローカルストレージライブラリ（{lib}）の初期化に失敗しました。セキュリティソフトの履歴を確認するか、PiPixivを再インストールしてください。",
        errorCodeFormat = "システムエラーコード: {code}",
        osReasonFormat = "システムメッセージ: {reason}",
    ),
    "ko" to StartupErrorCopy(
        title = "PiPixiv를 시작할 수 없습니다",
        securityBlocked = "로컬 저장소 라이브러리({lib})가 Windows 보안 정책 또는 백신 프로그램에 의해 차단되어 앱을 시작할 수 없습니다. Windows 보안(Smart App Control / 보호 기록) 또는 백신 격리 기록을 확인하고 PiPixiv 설치 폴더를 허용하거나 앱을 다시 설치해 주세요.",
        missingLibrary = "로컬 저장소 라이브러리({lib})가 없습니다. 백신 프로그램에 의해 격리되었거나 설치가 불완전할 수 있습니다. PiPixiv를 다시 설치해 주세요.",
        pathEncoding = "현재 설치 경로에서 로컬 저장소 라이브러리({lib})를 불러올 수 없습니다. 경로에 특수 문자가 포함되어 있거나 너무 길 수 있습니다. 더 짧은 영문 경로에 PiPixiv를 다시 설치해 주세요.",
        genericFailure = "로컬 저장소 라이브러리({lib}) 초기화에 실패했습니다. 보안 프로그램 기록을 확인하거나 PiPixiv를 다시 설치해 주세요.",
        errorCodeFormat = "시스템 오류 코드: {code}",
        osReasonFormat = "시스템 메시지: {reason}",
    ),
    "de" to StartupErrorCopy(
        title = "PiPixiv konnte nicht gestartet werden",
        securityBlocked = "Die lokale Speicherbibliothek ({lib}) wurde durch Windows-Sicherheitsrichtlinien oder Antivirensoftware blockiert. Bitte prüfen Sie Windows-Sicherheit (Smart App Control / Schutzverlauf) oder Ihre Antiviren-Quarantäne, erlauben Sie den PiPixiv-Installationsordner oder installieren Sie PiPixiv neu.",
        missingLibrary = "Die lokale Speicherbibliothek ({lib}) fehlt. Sie wurde möglicherweise von einer Antivirensoftware entfernt oder die Installation ist unvollständig. Bitte installieren Sie PiPixiv neu.",
        pathEncoding = "Die lokale Speicherbibliothek ({lib}) konnte vom aktuellen Installationspfad nicht geladen werden, möglicherweise wegen Sonderzeichen oder der Pfadlänge. Bitte installieren Sie PiPixiv in einem kürzeren ASCII-Pfad neu.",
        genericFailure = "Die lokale Speicherbibliothek ({lib}) konnte nicht initialisiert werden. Bitte prüfen Sie Sicherheits- oder Antivirenprotokolle oder installieren Sie PiPixiv neu.",
        errorCodeFormat = "Systemfehlercode: {code}",
        osReasonFormat = "Systemmeldung: {reason}",
    ),
    "fr" to StartupErrorCopy(
        title = "Impossible de démarrer PiPixiv",
        securityBlocked = "La bibliothèque de stockage locale ({lib}) a été bloquée par une stratégie de sécurité Windows ou un antivirus. Veuillez vérifier Sécurité Windows (Contrôle intelligent des applications / Historique de protection) ou la quarantaine de votre antivirus, autoriser le dossier d'installation ou réinstaller PiPixiv.",
        missingLibrary = "La bibliothèque de stockage locale ({lib}) est introuvable. Elle a peut-être été mise en quarantaine par un antivirus ou l'installation est incomplète. Veuillez réinstaller PiPixiv.",
        pathEncoding = "Impossible de charger la bibliothèque de stockage locale ({lib}) depuis le chemin d'installation actuel, probablement en raison de caractères spéciaux ou de sa longueur. Veuillez réinstaller PiPixiv dans un chemin ASCII plus court.",
        genericFailure = "Échec de l'initialisation de la bibliothèque de stockage locale ({lib}). Veuillez vérifier les journaux de votre logiciel de sécurité ou réinstaller PiPixiv.",
        errorCodeFormat = "Code d'erreur système : {code}",
        osReasonFormat = "Message système : {reason}",
    ),
    "es" to StartupErrorCopy(
        title = "No se pudo iniciar PiPixiv",
        securityBlocked = "La biblioteca de almacenamiento local ({lib}) fue bloqueada por una directiva de seguridad de Windows o por un antivirus. Revisa Seguridad de Windows (Control inteligente de aplicaciones / Historial de protección) o la cuarentena de tu antivirus, permite la carpeta de instalación o vuelve a instalar PiPixiv.",
        missingLibrary = "Falta la biblioteca de almacenamiento local ({lib}). Es posible que un antivirus la haya puesto en cuarentena o que la instalación esté incompleta. Vuelve a instalar PiPixiv.",
        pathEncoding = "No se pudo cargar la biblioteca de almacenamiento local ({lib}) desde la ruta de instalación actual, posiblemente por caracteres especiales o longitud de ruta. Intenta reinstalar PiPixiv en una ruta ASCII más corta.",
        genericFailure = "Error al inicializar la biblioteca de almacenamiento local ({lib}). Revisa el historial del software de seguridad o vuelve a instalar PiPixiv.",
        errorCodeFormat = "Código de error del sistema: {code}",
        osReasonFormat = "Mensaje del sistema: {reason}",
    ),
    "pt" to StartupErrorCopy(
        title = "Não foi possível iniciar o PiPixiv",
        securityBlocked = "A biblioteca de armazenamento local ({lib}) foi bloqueada por uma política de segurança do Windows ou por um antivírus. Verifique a Segurança do Windows (Controle Inteligente de Aplicativos / Histórico de proteção) ou a quarentena do antivírus, permita a pasta de instalação ou reinstale o PiPixiv.",
        missingLibrary = "A biblioteca de armazenamento local ({lib}) está ausente. Ela pode ter sido removida por um antivírus ou a instalação está incompleta. Reinstale o PiPixiv.",
        pathEncoding = "Não foi possível carregar a biblioteca de armazenamento local ({lib}) a partir do caminho de instalação atual, possivelmente devido a caracteres especiais ou ao comprimento do caminho. Tente reinstalar o PiPixiv em um caminho ASCII mais curto.",
        genericFailure = "Falha ao inicializar a biblioteca de armazenamento local ({lib}). Verifique os registros do antivírus ou tente reinstalar o PiPixiv.",
        errorCodeFormat = "Código de erro do sistema: {code}",
        osReasonFormat = "Mensagem do sistema: {reason}",
    ),
    "ru" to StartupErrorCopy(
        title = "Не удалось запустить PiPixiv",
        securityBlocked = "Загрузка библиотеки локального хранилища ({lib}) заблокирована политикой безопасности Windows или антивирусом. Проверьте «Безопасность Windows» (Интеллектуальное управление приложениями / Журнал защиты) или карантин антивируса, добавьте папку установки в исключения или переустановите PiPixiv.",
        missingLibrary = "Библиотека локального хранилища ({lib}) отсутствует. Возможно, она была удалена антивирусом или установка повреждена. Переустановите PiPixiv.",
        pathEncoding = "Не удалось загрузить библиотеку локального хранилища ({lib}) из текущей папки установки, возможно, из-за специальных символов или слишком длинного пути. Попробуйте переустановить PiPixiv в более короткий путь из латинских символов.",
        genericFailure = "Не удалось инициализировать библиотеку локального хранилища ({lib}). Проверьте журнал антивируса или попробуйте переустановить PiPixiv.",
        errorCodeFormat = "Код системной ошибки: {code}",
        osReasonFormat = "Системное сообщение: {reason}",
    ),
    "ar" to StartupErrorCopy(
        title = "تعذر تشغيل PiPixiv",
        securityBlocked = "تم حظر تحميل مكتبة التخزين المحلي ({lib}) بواسطة سياسة أمان Windows أو برنامج مكافحة الفيروسات. يرجى التحقق من أمن Windows (التحكم الذكي بالتطبيقات / سجل الحماية) أو الحجر الصحي لمكافح الفيروسات، والسماح بمجلد التثبيت أو إعادة تثبيت PiPixiv.",
        missingLibrary = "مكتبة التخزين المحلي ({lib}) مفقودة. قد تكون نُقلت إلى الحجر الصحي بواسطة برنامج مكافحة الفيروسات أو أن التثبيت غير مكتمل. يرجى إعادة تثبيت PiPixiv.",
        pathEncoding = "تعذر تحميل مكتبة التخزين المحلي ({lib}) من مسار التثبيت الحالي، ربما بسبب أحرف خاصة أو طول المسار. يرجى إعادة تثبيت PiPixiv في مسار أقصر بأحرف ASCII.",
        genericFailure = "فشلت تهيئة مكتبة التخزين المحلي ({lib}). يرجى التحقق من سجلات برنامج الحماية أو إعادة تثبيت PiPixiv.",
        errorCodeFormat = "رمز خطأ النظام: {code}",
        osReasonFormat = "رسالة النظام: {reason}",
    ),
    "hi" to StartupErrorCopy(
        title = "PiPixiv शुरू नहीं हो सका",
        securityBlocked = "लोकल स्टोरेज लाइब्रेरी ({lib}) को Windows सुरक्षा नीति या एंटीवायरस सॉफ़्टवेयर द्वारा लोड होने से रोक दिया गया है। कृपया Windows Security (Smart App Control / Protection history) या अपने एंटीवायरस की जाँच करें, इंस्टॉलेशन फ़ोल्डर को अनुमति दें या PiPixiv को फिर से इंस्टॉल करें।",
        missingLibrary = "लोकल स्टोरेज लाइब्रेरी ({lib}) मौजूद नहीं है। संभवतः इसे एंटीवायरस द्वारा हटा दिया गया है या इंस्टॉलेशन अधूरा है। कृपया PiPixiv को फिर से इंस्टॉल करें।",
        pathEncoding = "वर्तमान इंस्टॉलेशन पथ से लोकल स्टोरेज लाइब्रेरी ({lib}) लोड नहीं की जा सकी, संभवतः विशेष अक्षरों या लंबे पथ के कारण। कृपया PiPixiv को छोटे ASCII पथ में फिर से इंस्टॉल करें।",
        genericFailure = "लोकल स्टोरेज लाइब्रेरी ({lib}) प्रारंभ करने में विफल। कृपया एंटीवायरस/सुरक्षा लॉग जाँचें या PiPixiv को फिर से इंस्टॉल करें।",
        errorCodeFormat = "सिस्टम त्रुटि कोड: {code}",
        osReasonFormat = "सिस्टम संदेश: {reason}",
    ),
    "tr" to StartupErrorCopy(
        title = "PiPixiv Başlatılamadı",
        securityBlocked = "Yerel depolama kitaplığı ({lib}), Windows güvenlik ilkesi veya antivirüs yazılımı tarafından engellendi. Lütfen Windows Güvenliği (Akıllı Uygulama Denetimi / Koruma geçmişi) veya antivirüs karantinasını kontrol edin, kurulum klasörüne izin verin ya da PiPixiv'i yeniden yükleyin.",
        missingLibrary = "Yerel depolama kitaplığı ({lib}) eksik. Dosya antivirüs yazılımı tarafından karantinaya alınmış veya kurulum eksik olabilir. Lütfen PiPixiv'i yeniden yükleyin.",
        pathEncoding = "Yerel depolama kitaplığı ({lib}) mevcut kurulum yolundan yüklenemedi; yol özel karakterler içeriyor veya çok uzun olabilir. Lütfen PiPixiv'i daha kısa bir ASCII yoluna yeniden yükleyin.",
        genericFailure = "Yerel depolama kitaplığı ({lib}) başlatılamadı. Lütfen güvenlik yazılımı kayıtlarını kontrol edin veya PiPixiv'i yeniden yükleyin.",
        errorCodeFormat = "Sistem hata kodu: {code}",
        osReasonFormat = "Sistem mesajı: {reason}",
    ),
)
