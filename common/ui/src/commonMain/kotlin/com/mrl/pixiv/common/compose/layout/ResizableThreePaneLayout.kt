package com.mrl.pixiv.common.compose.layout

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.split_pane_reset
import com.mrl.pixiv.strings.split_pane_resize_left_handle
import com.mrl.pixiv.strings.split_pane_resize_right_handle
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

private const val ThreePaneMoveEpsilonPx = 1e-3f

/**
 * 物理左-中-右可调三栏布局。
 *
 * - 复用 [SplitPaneDividerWidth]（24dp）分隔条，仅中央 48dp 胶囊热区接收拖拽、双击与键盘调宽；
 * - 比例状态只在测量阶段与事件回调中读取，拖拽全过程保持零组合重组；
 * - 拖拽与键盘调宽仅在实际发生位移时通过 [onCommit] 提交，未操作侧保留原偏好；
 * - 显式复位与可拖拽解耦：即便某侧因另一侧拉满而暂时无可拖范围，仍可双击或按 Enter 复位。
 */
@Composable
fun ResizableThreePaneLayout(
    state: ThreePaneSplitState,
    minLeftWidth: Dp,
    minCenterWidth: Dp,
    minRightWidth: Dp,
    modifier: Modifier = Modifier,
    expectedWidth: Dp = Dp.Unspecified,
    onCommit: (leftFraction: Float, rightFraction: Float) -> Unit = { _, _ -> },
    onDividerFocusChanged: (Boolean) -> Unit = {},
    left: @Composable () -> Unit,
    center: @Composable () -> Unit,
    right: @Composable () -> Unit,
) {
    // 直接使用普通 Layout 而非 BoxWithConstraints，避免打断 Navigation 3 的场景切换与状态迁移。
    val density = LocalDensity.current
    val leftMinimum = with(density) {
        ceil(minLeftWidth.toPx()).takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    }
    val centerMinimum = with(density) {
        ceil(minCenterWidth.toPx()).takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    }
    val rightMinimum = with(density) {
        ceil(minRightWidth.toPx()).takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    }
    val divider = with(density) { SplitPaneDividerWidth.roundToPx() }.toFloat()
    val fallbackWidth = leftMinimum + centerMinimum + rightMinimum + divider * 2f
    val hasExpectedWidth =
        expectedWidth != Dp.Unspecified && expectedWidth.value.isFinite() && expectedWidth > 0.dp
    val expectedWidthPx = if (hasExpectedWidth) {
        with(density) { expectedWidth.roundToPx().toFloat() }
    } else {
        0f
    }
    var measuredWidthPx by remember { mutableFloatStateOf(0f) }
    val totalWidthPx = when {
        hasExpectedWidth -> expectedWidthPx
        measuredWidthPx > 0f -> measuredWidthPx
        else -> fallbackWidth
    }
    val currentOnCommit by rememberUpdatedState(onCommit)
    val currentOnFocusChanged by rememberUpdatedState(onDividerFocusChanged)
    val focusTracker = remember {
        object {
            var leftFocused = false
            var rightFocused = false
        }
    }
    val calculateHandleWidths = remember(
        totalWidthPx,
        divider,
        leftMinimum,
        centerMinimum,
        rightMinimum,
        state,
    ) {
        {
            calculateThreePaneWidths(
                totalWidth = totalWidthPx,
                dividerWidth = divider,
                minLeftWidth = leftMinimum,
                minCenterWidth = centerMinimum,
                minRightWidth = rightMinimum,
                leftFraction = state.leftFraction,
                rightFraction = state.rightFraction,
            )
        }
    }
    val clampedDivider = divider.coerceIn(0f, (totalWidthPx / 2f).coerceAtLeast(0f))
    val availableWidth = (totalWidthPx - clampedDivider * 2f).coerceAtLeast(0f)
    val canSplit = availableWidth > 0f &&
        availableWidth.toDouble() >=
        leftMinimum.toDouble() + centerMinimum.toDouble() + rightMinimum.toDouble()

    val layoutModifier = if (hasExpectedWidth) {
        modifier.fillMaxSize()
    } else {
        modifier
            .fillMaxSize()
            .onSizeChanged { size ->
                val nextWidth = size.width.toFloat()
                if (nextWidth > 0f && measuredWidthPx != nextWidth) {
                    measuredWidthPx = nextWidth
                }
            }
    }

    val leftHandleDesc = stringResource(RStrings.split_pane_resize_left_handle)
    val rightHandleDesc = stringResource(RStrings.split_pane_resize_right_handle)
    val resetDesc = stringResource(RStrings.split_pane_reset)

    fun applyLeftWidth(targetLeftWidth: Float): Boolean {
        val measured = calculateHandleWidths()
        val available = measured.leftWidth + measured.centerWidth + measured.rightWidth
        if (!measured.canSplit || available <= 0f) return false
        val maxLeft = (available - measured.rightWidth - centerMinimum).coerceAtLeast(leftMinimum)
        val clamped = targetLeftWidth.coerceIn(leftMinimum, maxLeft)
        if (abs(clamped - measured.leftWidth) <= ThreePaneMoveEpsilonPx) return false
        state.updateLeftFraction(clamped / available)
        return true
    }

    fun applyRightWidth(targetRightWidth: Float): Boolean {
        val measured = calculateHandleWidths()
        val available = measured.leftWidth + measured.centerWidth + measured.rightWidth
        if (!measured.canSplit || available <= 0f) return false
        val maxRight = (available - measured.leftWidth - centerMinimum).coerceAtLeast(rightMinimum)
        val clamped = targetRightWidth.coerceIn(rightMinimum, maxRight)
        if (abs(clamped - measured.rightWidth) <= ThreePaneMoveEpsilonPx) return false
        state.updateRightFraction(clamped / available)
        return true
    }

    Layout(
        modifier = layoutModifier,
        content = {
            Box(
                modifier = Modifier
                    .clipToBounds()
                    .testTag("three-pane-left"),
                propagateMinConstraints = true,
            ) { left() }
            Box(
                modifier = Modifier
                    .clipToBounds()
                    .testTag("three-pane-center"),
                propagateMinConstraints = true,
            ) { center() }
            Box(
                modifier = Modifier
                    .clipToBounds()
                    .testTag("three-pane-right"),
                propagateMinConstraints = true,
            ) { right() }
            SplitDividerHandle(
                testTag = "split-divider-left",
                handleDescription = leftHandleDesc,
                resetDescription = resetDesc,
                canDrag = canSplit,
                canReset = canSplit,
                fractionProvider = {
                    val measured = calculateHandleWidths()
                    val available = measured.leftWidth + measured.centerWidth + measured.rightWidth
                    if (available > 0f) measured.leftWidth / available else 0f
                },
                fractionRangeProvider = {
                    val measured = calculateHandleWidths()
                    val available = measured.leftWidth + measured.centerWidth + measured.rightWidth
                    if (measured.canSplit && available > 0f) {
                        val maxLeft = (available - measured.rightWidth - centerMinimum)
                            .coerceAtLeast(leftMinimum)
                        (leftMinimum / available)..(maxLeft / available)
                    } else {
                        0f..0f
                    }
                },
                onResizeBy = { delta -> applyLeftWidth(calculateHandleWidths().leftWidth + delta) },
                onMoveHome = { applyLeftWidth(leftMinimum) },
                onMoveEnd = {
                    val measured = calculateHandleWidths()
                    val available = measured.leftWidth + measured.centerWidth + measured.rightWidth
                    applyLeftWidth(available - measured.rightWidth - centerMinimum)
                },
                onSetFraction = { requested ->
                    val measured = calculateHandleWidths()
                    val available = measured.leftWidth + measured.centerWidth + measured.rightWidth
                    if (available > 0f) applyLeftWidth(requested * available) else false
                },
                onReset = {
                    state.resetLeft()
                    currentOnCommit(state.leftFraction, state.rightFraction)
                },
                onDragStarted = { state.activeDragCount += 1 },
                onDragStopped = { moved ->
                    state.activeDragCount = (state.activeDragCount - 1).coerceAtLeast(0)
                    if (moved) {
                        currentOnCommit(state.leftFraction, state.rightFraction)
                    }
                },
                onKeyboardCommit = {
                    currentOnCommit(state.leftFraction, state.rightFraction)
                },
                onSemanticsCommit = {
                    currentOnCommit(state.leftFraction, state.rightFraction)
                },
                onFocusChanged = { focused ->
                    focusTracker.leftFocused = focused
                    currentOnFocusChanged(focusTracker.leftFocused || focusTracker.rightFocused)
                },
            )
            SplitDividerHandle(
                testTag = "split-divider-right",
                handleDescription = rightHandleDesc,
                resetDescription = resetDesc,
                canDrag = canSplit,
                canReset = canSplit,
                fractionProvider = {
                    val measured = calculateHandleWidths()
                    val available = measured.leftWidth + measured.centerWidth + measured.rightWidth
                    if (available > 0f) measured.rightWidth / available else 0f
                },
                fractionRangeProvider = {
                    val measured = calculateHandleWidths()
                    val available = measured.leftWidth + measured.centerWidth + measured.rightWidth
                    if (measured.canSplit && available > 0f) {
                        val maxRight = (available - measured.leftWidth - centerMinimum)
                            .coerceAtLeast(rightMinimum)
                        (rightMinimum / available)..(maxRight / available)
                    } else {
                        0f..0f
                    }
                },
                // 右分隔条向右拖缩小右栏、向左拖扩大右栏，与指针物理移动方向一致。
                onResizeBy = { delta -> applyRightWidth(calculateHandleWidths().rightWidth - delta) },
                onMoveHome = {
                    val measured = calculateHandleWidths()
                    val available = measured.leftWidth + measured.centerWidth + measured.rightWidth
                    applyRightWidth(available - measured.leftWidth - centerMinimum)
                },
                onMoveEnd = { applyRightWidth(rightMinimum) },
                onSetFraction = { requested ->
                    val measured = calculateHandleWidths()
                    val available = measured.leftWidth + measured.centerWidth + measured.rightWidth
                    if (available > 0f) applyRightWidth(requested * available) else false
                },
                onReset = {
                    state.resetRight()
                    currentOnCommit(state.leftFraction, state.rightFraction)
                },
                onDragStarted = { state.activeDragCount += 1 },
                onDragStopped = { moved ->
                    state.activeDragCount = (state.activeDragCount - 1).coerceAtLeast(0)
                    if (moved) {
                        currentOnCommit(state.leftFraction, state.rightFraction)
                    }
                },
                onKeyboardCommit = {
                    currentOnCommit(state.leftFraction, state.rightFraction)
                },
                onSemanticsCommit = {
                    currentOnCommit(state.leftFraction, state.rightFraction)
                },
                onFocusChanged = { focused ->
                    focusTracker.rightFocused = focused
                    currentOnFocusChanged(focusTracker.leftFocused || focusTracker.rightFocused)
                },
            )
        },
    ) { measurables, layoutConstraints ->
        val constrainedWidth = if (layoutConstraints.hasBoundedWidth) {
            layoutConstraints.maxWidth.toFloat()
        } else {
            fallbackWidth
        }
        val width = layoutConstraints.constrainWidth(constrainedWidth.roundToInt())
        val height = if (layoutConstraints.hasBoundedHeight) {
            layoutConstraints.maxHeight
        } else {
            layoutConstraints.constrainHeight(48.dp.roundToPx())
        }
        // 仅在测量阶段读取比例状态，避免拖拽指针移动触发任何组合作用域重组。
        val widths = calculateThreePaneWidths(
            totalWidth = width.toFloat(),
            dividerWidth = divider,
            minLeftWidth = leftMinimum,
            minCenterWidth = centerMinimum,
            minRightWidth = rightMinimum,
            leftFraction = state.leftFraction,
            rightFraction = state.rightFraction,
        )
        val pixels = resolveThreePanePixelWidths(width, widths)
        val leftPlaceable = measurables[0].measure(Constraints.fixed(pixels.leftPx, height))
        val centerPlaceable = measurables[1].measure(Constraints.fixed(pixels.centerPx, height))
        val rightPlaceable = measurables[2].measure(Constraints.fixed(pixels.rightPx, height))
        val handleWidth = 48.dp.roundToPx().coerceAtMost(width)
        val handleHeight = 48.dp.roundToPx().coerceAtMost(height)
        val leftHandlePlaceable = measurables[3].measure(Constraints.fixed(handleWidth, handleHeight))
        val rightHandlePlaceable = measurables[4].measure(Constraints.fixed(handleWidth, handleHeight))
        val centerX = pixels.leftPx + pixels.dividerPx
        val rightX = centerX + pixels.centerPx + pixels.dividerPx
        layout(width, height) {
            // 始终按物理左-中-右排布，与 ResizableSplitLayout 保持一致。
            leftPlaceable.place(0, 0)
            centerPlaceable.place(centerX, 0)
            rightPlaceable.place(rightX, 0)
            leftHandlePlaceable.place(
                x = (pixels.leftPx + (pixels.dividerPx - handleWidth) / 2)
                    .coerceIn(0, width - handleWidth),
                y = (height - handleHeight) / 2,
            )
            rightHandlePlaceable.place(
                x = (centerX + pixels.centerPx + (pixels.dividerPx - handleWidth) / 2)
                    .coerceIn(0, width - handleWidth),
                y = (height - handleHeight) / 2,
            )
        }
    }
}
