package com.mrl.pixiv.login

import android.content.Context
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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

// ProxyController applies one override to the entire process. Keep it until this WebView is closed.
private val loginWebViewProxy = Mutex()
private val proxyCallbackExecutor = Executor { it.run() }

internal actual suspend fun checkWebLoginAvailability(): WebLoginAvailability =
    WebLoginAvailability.Available

// An unknown scheme is a link the page cannot open, not a failure to reach the login page.
internal actual fun WebViewError.isLoginPageLoadFailure(): Boolean =
    isFromMainFrame && code != WebViewClient.ERROR_UNSUPPORTED_SCHEME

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
    val overrideFactory = LocalWebViewFactory.current
    val factory: (WebViewFactoryParam) -> NativeWebView = remember(overrideFactory) {
        overrideFactory ?: { param -> DeferredDestroyWebView(param.context) }
    }
    // 登录页仅通过 state.content 发起初始加载，页内跳转由系统 WebView 与 RequestInterceptor 处理。
    // 这里直接调用 ActualWebView 传入自定义 factory 以拦截同步 destroy()，避免覆盖 LocalWebViewFactory
    // （composewebview 在 LocalWebViewFactory 非空时会进入测试分支并跳过 AndroidView）。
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
        onDispose = { released.complete(Unit) },
        factory = factory,
        content = content,
    )
}

internal fun interface DestroyScheduleHandle {
    fun cancel()
}

internal enum class WebViewDestroyState {
    /** 正常运行中，尚未进入销毁流程。 */
    Active,

    /** 正在同步停止加载、清理回调并尝试从父容器移除。 */
    Quiescing,

    /** 已完成静默清理，等待视图从窗口脱离。 */
    WaitingForDetach,

    /** 视图已脱离窗口，等待渲染帧提交与 HWUI RenderThread 排空。 */
    WaitingForRenderDrain,

    /** 原生销毁已执行，后续调用全部忽略。 */
    Destroyed,
}

/**
 * 协调 Android WebView 延迟销毁的状态机。
 *
 * 避免在 Compose [androidx.compose.ui.viewinterop.AndroidView] 的 `onRelease` 中同步调用
 * 原生 [WebView.destroy]（此时 HWUI RenderThread 可能仍持有或执行 Chromium 绘制 functor，
 * 在 Android 16–17 上会触发 `libwebviewchromium_plat_support.so` SIGTRAP）。
 * 销毁请求会先同步静默清理并脱离父容器，再等待视图脱离窗口、跨越指定数量渲染帧并留出
 * RenderThread 排空窗口后执行原生销毁，同时提供兜底超时并保证严格幂等。
 */
internal class WebViewDeferredDestroyer(
    private val isAttachedToWindow: () -> Boolean,
    private val onQuiesce: () -> Unit,
    private val onDestroyNative: () -> Unit,
    private val scheduleFrame: (onFrame: () -> Unit) -> DestroyScheduleHandle,
    private val scheduleDelayed: (delayMs: Long, action: () -> Unit) -> DestroyScheduleHandle,
    private val requiredFrameBarriers: Int = REQUIRED_FRAME_BARRIERS,
    private val postFrameDrainDelayMs: Long = POST_FRAME_DRAIN_DELAY_MS,
    private val fallbackDelayMs: Long = FALLBACK_DESTROY_DELAY_MS,
) {
    init {
        require(requiredFrameBarriers >= 0) { "requiredFrameBarriers 必须为非负整数" }
        require(postFrameDrainDelayMs >= 0L) { "postFrameDrainDelayMs 必须为非负毫秒数" }
        require(fallbackDelayMs >= 0L) { "fallbackDelayMs 必须为非负毫秒数" }
    }

    var state: WebViewDestroyState = WebViewDestroyState.Active
        private set

    val isTearingDown: Boolean
        get() = state != WebViewDestroyState.Active

    private var remainingFrameBarriers = 0
    private var pendingFrame: DestroyScheduleHandle? = null
    private var pendingDrain: DestroyScheduleHandle? = null
    private var pendingFallback: DestroyScheduleHandle? = null

    /** 发起安全销毁；若已在销毁中或已销毁则忽略。 */
    fun requestDestroy() {
        if (state != WebViewDestroyState.Active) return
        state = WebViewDestroyState.Quiescing
        onQuiesce()
        // 防止 onQuiesce 内部极端重入导致状态已提前流转。
        if (state != WebViewDestroyState.Quiescing) return
        if (isAttachedToWindow()) {
            state = WebViewDestroyState.WaitingForDetach
            armFallback()
        } else {
            beginRenderDrain()
        }
    }

    /** 视图脱离窗口后推进等待中的延迟销毁流程。 */
    fun onDetachedFromWindow() {
        if (state != WebViewDestroyState.WaitingForDetach) return
        beginRenderDrain()
    }

    private fun beginRenderDrain() {
        state = WebViewDestroyState.WaitingForRenderDrain
        armFallback()
        remainingFrameBarriers = requiredFrameBarriers
        if (remainingFrameBarriers == 0) {
            schedulePostFrameDrain()
        } else {
            scheduleNextFrame()
        }
    }

    private fun scheduleNextFrame() {
        pendingFrame?.cancel()
        var handle: DestroyScheduleHandle? = null
        var completed = false
        handle = scheduleFrame {
            completed = true
            if (pendingFrame === handle) {
                pendingFrame = null
            }
            if (state != WebViewDestroyState.WaitingForRenderDrain) return@scheduleFrame
            remainingFrameBarriers -= 1
            if (remainingFrameBarriers > 0) {
                scheduleNextFrame()
            } else {
                schedulePostFrameDrain()
            }
        }
        if (!completed && state == WebViewDestroyState.WaitingForRenderDrain) {
            pendingFrame = handle
        }
    }

    private fun schedulePostFrameDrain() {
        if (postFrameDrainDelayMs == 0L) {
            completeDestroy()
            return
        }
        pendingDrain?.cancel()
        var completed = false
        val handle = scheduleDelayed(postFrameDrainDelayMs) {
            completed = true
            pendingDrain = null
            completeDestroy()
        }
        if (!completed && state == WebViewDestroyState.WaitingForRenderDrain) {
            pendingDrain = handle
        }
    }

    private fun armFallback() {
        pendingFallback?.cancel()
        var completed = false
        val handle = scheduleDelayed(fallbackDelayMs) {
            completed = true
            pendingFallback = null
            completeDestroy()
        }
        if (!completed && state != WebViewDestroyState.Destroyed) {
            pendingFallback = handle
        }
    }

    private fun completeDestroy() {
        if (state == WebViewDestroyState.Destroyed) return
        state = WebViewDestroyState.Destroyed
        pendingFrame?.cancel()
        pendingFrame = null
        pendingDrain?.cancel()
        pendingDrain = null
        pendingFallback?.cancel()
        pendingFallback = null
        onDestroyNative()
    }

    internal companion object {
        const val REQUIRED_FRAME_BARRIERS = 2
        const val POST_FRAME_DRAIN_DELAY_MS = 100L
        const val FALLBACK_DESTROY_DELAY_MS = 350L
    }
}

/**
 * 拦截 `composewebview` 在 `AndroidView.onRelease` 中的同步 [destroy] 调用，
 * 延后至视图脱离窗口且渲染帧提交完成后再执行原生 [WebView.destroy]。
 */
private class DeferredDestroyWebView(
    context: Context,
) : WebView(context) {
    // 必须使用主线程 Looper 的 Handler，不能使用 View.postDelayed（脱离窗口后会因永不再附着而丢失）。
    private val mainHandler = Handler(Looper.getMainLooper())
    private val destroyer = WebViewDeferredDestroyer(
        isAttachedToWindow = { isAttachedToWindow },
        onQuiesce = ::quiesce,
        onDestroyNative = ::destroyNative,
        scheduleFrame = { onFrame ->
            val choreographer = Choreographer.getInstance()
            val callback = Choreographer.FrameCallback { onFrame() }
            choreographer.postFrameCallback(callback)
            DestroyScheduleHandle { choreographer.removeFrameCallback(callback) }
        },
        scheduleDelayed = { delayMs, action ->
            val runnable = Runnable { action() }
            mainHandler.postDelayed(runnable, delayMs)
            DestroyScheduleHandle { mainHandler.removeCallbacks(runnable) }
        },
    )

    override fun destroy() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { destroy() }
            return
        }
        destroyer.requestDestroy()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        destroyer.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        if (destroyer.isTearingDown) return
        super.onDraw(canvas)
    }

    override fun loadUrl(url: String) {
        if (destroyer.isTearingDown) return
        super.loadUrl(url)
    }

    override fun loadUrl(url: String, additionalHttpHeaders: MutableMap<String, String>) {
        if (destroyer.isTearingDown) return
        super.loadUrl(url, additionalHttpHeaders)
    }

    override fun loadDataWithBaseURL(
        baseUrl: String?,
        data: String,
        mimeType: String?,
        encoding: String?,
        historyUrl: String?,
    ) {
        if (destroyer.isTearingDown) return
        super.loadDataWithBaseURL(baseUrl, data, mimeType, encoding, historyUrl)
    }

    override fun evaluateJavascript(script: String, resultCallback: ValueCallback<String>?) {
        if (destroyer.isTearingDown) {
            resultCallback?.onReceiveValue(null)
            return
        }
        super.evaluateJavascript(script, resultCallback)
    }

    override fun reload() {
        if (destroyer.isTearingDown) return
        super.reload()
    }

    override fun onResume() {
        if (destroyer.isTearingDown) return
        super.onResume()
    }

    private fun quiesce() {
        visibility = GONE
        runSafely("stopLoading") { stopLoading() }
        runSafely("clearClients") {
            webViewClient = TeardownWebViewClient()
            webChromeClient = null
            setDownloadListener(null)
        }
        runSafely("loadAboutBlank") {
            clearHistory()
            super.loadUrl("about:blank")
        }
        runSafely("onPause") { onPause() }
        runSafely("removeAllViews") { removeAllViews() }
        detachFromParent()
    }

    private fun destroyNative() {
        detachFromParent()
        super.destroy()
    }

    private fun detachFromParent() {
        runSafely("removeFromParent") {
            (parent as? ViewGroup)?.removeView(this)
        }
    }

    private inline fun runSafely(step: String, action: () -> Unit) {
        try {
            action()
        } catch (error: RuntimeException) {
            Logger.w(error, tag = "LoginWebView") {
                "WebView 销毁前清理步骤 $step 失败，继续执行延迟销毁"
            }
        }
    }
}

/** 销毁过渡期间替换旧客户端，断开对 Compose 状态的引用并防止渲染进程退出误杀宿主进程。 */
private class TeardownWebViewClient : WebViewClient() {
    override fun onRenderProcessGone(
        view: WebView?,
        detail: RenderProcessGoneDetail?,
    ): Boolean = true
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
