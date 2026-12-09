package com.mrl.pixiv.login

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.mrl.pixiv.common.data.setting.UserPreference.BypassSetting
import com.mrl.pixiv.common.util.Platform
import com.mrl.pixiv.common.util.platform
import dev.nucleusframework.webview.web.ActualWebView
import dev.nucleusframework.webview.web.NativeWebView
import dev.nucleusframework.webview.web.WebView
import dev.nucleusframework.webview.web.WebViewError
import dev.nucleusframework.webview.web.WebViewFactoryParam
import dev.nucleusframework.webview.web.WebViewNavigator
import dev.nucleusframework.webview.web.WebViewState
import dev.nucleusframework.webview.web.defaultWebViewFactory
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
    // 原生工厂创建桌面 WebView 前会读取该隐身开关。
    state.webSettings.desktopWebSettings.incognito = true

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
