package com.mrl.pixiv.login

import android.content.Context
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebView
import android.webkit.WebViewClient
import co.touchlab.kermit.Logger
import kotlin.reflect.KMutableProperty0

internal fun interface DestroyScheduleHandle {
    fun cancel()
}

internal enum class WebViewDestroyState {
    /** 正常运行中，尚未进入销毁流程。 */
    Active,

    /** 已发起静默清理，等待视图从窗口脱离。 */
    WaitingForDetach,

    /** 视图已脱离窗口，等待渲染帧提交与 HWUI RenderThread 排空。 */
    Draining,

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

    private var remainingFrames = 0

    // 帧等待与排空延迟严格串行，共用单一当前步骤句柄；兜底超时独立计时。
    private var pendingStep: DestroyScheduleHandle? = null
    private var pendingFallback: DestroyScheduleHandle? = null

    /** 发起安全销毁；若已在销毁中或已销毁则忽略。 */
    fun requestDestroy() {
        if (state != WebViewDestroyState.Active) return
        state = WebViewDestroyState.WaitingForDetach
        onQuiesce()
        // onQuiesce 内的 removeView 可能已同步触发 onDetachedFromWindow 并推进状态。
        if (state != WebViewDestroyState.WaitingForDetach) return
        if (isAttachedToWindow()) {
            armFallback()
        } else {
            beginDrain()
        }
    }

    /** 视图脱离窗口后推进等待中的延迟销毁流程。 */
    fun onDetachedFromWindow() {
        if (state != WebViewDestroyState.WaitingForDetach) return
        beginDrain()
    }

    private fun beginDrain() {
        state = WebViewDestroyState.Draining
        armFallback()
        if (state != WebViewDestroyState.Draining) return
        remainingFrames = requiredFrameBarriers
        if (remainingFrames == 0) {
            schedulePostFrameDrain()
        } else {
            scheduleNextFrame()
        }
    }

    private fun scheduleNextFrame() {
        scheduleTracked(::pendingStep, scheduleFrame) {
            if (state != WebViewDestroyState.Draining) return@scheduleTracked
            remainingFrames -= 1
            if (remainingFrames > 0) {
                scheduleNextFrame()
            } else {
                schedulePostFrameDrain()
            }
        }
    }

    private fun schedulePostFrameDrain() {
        if (postFrameDrainDelayMs == 0L) {
            completeDestroy()
            return
        }
        scheduleTracked(::pendingStep, { action -> scheduleDelayed(postFrameDrainDelayMs, action) }) {
            completeDestroy()
        }
    }

    private fun armFallback() {
        scheduleTracked(::pendingFallback, { action -> scheduleDelayed(fallbackDelayMs, action) }) {
            completeDestroy()
        }
    }

    private fun scheduleTracked(
        slot: KMutableProperty0<DestroyScheduleHandle?>,
        schedule: (action: () -> Unit) -> DestroyScheduleHandle,
        action: () -> Unit,
    ) {
        slot.get()?.cancel()
        slot.set(null)
        var fired = false
        var handle: DestroyScheduleHandle? = null
        handle = schedule {
            fired = true
            if (handle != null && slot.get() === handle) {
                slot.set(null)
            }
            action()
        }
        if (!fired && state != WebViewDestroyState.Destroyed) {
            slot.set(handle)
        }
    }

    private fun completeDestroy() {
        if (state == WebViewDestroyState.Destroyed) return
        state = WebViewDestroyState.Destroyed
        pendingStep?.cancel()
        pendingStep = null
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
internal class DeferredDestroyWebView(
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
