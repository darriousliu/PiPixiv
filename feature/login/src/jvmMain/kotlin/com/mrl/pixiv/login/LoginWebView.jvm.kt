package com.mrl.pixiv.login

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import co.touchlab.kermit.Logger
import com.mrl.pixiv.common.data.setting.UserPreference.BypassSetting
import com.mrl.pixiv.common.data.setting.normalizeDesktopUiScale
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.SettingRepository.collectAsStateWithLifecycle
import com.mrl.pixiv.common.util.Platform
import com.mrl.pixiv.common.util.platform
import dev.nucleusframework.webview.web.ActualWebView
import dev.nucleusframework.webview.web.LoadingState
import dev.nucleusframework.webview.web.NativeWebView
import dev.nucleusframework.webview.web.WebView
import dev.nucleusframework.webview.web.WebViewError
import dev.nucleusframework.webview.web.WebViewFactoryParam
import dev.nucleusframework.webview.web.WebViewNavigator
import dev.nucleusframework.webview.web.WebViewState
import dev.nucleusframework.webview.web.defaultWebViewFactory
import dev.nucleusframework.webview.web.linux.LinuxWebKitNativeWebView
import dev.nucleusframework.webview.web.macos.MacOsWebKitNativeWebView
import dev.nucleusframework.webview.web.windows.WindowsWebView2NativeWebView
import kotlinx.coroutines.CancellationException

/** 工厂创建失败时返回的占位实例，不持有原生句柄，避免库内继续触发平台原生调用。 */
internal class FailedLoginNativeWebView(val failure: Throwable) : NativeWebView()

internal fun createLoginNativeWebView(
    availability: WebLoginAvailability,
    factory: () -> NativeWebView,
): NativeWebView {
    if (availability is WebLoginAvailability.Unavailable) {
        return FailedLoginNativeWebView(WebViewRuntimeUnavailableException())
    }
    return try {
        factory()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        FailedLoginNativeWebView(error)
    } catch (error: LinkageError) {
        FailedLoginNativeWebView(error)
    }
}

// 桌面端 WebView 不上报细分加载错误码，仅按主框架标记判断。
internal actual fun WebViewError.isLoginPageLoadFailure(): Boolean = isFromMainFrame

/** 将桌面端整体 UI 缩放倍率同步到已创建的原生 WebView 实例。 */
internal fun applyDesktopWebViewZoomLevel(
    nativeWebView: NativeWebView?,
    zoomLevel: Double,
    onMacOsZoom: (MacOsWebKitNativeWebView, Double) -> Unit = { view, zoom -> view.setZoomLevel(zoom) },
    onWindowsZoom: (WindowsWebView2NativeWebView, Double) -> Unit = { view, zoom -> view.setZoomLevel(zoom) },
    onLinuxZoom: (LinuxWebKitNativeWebView, Double) -> Unit = { view, zoom -> view.setZoomLevel(zoom) },
) {
    if (nativeWebView == null || nativeWebView is FailedLoginNativeWebView) return
    val normalizedZoom = normalizeDesktopUiScale(zoomLevel.toFloat()).toDouble()
    try {
        when (nativeWebView) {
            is MacOsWebKitNativeWebView -> onMacOsZoom(nativeWebView, normalizedZoom)
            is WindowsWebView2NativeWebView -> onWindowsZoom(nativeWebView, normalizedZoom)
            is LinuxWebKitNativeWebView -> onLinuxZoom(nativeWebView, normalizedZoom)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Logger.w(error, tag = "LoginWebView") {
            "无法同步桌面端登录 WebView 缩放倍率"
        }
    } catch (error: LinkageError) {
        Logger.w(error, tag = "LoginWebView") {
            "无法同步桌面端登录 WebView 缩放倍率"
        }
    }
}

@Composable
internal actual fun LoginWebView(
    state: WebViewState,
    navigator: WebViewNavigator,
    bypassSetting: BypassSetting,
    onError: (Throwable) -> Unit,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    // 桌面端 WebView 不支持单视图代理覆盖，网页登录始终走系统网络。
    val currentOnError by rememberUpdatedState(onError)
    val desktopUiScale by SettingRepository.userPreferenceFlow.collectAsStateWithLifecycle {
        normalizeDesktopUiScale(desktopUiScale)
    }
    val targetZoomLevel = desktopUiScale.toDouble()
    // 原生工厂创建桌面 WebView 前会读取隐身开关与初始缩放倍率。
    state.webSettings.desktopWebSettings.incognito = true
    state.webSettings.zoomLevel = targetZoomLevel
    val activeNativeWebView = state.webView?.nativeWebView
    val isWebViewReady = state.loadingState !is LoadingState.Initializing
    // composewebview 不会在运行时自动监听 webSettings.zoomLevel 变更，此处主动同步至原生视图。
    LaunchedEffect(activeNativeWebView, isWebViewReady, targetZoomLevel) {
        applyDesktopWebViewZoomLevel(
            nativeWebView = activeNativeWebView,
            zoomLevel = targetZoomLevel,
        )
    }

    val currentPlatform = platform
    if (currentPlatform != Platform.Desktop.Windows &&
        currentPlatform != Platform.Desktop.Linux
    ) {
        WebView(
            state = state,
            modifier = modifier,
            navigator = navigator,
            content = content,
        )
        return
    }

    var availability by remember(state) { mutableStateOf(initialWebLoginAvailability()) }
    if (availability !is WebLoginAvailability.Available) {
        LaunchedEffect(state) {
            val checked = checkWebLoginAvailability()
            availability = checked
            if (checked is WebLoginAvailability.Unavailable) {
                currentOnError(WebViewRuntimeUnavailableException())
            }
        }
        return
    }

    val factory: (WebViewFactoryParam) -> NativeWebView = remember(state, currentPlatform) {
        { param ->
            createLoginNativeWebView(WebLoginAvailability.Available) {
                val nativeWebView = defaultWebViewFactory(param)
                validateDesktopLoginNativeWebView(
                    targetPlatform = currentPlatform,
                    parentHwnd = param.parentHwnd,
                    nativeWebView = nativeWebView,
                )
            }
        }
    }

    // 登录页仅通过 state.content 加载初始页，页内重定向由原生 WebView 与 RequestInterceptor 接管。
    // 不覆盖 LocalWebViewFactory（库内覆盖后会退化为测试占位 Box）。
    BindLoginWebViewContent(
        state = state,
        enabled = state.webView?.nativeWebView !is FailedLoginNativeWebView,
        onError = { error ->
            if (error is Exception || error is LinkageError) {
                currentOnError(error)
            } else {
                throw error
            }
        },
    )
    ActualWebView(
        state = state,
        modifier = modifier,
        navigator = navigator,
        webViewJsBridge = null,
        onCreated = { nativeWebView ->
            if (nativeWebView is FailedLoginNativeWebView) {
                currentOnError(nativeWebView.failure)
            }
        },
        onDispose = {},
        factory = factory,
        content = content,
    )
}
