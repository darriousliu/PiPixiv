package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.data.setting.UserPreference
import com.mrl.pixiv.common.data.setting.normalizeMaxConcurrentDownloads
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal const val DEFAULT_MAX_CONCURRENT_DOWNLOADS = UserPreference.DEFAULT_MAX_CONCURRENT_DOWNLOADS
internal const val DEFAULT_MAX_CONCURRENT_UGOIRA_TRANSFORMS = 1
internal const val DEFAULT_PROGRESS_UPDATE_INTERVAL_MS = 250L
internal const val DEFAULT_PROGRESS_UPDATE_MIN_DELTA = 0.02f

/**
 * 进程级共享下载并发控制入口，供各平台下载执行体共享并发许可并同步用户设置。
 */
internal object DownloadConcurrencyControl {
    val sharedLimiter = DownloadConcurrencyLimiter(
        maxConcurrentDownloads = DEFAULT_MAX_CONCURRENT_DOWNLOADS,
    )

    fun syncMaxConcurrentDownloads(count: Int) {
        sharedLimiter.updateMaxConcurrentDownloads(normalizeMaxConcurrentDownloads(count))
    }
}

/**
 * 限制并发下载与动图转码数量，避免批量入队或应用重启恢复时同时拉起大量网络流、
 * 数据库写入与位图解码导致低堆设备触发 OOM 崩溃循环。
 *
 * 支持在运行期动态调整最大并行下载数：调高上限会立即唤醒队列中等待的下载任务，
 * 调低上限不中断已开始的下载，仅在活跃数降到新上限以下后再放行后续任务。
 */
internal class DownloadConcurrencyLimiter(
    maxConcurrentDownloads: Int = DEFAULT_MAX_CONCURRENT_DOWNLOADS,
    maxConcurrentUgoiraTransforms: Int = DEFAULT_MAX_CONCURRENT_UGOIRA_TRANSFORMS,
) {
    private class DownloadTicket(
        val ready: CompletableDeferred<Unit> = CompletableDeferred(),
        var granted: Boolean = false,
    )

    private val lock = SynchronizedObject()
    private var currentMaxConcurrentDownloads: Int = maxConcurrentDownloads
    private val waitingDownloads = ArrayDeque<DownloadTicket>()
    private val activeDownloads = LinkedHashSet<DownloadTicket>()
    private val ugoiraTransformSemaphore = Semaphore(maxConcurrentUgoiraTransforms)

    init {
        require(maxConcurrentDownloads > 0) { "并发下载上限必须大于 0" }
        require(maxConcurrentUgoiraTransforms > 0) { "并发动图转码上限必须大于 0" }
    }

    val maxConcurrentDownloads: Int
        get() = synchronized(lock) { currentMaxConcurrentDownloads }

    fun updateMaxConcurrentDownloads(limit: Int) {
        require(limit > 0) { "并发下载上限必须大于 0" }
        val toResume = synchronized(lock) {
            if (currentMaxConcurrentDownloads == limit) return
            currentMaxConcurrentDownloads = limit
            grantAvailableLocked()
        }
        toResume.forEach { it.ready.complete(Unit) }
    }

    suspend fun <T> withDownloadPermit(block: suspend () -> T): T {
        currentCoroutineContext().ensureActive()
        val ticket = DownloadTicket()
        val grantedImmediately = synchronized(lock) {
            if (waitingDownloads.isEmpty() && activeDownloads.size < currentMaxConcurrentDownloads) {
                ticket.granted = true
                activeDownloads.add(ticket)
                true
            } else {
                waitingDownloads.addLast(ticket)
                false
            }
        }
        try {
            if (!grantedImmediately) {
                ticket.ready.await()
            }
            currentCoroutineContext().ensureActive()
            return block()
        } finally {
            val toResume = synchronized(lock) {
                if (ticket.granted) {
                    activeDownloads.remove(ticket)
                    ticket.granted = false
                    grantAvailableLocked()
                } else {
                    waitingDownloads.remove(ticket)
                    emptyList()
                }
            }
            toResume.forEach { it.ready.complete(Unit) }
        }
    }

    suspend fun <T> withUgoiraTransformPermit(block: suspend () -> T): T =
        ugoiraTransformSemaphore.withPermit { block() }

    private fun grantAvailableLocked(): List<DownloadTicket> {
        val resumed = mutableListOf<DownloadTicket>()
        while (waitingDownloads.isNotEmpty() && activeDownloads.size < currentMaxConcurrentDownloads) {
            val next = waitingDownloads.removeFirst()
            next.granted = true
            activeDownloads.add(next)
            resumed.add(next)
        }
        return resumed
    }
}

/**
 * 对单次下载的进度写库进行时间与步长节流，防止按网络分片高频写入 Room 触发
 * 失效通知风暴与下载列表界面持续全量重组。
 */
internal class DownloadProgressThrottle(
    private val minIntervalMs: Long = DEFAULT_PROGRESS_UPDATE_INTERVAL_MS,
    private val minDelta: Float = DEFAULT_PROGRESS_UPDATE_MIN_DELTA,
) {
    private var lastPublishedProgress = 0f
    private var lastPublishedAtMs = Long.MIN_VALUE

    fun shouldPublish(progress: Float, nowMs: Long): Boolean {
        if (!progress.isFinite()) return false
        val clamped = progress.coerceIn(0f, 1f)
        if (clamped <= lastPublishedProgress) return false

        val isCompletion = clamped >= 1f
        val isFirstProgress = lastPublishedAtMs == Long.MIN_VALUE && clamped > 0f
        val enoughElapsed = !isFirstProgress && (nowMs - lastPublishedAtMs) >= minIntervalMs
        val enoughDelta = (clamped - lastPublishedProgress) >= minDelta
        if (!isCompletion && !isFirstProgress && !(enoughElapsed && enoughDelta)) {
            return false
        }

        lastPublishedProgress = clamped
        lastPublishedAtMs = nowMs
        return true
    }
}
