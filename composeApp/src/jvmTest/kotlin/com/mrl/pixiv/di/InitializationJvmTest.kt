package com.mrl.pixiv.di

import com.ctrip.flight.mmkv.MMKVLogLevel
import java.nio.file.Path
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InitializationJvmTest {
    @Test
    fun fatalFailureReportsBeforeShowingDialogAndExiting() {
        val events = mutableListOf<String>()
        val fakePath = Path.of("C:\\Users\\Alice\\AppData\\Local\\Programs\\PiPixiv\\mmkvc.dll")
        val rootCause = IllegalArgumentException("Cannot open library: $fakePath")
        val loadFailure = IllegalArgumentException("Cannot open MMKV native library '$fakePath'", rootCause)
        var capturedKind: MMKVStartupFailureKind? = null
        var capturedDialogTitle: String? = null
        var capturedDialogMessage: String? = null
        var exitCode: Int? = null

        initializeDesktopMMKV(
            logLevel = MMKVLogLevel.LevelInfo,
            rootDirProvider = { "/tmp/mmkv" },
            libraryPathResolver = { fakePath },
            initializeNative = { _, loader, _ ->
                loader.load()
                throw loadFailure
            },
            probeLoadFailure = { _, _ ->
                events += "probe"
                NativeLibraryLoadDiagnostic(
                    libraryName = "mmkvc.dll",
                    win32ErrorCode = 4551,
                    osErrorMessage = "An Application Control policy has blocked this file.",
                    fileExists = true,
                    fileReadable = true,
                    fileSize = 1_271_808L,
                )
            },
            reportFatal = { _, kind, _ ->
                events += "report"
                capturedKind = kind
            },
            showErrorDialog = { title, message, _, _ ->
                events += "dialog"
                capturedDialogTitle = title
                capturedDialogMessage = message
            },
            exit = { code ->
                events += "exit"
                exitCode = code
            },
            localeProvider = { Locale.SIMPLIFIED_CHINESE },
            osName = "Windows 11",
        )

        assertEquals(listOf("probe", "report", "dialog", "exit"), events)
        assertEquals(MMKVStartupFailureKind.BLOCKED_BY_SECURITY, capturedKind)
        assertEquals("PiPixiv 无法启动", capturedDialogTitle)
        assertTrue(capturedDialogMessage.orEmpty().contains("4551"))
        assertTrue(capturedDialogMessage.orEmpty().contains("mmkvc.dll"))
        assertEquals(-1, exitCode)
    }

    @Test
    fun virtualMachineErrorIsRethrownWithoutReportingOrDialog() {
        var reported = false
        var dialogShown = false

        assertFailsWith<OutOfMemoryError> {
            initializeDesktopMMKV(
                logLevel = MMKVLogLevel.LevelInfo,
                rootDirProvider = { "/tmp/mmkv" },
                libraryPathResolver = { Path.of("/tmp/mmkvc.dll") },
                initializeNative = { _, _, _ -> throw OutOfMemoryError("oom") },
                reportFatal = { _, _, _ -> reported = true },
                showErrorDialog = { _, _, _, _ -> dialogShown = true },
                exit = { error("不应调用 exit") },
            )
        }

        assertFalse(reported)
        assertFalse(dialogShown)
    }

    @Test
    fun windowsWideLoadSuccessRetriesOnceToRecoverOrClassifiesPathEncoding() {
        val fakePath = Path.of("C:\\Users\\测试\\AppData\\Local\\Programs\\PiPixiv\\mmkvc.dll")
        val openError = IllegalArgumentException("Cannot open MMKV native library '$fakePath'")
        val wideSuccessDiagnostic = NativeLibraryLoadDiagnostic(
            libraryName = "mmkvc.dll",
            wideLoadSucceeded = true,
            fileExists = true,
            fileReadable = true,
            pathAscii = false,
            pathLength = fakePath.toString().length,
        )

        // 场景一：短暂占用释放后重试一次即可无感恢复，不触发上报或退出。
        var recoverAttempts = 0
        var recoveredReported = false
        initializeDesktopMMKV(
            logLevel = MMKVLogLevel.LevelInfo,
            rootDirProvider = { "/tmp/mmkv" },
            libraryPathResolver = { fakePath },
            initializeNative = { _, loader, _ ->
                loader.load()
                recoverAttempts++
                if (recoverAttempts == 1) throw openError
            },
            probeLoadFailure = { _, _ -> wideSuccessDiagnostic },
            reportFatal = { _, _, _ -> recoveredReported = true },
            showErrorDialog = { _, _, _, _ -> error("恢复成功后不应弹窗") },
            exit = { error("恢复成功后不应退出") },
            osName = "Windows 11",
        )
        assertEquals(2, recoverAttempts)
        assertFalse(recoveredReported)

        // 场景二：重试仍失败时仅重试一次，并归类为 ANSI 路径/编码问题。
        var failedAttempts = 0
        var classifiedKind: MMKVStartupFailureKind? = null
        var exitCode: Int? = null
        initializeDesktopMMKV(
            logLevel = MMKVLogLevel.LevelInfo,
            rootDirProvider = { "/tmp/mmkv" },
            libraryPathResolver = { fakePath },
            initializeNative = { _, loader, _ ->
                loader.load()
                failedAttempts++
                throw openError
            },
            probeLoadFailure = { _, _ -> wideSuccessDiagnostic },
            reportFatal = { _, kind, _ -> classifiedKind = kind },
            showErrorDialog = { _, _, _, _ -> },
            exit = { exitCode = it },
            localeProvider = { Locale.US },
            osName = "Windows 11",
        )
        assertEquals(2, failedAttempts)
        assertEquals(MMKVStartupFailureKind.PATH_ENCODING_OR_ANSI_LOAD, classifiedKind)
        assertEquals(-1, exitCode)
    }

    @Test
    fun classifiesFailuresAndSanitizesUserPathsInDiagnostics() {
        val path = Path.of("C:\\Users\\SecretUser\\AppData\\Local\\Programs\\PiPixiv\\mmkvc.dll")
        val rawOsMessage = "$path: Operation did not complete successfully because the file contains a virus.\r\n"
        val sanitized = sanitizeOsLoadErrorMessage(rawOsMessage, path)

        assertEquals(
            "Operation did not complete successfully because the file contains a virus.",
            sanitized,
        )
        assertFalse(sanitized.orEmpty().contains("SecretUser"))

        val diagnostic = NativeLibraryLoadDiagnostic(
            libraryName = "mmkvc.dll",
            win32ErrorCode = 225,
            osErrorMessage = sanitized,
            fileExists = true,
            fileReadable = true,
            fileSize = 1_271_808L,
            pathAscii = true,
            pathLength = path.toString().length,
            nativeEncoding = "UTF-8",
        )
        val kind = classifyMMKVStartupFailure(IllegalArgumentException("Cannot open library: $path"), diagnostic)
        assertEquals(MMKVStartupFailureKind.BLOCKED_BY_SECURITY, kind)

        val tags = diagnostic.toSentryTags(kind)
        val extra = diagnostic.toSentryExtra(kind)
        assertEquals("blocked_by_security", tags["mmkv.failure_kind"])
        assertEquals("225", tags["mmkv.win32_error_code"])
        assertTrue(extra.values.none { it.toString().contains("SecretUser") })

        val missingKind = classifyMMKVStartupFailure(
            IllegalStateException("MMKV native library is missing: mmkvc.dll"),
            diagnostic = null,
        )
        assertEquals(MMKVStartupFailureKind.MISSING_LIBRARY, missingKind)
    }

    @Test
    fun skipsStartupErrorDialogInUnattendedAndHeadlessEnvironments() {
        val emptyProps = emptyMap<String, String?>()
        val emptyEnv = emptyMap<String, String?>()

        assertTrue(shouldShowStartupErrorDialog(osName = "Windows 11", properties = emptyProps, env = emptyEnv))
        assertTrue(shouldShowStartupErrorDialog(osName = "Mac OS X", properties = emptyProps, env = emptyEnv))
        assertTrue(
            shouldShowStartupErrorDialog(
                osName = "Linux",
                properties = emptyProps,
                env = mapOf("DISPLAY" to ":0"),
            ),
        )

        assertFalse(
            shouldShowStartupErrorDialog(
                osName = "Windows 11",
                properties = mapOf("nucleus.tao.fatalErrorDialog" to "false"),
                env = emptyEnv,
            ),
        )
        assertFalse(
            shouldShowStartupErrorDialog(
                osName = "Windows 11",
                properties = mapOf("nucleus.aot.mode" to "training"),
                env = emptyEnv,
            ),
        )
        assertFalse(
            shouldShowStartupErrorDialog(
                osName = "Windows 11",
                properties = mapOf("java.awt.headless" to "true"),
                env = emptyEnv,
            ),
        )
        assertFalse(
            shouldShowStartupErrorDialog(
                osName = "Windows 11",
                properties = emptyProps,
                env = mapOf("GITHUB_ACTIONS" to "true"),
            ),
        )
        assertFalse(
            shouldShowStartupErrorDialog(
                osName = "Linux",
                properties = emptyProps,
                env = emptyEnv,
            ),
        )
    }

    @Test
    fun formatsLocalizedStartupErrorForSupportedLocalesAndFallback() {
        val diagnostic = NativeLibraryLoadDiagnostic(
            libraryName = "mmkvc.dll",
            win32ErrorCode = 4551,
            osErrorMessage = "An Application Control policy has blocked this file.",
        )

        val zhHans = formatDesktopStorageStartupError(
            MMKVStartupFailureKind.BLOCKED_BY_SECURITY,
            "mmkvc.dll",
            diagnostic,
            Locale.SIMPLIFIED_CHINESE,
        )
        assertEquals("PiPixiv 无法启动", zhHans.title)
        assertTrue(zhHans.message.contains("系统错误码：4551"))

        val zhHant = formatDesktopStorageStartupError(
            MMKVStartupFailureKind.MISSING_LIBRARY,
            "mmkvc.dll",
            null,
            Locale.TRADITIONAL_CHINESE,
        )
        assertEquals("PiPixiv 無法啟動", zhHant.title)
        assertTrue(zhHant.message.contains("本機儲存元件（mmkvc.dll）"))

        val ja = formatDesktopStorageStartupError(
            MMKVStartupFailureKind.LIBRARY_OPEN_FAILED,
            "mmkvc.dll",
            diagnostic,
            Locale.JAPANESE,
        )
        assertEquals("PiPixivを起動できません", ja.title)
        assertTrue(ja.message.contains("システムエラーコード: 4551"))

        val fallback = formatDesktopStorageStartupError(
            MMKVStartupFailureKind.BLOCKED_BY_SECURITY,
            "mmkvc.dll",
            diagnostic,
            Locale.forLanguageTag("nl-NL"),
        )
        assertEquals("PiPixiv Could Not Start", fallback.title)
        assertTrue(fallback.message.contains("System error code: 4551"))
    }
}
