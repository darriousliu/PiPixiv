package com.mrl.pixiv.common.repository

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DownloadExecutionControlTest {
    @Test
    fun limitsConcurrentDownloadsAndReleasesPermitsAfterCancellation() = runTest {
        val limiter = DownloadConcurrencyLimiter(
            maxConcurrentDownloads = 3,
            maxConcurrentUgoiraTransforms = 1,
        )
        var activeDownloads = 0
        var peakDownloads = 0
        val gate = CompletableDeferred<Unit>()

        // 模拟 100 个 WorkManager 下载任务在启动瞬间同时进入，验证真实并发严格不超过 3。
        val blockedJobs = List(3) {
            launch {
                limiter.withDownloadPermit {
                    activeDownloads++
                    if (activeDownloads > peakDownloads) peakDownloads = activeDownloads
                    try {
                        gate.await()
                    } finally {
                        activeDownloads--
                    }
                }
            }
        }
        val waitingJobToCancel = launch {
            limiter.withDownloadPermit {
                error("等待期间被取消的任务不应获得执行权")
            }
        }
        val burstDeferreds = List(96) { index ->
            async {
                limiter.withDownloadPermit {
                    activeDownloads++
                    if (activeDownloads > peakDownloads) peakDownloads = activeDownloads
                    try {
                        delay(1)
                        index
                    } finally {
                        activeDownloads--
                    }
                }
            }
        }

        delay(10)
        assertEquals(3, activeDownloads)
        waitingJobToCancel.cancelAndJoin()
        gate.complete(Unit)

        blockedJobs.forEach { it.join() }
        val results = burstDeferreds.awaitAll()
        assertEquals(96, results.size)
        assertEquals(0, activeDownloads)
        assertEquals(3, peakDownloads)

        var activeUgoira = 0
        var peakUgoira = 0
        List(5) {
            launch {
                limiter.withUgoiraTransformPermit {
                    activeUgoira++
                    if (activeUgoira > peakUgoira) peakUgoira = activeUgoira
                    try {
                        delay(1)
                    } finally {
                        activeUgoira--
                    }
                }
            }
        }.forEach { it.join() }
        assertEquals(1, peakUgoira)
    }

    @Test
    fun throttlesFrequentProgressChunksWhileAlwaysPublishingCompletion() {
        val throttle = DownloadProgressThrottle(minIntervalMs = 250L, minDelta = 0.02f)
        assertFalse(throttle.shouldPublish(Float.NaN, 0L))
        assertFalse(throttle.shouldPublish(0f, 0L))

        val published = mutableListOf<Float>()
        for (chunk in 1..500) {
            val progress = chunk / 500f
            val nowMs = chunk * 2L // 1 秒内 500 个网络分片
            if (throttle.shouldPublish(progress, nowMs)) {
                published += progress
            }
        }

        assertTrue(published.size <= 6, "1 秒内 500 个分片应被节流至不超过 6 次写库，实际=${published.size}")
        assertEquals(1f, published.last())
        assertFalse(throttle.shouldPublish(1f, 2_000L))
        assertFalse(throttle.shouldPublish(0.5f, 3_000L))
    }
}
