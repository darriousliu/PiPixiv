package com.mrl.pixiv.login

import dev.nucleusframework.webview.web.NativeWebView
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import java.nio.charset.StandardCharsets
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class LoginWebViewFailureTest {
    @Test
    fun missingRuntimeDoesNotCreateNativeView() {
        var created = false
        val view = createLoginNativeWebView(WebLoginAvailability.Unavailable) {
            created = true
            error("Native factory must not run without WebView2 Runtime")
        }

        assertFalse(created)
        assertIs<WebViewRuntimeUnavailableException>(assertIs<FailedLoginNativeWebView>(view).failure)
    }

    @Test
    fun nativeCreationFailuresBecomeRecoverable() {
        val failures = listOf(
            IllegalArgumentException("Failed to create WebView2"),
            UnsatisfiedLinkError("WebView2Loader dependency could not be loaded"),
        )
        failures.forEach { failure ->
            val view = createLoginNativeWebView(WebLoginAvailability.Available) { throw failure }

            assertSame(failure, assertIs<FailedLoginNativeWebView>(view).failure)
        }
    }

    @Test
    fun successfulNativeViewRetainsItsIdentityForLibraryEmbeddingAndDisposal() {
        val nativeView = NativeWebView()

        val view = createLoginNativeWebView(WebLoginAvailability.Available) { nativeView }

        assertSame(nativeView, view)
    }

    @Test
    fun runtimeDetectionIncludesPerUserAndBothRegistryViews() {
        val visited = mutableListOf<WebViewRuntimeRegistryLocation>()
        val availability = detectWindowsWebViewRuntime { location ->
            visited += location
            if (location.key.startsWith("HKEY_CURRENT_USER") && location.view == 64) {
                "142.0.3595.69"
            } else {
                "0.0.0.0"
            }
        }

        assertEquals(WebLoginAvailability.Available, availability)
        assertEquals(setOf(32, 64), visited.map { it.view }.toSet())
        assertTrue(visited.any { it.key.startsWith("HKEY_LOCAL_MACHINE") })
    }

    @Test
    fun absentOrUninstalledRuntimeIsUnavailable() {
        assertEquals(WebLoginAvailability.Unavailable, detectWindowsWebViewRuntime { null })
        assertEquals(WebLoginAvailability.Unavailable, detectWindowsWebViewRuntime { "0.0.0.0" })
    }

    @Test
    fun availabilityCacheRetainsAvailableAndAllowsRecheckAfterUnavailable() {
        var installed = false
        var probeCount = 0
        val cache = DesktopWebViewAvailabilityCache {
            probeCount++
            if (installed) WebLoginAvailability.Available else WebLoginAvailability.Unavailable
        }

        assertEquals(WebLoginAvailability.Unavailable, cache.check())
        assertFalse(cache.isConfirmedAvailable)
        assertEquals(WebLoginAvailability.Unavailable, cache.check())
        assertEquals(2, probeCount)

        installed = true
        assertEquals(WebLoginAvailability.Available, cache.check())
        assertTrue(cache.isConfirmedAvailable)
        assertEquals(WebLoginAvailability.Available, cache.check())
        assertEquals(3, probeCount)
    }

    @Test
    fun ffmRegistryClientQueriesViewsDecodesUtf16LeAndAlwaysClosesHandle() {
        val stub = FakeWin32Registry(
            entries = mapOf(
                Triple(
                    predefinedHKey(WindowsRegistryHive.LOCAL_MACHINE.nativeHandle).address(),
                    KEY_QUERY_VALUE or KEY_WOW64_32KEY,
                    "pv",
                ) to FakeRegistryValue(
                    type = 1, // REG_SZ
                    bytes = "142.0.3595.69\u0000".toByteArray(StandardCharsets.UTF_16LE),
                ),
                Triple(
                    predefinedHKey(WindowsRegistryHive.CURRENT_USER.nativeHandle).address(),
                    KEY_QUERY_VALUE or KEY_WOW64_64KEY,
                    "pv",
                ) to FakeRegistryValue(
                    type = 1, // REG_SZ，模拟无空终止符且首次查询后长度增长的场景
                    bytes = "143.0.3650.10".toByteArray(StandardCharsets.UTF_16LE),
                    growOnRead = true,
                ),
                Triple(
                    predefinedHKey(WindowsRegistryHive.LOCAL_MACHINE.nativeHandle).address(),
                    KEY_QUERY_VALUE or KEY_WOW64_64KEY,
                    "pv",
                ) to FakeRegistryValue(
                    type = 4, // REG_DWORD，应被类型校验拒绝
                    bytes = byteArrayOf(1, 0, 0, 0),
                ),
            ),
        )
        val client = stub.toClient()

        val hklm32 = webViewRuntimeRegistryLocations.first {
            it.hive == WindowsRegistryHive.LOCAL_MACHINE && it.view == 32
        }
        val hkcu64 = webViewRuntimeRegistryLocations.first {
            it.hive == WindowsRegistryHive.CURRENT_USER && it.view == 64
        }
        val hklm64 = webViewRuntimeRegistryLocations.first {
            it.hive == WindowsRegistryHive.LOCAL_MACHINE && it.view == 64
        }
        val hkcu32 = webViewRuntimeRegistryLocations.first {
            it.hive == WindowsRegistryHive.CURRENT_USER && it.view == 32
        }

        assertEquals("142.0.3595.69", client.readStringValue(hklm32, "pv"))
        assertEquals("143.0.3650.10", client.readStringValue(hkcu64, "pv"))
        assertNull(client.readStringValue(hklm64, "pv"))
        assertNull(client.readStringValue(hkcu32, "pv"))
        // 所有成功打开过的句柄都必须被关闭，且未打开成功的路径不会误调 RegCloseKey。
        assertEquals(stub.openedHandles, stub.closedHandles)
        assertEquals(3, stub.openedHandles.size)
        assertTrue(stub.openedSubKeys.all { it == hklm32.subKey })
    }

    @Test
    fun regQueryOutputParserExtractsInstalledVersion() {
        val output = """
            HKEY_LOCAL_MACHINE\SOFTWARE\Microsoft\EdgeUpdate\Clients\{F3017226-FE2A-4295-8BDF-00C3A9A7E4C5}
                pv    REG_SZ    142.0.3595.69
        """.trimIndent()
        val wrongTypeOutput = """
            HKEY_LOCAL_MACHINE\SOFTWARE\Microsoft\EdgeUpdate\Clients\{F3017226-FE2A-4295-8BDF-00C3A9A7E4C5}
                pv    REG_DWORD    0x1
        """.trimIndent()

        assertEquals("142.0.3595.69", parseRegQueryVersion(output))
        assertNull(parseRegQueryVersion(wrongTypeOutput))
    }

    @Test
    fun expectedWebViewRuntimeFailuresSkipSentryReportingWhileUnexpectedErrorsReport() {
        val expectedFailures = listOf(
            WebViewRuntimeUnavailableException(),
            IllegalArgumentException("Failed to create WebView2 (is WebView2 Runtime installed?)"),
            IllegalStateException("WebView2 native backend is unavailable"),
            IllegalArgumentException("compose_webview_windows native library is not available"),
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

    private data class FakeRegistryValue(
        val type: Int,
        val bytes: ByteArray,
        val growOnRead: Boolean = false,
    )

    private class FakeWin32Registry(
        private val entries: Map<Triple<Long, Int, String>, FakeRegistryValue>,
    ) {
        private var nextHandle = 0x1000L
        private val handleToContext = mutableMapOf<Long, Pair<Long, Int>>()
        val openedHandles = mutableListOf<Long>()
        val closedHandles = mutableListOf<Long>()
        val openedSubKeys = mutableListOf<String>()

        fun regOpenKeyExW(
            hKey: MemorySegment,
            lpSubKey: MemorySegment,
            ulOptions: Int,
            samDesired: Int,
            phkResult: MemorySegment,
        ): Int {
            assertEquals(0, ulOptions)
            openedSubKeys += lpSubKey.getString(0L, StandardCharsets.UTF_16LE)
            val keyExists = entries.keys.any { (root, access, _) ->
                root == hKey.address() && access == samDesired
            }
            if (!keyExists) return 2 // ERROR_FILE_NOT_FOUND
            val handle = nextHandle++
            openedHandles += handle
            handleToContext[handle] = hKey.address() to samDesired
            phkResult.set(ValueLayout.ADDRESS, 0L, MemorySegment.ofAddress(handle))
            return 0 // ERROR_SUCCESS
        }

        fun regQueryValueExW(
            hKey: MemorySegment,
            lpValueName: MemorySegment,
            lpReserved: MemorySegment,
            lpType: MemorySegment,
            lpData: MemorySegment,
            lpcbData: MemorySegment,
        ): Int {
            assertEquals(0L, lpReserved.address())
            val (root, access) = handleToContext[hKey.address()] ?: return 6 // ERROR_INVALID_HANDLE
            val valueName = lpValueName.getString(0L, StandardCharsets.UTF_16LE)
            val entry = entries[Triple(root, access, valueName)] ?: return 2 // ERROR_FILE_NOT_FOUND

            lpType.set(ValueLayout.JAVA_INT, 0L, entry.type)
            if (lpData.address() == 0L) {
                val initialReportedSize = if (entry.growOnRead) entry.bytes.size - 4 else entry.bytes.size
                lpcbData.set(ValueLayout.JAVA_INT, 0L, initialReportedSize)
                return 0 // ERROR_SUCCESS
            }

            val providedSize = lpcbData.get(ValueLayout.JAVA_INT, 0L)
            lpcbData.set(ValueLayout.JAVA_INT, 0L, entry.bytes.size)
            if (providedSize < entry.bytes.size) {
                return 234 // ERROR_MORE_DATA
            }
            MemorySegment.copy(entry.bytes, 0, lpData, ValueLayout.JAVA_BYTE, 0L, entry.bytes.size)
            return 0 // ERROR_SUCCESS
        }

        fun regCloseKey(hKey: MemorySegment): Int {
            closedHandles += hKey.address()
            handleToContext.remove(hKey.address())
            return 0 // ERROR_SUCCESS
        }

        fun toClient(): FfmWindowsRegistryClient {
            val lookup = MethodHandles.lookup()
            return FfmWindowsRegistryClient(
                regOpenKeyExW = lookup.bind(
                    this,
                    "regOpenKeyExW",
                    MethodType.methodType(
                        Int::class.javaPrimitiveType,
                        MemorySegment::class.java,
                        MemorySegment::class.java,
                        Int::class.javaPrimitiveType,
                        Int::class.javaPrimitiveType,
                        MemorySegment::class.java,
                    ),
                ),
                regQueryValueExW = lookup.bind(
                    this,
                    "regQueryValueExW",
                    MethodType.methodType(
                        Int::class.javaPrimitiveType,
                        MemorySegment::class.java,
                        MemorySegment::class.java,
                        MemorySegment::class.java,
                        MemorySegment::class.java,
                        MemorySegment::class.java,
                        MemorySegment::class.java,
                    ),
                ),
                regCloseKey = lookup.bind(
                    this,
                    "regCloseKey",
                    MethodType.methodType(
                        Int::class.javaPrimitiveType,
                        MemorySegment::class.java,
                    ),
                ),
            )
        }
    }
}
