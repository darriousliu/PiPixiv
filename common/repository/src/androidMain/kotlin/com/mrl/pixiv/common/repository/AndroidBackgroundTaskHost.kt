package com.mrl.pixiv.common.repository

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import co.touchlab.kermit.Logger
import com.mrl.pixiv.common.coroutine.AppForegroundState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.koin.core.annotation.Single

@Single(createdAtStart = true)
class AndroidBackgroundTaskHost(
    private val context: Context,
    private val coordinator: NovelTranslationCoordinator,
) : BackgroundTaskHost {
    private enum class ServiceState { IDLE, START_REQUESTED, FOREGROUND, STOPPING }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val serviceState = MutableStateFlow(ServiceState.IDLE)
    private var startBlocked = false
    private val _keepAliveActive = MutableStateFlow(false)
    override val keepAliveActive = _keepAliveActive.asStateFlow()

    override suspend fun <T> runGuarded(name: String, block: suspend () -> T): T {
        return block()
    }

    private val _progressDismissals = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    internal val progressDismissals = _progressDismissals.asSharedFlow()
    internal val notifications = NovelTranslationNotifications(context)

    init {
        scope.launch {
            val foreground = AppForegroundState.isForeground
            var wasForeground = foreground.value
            foreground.collect { isForeground ->
                if (isForeground && !wasForeground) {
                    notifications.cancelPaused()
                    coordinator.resumeInterrupted(NovelTranslationInterruptReason.BACKGROUND_LIMIT)
                }
                wasForeground = isForeground
            }
        }
        scope.launch {
            val startEligible = combine(
                coordinator.activeTasks,
                coordinator.readLaterQueue,
                AppForegroundState.isForeground,
            ) { tasks, queue, foreground ->
                foreground && (queue != null || tasks.any { it.state.totalChunks > 0 })
            }.distinctUntilChanged()
            combine(startEligible, serviceState) { eligible, _ -> eligible }.collect { eligible ->
                if (!eligible) {
                    startBlocked = false
                } else if (!startBlocked && serviceState.value == ServiceState.IDLE) {
                    requestServiceStart()
                }
            }
        }
        scope.launch {
            var previousKeys = emptySet<NovelTranslationTaskKey>()
            coordinator.activeTasks.collect { tasks ->
                val keys = tasks.mapTo(mutableSetOf()) { it.key }
                for (key in keys) {
                    if (key !in previousKeys) notifications.cancelResult(key)
                }
                previousKeys = keys
            }
        }
        scope.launch {
            coordinator.results.collect { result ->
                if (!result.viewing && coordinator.task(result.key)?.value !is NovelTranslationTaskState.Running) {
                    notifications.postResult(result)
                }
            }
        }
    }

    private fun requestServiceStart() {
        if (!AppForegroundState.isForeground.value) return
        serviceState.value = ServiceState.START_REQUESTED
        try {
            ContextCompat.startForegroundService(context, Intent(context, NovelTranslationForegroundService::class.java))
        } catch (error: Exception) {
            startBlocked = true
            serviceState.value = ServiceState.IDLE
            Logger.w(error, tag = TAG) { "无法启动小说翻译前台服务，翻译将在进程内继续" }
        }
    }

    internal fun onServicePromoted() {
        serviceState.value = ServiceState.FOREGROUND
        _keepAliveActive.value = true
    }

    internal fun onServiceStopping() {
        _keepAliveActive.value = false
        serviceState.value = ServiceState.STOPPING
    }

    internal fun onServiceStartFailed(error: Exception) {
        startBlocked = true
        onServiceStopping()
        Logger.w(error, tag = TAG) { "小说翻译服务无法进入前台，翻译将在进程内继续" }
    }

    internal fun onServiceTimeout() {
        startBlocked = true
        onServiceStopping()
    }

    internal fun onServiceDestroyed() {
        _keepAliveActive.value = false
        serviceState.value = ServiceState.IDLE
    }

    internal fun onProgressDismissed() {
        _progressDismissals.tryEmit(Unit)
    }

    private companion object {
        const val TAG = "AndroidBackgroundTaskHost"
    }
}
