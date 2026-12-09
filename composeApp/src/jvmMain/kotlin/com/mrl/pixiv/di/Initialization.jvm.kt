package com.mrl.pixiv.di

import com.ctrip.flight.mmkv.MMKVCLibLoader
import com.ctrip.flight.mmkv.MMKVLogLevel
import com.ctrip.flight.mmkv.initialize
import com.mrl.pixiv.common.analytics.captureDesktopFatalException
import com.mrl.pixiv.common.analytics.flushDesktopAnalytics
import com.mrl.pixiv.common.logs.AppLogStore
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.div
import io.github.vinceglb.filekit.filesDir
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.system.exitProcess

private const val MMKV_FATAL_MECHANISM_TYPE = "MMKVInitFatalError"
private const val MMKV_ANALYTICS_FLUSH_TIMEOUT_MILLIS = 2_000L

actual fun initializeMMKV(logLevel: MMKVLogLevel) {
    initializeDesktopMMKV(logLevel = logLevel)
}

internal fun initializeDesktopMMKV(
    logLevel: MMKVLogLevel,
    rootDirProvider: () -> String = { (FileKit.filesDir / "mmkv").absolutePath() },
    libraryPathResolver: () -> Path = ::resolveMMKVNativeLibraryPath,
    initializeNative: (rootDir: String, loader: MMKVCLibLoader, logLevel: MMKVLogLevel) -> Unit = ::initialize,
    probeLoadFailure: (libraryPath: Path, error: Throwable) -> NativeLibraryLoadDiagnostic? =
        { path, error -> probeNativeLibraryLoadFailure(path, error) },
    reportFatal: (
        error: Throwable,
        failureKind: MMKVStartupFailureKind,
        diagnostic: NativeLibraryLoadDiagnostic?,
    ) -> Unit = ::reportDesktopMMKVFatalError,
    showErrorDialog: (title: String, message: String, osName: String, locale: Locale) -> Unit =
        ::showDesktopStartupErrorDialogIfInteractive,
    exit: (Int) -> Unit = ::exitProcess,
    localeProvider: () -> Locale = Locale::getDefault,
    osName: String = System.getProperty("os.name").orEmpty(),
) {
    var resolvedLibraryPath: Path? = null
    val loader = MMKVCLibLoader {
        val path = libraryPathResolver()
        resolvedLibraryPath = path
        path.toString()
    }

    try {
        initializeNative(rootDirProvider(), loader, logLevel)
    } catch (e: Throwable) {
        if (e is VirtualMachineError) throw e

        val diagnostic = resolvedLibraryPath?.let { path ->
            runCatching { probeLoadFailure(path, e) }.getOrNull()
        }

        // 若 Windows 宽字符加载探测成功（例如短暂的杀毒扫描锁已释放），仅重试一次以尝试无感恢复。
        val finalError = if (diagnostic?.wideLoadSucceeded == true) {
            try {
                initializeNative(rootDirProvider(), loader, logLevel)
                return
            } catch (retryError: Throwable) {
                if (retryError is VirtualMachineError) throw retryError
                retryError
            }
        } else {
            e
        }

        val failureKind = classifyMMKVStartupFailure(finalError, diagnostic)
        reportFatal(finalError, failureKind, diagnostic)

        val locale = localeProvider()
        val libraryName = diagnostic?.libraryName ?: expectedMMKVLibraryName(osName)
        val dialogContent = formatDesktopStorageStartupError(
            failureKind = failureKind,
            libraryName = libraryName,
            diagnostic = diagnostic,
            locale = locale,
        )
        try {
            showErrorDialog(dialogContent.title, dialogContent.message, osName, locale)
        } catch (_: Throwable) {
            // 弹窗展示失败不应阻断失败退出流程。
        }
        exit(-1)
    }
}

private fun reportDesktopMMKVFatalError(
    error: Throwable,
    failureKind: MMKVStartupFailureKind,
    diagnostic: NativeLibraryLoadDiagnostic?,
) {
    val diagnosticSummary = diagnostic?.toLogSummary(failureKind) ?: "kind=${failureKind.tagValue}"
    // 启动阶段原生库加载失败时同步输出到 stderr，避免终端和 CI 中无日志静默退出。
    System.err.println(
        "Desktop MMKV storage initialization failed ($diagnosticSummary): ${error.message ?: error::class.simpleName}",
    )
    error.printStackTrace(System.err)
    try {
        AppLogStore.recordCrash(
            throwable = error,
            tag = "MMKV",
            message = "Desktop storage initialization failed ($diagnosticSummary)",
        )
    } catch (_: Throwable) {
        // 本地日志落盘失败不应影响崩溃上报与退出。
    }
    try {
        val tags = diagnostic?.toSentryTags(failureKind) ?: mapOf("mmkv.failure_kind" to failureKind.tagValue)
        val extra = diagnostic?.toSentryExtra(failureKind) ?: mapOf("failure_kind" to failureKind.tagValue)
        captureDesktopFatalException(
            error = error,
            mechanismType = MMKV_FATAL_MECHANISM_TYPE,
            tags = tags,
            extra = extra,
        )
    } catch (_: Throwable) {
        // 上报失败不应阻断后续 flush 与用户提示。
    }
    try {
        // 在展示阻塞式原生弹窗和退出进程前主动刷新 Sentry，避免用户直接关闭或杀进程导致事件丢失。
        flushDesktopAnalytics(MMKV_ANALYTICS_FLUSH_TIMEOUT_MILLIS)
    } catch (_: Throwable) {
        // flush 失败不应阻断后续用户提示与退出。
    }
}

private fun resolveMMKVNativeLibraryPath(): Path {
    val resourcesDirectory = requireNotNull(
        System.getProperty("compose.application.resources.dir"),
    ) {
        "Compose application resources directory is unavailable. " +
            "Run the desktop app through a Gradle run or packaging task."
    }
    val libraryName = when (val osName = System.getProperty("os.name")) {
        "Mac OS X" -> "libmmkvc.dylib"
        else -> when {
            osName.startsWith("Windows") -> "mmkvc.dll"
            osName.startsWith("Linux") -> "libmmkvc.so"
            else -> error("Unsupported desktop OS: $osName")
        }
    }
    // 安装包会在打包阶段内置该原生库文件，启动阶段只负责定位已安装文件。
    val libraryPath = Path.of(resourcesDirectory, "composeResources", "files", "mmkv", libraryName)
        .toAbsolutePath()
        .normalize()
    check(Files.isRegularFile(libraryPath)) {
        "MMKV native library is missing: $libraryName"
    }
    return libraryPath.toRealPath()
}
