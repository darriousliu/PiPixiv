package com.mrl.pixiv.login

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import java.lang.foreign.Arena
import java.lang.foreign.SymbolLookup

internal const val LINUX_WEBKIT_LIBRARY_NAME = "libwebkit2gtk-4.1.so.0"

private val linuxWebViewAvailabilityCache = DesktopWebViewAvailabilityCache {
    detectLinuxWebViewRuntime(::canLoadLinuxSharedLibrary)
}

/**
 * 检测 Linux 宿主环境是否具备 WebKitGTK 4.1 共享库。
 *
 * 仅在确认可用时做进程内正结果缓存，避免页面切换重复探测；未安装时允许切回窗口后重检。
 */
internal suspend fun checkLinuxWebLoginAvailability(): WebLoginAvailability {
    if (linuxWebViewAvailabilityCache.isConfirmedAvailable) {
        return WebLoginAvailability.Available
    }
    return runInterruptible(Dispatchers.IO) {
        linuxWebViewAvailabilityCache.check()
    }
}

/** 根据共享库探测结果返回 Linux 网页登录可用性。 */
internal fun detectLinuxWebViewRuntime(
    canLoadLibrary: (String) -> Boolean,
): WebLoginAvailability =
    if (canLoadLibrary(LINUX_WEBKIT_LIBRARY_NAME)) {
        WebLoginAvailability.Available
    } else {
        WebLoginAvailability.Unavailable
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
