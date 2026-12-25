package com.mrl.pixiv.common.compose.layout

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.split_pane_reset
import com.mrl.pixiv.strings.split_pane_resize_handle
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

val SplitPaneDividerWidth = 24.dp

/**
 * 物理左右可调双栏布局。
 *
 * 仅中央 48dp 手柄区域接收拖拽、双击与键盘调宽手势；其余分隔留白不拦截两侧页面的滚动或边缘手势。
 * 分栏比例只在测量阶段与事件回调中读取，拖拽全过程保持零组合重组。
 */
@Composable
fun ResizableSplitLayout(
    state: SplitPaneState,
    minSourceWidth: Dp,
    minDetailWidth: Dp,
    modifier: Modifier = Modifier,
    expectedWidth: Dp = Dp.Unspecified,
    onDividerFocusChanged: (Boolean) -> Unit = {},
    source: @Composable () -> Unit,
    detail: @Composable () -> Unit,
) {
    // 直接使用普通 Layout 而非 BoxWithConstraints，确保分栏内的导航条目留在主组合树中，
    // 不会因 SubcomposeLayout 延迟组合而打断 Navigation 3 的场景切换与状态迁移。
    val density = LocalDensity.current
    val sourceMinimum = with(density) {
        ceil(minSourceWidth.toPx()).takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    }
    val detailMinimum = with(density) {
        ceil(minDetailWidth.toPx()).takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    }
    val divider = with(density) { SplitPaneDividerWidth.roundToPx() }.toFloat()
    val fallbackWidth = sourceMinimum + detailMinimum + divider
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
    val calculateHandleWidths = remember(totalWidthPx, divider, sourceMinimum, detailMinimum, state) {
        {
            calculateSplitWidths(
                totalWidth = totalWidthPx,
                dividerWidth = divider,
                minSourceWidth = sourceMinimum,
                minDetailWidth = detailMinimum,
                fraction = state.fraction,
            )
        }
    }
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

    Layout(
        modifier = layoutModifier,
        content = {
            Box(Modifier.clipToBounds().testTag("split-source"), propagateMinConstraints = true) { source() }
            Box(Modifier.clipToBounds().testTag("split-detail"), propagateMinConstraints = true) { detail() }
            SplitPaneHandle(
                state = state,
                totalWidthPx = totalWidthPx,
                dividerWidthPx = divider,
                widths = calculateHandleWidths,
                minSourceWidth = sourceMinimum,
                minDetailWidth = detailMinimum,
                onFocusChanged = onDividerFocusChanged,
            )
        },
    ) { measurables, layoutConstraints ->
        val availableWidth = if (layoutConstraints.hasBoundedWidth) {
            layoutConstraints.maxWidth.toFloat()
        } else {
            fallbackWidth
        }
        val width = layoutConstraints.constrainWidth(availableWidth.roundToInt())
        val height = if (layoutConstraints.hasBoundedHeight) {
            layoutConstraints.maxHeight
        } else {
            layoutConstraints.constrainHeight(48.dp.roundToPx())
        }
        // 仅在测量阶段读取比例状态，避免拖拽指针移动触发任何组合作用域重组。
        val widths = calculateSplitWidths(
            totalWidth = width.toFloat(),
            dividerWidth = divider,
            minSourceWidth = sourceMinimum,
            minDetailWidth = detailMinimum,
            fraction = state.fraction,
        )
        val dividerWidth = widths.dividerWidth.roundToInt().coerceIn(0, width)
        val sourceWidth = widths.sourceWidth.roundToInt().coerceIn(0, width - dividerWidth)
        val detailWidth = width - sourceWidth - dividerWidth
        val sourcePlaceable = measurables[0].measure(Constraints.fixed(sourceWidth, height))
        val detailPlaceable = measurables[1].measure(Constraints.fixed(detailWidth, height))
        val handleWidth = 48.dp.roundToPx().coerceAtMost(width)
        val handleHeight = 48.dp.roundToPx().coerceAtMost(height)
        val handlePlaceable = measurables[2].measure(
            Constraints.fixed(handleWidth, handleHeight),
        )
        layout(width, height) {
            sourcePlaceable.place(0, 0)
            detailPlaceable.place(sourceWidth + dividerWidth, 0)
            handlePlaceable.place(
                x = (sourceWidth + (dividerWidth - handleWidth) / 2)
                    .coerceIn(0, width - handleWidth),
                y = (height - handleHeight) / 2,
            )
        }
    }
}

@Composable
private fun SplitPaneHandle(
    state: SplitPaneState,
    totalWidthPx: Float,
    dividerWidthPx: Float,
    widths: () -> SplitWidths,
    minSourceWidth: Float,
    minDetailWidth: Float,
    onFocusChanged: (Boolean) -> Unit,
) {
    val clampedDivider = dividerWidthPx.coerceIn(0f, totalWidthPx.coerceAtLeast(0f))
    val availableWidth = (totalWidthPx - clampedDivider).coerceAtLeast(0f)
    val canSplit = availableWidth > 0f &&
        availableWidth.toDouble() >= minSourceWidth.toDouble() + minDetailWidth.toDouble()
    val enabled = canSplit && availableWidth > minSourceWidth + minDetailWidth
    val minimumFraction = if (enabled) minSourceWidth / availableWidth else 0f
    val maximumFraction = if (enabled) (availableWidth - minDetailWidth) / availableWidth else 1f
    val handleDescription = stringResource(RStrings.split_pane_resize_handle)
    val resetDescription = stringResource(RStrings.split_pane_reset)

    fun resizeBy(delta: Float): Boolean {
        val measured = widths()
        val available = measured.sourceWidth + measured.detailWidth
        if (!measured.canSplit || available <= 0f) return false
        val sourceWidth = (measured.sourceWidth + delta)
            .coerceIn(minSourceWidth, available - minDetailWidth)
        if (abs(sourceWidth - measured.sourceWidth) <= 1e-3f) return false
        state.updateFraction(sourceWidth / available)
        return true
    }

    SplitDividerHandle(
        testTag = "split-divider",
        handleDescription = handleDescription,
        resetDescription = resetDescription,
        canDrag = enabled,
        canReset = enabled,
        fractionProvider = {
            val measured = widths()
            val currentAvailable = measured.sourceWidth + measured.detailWidth
            if (currentAvailable > 0f) measured.sourceWidth / currentAvailable else 0f
        },
        fractionRangeProvider = { minimumFraction..maximumFraction },
        onResizeBy = { delta -> resizeBy(delta) },
        onMoveHome = {
            state.updateFraction(minimumFraction)
            true
        },
        onMoveEnd = {
            state.updateFraction(maximumFraction)
            true
        },
        onSetFraction = { requestedFraction ->
            state.updateFraction(requestedFraction.coerceIn(minimumFraction, maximumFraction))
            true
        },
        onReset = state::reset,
        onFocusChanged = onFocusChanged,
    )
}

/**
 * 双栏与三栏共用的分隔条手柄：提供拖拽、双击复位、键盘调宽与无障碍语义。
 *
 * 将「可拖拽」与「可复位」拆分为独立开关，确保在三栏单侧拉满导致可拖范围为 0 时仍可执行显式复位。
 */
@Composable
internal fun SplitDividerHandle(
    testTag: String,
    handleDescription: String,
    resetDescription: String,
    canDrag: Boolean,
    canReset: Boolean,
    fractionProvider: () -> Float,
    fractionRangeProvider: () -> ClosedFloatingPointRange<Float>,
    onResizeBy: (Float) -> Boolean,
    onMoveHome: () -> Boolean,
    onMoveEnd: () -> Boolean,
    onSetFraction: (Float) -> Boolean,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
    onDragStarted: () -> Unit = {},
    onDragStopped: (moved: Boolean) -> Unit = {},
    onKeyboardCommit: () -> Unit = {},
    onSemanticsCommit: () -> Unit = {},
    onFocusChanged: (Boolean) -> Unit = {},
) {
    val focusRequester = remember { FocusRequester() }
    val callbacks = remember {
        SplitDividerCallbacks(
            onFocusChanged = onFocusChanged,
            onResizeBy = onResizeBy,
            onMoveHome = onMoveHome,
            onMoveEnd = onMoveEnd,
            onSetFraction = onSetFraction,
            onReset = onReset,
            onDragStarted = onDragStarted,
            onDragStopped = onDragStopped,
            onKeyboardCommit = onKeyboardCommit,
            onSemanticsCommit = onSemanticsCommit,
        )
    }
    callbacks.onFocusChanged = onFocusChanged
    callbacks.onResizeBy = onResizeBy
    callbacks.onMoveHome = onMoveHome
    callbacks.onMoveEnd = onMoveEnd
    callbacks.onSetFraction = onSetFraction
    callbacks.onReset = onReset
    callbacks.onDragStarted = onDragStarted
    callbacks.onDragStopped = onDragStopped
    callbacks.onKeyboardCommit = onKeyboardCommit
    callbacks.onSemanticsCommit = onSemanticsCommit
    val dragTracker = remember {
        object {
            var active = false
            var moved = false
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            callbacks.onFocusChanged(false)
            if (dragTracker.active) {
                dragTracker.active = false
                dragTracker.moved = false
                callbacks.onDragStopped(false)
            }
        }
    }
    val interactionSource = remember { MutableInteractionSource() }
    val isDragging by interactionSource.collectIsDraggedAsState()
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()
    // 推迟到绘制阶段读取颜色状态，避免悬停/聚焦渐变期间触发手柄重组。
    val colorState = animateColorAsState(
        targetValue = if (isDragging || isHovered || isFocused) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outline
        },
        label = "split handle color",
    )
    val interactive = canDrag || canReset
    val keyboardStep = with(LocalDensity.current) { 24.dp.toPx() }

    Box(
        modifier = modifier
            .testTag(testTag)
            .focusRequester(focusRequester)
            .onFocusChanged { callbacks.onFocusChanged(it.isFocused) }
            .onKeyEvent { event ->
                val isMoveKey = when (event.key) {
                    Key.DirectionLeft,
                    Key.DirectionRight,
                    Key.MoveHome,
                    Key.MoveEnd -> true

                    else -> false
                }
                val isResetKey = event.key == Key.Enter || event.key == Key.NumPadEnter
                val canHandle = (isMoveKey && canDrag) || (isResetKey && canReset)
                if (!canHandle) {
                    false
                } else {
                    if (event.type == KeyEventType.KeyDown) {
                        when (event.key) {
                            Key.DirectionLeft -> if (callbacks.onResizeBy(-keyboardStep)) callbacks.onKeyboardCommit()
                            Key.DirectionRight -> if (callbacks.onResizeBy(keyboardStep)) callbacks.onKeyboardCommit()
                            Key.MoveHome -> if (callbacks.onMoveHome()) callbacks.onKeyboardCommit()
                            Key.MoveEnd -> if (callbacks.onMoveEnd()) callbacks.onKeyboardCommit()
                            Key.Enter, Key.NumPadEnter -> callbacks.onReset()
                        }
                    }
                    true
                }
            }
            .focusable(enabled = interactive, interactionSource = interactionSource)
            .hoverable(interactionSource = interactionSource, enabled = interactive)
            .pointerHoverIcon(horizontalResizePointerIcon())
            .draggable(
                state = rememberDraggableState { delta ->
                    if (callbacks.onResizeBy(delta)) {
                        dragTracker.moved = true
                    }
                },
                orientation = Orientation.Horizontal,
                enabled = canDrag,
                interactionSource = interactionSource,
                onDragStarted = {
                    dragTracker.active = true
                    dragTracker.moved = false
                    focusRequester.requestFocus()
                    callbacks.onDragStarted()
                },
                onDragStopped = {
                    if (dragTracker.active) {
                        val moved = dragTracker.moved
                        dragTracker.active = false
                        dragTracker.moved = false
                        callbacks.onDragStopped(moved)
                    }
                },
            )
            .pointerInput(canDrag, canReset) {
                if (canDrag || canReset) {
                    detectTapGestures(
                        onPress = { focusRequester.requestFocus() },
                        onDoubleTap = {
                            if (canReset) {
                                focusRequester.requestFocus()
                                callbacks.onReset()
                            }
                        },
                    )
                }
            }
            .semantics {
                val rawRange = fractionRangeProvider()
                val safeRange = if (rawRange.endInclusive >= rawRange.start) {
                    rawRange
                } else {
                    rawRange.start..rawRange.start
                }
                val currentFraction = fractionProvider()
                contentDescription = handleDescription
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = currentFraction.coerceIn(safeRange.start, safeRange.endInclusive),
                    range = safeRange,
                )
                if (canDrag) {
                    setProgress { requestedFraction ->
                        if (requestedFraction.isFinite()) {
                            if (callbacks.onSetFraction(requestedFraction)) {
                                callbacks.onSemanticsCommit()
                            }
                            true
                        } else {
                            false
                        }
                    }
                }
                if (canReset) {
                    customActions = listOf(
                        CustomAccessibilityAction(resetDescription) {
                            callbacks.onReset()
                            true
                        },
                    )
                }
                if (!canDrag && !canReset) {
                    disabled()
                }
            }
            .drawBehind {
                val pillWidth = 4.dp.toPx()
                val pillHeight = 40.dp.toPx()
                val radius = pillWidth / 2f
                drawRoundRect(
                    color = colorState.value,
                    topLeft = Offset(
                        x = (size.width - pillWidth) / 2f,
                        y = (size.height - pillHeight) / 2f,
                    ),
                    size = Size(pillWidth, pillHeight),
                    cornerRadius = CornerRadius(radius, radius),
                )
            },
    )
}

internal expect fun horizontalResizePointerIcon(): PointerIcon

private class SplitDividerCallbacks(
    var onFocusChanged: (Boolean) -> Unit,
    var onResizeBy: (Float) -> Boolean,
    var onMoveHome: () -> Boolean,
    var onMoveEnd: () -> Boolean,
    var onSetFraction: (Float) -> Boolean,
    var onReset: () -> Unit,
    var onDragStarted: () -> Unit,
    var onDragStopped: (Boolean) -> Unit,
    var onKeyboardCommit: () -> Unit,
    var onSemanticsCommit: () -> Unit,
)
