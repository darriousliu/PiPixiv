package com.mrl.pixiv.common.repository

import co.touchlab.kermit.Logger
import com.mrl.pixiv.common.coroutine.AppForegroundState
import com.mrl.pixiv.common.util.AppUtil.getString
import com.mrl.pixiv.common.util.ContinuedProcessingBridge
import com.mrl.pixiv.common.util.ContinuedProcessingListener
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.ai_translation_notification_interrupted
import com.mrl.pixiv.strings.ai_translation_success
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.koin.core.annotation.Single
import platform.UIKit.UIApplication
import platform.UIKit.UIBackgroundTaskIdentifier
import platform.UIKit.UIBackgroundTaskInvalid
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

@Single(createdAtStart = true)
class IosBackgroundTaskHost(
    private val coordinator: NovelTranslationCoordinator,
    private val keepAliveRegistry: KeepAliveCoordinatorRegistry,
    private val bridge: ContinuedProcessingBridge,
) : BackgroundTaskHost, ContinuedProcessingListener {
    private enum class State { IDLE, SUBMITTING, RUNNING }
    private enum class FallbackWindow { AVAILABLE, EXHAUSTED }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val foreground = AppForegroundState.isForeground
    private val notifications = IosNovelTranslationNotifications()
    private val _keepAliveActive = MutableStateFlow(false)
    override val keepAliveActive = _keepAliveActive.asStateFlow()

    private var state = State.IDLE
    private var armed = false
    private var fallbackWindow = FallbackWindow.AVAILABLE
    private var fallbackTask: UIBackgroundTaskIdentifier = UIBackgroundTaskInvalid
    private var maxCompletedUnits = 0L
    private var maxTotalUnits = 1L
    private var progressJob: Job? = null
    private var lastProgressAt: TimeMark? = null
    private var lastResult: NovelTranslationTaskState? = null
    private var lastTitle: String? = null

    init {
        bridge.listener = this
        scope.launch {
            coordinator.results.collect { lastResult = it.state }
        }
        scope.launch {
            keepAliveRegistry.userInitiated.collect {
                if (foreground.value) {
                    armed = true
                    reconcile()
                }
            }
        }
        scope.launch {
            var wasForeground = foreground.value
            foreground.collect { isForeground ->
                if (!isForeground) {
                    armed = false
                } else if (!wasForeground) {
                    // 自动续翻也要重新申请继续处理任务，否则再次离开只剩短时后台时间。
                    armed = fallbackWindow == FallbackWindow.EXHAUSTED
                    fallbackWindow = FallbackWindow.AVAILABLE
                    notifications.cancelPaused()
                    endFallback()
                    keepAliveRegistry.resumeAllAfterBackgroundLimit()
                }
                wasForeground = isForeground
                reconcile()
            }
        }
        scope.launch {
            combine(keepAliveRegistry.hasActiveWork, keepAliveRegistry.aggregatedProgress) { _, _ -> Unit }.collect {
                reconcile()
            }
        }
    }

    @OptIn(ExperimentalAtomicApi::class)
    override suspend fun <T> runGuarded(name: String, block: suspend () -> T): T {
        class Task(val identifier: UIBackgroundTaskIdentifier)

        val application = UIApplication.sharedApplication
        val ended = Task(UIBackgroundTaskInvalid)
        val activeTask = AtomicReference<Task?>(null)

        fun endTask() {
            val task = activeTask.exchange(ended)
            if (task != null && task !== ended) {
                application.endBackgroundTask(task.identifier)
            }
        }

        val identifier = application.beginBackgroundTaskWithName(name) {
            Logger.w(tag = TAG) { "后台任务 $name 的系统后台时间已用尽" }
            endTask()
        }
        // 如果过期回调先于标识登记执行，由这里结束该标识。
        if (identifier != UIBackgroundTaskInvalid && !activeTask.compareAndSet(null, Task(identifier))) {
            application.endBackgroundTask(identifier)
        }

        try {
            return block()
        } finally {
            endTask()
        }
    }

    private fun currentProgressSnapshot(): KeepAliveProgress? =
        if (keepAliveRegistry.hasActiveWorkNow()) keepAliveRegistry.currentProgress() else null

    private fun reconcile() {
        val progress = currentProgressSnapshot()
        val hasWork = progress != null
        val isForeground = foreground.value
        if (state == State.RUNNING) {
            scheduleProgress(progress)
        } else if (isForeground && armed && hasWork && state == State.IDLE) {
            armed = false
            val (title, text) = progress.resolveTextsOrDefault()
            if (bridge.submit(title, text.orEmpty())) {
                state = State.SUBMITTING
            } else {
                Logger.d(tag = TAG) { "未能提交后台翻译继续处理任务" }
            }
        }

        if (isForeground || !hasWork || state == State.RUNNING) {
            endFallback()
        } else if (fallbackTask == UIBackgroundTaskInvalid && fallbackWindow == FallbackWindow.AVAILABLE) {
            startFallback()
        }
    }

    override fun onStarted() {
        if (state != State.SUBMITTING) {
            bridge.complete(success = true)
            return
        }

        state = State.RUNNING
        lastResult = null
        maxCompletedUnits = 0L
        maxTotalUnits = 1L
        endFallback()
        val progress = currentProgressSnapshot()
        if (progress == null) {
            finish(success = true)
            return
        }
        scheduleProgress(progress)
    }

    override fun onSubmitFailed() {
        if (state != State.SUBMITTING) return
        state = State.IDLE
        Logger.w(tag = TAG) { "后台翻译继续处理任务提交失败" }
        reconcile()
    }

    override fun onExpired() {
        if (state != State.RUNNING) return
        if (!foreground.value) fallbackWindow = FallbackWindow.EXHAUSTED
        resetContinuedProcessing()
        keepAliveRegistry.pauseAllForBackgroundLimit()
        if (!foreground.value) notifications.postPaused()
    }

    private fun recordUnits(progress: KeepAliveProgress?): Pair<Long, Long> {
        if (progress != null) {
            maxCompletedUnits = maxOf(maxCompletedUnits, progress.completedUnits.coerceAtLeast(0L))
            maxTotalUnits = maxOf(maxTotalUnits, maxCompletedUnits, progress.totalUnits.coerceAtLeast(1L))
        }
        return maxCompletedUnits to maxTotalUnits
    }

    private fun scheduleProgress(progress: KeepAliveProgress?) {
        val units = recordUnits(progress)
        _keepAliveActive.value = progress != null
        if (progressJob != null) return

        val wait = lastProgressAt?.let { 1.seconds - it.elapsedNow() } ?: Duration.ZERO
        if (wait <= Duration.ZERO) {
            sendProgress(progress, units)
        } else {
            // 每次都累计进度单位，延后发送时读取最新状态，完成前也提交最后一次进度。
            progressJob = scope.launch {
                delay(wait)
                progressJob = null
                val latest = currentProgressSnapshot()
                sendProgress(latest, recordUnits(latest))
            }
        }
    }

    private fun sendProgress(progress: KeepAliveProgress?, units: Pair<Long, Long>) {
        val (completed, total) = units
        lastProgressAt = TimeSource.Monotonic.markNow()
        if (progress != null) {
            val (title, text) = progress.resolveTextsOrDefault()
            lastTitle = title
            bridge.update(title, text.orEmpty(), completed, total)
            return
        }

        val title = lastTitle
        val result = lastResult
        val success = when {
            title == null -> true
            result is NovelTranslationTaskState.Completed -> {
                bridge.update(title, getString(RStrings.ai_translation_success), total, total)
                true
            }
            result is NovelTranslationTaskState.Interrupted -> {
                val text = getString(
                    RStrings.ai_translation_notification_interrupted,
                    result.prefixChunks,
                    result.totalChunks,
                )
                bridge.update(title, text, completed, total)
                false
            }
            else -> {
                bridge.update(title, getString(RStrings.ai_translation_success), total, total)
                true
            }
        }
        finish(success = success)
    }

    private fun finish(success: Boolean) {
        resetContinuedProcessing()
        bridge.complete(success = success)
    }

    private fun resetContinuedProcessing() {
        state = State.IDLE
        armed = false
        progressJob?.cancel()
        progressJob = null
        maxCompletedUnits = 0L
        maxTotalUnits = 1L
        lastProgressAt = null
        lastTitle = null
        _keepAliveActive.value = false
    }

    private fun startFallback() {
        fallbackTask = UIApplication.sharedApplication.beginBackgroundTaskWithName("TranslationKeepAlive") {
            // 翻译协程稍后才收尾，期间不再向系统申请新的后台时间。
            fallbackWindow = FallbackWindow.EXHAUSTED
            keepAliveRegistry.pauseAllForBackgroundLimit()
            notifications.postPaused()
            endFallback()
        }
        if (fallbackTask == UIBackgroundTaskInvalid) {
            fallbackWindow = FallbackWindow.EXHAUSTED
            Logger.w(tag = TAG) { "系统未提供翻译后台时间" }
        }
    }

    private fun endFallback() {
        val identifier = fallbackTask
        if (identifier == UIBackgroundTaskInvalid) return
        fallbackTask = UIBackgroundTaskInvalid
        UIApplication.sharedApplication.endBackgroundTask(identifier)
    }

    private companion object {
        const val TAG = "IosBackgroundTaskHost"
    }
}
