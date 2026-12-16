package com.mrl.pixiv.login

import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import co.touchlab.kermit.Logger
import com.mrl.pixiv.common.data.setting.UserPreference.BypassSetting
import dev.nucleusframework.webview.web.ActualWebView
import dev.nucleusframework.webview.web.LocalWebViewFactory
import dev.nucleusframework.webview.web.NativeWebView
import dev.nucleusframework.webview.web.WebViewError
import dev.nucleusframework.webview.web.WebViewFactoryParam
import dev.nucleusframework.webview.web.WebViewNavigator
import dev.nucleusframework.webview.web.WebViewState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.Executor
import kotlin.coroutines.resume

// ProxyController 代理覆盖作用于整个进程，使用互斥锁保持到当前登录 WebView 释放为止。
private val loginWebViewProxy = Mutex()
private val proxyCallbackExecutor = Executor { it.run() }

internal actual fun initialWebLoginAvailability(): WebLoginAvailability =
    WebLoginAvailability.Available

internal actual suspend fun checkWebLoginAvailability(): WebLoginAvailability =
    WebLoginAvailability.Available

// 未知 scheme 表示页面无法打开某个外链，不属于登录主页面加载失败。
internal actual fun WebViewError.isLoginPageLoadFailure(): Boolean =
    isFromMainFrame && code != WebViewClient.ERROR_UNSUPPORTED_SCHEME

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
    val currentOnError by rememberUpdatedState(onError)
    var routeReady by remember(state, bypassSetting) { mutableStateOf(false) }
    val released = remember(state, bypassSetting) { CompletableDeferred<Unit>() }

    LaunchedEffect(state, bypassSetting) {
        loginWebViewProxy.withLock {
            var controller: ProxyController? = null
            try {
                // 不支持代理覆盖时保持系统默认网络路由。
                if (WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
                    try {
                        val proxyController = ProxyController.getInstance()
                        controller = proxyController
                        withContext(NonCancellable) { proxyController.applyRoute(bypassSetting) }
                    } catch (error: RuntimeException) {
                        if (error is CancellationException) throw error
                        Logger.w(error, tag = "LoginWebView") {
                            "无法应用 WebView 代理路由，回退到系统网络"
                        }
                        controller?.let { withContext(NonCancellable) { it.restoreSystemRoute() } }
                    }
                }
                currentCoroutineContext().ensureActive()
                try {
                    withContext(NonCancellable) { clearLoginCookies() }
                } catch (error: RuntimeException) {
                    if (error is CancellationException) throw error
                    currentOnError(error)
                    return@withLock
                }
                currentCoroutineContext().ensureActive()
                routeReady = true
                awaitCancellation()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: RuntimeException) {
                currentOnError(error)
            } finally {
                val proxyController = controller
                withContext(NonCancellable) {
                    if (routeReady && state.webView != null) released.await()
                    if (proxyController != null && bypassSetting != BypassSetting.System && bypassSetting !is BypassSetting.ECH) {
                        proxyController.restoreSystemRoute()
                    }
                }
            }
        }
    }

    if (!routeReady) return
    val overrideFactory = LocalWebViewFactory.current
    val factory: (WebViewFactoryParam) -> NativeWebView = remember(overrideFactory) {
        overrideFactory ?: { param -> DeferredDestroyWebView(param.context) }
    }
    // 登录页仅通过 state.content 发起初始加载，页内跳转由系统 WebView 与 RequestInterceptor 处理。
    BindLoginWebViewContent(state = state)
    ActualWebView(
        state = state,
        navigator = navigator,
        modifier = modifier,
        onCreated = { webView ->
            webView.settings.cacheMode = WebSettings.LOAD_DEFAULT
            state.webSettings.isJavaScriptEnabled = true
            state.webSettings.customUserAgentString = webView.settings.userAgentString.replace("; wv", "")
        },
        onDispose = { webView ->
            try {
                if (overrideFactory == null) webView.destroy()
            } finally {
                released.complete(Unit)
            }
        },
        factory = factory,
        content = content,
    )
}

// 登录页是 Android 端唯一的 WebView，加载前先清空共享 Cookie 存储。
private suspend fun clearLoginCookies() {
    val cookies = CookieManager.getInstance()
    suspendCancellableCoroutine { continuation ->
        cookies.removeAllCookies { continuation.resume(Unit) }
    }
    withContext(Dispatchers.IO) { cookies.flush() }
}

private suspend fun ProxyController.restoreSystemRoute() {
    try {
        applyRoute(BypassSetting.System)
    } catch (_: RuntimeException) {
        Logger.w(tag = "LoginWebView") { "无法清除 WebView 代理覆盖" }
    }
}

private suspend fun ProxyController.applyRoute(setting: BypassSetting) {
    suspendCancellableCoroutine { continuation ->
        val done = Runnable { continuation.resume(Unit) }
        when (setting) {
            BypassSetting.System, is BypassSetting.ECH -> clearProxyOverride(proxyCallbackExecutor, done)
            BypassSetting.Direct -> setProxyOverride(
                ProxyConfig.Builder().addDirect().build(),
                proxyCallbackExecutor,
                done,
            )

            is BypassSetting.Proxy -> {
                val scheme = when (setting.proxyType) {
                    BypassSetting.Proxy.ProxyType.HTTP -> "http"
                    BypassSetting.Proxy.ProxyType.SOCKS -> "socks5"
                }
                val host = setting.host.removeSurrounding("[", "]")
                val proxyHost = if (':' in host) "[$host]" else host
                val config = ProxyConfig.Builder()
                    .addProxyRule("$scheme://$proxyHost:${setting.port}")
                    .removeImplicitRules()
                    .build()
                setProxyOverride(config, proxyCallbackExecutor, done)
            }
        }
    }
}
