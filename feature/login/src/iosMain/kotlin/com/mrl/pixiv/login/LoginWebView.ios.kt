package com.mrl.pixiv.login

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.mrl.pixiv.common.data.setting.UserPreference.BypassSetting
import dev.nucleusframework.webview.web.ActualWebView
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

internal actual fun initialWebLoginAvailability(): WebLoginAvailability =
    WebLoginAvailability.Available

internal actual suspend fun checkWebLoginAvailability(): WebLoginAvailability =
    WebLoginAvailability.Available

// 被替代的加载、页面无法打开的链接以及被拦截的 pixiv:// 回调不属于登录页加载失败。
// WebKit 将后两者上报为 101（无法显示 URL）与 102（策略变更中断加载），iOS 未导出对应常量。
private val ignoredLoginPageErrors = setOf(
    NSURLErrorCancelled.toInt(),
    NSURLErrorUnsupportedURL.toInt(),
    101,
    102,
)

internal actual fun WebViewError.isLoginPageLoadFailure(): Boolean =
    isFromMainFrame && code !in ignoredLoginPageErrors

internal actual fun Throwable.isExpectedWebViewRuntimeFailure(): Boolean = false

internal actual fun Throwable.toLoginPageFailure(): LoginPageFailure =
    LoginPageFailure.WebViewUnavailable

@Composable
internal actual fun LoginWebView(
    state: WebViewState,
    navigator: WebViewNavigator,
    bypassSetting: BypassSetting,
    onError: (Throwable) -> Unit,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    // WKWebView 仅支持手动代理配置，其他路由均使用系统网络。
    val store = remember(state, bypassSetting) {
        (bypassSetting as? BypassSetting.Proxy)?.createProxyDataStore()
            ?: WKWebsiteDataStore.nonPersistentDataStore()
    }

    // 登录页仅发起初始地址加载，页内重定向与回调拦截由 WKWebView 处理。
    BindLoginWebViewContent(state = state)
    ActualWebView(
        state = state,
        navigator = navigator,
        modifier = modifier,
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
