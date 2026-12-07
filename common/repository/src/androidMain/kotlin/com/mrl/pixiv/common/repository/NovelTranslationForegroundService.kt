package com.mrl.pixiv.common.repository

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class NovelTranslationForegroundService : Service(), KoinComponent {
    private val host: AndroidBackgroundTaskHost by inject()
    private val coordinator: NovelTranslationCoordinator by inject()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wakeLock: PowerManager.WakeLock? = null
    private var workObserver: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val initial = ProgressSnapshot(coordinator.activeTasks.value, coordinator.readLaterQueue.value)
        val initialContent = initial.content()
        try {
            host.notifications.createProgressChannel()
            ServiceCompat.startForeground(
                this,
                NovelTranslationNotifications.PROGRESS_ID,
                host.notifications.progressNotification(initialContent),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
            )
        } catch (error: Exception) {
            host.onServiceStartFailed(error)
            stopSelf()
            return START_NOT_STICKY
        }

        host.onServicePromoted()
        val promotedAt = SystemClock.elapsedRealtime()
        if (wakeLock == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:novelTranslation")
                ?.apply { setReferenceCounted(false) }
        }
        wakeLock?.acquire(WAKE_LOCK_TIMEOUT_MILLIS)
        if (workObserver == null) {
            workObserver = observeWork(initial, promotedAt)
        }
        return START_NOT_STICKY
    }

    private fun observeWork(initial: ProgressSnapshot, promotedAt: Long): Job {
        val changes = Channel<Unit>(Channel.CONFLATED)
        var latest = initial
        var workGeneration = 0L
        var notifiedGeneration = workGeneration
        var dismissedGeneration: Long? = null

        scope.launch {
            host.progressDismissals.collect {
                dismissedGeneration = notifiedGeneration
            }
        }
        scope.launch {
            var lastUpdateAt = promotedAt
            var lastSnapshot = initial
            for (change in changes) {
                delay((lastUpdateAt + PROGRESS_INTERVAL_MILLIS - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
                val snapshot = latest
                if (snapshot == lastSnapshot && workGeneration == notifiedGeneration) continue
                val content = snapshot.content() ?: continue
                wakeLock?.acquire(WAKE_LOCK_TIMEOUT_MILLIS)
                if (dismissedGeneration != workGeneration && host.notifications.updateProgress(content)) {
                    notifiedGeneration = workGeneration
                }
                lastUpdateAt = SystemClock.elapsedRealtime()
                lastSnapshot = snapshot
            }
        }
        return scope.launch {
            combine(coordinator.activeTasks, coordinator.readLaterQueue, ::ProgressSnapshot).collect { snapshot ->
                if (snapshot.activeTasks.isEmpty() && snapshot.readLaterQueue == null) {
                    host.onServiceStopping()
                    scope.cancel()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return@collect
                }

                // 从上一次发布通知以来有新工作时，旧通知的划掉操作不影响新工作。
                val previousKeys = latest.activeTasks.mapTo(mutableSetOf()) { it.key }
                if (snapshot.activeTasks.any { it.key !in previousKeys } ||
                    (latest.readLaterQueue == null && snapshot.readLaterQueue != null)
                ) {
                    workGeneration++
                }
                if (snapshot != latest) {
                    latest = snapshot
                    changes.trySend(Unit)
                }
            }
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        host.onServiceTimeout()
        coordinator.pauseAll(NovelTranslationInterruptReason.BACKGROUND_LIMIT)
        scope.cancel()
        releaseWakeLock()
        try {
            host.notifications.postPaused()
        } finally {
            stopSelf()
        }
    }

    override fun onDestroy() {
        host.onServiceDestroyed()
        scope.cancel()
        releaseWakeLock()
        super.onDestroy()
    }

    private fun releaseWakeLock() {
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
    }

    private data class ProgressSnapshot(
        val activeTasks: List<NovelTranslationActiveTask>,
        val readLaterQueue: NovelReadLaterQueueProgress?,
    ) {
        fun content() = novelTranslationNotificationContent(activeTasks, readLaterQueue)
    }

    private companion object {
        const val PROGRESS_INTERVAL_MILLIS = 1_000L
        const val WAKE_LOCK_TIMEOUT_MILLIS = 10 * 60_000L
    }
}
