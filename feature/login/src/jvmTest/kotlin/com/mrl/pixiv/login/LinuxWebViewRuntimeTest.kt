package com.mrl.pixiv.login

import dev.nucleusframework.webview.web.NativeWebView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame

class LinuxWebViewRuntimeTest {
    @Test
    fun linuxRuntimeDetectionChecksWebKit41SharedLibrary() {
        val requestedLibraries = mutableListOf<String>()

        val unavailable = detectLinuxWebViewRuntime { name ->
            requestedLibraries += name
            false
        }
        val available = detectLinuxWebViewRuntime { name ->
            requestedLibraries += name
            true
        }

        assertEquals(WebLoginAvailability.Unavailable, unavailable)
        assertEquals(WebLoginAvailability.Available, available)
        assertEquals(listOf(LINUX_WEBKIT_LIBRARY_NAME, LINUX_WEBKIT_LIBRARY_NAME), requestedLibraries)
    }

    @Test
    fun missingSharedLibraryProbeReturnsFalseWithoutCrashing() {
        assertFalse(canLoadLinuxSharedLibrary("libpipixiv_nonexistent_webkit_test.so.0"))
    }

    @Test
    fun linuxLinkageErrorsBecomeRecoverableFailedWebView() {
        val failures = listOf<Throwable>(
            UnsatisfiedLinkError(
                "/tmp/libcompose_webview_linux.so: libwebkit2gtk-4.1.so.0: cannot open shared object file"
            ),
            NoClassDefFoundError("Could not initialize class dev.nucleusframework.webview.web.linux.WebKitLinuxBridge"),
        )

        failures.forEach { failure ->
            val view = createLoginNativeWebView(WebLoginAvailability.Available) { throw failure }
            assertSame(failure, assertIs<FailedLoginNativeWebView>(view).failure)
        }
    }

    @Test
    fun validateDesktopNativeWebViewDistinguishesPlatforms() {
        val placeholderView = NativeWebView()

        // Linux 下原生桥接未加载时，defaultWebViewFactory 会退化返回普通 NativeWebView，必须识别为不可用。
        assertFailsWith<IllegalStateException> {
            validateDesktopLoginNativeWebView(
                platform = DesktopWebViewPlatform.Linux,
                parentHwnd = 0L,
                nativeWebView = placeholderView,
            )
        }

        // Linux 返回真实的 WebKitGTK 后端时，不得被 Windows 的 WebView2 类型校验误伤。
        val linuxBackendView = NativeWebView()
        assertSame(
            linuxBackendView,
            validateDesktopLoginNativeWebView(
                platform = DesktopWebViewPlatform.Linux,
                parentHwnd = 0L,
                nativeWebView = linuxBackendView,
                isWindowsBackend = { false },
                isLinuxBackend = { true },
            ),
        )

        // macOS 不应受 Windows WebView2 校验影响。
        assertSame(
            placeholderView,
            validateDesktopLoginNativeWebView(
                platform = DesktopWebViewPlatform.MacOS,
                parentHwnd = 1234L,
                nativeWebView = placeholderView,
                isWindowsBackend = { false },
                isLinuxBackend = { false },
            ),
        )

        // Windows 仅在 parentHwnd 就绪后强校验 WebView2 后端。
        assertSame(
            placeholderView,
            validateDesktopLoginNativeWebView(
                platform = DesktopWebViewPlatform.Windows,
                parentHwnd = 0L,
                nativeWebView = placeholderView,
                isWindowsBackend = { false },
            ),
        )
        assertFailsWith<IllegalStateException> {
            validateDesktopLoginNativeWebView(
                platform = DesktopWebViewPlatform.Windows,
                parentHwnd = 1234L,
                nativeWebView = placeholderView,
                isWindowsBackend = { false },
            )
        }
    }
}
