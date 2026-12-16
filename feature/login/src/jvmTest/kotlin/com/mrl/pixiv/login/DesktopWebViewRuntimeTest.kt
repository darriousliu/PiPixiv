package com.mrl.pixiv.login

import com.mrl.pixiv.common.util.Platform
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.platform
import com.mrl.pixiv.strings.webview_runtime_required
import com.mrl.pixiv.strings.webview_runtime_required_linux
import dev.nucleusframework.webview.web.NativeWebView
import kotlinx.coroutines.runBlocking
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import java.nio.charset.StandardCharsets
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DesktopWebViewRuntimeTest {
    @Test
    fun missingRuntimeDoesNotCreateNativeView() {
        var created = false
        val view = createLoginNativeWebView(
            WebLoginAvailability.Unavailable(RStrings.webview_runtime_required),
        ) {
            created = true
            error("运行时缺失时不应触发原生 WebView 工厂")
        }

        assertFalse(created)
        assertIs<WebViewRuntimeUnavailableException>(assertIs<FailedLoginNativeWebView>(view).failure)
    }

    @Test
    fun nativeCreationAndLinkageFailuresBecomeRecoverable() {
        val failures = listOf<Throwable>(
            IllegalArgumentException("Failed to create WebView2"),
            UnsatisfiedLinkError("WebView2Loader dependency could not be loaded"),
            UnsatisfiedLinkError(
                "/tmp/libnucleus_webview.so: libwebkit2gtk-4.1.so.0: cannot open shared object file",
            ),
            NoClassDefFoundError("Could not initialize class dev.nucleusframework.webview.web.linux.WebKitLinuxBridge"),
        )
        failures.forEach { failure ->
            val view = createLoginNativeWebView(WebLoginAvailability.Available) { throw failure }
            assertSame(failure, assertIs<FailedLoginNativeWebView>(view).failure)
        }

        val nativeView = NativeWebView()
        assertSame(nativeView, createLoginNativeWebView(WebLoginAvailability.Available) { nativeView })
    }

    @Test
    fun windowsRuntimeDetectionChecksPerUserAndBothViews() {
        val visited = mutableListOf<WebViewRuntimeRegistryLocation>()
        val availability = detectWindowsWebViewRuntime { location ->
            visited += location
            if (location.hive == WindowsRegistryHive.CURRENT_USER && location.view == 64) {
                "142.0.3595.69"
            } else {
                "0.0.0.0"
            }
        }

        assertEquals(WebLoginAvailability.Available, availability)
        assertEquals(setOf(32, 64), visited.map { it.view }.toSet())
        assertTrue(visited.any { it.hive == WindowsRegistryHive.LOCAL_MACHINE })

        val missing = assertIs<WebLoginAvailability.Unavailable>(detectWindowsWebViewRuntime { null })
        assertEquals(RStrings.webview_runtime_required, missing.messageRes)
        val zeroVersion = assertIs<WebLoginAvailability.Unavailable>(detectWindowsWebViewRuntime { "0.0.0.0" })
        assertEquals(RStrings.webview_runtime_required, zeroVersion.messageRes)
    }

    @Test
    fun win32RegGetValueReaderQueriesViewsAndDecodesUtf16Le() {
        val fake = FakeRegGetValueW(
            entries = mapOf(
                Triple(
                    predefinedHKey(WindowsRegistryHive.LOCAL_MACHINE.nativeHandle).address(),
                    RRF_RT_REG_SZ or RRF_SUBKEY_WOW6432KEY,
                    "pv",
                ) to "142.0.3595.69\u0000".toByteArray(StandardCharsets.UTF_16LE),
                Triple(
                    predefinedHKey(WindowsRegistryHive.CURRENT_USER.nativeHandle).address(),
                    RRF_RT_REG_SZ or RRF_SUBKEY_WOW6464KEY,
                    "pv",
                ) to "143.0.3650.10".toByteArray(StandardCharsets.UTF_16LE),
            ),
        )
        val reader = fake.toReader()

        val hklm32 = webViewRuntimeRegistryLocations.first {
            it.hive == WindowsRegistryHive.LOCAL_MACHINE && it.view == 32
        }
        val hkcu64 = webViewRuntimeRegistryLocations.first {
            it.hive == WindowsRegistryHive.CURRENT_USER && it.view == 64
        }
        val hklm64 = webViewRuntimeRegistryLocations.first {
            it.hive == WindowsRegistryHive.LOCAL_MACHINE && it.view == 64
        }

        assertEquals("142.0.3595.69", reader.readStringValue(hklm32, "pv"))
        assertEquals("143.0.3650.10", reader.readStringValue(hkcu64, "pv"))
        assertNull(reader.readStringValue(hklm64, "pv"))
        assertTrue(fake.queriedSubKeys.all { it == hklm32.subKey })
    }

    @Test
    fun availabilityCacheRetainsAvailableAndAllowsRecheckAfterUnavailable() {
        var installed = false
        var probeCount = 0
        val unavailable = WebLoginAvailability.Unavailable(RStrings.webview_runtime_required)
        val cache = DesktopWebViewAvailabilityCache {
            probeCount++
            if (installed) WebLoginAvailability.Available else unavailable
        }

        assertEquals(unavailable, cache.check())
        assertFalse(cache.isConfirmedAvailable)
        assertEquals(unavailable, cache.check())
        assertEquals(2, probeCount)

        installed = true
        assertEquals(WebLoginAvailability.Available, cache.check())
        assertTrue(cache.isConfirmedAvailable)
        assertEquals(WebLoginAvailability.Available, cache.check())
        assertEquals(3, probeCount)
    }

    @Test
    fun linuxRuntimeDetectionAndMissingLibraryProbe() {
        val requestedLibraries = mutableListOf<String>()

        val unavailable = assertIs<WebLoginAvailability.Unavailable>(
            detectLinuxWebViewRuntime { name ->
                requestedLibraries += name
                false
            },
        )
        val available = detectLinuxWebViewRuntime { name ->
            requestedLibraries += name
            true
        }

        assertEquals(RStrings.webview_runtime_required_linux, unavailable.messageRes)
        assertEquals(WebLoginAvailability.Available, available)
        assertEquals(listOf(LINUX_WEBKIT_LIBRARY_NAME, LINUX_WEBKIT_LIBRARY_NAME), requestedLibraries)
        assertFalse(canLoadLinuxSharedLibrary("libpipixiv_nonexistent_webkit_test.so.0"))
    }

    @Test
    fun realHostOsRuntimeProbeSucceedsWithoutFfmErrors() {
        when (platform) {
            Platform.Desktop.Windows -> {
                // 在真实 Windows 环境验证 advapi32.dll RegGetValueW 绑定与注册表读取可用。
                val reader = assertNotNull(loadWindowsRegistryReader())
                val productName = reader.readStringValue(
                    location = WebViewRuntimeRegistryLocation(
                        hive = WindowsRegistryHive.LOCAL_MACHINE,
                        subKey = "SOFTWARE\\Microsoft\\Windows NT\\CurrentVersion",
                        view = 64,
                    ),
                    valueName = "ProductName",
                )
                assertFalse(productName.isNullOrBlank(), "应能通过真实 Win32 RegGetValueW 读取系统 ProductName")
                val availability = runBlocking { checkWebLoginAvailability() }
                assertTrue(
                    availability is WebLoginAvailability.Available ||
                        (availability is WebLoginAvailability.Unavailable &&
                            availability.messageRes == RStrings.webview_runtime_required),
                )
            }

            Platform.Desktop.Linux -> {
                // 在真实 Linux 环境验证共享库正负探测均不崩溃，且缺库时返回 Linux 专属提示文案。
                assertTrue(canLoadLinuxSharedLibrary("libc.so.6"))
                assertFalse(canLoadLinuxSharedLibrary("libpipixiv_nonexistent_webkit_test.so.0"))
                val availability = runBlocking { checkWebLoginAvailability() }
                assertTrue(
                    availability is WebLoginAvailability.Available ||
                        (availability is WebLoginAvailability.Unavailable &&
                            availability.messageRes == RStrings.webview_runtime_required_linux),
                )
            }

            else -> {
                assertEquals(WebLoginAvailability.Available, runBlocking { checkWebLoginAvailability() })
            }
        }
    }

    @Test
    fun desktopNativeWebViewRequiresReadyBackendExceptWhileWaitingForWindow() {
        val readyView = object : NativeWebView() {
            override fun isReady(): Boolean = true
        }
        assertSame(
            readyView,
            validateDesktopLoginNativeWebView(Platform.Desktop.Linux, 0L, readyView),
        )
        assertFailsWith<WebViewRuntimeUnavailableException> {
            validateDesktopLoginNativeWebView(Platform.Desktop.Linux, 0L, NativeWebView())
        }
        assertFailsWith<WebViewRuntimeUnavailableException> {
            validateDesktopLoginNativeWebView(Platform.Desktop.MacOS, 0L, NativeWebView())
        }

        var destroyCount = 0
        val placeholderView = object : NativeWebView() {
            override fun destroy() {
                destroyCount++
            }
        }
        assertSame(
            placeholderView,
            validateDesktopLoginNativeWebView(Platform.Desktop.Windows, 0L, placeholderView),
        )
        assertEquals(0, destroyCount)
        assertFailsWith<WebViewRuntimeUnavailableException> {
            validateDesktopLoginNativeWebView(Platform.Desktop.Windows, 1234L, placeholderView)
        }
        assertEquals(1, destroyCount)
    }

    @Test
    fun desktopLoginPageFailureDistinguishesWindowsLinuxAndUnexpectedErrors() {
        val runtimeFailure = WebViewRuntimeUnavailableException()
        assertEquals(
            LoginPageFailure.WindowsWebViewRuntimeUnavailable,
            resolveDesktopLoginPageFailure(Platform.Desktop.Windows, runtimeFailure),
        )
        assertEquals(
            LoginPageFailure.LinuxWebViewRuntimeUnavailable,
            resolveDesktopLoginPageFailure(Platform.Desktop.Linux, runtimeFailure),
        )
        assertEquals(
            LoginPageFailure.WebViewUnavailable,
            resolveDesktopLoginPageFailure(Platform.Desktop.MacOS, runtimeFailure),
        )

        val unexpectedFailure = IllegalStateException("Unexpected login failure")
        assertEquals(
            LoginPageFailure.WebViewUnavailable,
            resolveDesktopLoginPageFailure(Platform.Desktop.Windows, unexpectedFailure),
        )
        assertEquals(
            LoginPageFailure.WebViewUnavailable,
            resolveDesktopLoginPageFailure(Platform.Desktop.Linux, unexpectedFailure),
        )
    }

    @Test
    fun expectedWebViewRuntimeFailuresSkipSentryReportingWhileUnexpectedErrorsReport() {
        val expectedFailures = listOf(
            WebViewRuntimeUnavailableException(),
            IllegalArgumentException("Failed to create WebView2 (is WebView2 Runtime installed?)"),
            IllegalStateException("WebView2 native backend is unavailable"),
            IllegalArgumentException("nucleus_webview native library is not available"),
            UnsatisfiedLinkError("no nucleus_webview in java.library.path"),
            IllegalArgumentException("Failed to create WebKitWebView"),
            UnsatisfiedLinkError("WebView2Loader dependency could not be loaded"),
            UnsatisfiedLinkError("libwebkit2gtk-4.1.so.0: cannot open shared object file"),
            IllegalStateException("WebKitGTK 4.1 native backend is unavailable"),
            NoClassDefFoundError("Could not initialize class dev.nucleusframework.webview.web.linux.WebKitLinuxBridge"),
            RuntimeException("WebView init failed", WebViewRuntimeUnavailableException()),
        )
        expectedFailures.forEach { failure ->
            val operations = mutableListOf<String>()
            val reported = mutableListOf<Throwable>()
            val warnings = mutableListOf<Throwable>()

            reportLoginWebViewFailure(
                error = failure,
                recordOperation = operations::add,
                reportException = reported::add,
                logWarning = warnings::add,
            )

            assertEquals(listOf("LoginWebViewFailed"), operations)
            assertTrue(reported.isEmpty(), "预期降级错误不应上报 Sentry：$failure")
            assertEquals(listOf(failure), warnings)
        }

        val unexpectedFailures = listOf(
            IllegalArgumentException("parent HWND is required on Windows"),
            IllegalStateException("Unexpected login failure"),
            NoSuchMethodError("Binary compatibility mismatch"),
        )
        unexpectedFailures.forEach { failure ->
            val operations = mutableListOf<String>()
            val reported = mutableListOf<Throwable>()
            val warnings = mutableListOf<Throwable>()

            reportLoginWebViewFailure(
                error = failure,
                recordOperation = operations::add,
                reportException = reported::add,
                logWarning = warnings::add,
            )

            assertEquals(listOf("LoginWebViewFailed"), operations)
            assertEquals(listOf(failure), reported, "非预期异常仍应上报 Sentry：$failure")
            assertTrue(warnings.isEmpty())
        }
    }

    private class FakeRegGetValueW(
        private val entries: Map<Triple<Long, Int, String>, ByteArray>,
    ) {
        val queriedSubKeys = mutableListOf<String>()

        fun invoke(
            hKey: MemorySegment,
            lpSubKey: MemorySegment,
            lpValue: MemorySegment,
            dwFlags: Int,
            pdwType: MemorySegment,
            pvData: MemorySegment,
            pcbData: MemorySegment,
        ): Int {
            assertEquals(0L, pdwType.address())
            queriedSubKeys += lpSubKey.getString(0L, StandardCharsets.UTF_16LE)
            val valueName = lpValue.getString(0L, StandardCharsets.UTF_16LE)
            val bytes = entries[Triple(hKey.address(), dwFlags, valueName)] ?: return 2 // ERROR_FILE_NOT_FOUND
            val capacity = pcbData.get(ValueLayout.JAVA_INT, 0L)
            pcbData.set(ValueLayout.JAVA_INT, 0L, bytes.size)
            if (capacity < bytes.size) return 234 // ERROR_MORE_DATA
            MemorySegment.copy(bytes, 0, pvData, ValueLayout.JAVA_BYTE, 0L, bytes.size)
            return 0 // ERROR_SUCCESS
        }

        fun toReader(): Win32RegGetValueReader = Win32RegGetValueReader(
            MethodHandles.lookup().bind(
                this,
                "invoke",
                MethodType.methodType(
                    Int::class.javaPrimitiveType,
                    MemorySegment::class.java,
                    MemorySegment::class.java,
                    MemorySegment::class.java,
                    Int::class.javaPrimitiveType,
                    MemorySegment::class.java,
                    MemorySegment::class.java,
                    MemorySegment::class.java,
                ),
            ),
        )
    }
}
