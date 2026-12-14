package com.mrl.pixiv.common.repository

import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal const val DEFAULT_MAX_CONCURRENT_DOWNLOADS = 3
internal const val DEFAULT_MAX_CONCURRENT_UGOIRA_TRANSFORMS = 1
internal const val DEFAULT_PROGRESS_UPDATE_INTERVAL_MS = 250L
internal const val DEFAULT_PROGRESS_UPDATE_MIN_DELTA = 0.02f

/**
 * 限制并发下载与动图转码数量，避免批量入队或应用重启恢复时同时拉起大量网络流、
 * 数据库写入与位图解码导致低堆设备触发 OOM 崩溃循环。
 */
internal class DownloadConcurrencyLimiter(
    maxConcurrentDownloads: Int = DEFAULT_MAX_CONCURRENT_DOWNLOADS,
    maxConcurrentUgoiraTransforms: Int = DEFAULT_MAX_CONCURRENT_UGOIRA_TRANSFORMS,
) {
    init {
        require(maxConcurrentDownloads > 0) { "并发下载上限必须大于 0" }
        require(maxConcurrentUgoiraTransforms > 0) { "并发动图转码上限必须大于 0" }
    }

    private val downloadSemaphore = Semaphore(maxConcurrentDownloads)
    private val ugoiraTransformSemaphore = Semaphore(maxConcurrentUgoiraTransforms)

    suspend fun <T> withDownloadPermit(block: suspend () -> T): T =
        downloadSemaphore.withPermit { block() }

    suspend fun <T> withUgoiraTransformPermit(block: suspend () -> T): T =
        ugoiraTransformSemaphore.withPermit { block() }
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
