package com.mrl.pixiv.novel

import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.exp

// 流式跟随底部的平滑时间常数（秒），与流式揭示动画节奏协调。
internal const val STREAMING_FOLLOW_SMOOTH_SECONDS = 0.08f
internal const val STREAMING_FOLLOW_MIN_STEP_PX = 2f
internal const val STREAMING_FOLLOW_DEFAULT_FRAME_DT_SECONDS = 1f / 60f
internal const val STREAMING_FOLLOW_MAX_FRAME_DT_SECONDS = 0.05f

/**
 * 计算列表当前距离最底部可滚动位置的剩余像素；底部项尚未进入可见区域时返回 [Int.MAX_VALUE]。
 */
internal fun LazyListLayoutInfo.distanceToBottomPx(): Int {
    if (totalItemsCount == 0) return 0
    val lastVisible = visibleItemsInfo.lastOrNull() ?: return Int.MAX_VALUE
    if (lastVisible.index < totalItemsCount - 1) return Int.MAX_VALUE
    val contentBottom = lastVisible.offset + lastVisible.size
    val viewportBottom = viewportEndOffset - afterContentPadding
    return (contentBottom - viewportBottom).coerceAtLeast(0)
}

/**
 * 计算流式贴底动画在单帧内的平滑推进像素。
 */
internal fun computeStreamingFollowStepPx(
    distanceToBottomPx: Int,
    dtSeconds: Float,
): Float {
    if (distanceToBottomPx <= 0) return 0f
    val distance = distanceToBottomPx.toFloat()
    if (distance <= STREAMING_FOLLOW_MIN_STEP_PX) return distance
    val safeDt = dtSeconds.coerceIn(0f, STREAMING_FOLLOW_MAX_FRAME_DT_SECONDS)
    val factor = 1f - exp(-safeDt / STREAMING_FOLLOW_SMOOTH_SECONDS)
    return (distance * factor)
        .coerceAtLeast(STREAMING_FOLLOW_MIN_STEP_PX)
        .coerceAtMost(distance)
}

/**
 * 控制流式翻译期间“吸附底部”的跟随与暂停状态。
 *
 * - [enabled] 与持久化的设置开关同步；关闭时永不自动跟随。
 * - 用户手动向上滚动达到阈值后，仅在本次流式会话内暂停跟随（[pausedByUser] = true），不修改持久化开关。
 * - 暂停后用户手动向下滚回底部（抵底或在静止后落入底部阈值内）时自动恢复跟随。
 */
@Stable
internal class NovelStreamingFollowController(
    enabled: Boolean = false,
    private val pauseThresholdPx: Float = 12f,
    private val resumeThresholdPx: Int = 48,
) {
    var enabled by mutableStateOf(enabled)
        private set

    var pausedByUser by mutableStateOf(false)
        private set

    private var upwardScrollAccumulatorPx: Float = 0f
    private var userScrolledDownSincePause: Boolean = false

    val shouldFollow: Boolean
        get() = enabled && !pausedByUser

    fun updateEnabled(newEnabled: Boolean) {
        if (enabled == newEnabled) return
        enabled = newEnabled
        resetPauseState()
    }

    fun resetForNewStream() {
        resetPauseState()
    }

    /**
     * 处理用户滚动产生的垂直增量（与 Compose `NestedScrollConnection` 符号一致：
     * `deltaY > 0` 表示向上翻看前文，`deltaY < 0` 表示向下滚向底部）。
     */
    fun onUserScrollDelta(deltaY: Float) {
        if (!enabled || deltaY == 0f) return
        if (deltaY > 0f) {
            upwardScrollAccumulatorPx += deltaY
            userScrolledDownSincePause = false
            if (upwardScrollAccumulatorPx >= pauseThresholdPx) {
                pausedByUser = true
            }
        } else {
            upwardScrollAccumulatorPx = 0f
            if (pausedByUser) {
                userScrolledDownSincePause = true
            }
        }
    }

    /** 用户通过页码跳转等非滚动手势离开底部时暂停跟随。 */
    fun pauseByUserAction() {
        if (!enabled) return
        pausedByUser = true
        upwardScrollAccumulatorPx = 0f
        userScrolledDownSincePause = false
    }

    /** 在视口位置变化或滚动停止后检查是否已回到列表底部，满足条件则恢复跟随。 */
    fun onViewportPositionChanged(
        canScrollForward: Boolean,
        distanceToBottomPx: Int,
        isScrollInProgress: Boolean,
    ) {
        if (!enabled || !pausedByUser || !userScrolledDownSincePause) return
        val reachedBottom = !canScrollForward ||
            (!isScrollInProgress && distanceToBottomPx <= resumeThresholdPx)
        if (reachedBottom) {
            resetPauseState()
        }
    }

    private fun resetPauseState() {
        pausedByUser = false
        upwardScrollAccumulatorPx = 0f
        userScrolledDownSincePause = false
    }
}
