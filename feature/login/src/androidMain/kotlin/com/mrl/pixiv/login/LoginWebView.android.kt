package com.mrl.pixiv.login

import android.webkit.CookieManager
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
import dev.nucleusframework.webview.web.NativeWebView
import dev.nucleusframework.webview.web.WebView
import dev.nucleusframework.webview.web.WebViewError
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

// ProxyController applies one override to the entire process. Keep it until this WebView is closed.
private val loginWebViewProxy = Mutex()
private val proxyCallbackExecutor = Executor { it.run() }

internal actual suspend fun checkWebLoginAvailability(): WebLoginAvailability =
    WebLoginAvailability.Available

// An unknown scheme is a link the page cannot open, not a failure to reach the login page.
internal actual fun WebViewError.isLoginPageLoadFailure(): Boolean =
    isFromMainFrame && code != WebViewClient.ERROR_UNSUPPORTED_SCHEME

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
    val currentOnError by rememberUpdatedState(onError)
    var routeReady by remember(state, bypassSetting) { mutableStateOf(false) }
    val released = remember(state, bypassSetting) { CompletableDeferred<Unit>() }
    LaunchedEffect(state, bypassSetting) {
        loginWebViewProxy.withLock {
            var controller: ProxyController? = null
            try {
                // Without a proxy override the WebView keeps the system network, as before.
                if (WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
                    try {
                        val proxyController = ProxyController.getInstance()
                        controller = proxyController
                        withContext(NonCancellable) { proxyController.applyRoute(bypassSetting) }
                    } catch (error: RuntimeException) {
                        if (error is CancellationException) throw error
                        Logger.w(error, tag = "LoginWebView") {
                            "Could not apply the WebView route; using the system network"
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
                    if (proxyController != null && bypassSetting != BypassSetting.System) {
                        proxyController.restoreSystemRoute()
                    }
                }
            }
        }
    }

    if (!routeReady) return
    WebView(
        state = state,
        navigator = navigator,
        modifier = modifier,
        onCreated = onCreated,
        onDispose = { released.complete(Unit) },
        content = content,
    )
}

// Login is the only Android WebView in the app. Wait for the shared store before loading Pixiv.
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
        Logger.w(tag = "LoginWebView") { "Could not clear the WebView proxy override" }
    }
}

private suspend fun ProxyController.applyRoute(setting: BypassSetting) {
    suspendCancellableCoroutine { continuation ->
        val done = Runnable { continuation.resume(Unit) }
        when (setting) {
            BypassSetting.System -> clearProxyOverride(proxyCallbackExecutor, done)
            BypassSetting.Direct, is BypassSetting.ECH -> setProxyOverride(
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
