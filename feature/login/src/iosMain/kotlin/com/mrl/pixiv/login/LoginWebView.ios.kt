package com.mrl.pixiv.login

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import com.mrl.pixiv.common.data.setting.UserPreference.BypassSetting
import dev.nucleusframework.webview.web.ActualWebView
import dev.nucleusframework.webview.web.NativeWebView
import dev.nucleusframework.webview.web.WebViewError
import dev.nucleusframework.webview.web.WebViewNavigator
import dev.nucleusframework.webview.web.WebViewState
import dev.nucleusframework.webview.web.defaultWebViewFactory
import platform.Foundation.NSURLErrorCancelled
import platform.Foundation.NSURLErrorUnsupportedURL
import platform.Network.nw_endpoint_create_host
import platform.Network.nw_proxy_config_create_http_connect
import platform.Network.nw_proxy_config_create_socksv5
import platform.Network.nw_proxy_config_set_failover_allowed
import platform.WebKit.WKWebsiteDataStore

internal actual suspend fun checkWebLoginAvailability(): WebLoginAvailability =
    WebLoginAvailability.Available

// Superseded loads, links the page cannot open and the intercepted pixiv:// callback are not
// failures to reach the login page. WebKit reports the last two as 101 (cannot show URL) and
// 102 (frame load interrupted by policy change), which iOS does not export as constants.
private val ignoredLoginPageErrors = setOf(
    NSURLErrorCancelled.toInt(),
    NSURLErrorUnsupportedURL.toInt(),
    101,
    102,
)

internal actual fun WebViewError.isLoginPageLoadFailure(): Boolean =
    isFromMainFrame && code !in ignoredLoginPageErrors

internal actual fun Throwable.isExpectedWebViewRuntimeFailure(): Boolean = false

@Composable
internal actual fun LoginWebView(
    state: WebViewState,
    navigator: WebViewNavigator,
    bypassSetting: BypassSetting,
    onError: (Throwable) -> Unit,
    modifier: Modifier,
    onCreated: (NativeWebView) -> Unit,
    content: @Composable () -> Unit,
) {
    // WKWebView can only follow a manual proxy. Every other route uses the system network.
    val store = remember(state, bypassSetting) {
        (bypassSetting as? BypassSetting.Proxy)?.createProxyDataStore()
            ?: WKWebsiteDataStore.nonPersistentDataStore()
    }

    // Login only requests the initial page and lets WKWebView handle intercepted redirects.
    state.webView?.let { webView ->
        LaunchedEffect(webView, state) {
            snapshotFlow { state.content }.collect(webView::loadContent)
        }
    }
    ActualWebView(
        state = state,
        navigator = navigator,
        modifier = modifier,
        onCreated = onCreated,
        onDispose = { it.stopLoading() },
        factory = { param ->
            param.config.websiteDataStore = store
            defaultWebViewFactory(param)
        },
        content = content,
    )
}

private fun BypassSetting.Proxy.createProxyDataStore(): WKWebsiteDataStore? {
    val endpoint = nw_endpoint_create_host(host.removeSurrounding("[", "]"), port.toString())
        ?: return null
    val proxy = when (proxyType) {
        BypassSetting.Proxy.ProxyType.HTTP -> nw_proxy_config_create_http_connect(endpoint, null)
        BypassSetting.Proxy.ProxyType.SOCKS -> nw_proxy_config_create_socksv5(endpoint)
    } ?: return null
    nw_proxy_config_set_failover_allowed(proxy, false)
    return WKWebsiteDataStore.nonPersistentDataStore().apply {
        proxyConfigurations = listOf(proxy)
    }
}
