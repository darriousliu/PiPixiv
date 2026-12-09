package com.mrl.pixiv.login

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.mrl.pixiv.common.data.setting.UserPreference.BypassSetting
import dev.nucleusframework.webview.web.NativeWebView
import dev.nucleusframework.webview.web.WebViewError
import dev.nucleusframework.webview.web.WebViewNavigator
import dev.nucleusframework.webview.web.WebViewState

internal enum class WebLoginAvailability {
    Available,
    Unavailable,
}

internal expect suspend fun checkWebLoginAvailability(): WebLoginAvailability

/** Whether [this] error means the login page itself could not be loaded. */
internal expect fun WebViewError.isLoginPageLoadFailure(): Boolean

/** 判断 [this] 是否属于预期的系统 WebView 运行时缺失或不可用导致的降级错误。 */
internal expect fun Throwable.isExpectedWebViewRuntimeFailure(): Boolean

@Composable
internal expect fun LoginWebView(
    state: WebViewState,
    navigator: WebViewNavigator,
    bypassSetting: BypassSetting,
    onError: (Throwable) -> Unit,
    modifier: Modifier = Modifier,
    onCreated: (NativeWebView) -> Unit = {},
    content: @Composable () -> Unit = {},
)
