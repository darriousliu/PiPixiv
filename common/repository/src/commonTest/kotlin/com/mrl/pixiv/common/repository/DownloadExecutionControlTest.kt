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
        assertEquals(2, DEFAULT_MAX_CONCURRENT_DOWNLOADS)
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
    fun dynamicLimitUpdateWakesWaitersAndRespectsLoweredCap() = runTest {
        val limiter = DownloadConcurrencyLimiter(maxConcurrentDownloads = 2)
        val gates = List(6) { CompletableDeferred<Unit>() }
        val started = List(6) { CompletableDeferred<Unit>() }
        var active = 0
        var peak = 0

        val jobs = List(6) { index ->
            launch {
                limiter.withDownloadPermit {
                    active++
                    if (active > peak) peak = active
                    started[index].complete(Unit)
                    try {
                        gates[index].await()
                    } finally {
                        active--
                    }
                }
            }
        }

        started[0].await()
        started[1].await()
        delay(10)
        assertEquals(2, active)
        assertFalse(started[2].isCompleted)

        // 调高上限至 4，等待队列中的第 3、4 个任务应立即获得许可。
        limiter.updateMaxConcurrentDownloads(4)
        started[2].await()
        started[3].await()
        delay(10)
        assertEquals(4, active)
        assertEquals(4, peak)
        assertFalse(started[4].isCompleted)

        // 调低上限至 1，不中断已在执行的 4 个任务，且在活跃数降到 0 前不放行后续任务。
        limiter.updateMaxConcurrentDownloads(1)
        gates[0].complete(Unit)
        gates[1].complete(Unit)
        gates[2].complete(Unit)
        delay(10)
        assertEquals(1, active)
        assertFalse(started[4].isCompleted)

        gates[3].complete(Unit)
        started[4].await()
        delay(10)
        assertEquals(1, active)
        assertFalse(started[5].isCompleted)

        gates[4].complete(Unit)
        started[5].await()
        gates[5].complete(Unit)
        jobs.forEach { it.join() }
        assertEquals(0, active)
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
