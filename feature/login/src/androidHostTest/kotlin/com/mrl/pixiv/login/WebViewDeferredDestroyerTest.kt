package com.mrl.pixiv.login

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WebViewDeferredDestroyerTest {
    private class FakeDestroyScheduler {
        data class ScheduledTask(
            val delayMs: Long?,
            val action: () -> Unit,
            var cancelled: Boolean = false,
            var executed: Boolean = false,
        ) {
            fun run() {
                if (cancelled || executed) return
                executed = true
                action()
            }
        }

        val frames = mutableListOf<ScheduledTask>()
        val delayed = mutableListOf<ScheduledTask>()

        fun scheduleFrame(onFrame: () -> Unit): DestroyScheduleHandle {
            val task = ScheduledTask(delayMs = null, action = onFrame)
            frames += task
            return DestroyScheduleHandle { task.cancelled = true }
        }

        fun scheduleDelayed(delayMs: Long, action: () -> Unit): DestroyScheduleHandle {
            val task = ScheduledTask(delayMs = delayMs, action = action)
            delayed += task
            return DestroyScheduleHandle { task.cancelled = true }
        }

        fun runNextFrame() {
            val next = frames.firstOrNull { !it.cancelled && !it.executed }
                ?: error("没有待执行的渲染帧回调")
            next.run()
        }

        fun runDelayed(delayMs: Long) {
            val next = delayed.firstOrNull { !it.cancelled && !it.executed && it.delayMs == delayMs }
                ?: error("没有延迟为 ${delayMs}ms 的待执行任务")
            next.run()
        }
    }

    @Test
    fun detachedWebViewWaitsForFramesAndDrainBeforeNativeDestroy() {
        val scheduler = FakeDestroyScheduler()
        var quiesceCount = 0
        var nativeDestroyCount = 0
        val destroyer = WebViewDeferredDestroyer(
            isAttachedToWindow = { false },
            onQuiesce = { quiesceCount += 1 },
            onDestroyNative = { nativeDestroyCount += 1 },
            scheduleFrame = scheduler::scheduleFrame,
            scheduleDelayed = scheduler::scheduleDelayed,
        )

        destroyer.requestDestroy()

        assertEquals(1, quiesceCount)
        assertEquals(0, nativeDestroyCount)
        assertEquals(WebViewDestroyState.WaitingForRenderDrain, destroyer.state)
        assertTrue(destroyer.isTearingDown)

        // 第一帧与第二帧结束后仍需等待 RenderThread 排空延迟。
        scheduler.runNextFrame()
        assertEquals(0, nativeDestroyCount)
        scheduler.runNextFrame()
        assertEquals(0, nativeDestroyCount)

        scheduler.runDelayed(WebViewDeferredDestroyer.POST_FRAME_DRAIN_DELAY_MS)
        assertEquals(1, nativeDestroyCount)
        assertEquals(WebViewDestroyState.Destroyed, destroyer.state)
        // 正常完成后兜底超时必须被取消，避免残留回调。
        assertTrue(scheduler.delayed.first { it.delayMs == WebViewDeferredDestroyer.FALLBACK_DESTROY_DELAY_MS }.cancelled)
    }

    @Test
    fun attachedWebViewWaitsForWindowDetachBeforeStartingRenderDrain() {
        val scheduler = FakeDestroyScheduler()
        var attached = true
        var nativeDestroyCount = 0
        val destroyer = WebViewDeferredDestroyer(
            isAttachedToWindow = { attached },
            onQuiesce = {},
            onDestroyNative = { nativeDestroyCount += 1 },
            scheduleFrame = scheduler::scheduleFrame,
            scheduleDelayed = scheduler::scheduleDelayed,
        )

        // 活跃期间的脱离窗口回调不应触发销毁。
        destroyer.onDetachedFromWindow()
        assertEquals(WebViewDestroyState.Active, destroyer.state)
        assertFalse(destroyer.isTearingDown)

        destroyer.requestDestroy()
        assertEquals(WebViewDestroyState.WaitingForDetach, destroyer.state)
        assertTrue(scheduler.frames.isEmpty())
        assertEquals(0, nativeDestroyCount)

        attached = false
        destroyer.onDetachedFromWindow()
        assertEquals(WebViewDestroyState.WaitingForRenderDrain, destroyer.state)

        repeat(WebViewDeferredDestroyer.REQUIRED_FRAME_BARRIERS) {
            scheduler.runNextFrame()
        }
        scheduler.runDelayed(WebViewDeferredDestroyer.POST_FRAME_DRAIN_DELAY_MS)
        assertEquals(1, nativeDestroyCount)
        assertEquals(WebViewDestroyState.Destroyed, destroyer.state)
    }

    @Test
    fun duplicateAndReentrantDestroyCallsAreIdempotent() {
        val scheduler = FakeDestroyScheduler()
        var attached = true
        var quiesceCount = 0
        var nativeDestroyCount = 0
        lateinit var destroyer: WebViewDeferredDestroyer
        destroyer = WebViewDeferredDestroyer(
            isAttachedToWindow = { attached },
            onQuiesce = {
                quiesceCount += 1
                // 模拟 removeView 在 quiesce 内同步触发脱离窗口与重入 destroy()。
                attached = false
                destroyer.onDetachedFromWindow()
                destroyer.requestDestroy()
            },
            onDestroyNative = {
                nativeDestroyCount += 1
                destroyer.requestDestroy()
            },
            scheduleFrame = scheduler::scheduleFrame,
            scheduleDelayed = scheduler::scheduleDelayed,
        )

        destroyer.requestDestroy()
        destroyer.requestDestroy()

        assertEquals(1, quiesceCount)
        assertEquals(WebViewDestroyState.WaitingForRenderDrain, destroyer.state)
        assertEquals(1, scheduler.frames.size)

        repeat(WebViewDeferredDestroyer.REQUIRED_FRAME_BARRIERS) {
            scheduler.runNextFrame()
        }
        scheduler.runDelayed(WebViewDeferredDestroyer.POST_FRAME_DRAIN_DELAY_MS)
        destroyer.requestDestroy()

        assertEquals(1, quiesceCount)
        assertEquals(1, nativeDestroyCount)
        assertEquals(WebViewDestroyState.Destroyed, destroyer.state)
    }

    @Test
    fun fallbackTimeoutDestroysWebViewWhenFramesNeverArrive() {
        val scheduler = FakeDestroyScheduler()
        var nativeDestroyCount = 0
        val destroyer = WebViewDeferredDestroyer(
            isAttachedToWindow = { false },
            onQuiesce = {},
            onDestroyNative = { nativeDestroyCount += 1 },
            scheduleFrame = scheduler::scheduleFrame,
            scheduleDelayed = scheduler::scheduleDelayed,
        )

        destroyer.requestDestroy()
        assertEquals(1, scheduler.frames.size)
        assertFalse(scheduler.frames.single().cancelled)

        // 模拟应用退入后台导致 Choreographer 停止回调，兜底超时接管并取消未触发的帧回调。
        scheduler.runDelayed(WebViewDeferredDestroyer.FALLBACK_DESTROY_DELAY_MS)

        assertEquals(1, nativeDestroyCount)
        assertEquals(WebViewDestroyState.Destroyed, destroyer.state)
        assertTrue(scheduler.frames.single().cancelled)
    }
}
