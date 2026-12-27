package com.mrl.pixiv.common.compose.layout

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt

/** 三栏默认左栏占比（基于扣除两条分隔条后的三栏净宽）。 */
const val DefaultThreePaneLeftFraction = 0.27f

/** 三栏默认右栏占比（基于扣除两条分隔条后的三栏净宽）。 */
const val DefaultThreePaneRightFraction = 0.27f

/** 三栏容器中的物理栏位标识。 */
enum class ThreePaneSlot {
    Left,
    Center,
    Right,
}

/**
 * 保存用户的三栏左右比例偏好；临时窗口收窄仅裁切实际展示宽度，不会覆写已保存偏好。
 *
 * 区分内建复位基准（[defaultLeftFraction] / [defaultRightFraction]）与当前运行值，
 * 确保双击或按 Enter 复位时回到默认比例，而非停留在上次保存的自定义值。
 */
@Stable
class ThreePaneSplitState(
    initialLeftFraction: Float = DefaultThreePaneLeftFraction,
    initialRightFraction: Float = DefaultThreePaneRightFraction,
    defaultLeftFraction: Float = DefaultThreePaneLeftFraction,
    defaultRightFraction: Float = DefaultThreePaneRightFraction,
) {
    val defaultLeftFraction: Float =
        defaultLeftFraction.validThreePaneFraction(DefaultThreePaneLeftFraction)
    val defaultRightFraction: Float =
        defaultRightFraction.validThreePaneFraction(DefaultThreePaneRightFraction)

    var leftFraction by mutableFloatStateOf(
        initialLeftFraction.validThreePaneFraction(this.defaultLeftFraction),
    )
        private set

    var rightFraction by mutableFloatStateOf(
        initialRightFraction.validThreePaneFraction(this.defaultRightFraction),
    )
        private set

    internal var activeDragCount: Int = 0

    /** 任一条分隔条是否正处于拖拽中；拖拽中不接受外部持久化状态反向覆盖。 */
    val isDragging: Boolean
        get() = activeDragCount > 0

    fun updateLeftFraction(fraction: Float) {
        if (fraction.isFinite()) leftFraction = fraction.coerceIn(0f, 1f)
    }

    fun updateRightFraction(fraction: Float) {
        if (fraction.isFinite()) rightFraction = fraction.coerceIn(0f, 1f)
    }

    fun syncFromPersisted(leftFraction: Float, rightFraction: Float) {
        updateLeftFraction(leftFraction)
        updateRightFraction(rightFraction)
    }

    fun resetLeft() {
        leftFraction = defaultLeftFraction
    }

    fun resetRight() {
        rightFraction = defaultRightFraction
    }
}

@Composable
fun rememberThreePaneSplitState(
    key: Any = Unit,
    initialLeftFraction: Float = DefaultThreePaneLeftFraction,
    initialRightFraction: Float = DefaultThreePaneRightFraction,
    defaultLeftFraction: Float = DefaultThreePaneLeftFraction,
    defaultRightFraction: Float = DefaultThreePaneRightFraction,
): ThreePaneSplitState {
    val safeDefaultLeft = defaultLeftFraction.validThreePaneFraction(DefaultThreePaneLeftFraction)
    val safeDefaultRight = defaultRightFraction.validThreePaneFraction(DefaultThreePaneRightFraction)
    val saver = listSaver<ThreePaneSplitState, Float>(
        save = { listOf(it.leftFraction, it.rightFraction) },
        restore = { saved ->
            ThreePaneSplitState(
                initialLeftFraction = saved.getOrElse(0) { safeDefaultLeft },
                initialRightFraction = saved.getOrElse(1) { safeDefaultRight },
                defaultLeftFraction = safeDefaultLeft,
                defaultRightFraction = safeDefaultRight,
            )
        },
    )
    return rememberSaveable(key, safeDefaultLeft, safeDefaultRight, saver = saver) {
        ThreePaneSplitState(
            initialLeftFraction = initialLeftFraction,
            initialRightFraction = initialRightFraction,
            defaultLeftFraction = safeDefaultLeft,
            defaultRightFraction = safeDefaultRight,
        )
    }
}

@Immutable
data class ThreePaneWidths(
    val leftWidth: Float,
    val centerWidth: Float,
    val rightWidth: Float,
    val dividerWidth: Float,
    val canSplit: Boolean,
)

internal data class ThreePanePixelWidths(
    val leftPx: Int,
    val centerPx: Int,
    val rightPx: Int,
    val dividerPx: Int,
)

/**
 * 计算三栏布局各栏的浮点宽度（全部参数使用同一单位，通常为像素）。
 *
 * 空间满足三栏最小宽度总和时，保证三栏均不低于各自最小宽度；若双侧偏好合计挤占中栏最小宽度，
 * 仅对超出各自最小宽度的余量按比例裁切，不改写原始偏好。空间不足时仍输出有限且不越界的宽度。
 */
fun calculateThreePaneWidths(
    totalWidth: Float,
    dividerWidth: Float,
    minLeftWidth: Float,
    minCenterWidth: Float,
    minRightWidth: Float,
    leftFraction: Float,
    rightFraction: Float,
): ThreePaneWidths {
    val total = totalWidth.validThreePaneDimension()
    val divider = dividerWidth.validThreePaneDimension().coerceAtMost(total / 2f)
    val available = (total - divider * 2f).coerceAtLeast(0f)
    val leftMin = minLeftWidth.validThreePaneDimension()
    val centerMin = minCenterWidth.validThreePaneDimension()
    val rightMin = minRightWidth.validThreePaneDimension()
    val minSum = leftMin.toDouble() + centerMin.toDouble() + rightMin.toDouble()
    val canSplit = available > 0f && available.toDouble() >= minSum
    val safeLeftFraction = leftFraction.validThreePaneFraction(DefaultThreePaneLeftFraction)
    val safeRightFraction = rightFraction.validThreePaneFraction(DefaultThreePaneRightFraction)

    if (!canSplit) {
        val fractionSum = safeLeftFraction + safeRightFraction
        val scale = if (fractionSum > 1f) 1f / fractionSum else 1f
        val left = available * safeLeftFraction * scale
        val right = available * safeRightFraction * scale
        val center = (available - left - right).coerceAtLeast(0f)
        return ThreePaneWidths(
            leftWidth = left,
            centerWidth = center,
            rightWidth = right,
            dividerWidth = divider,
            canSplit = false,
        )
    }

    val maxSideBudget = (available - centerMin).coerceAtLeast(0f)
    val desiredLeft = (available * safeLeftFraction).coerceAtLeast(leftMin)
    val desiredRight = (available * safeRightFraction).coerceAtLeast(rightMin)

    val left: Float
    val right: Float
    if (desiredLeft.toDouble() + desiredRight.toDouble() <= maxSideBudget.toDouble()) {
        left = desiredLeft
        right = desiredRight
    } else {
        val leftExcess = (desiredLeft - leftMin).coerceAtLeast(0f)
        val rightExcess = (desiredRight - rightMin).coerceAtLeast(0f)
        val totalExcess = leftExcess + rightExcess
        val sideSlack = (maxSideBudget - leftMin - rightMin).coerceAtLeast(0f)
        if (totalExcess > 0f) {
            val scale = (sideSlack / totalExcess).coerceIn(0f, 1f)
            left = leftMin + leftExcess * scale
            right = rightMin + rightExcess * scale
        } else {
            left = leftMin
            right = rightMin
        }
    }
    val center = (available - left - right).coerceAtLeast(0f)
    return ThreePaneWidths(
        leftWidth = left,
        centerWidth = center,
        rightWidth = right,
        dividerWidth = divider,
        canSplit = true,
    )
}

/** 与测量阶段和 [PaneLayoutInfo.splitThreePaneChild] 共用的像素取整换算，保证首帧与实测严格一致。 */
internal fun resolveThreePanePixelWidths(
    totalWidthPx: Int,
    widths: ThreePaneWidths,
): ThreePanePixelWidths {
    val safeTotal = totalWidthPx.coerceAtLeast(0)
    val dividerInt = widths.dividerWidth.roundToInt().coerceIn(0, safeTotal / 2)
    val availableInt = (safeTotal - dividerInt * 2).coerceAtLeast(0)
    val leftInt = widths.leftWidth.roundToInt().coerceIn(0, availableInt)
    val rightInt = widths.rightWidth.roundToInt().coerceIn(0, availableInt - leftInt)
    val centerInt = availableInt - leftInt - rightInt
    return ThreePanePixelWidths(
        leftPx = leftInt,
        centerPx = centerInt,
        rightPx = rightInt,
        dividerPx = dividerInt,
    )
}

private fun Float.validThreePaneDimension(): Float =
    if (isFinite()) coerceAtLeast(0f) else 0f

private fun Float.validThreePaneFraction(fallback: Float): Float =
    if (isFinite()) coerceIn(0f, 1f) else fallback
