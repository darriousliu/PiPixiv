package com.mrl.pixiv.login

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import co.touchlab.kermit.Logger
import com.mrl.pixiv.common.data.setting.UserPreference.BypassSetting
import com.mrl.pixiv.common.data.setting.normalizeDesktopUiScale
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.SettingRepository.collectAsStateWithLifecycle
import com.mrl.pixiv.common.util.platform
import dev.nucleusframework.webview.web.ActualWebView
import dev.nucleusframework.webview.web.NativeWebView
import dev.nucleusframework.webview.web.WebViewError
import dev.nucleusframework.webview.web.WebViewFactoryParam
import dev.nucleusframework.webview.web.WebViewNavigator
import dev.nucleusframework.webview.web.WebViewState
import dev.nucleusframework.webview.web.defaultWebViewFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.filterNotNull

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

internal actual fun WebViewError.isLoginPageLoadFailure(): Boolean = isFromMainFrame

/** 原生缩放只在创建时生效，后续按相对倍率缩放文档，避免重建视图丢失登录进度。 */
internal fun applyDesktopWebViewZoomLevel(
    nativeWebView: NativeWebView,
    initialZoomLevel: Double,
    zoomLevel: Double,
) {
    try {
        if (!nativeWebView.isReady()) return
        val pageZoom = if (zoomLevel == initialZoomLevel) "" else (zoomLevel / initialZoomLevel).toString()
        nativeWebView.evaluateJavaScript("document.documentElement.style.zoom = '$pageZoom';")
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

    val zoomLevel by SettingRepository.userPreferenceFlow.collectAsStateWithLifecycle {
        normalizeDesktopUiScale(desktopUiScale).toDouble()
    }
    val initialZoomLevel = remember(state) { zoomLevel }
    state.webSettings.desktopWebSettings.incognito = true
    state.webSettings.zoomLevel = initialZoomLevel
    val activeNativeWebView = state.webView?.nativeWebView
    LaunchedEffect(activeNativeWebView, state) {
        if (activeNativeWebView == null) return@LaunchedEffect
        snapshotFlow { if (state.isLoading) null else state.lastLoadedUrl to zoomLevel }
            .filterNotNull()
            .dropWhile { (_, zoom) -> zoom == initialZoomLevel }
            .collect { (_, zoom) ->
                applyDesktopWebViewZoomLevel(activeNativeWebView, initialZoomLevel, zoom)
            }
    }

    val factory: (WebViewFactoryParam) -> NativeWebView = remember(state) {
        { param ->
            createLoginNativeWebView(availability) {
                validateDesktopLoginNativeWebView(
                    targetPlatform = platform,
                    parentHwnd = param.parentHwnd,
                    nativeWebView = defaultWebViewFactory(param),
                )
            }
        }
    }

    // 登录页仅通过 state.content 加载初始页，页内重定向由原生 WebView 与 RequestInterceptor 接管。
    BindLoginWebViewContent(
        state = state,
        enabled = activeNativeWebView !is FailedLoginNativeWebView,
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
        onDispose = NativeWebView::destroy,
        factory = factory,
        content = content,
    )
}
