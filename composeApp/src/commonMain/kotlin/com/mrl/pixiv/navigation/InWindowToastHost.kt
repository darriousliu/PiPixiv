package com.mrl.pixiv.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.dokar.sonner.LocalToastBackground
import com.dokar.sonner.LocalToastBorderStroke
import com.dokar.sonner.LocalToastContentColor
import com.dokar.sonner.Toast
import com.dokar.sonner.ToastCloseButton
import com.dokar.sonner.ToastType
import com.dokar.sonner.ToasterDefaults
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlin.math.min
import kotlin.time.Duration

private const val DEFAULT_MAX_VISIBLE_TOASTS = 3
private const val TOAST_ENTER_DURATION_MS = 300
private const val TOAST_EXIT_DURATION_MS = 255
private val TOAST_ELEVATION = 12.dp
private val TOAST_OUTER_PADDING = 18.dp
private val TOAST_MAX_WIDTH = 380.dp
private val TOAST_STACK_STEP_Y = 10.dp

@Immutable
internal data class InWindowToastEntry(
    val toast: Toast,
    val dismissing: Boolean = false,
)

/**
 * 窗口内 Toast 状态控制器。
 *
 * 用于在 Android 端以普通 Compose 浮层替代 `compose-sonner` 的全屏 `Popup`，
 * 避免 `Popup` 销毁时 `PointerInteropFilter.onCancel()` 在 `Recomposer.applyChanges()` 期间
 * 重入调用宿主 `AndroidComposeView.dispatchTouchEvent(ACTION_CANCEL)` 引发布局/组合状态异常。
 */
@Stable
internal class InWindowToastController(
    private val coroutineScope: CoroutineScope,
    private val maxVisibleToasts: Int = DEFAULT_MAX_VISIBLE_TOASTS,
) {
    init {
        require(maxVisibleToasts > 0) { "maxVisibleToasts should be at least 1." }
    }

    private val _toasts = mutableStateListOf<InWindowToastEntry>()
    val toasts: List<InWindowToastEntry> = _toasts

    private val dismissJobs = mutableMapOf<Any, Job>()

    fun show(toast: Toast) {
        dismissJobs.remove(toast.id)?.cancel()

        val existingIndex = _toasts.indexOfFirst { it.toast.id == toast.id }
        if (existingIndex >= 0) {
            _toasts[existingIndex] = InWindowToastEntry(toast = toast, dismissing = false)
        } else {
            _toasts.add(InWindowToastEntry(toast = toast, dismissing = false))
        }
        trimOverflowActiveToasts(keepId = toast.id)
        scheduleAutoDismiss(toast)
    }

    fun dismiss(id: Any) {
        dismissJobs.remove(id)?.cancel()
        val index = _toasts.indexOfFirst { it.toast.id == id }
        if (index >= 0 && !_toasts[index].dismissing) {
            _toasts[index] = _toasts[index].copy(dismissing = true)
        }
    }

    fun dismissAll() {
        dismissJobs.values.forEach { it.cancel() }
        dismissJobs.clear()
        for (index in _toasts.indices) {
            if (!_toasts[index].dismissing) {
                _toasts[index] = _toasts[index].copy(dismissing = true)
            }
        }
    }

    fun markDismissed(id: Any) {
        val index = _toasts.indexOfFirst { it.toast.id == id }
        if (index >= 0 && _toasts[index].dismissing) {
            dismissJobs.remove(id)?.cancel()
            _toasts.removeAt(index)
        }
    }

    private fun trimOverflowActiveToasts(keepId: Any) {
        var activeCount = _toasts.count { !it.dismissing }
        if (activeCount <= maxVisibleToasts) return
        for (index in _toasts.indices) {
            if (activeCount <= maxVisibleToasts) break
            val entry = _toasts[index]
            if (!entry.dismissing && entry.toast.id != keepId) {
                dismissJobs.remove(entry.toast.id)?.cancel()
                _toasts[index] = entry.copy(dismissing = true)
                activeCount--
            }
        }
    }

    private fun scheduleAutoDismiss(toast: Toast) {
        val duration = toast.duration
        if (duration.isInfinite()) return
        if (duration <= Duration.ZERO) {
            dismiss(toast.id)
            return
        }
        dismissJobs[toast.id] = coroutineScope.launch {
            delay(duration)
            dismiss(toast.id)
        }
    }
}

@Composable
internal fun rememberInWindowToastController(
    coroutineScope: CoroutineScope = rememberCoroutineScope(),
    maxVisibleToasts: Int = DEFAULT_MAX_VISIBLE_TOASTS,
): InWindowToastController = remember(coroutineScope, maxVisibleToasts) {
    InWindowToastController(
        coroutineScope = coroutineScope,
        maxVisibleToasts = maxVisibleToasts,
    )
}

/**
 * 在当前窗口顶层渲染 Toast 堆叠浮层，不创建额外的 Android `Popup` 窗口，
 * 卡片外区域的触摸事件直接透传给下层页面，不会在消失时中断用户滚动或触发布局重入。
 */
@Composable
internal fun InWindowToastHost(
    controller: InWindowToastController,
    modifier: Modifier = Modifier,
    darkTheme: Boolean = isSystemInDarkTheme(),
    richColors: Boolean = true,
    showCloseButton: Boolean = true,
    maxVisibleToasts: Int = DEFAULT_MAX_VISIBLE_TOASTS,
    messageSlot: @Composable (Toast) -> Unit = { ToasterDefaults.messageSlot(it) },
) {
    val toasts = controller.toasts
    if (toasts.isEmpty()) return

    Box(
        modifier = modifier
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
            )
            .testTag("InWindowToastHost"),
        contentAlignment = Alignment.TopCenter,
    ) {
        toasts.forEachIndexed { index, entry ->
            // 仅统计当前项之后仍在展示的条数，保证最新一条始终处于最前层（0）。
            val layoutIndex = toasts.subList(index + 1, toasts.size).count { !it.dismissing }
            key(entry.toast.id) {
                InWindowToastCard(
                    entry = entry,
                    layoutIndex = layoutIndex,
                    maxVisibleToasts = maxVisibleToasts,
                    darkTheme = darkTheme,
                    richColors = richColors,
                    showCloseButton = showCloseButton,
                    onRequestDismiss = { controller.dismiss(entry.toast.id) },
                    onDismissed = { controller.markDismissed(entry.toast.id) },
                    messageSlot = messageSlot,
                )
            }
        }
    }
}

@Composable
private fun InWindowToastCard(
    entry: InWindowToastEntry,
    layoutIndex: Int,
    maxVisibleToasts: Int,
    darkTheme: Boolean,
    richColors: Boolean,
    showCloseButton: Boolean,
    onRequestDismiss: () -> Unit,
    onDismissed: () -> Unit,
    modifier: Modifier = Modifier,
    messageSlot: @Composable (Toast) -> Unit,
) {
    val toast = entry.toast
    val colors = remember(toast.type, richColors, darkTheme) {
        resolveToastPalette(
            type = if (richColors) toast.type else ToastType.Normal,
            darkTheme = darkTheme,
        )
    }
    val backgroundBrush = remember(colors.background) { SolidColor(colors.background) }
    val borderStroke = remember(colors.border) {
        BorderStroke(width = 0.8.dp, brush = SolidColor(colors.border))
    }
    val shadowColor = if (darkTheme) Color.Black else Color.Gray

    val visibleState = remember {
        MutableTransitionState(false).apply {
            targetState = !entry.dismissing
        }
    }
    var cardHeightPx by remember { mutableIntStateOf(0) }
    var dragY by remember { mutableFloatStateOf(0f) }

    val density = LocalDensity.current
    val stackStepPx = with(density) { TOAST_STACK_STEP_Y.toPx() }
    val scale by animateFloatAsState(
        targetValue = (1f - layoutIndex * 0.05f).coerceAtLeast(0.85f),
        animationSpec = tween(durationMillis = TOAST_EXIT_DURATION_MS),
    )
    val stackAlpha by animateFloatAsState(
        targetValue = if (layoutIndex < maxVisibleToasts) 1f else 0f,
        animationSpec = tween(durationMillis = TOAST_EXIT_DURATION_MS),
    )
    val stackTranslationY by animateFloatAsState(
        targetValue = layoutIndex.coerceAtMost(maxVisibleToasts) * stackStepPx,
        animationSpec = tween(durationMillis = TOAST_EXIT_DURATION_MS),
    )

    val currentOnDismissed by rememberUpdatedState(onDismissed)

    LaunchedEffect(entry.dismissing) {
        visibleState.targetState = !entry.dismissing
    }

    LaunchedEffect(visibleState) {
        snapshotFlow { visibleState.isIdle && !visibleState.targetState }
            .filter { it }
            .collect { currentOnDismissed() }
    }

    val draggableState = rememberDraggableState { delta ->
        // 顶部浮层支持向上滑动关闭，向下拖动保持回弹不越界。
        dragY = min(0f, dragY + delta)
    }

    AnimatedVisibility(
        visibleState = visibleState,
        enter = slideInVertically(tween(durationMillis = TOAST_ENTER_DURATION_MS)) { -it } +
            fadeIn(tween(durationMillis = TOAST_ENTER_DURATION_MS)),
        exit = slideOutVertically(tween(durationMillis = TOAST_EXIT_DURATION_MS)) { -it } +
            fadeOut(tween(durationMillis = TOAST_EXIT_DURATION_MS)),
        modifier = modifier
            .onSizeChanged { size ->
                if (cardHeightPx != size.height) {
                    cardHeightPx = size.height
                }
            }
            .graphicsLayer {
                alpha = stackAlpha
                transformOrigin = TransformOrigin(0.5f, 1f)
                scaleX = scale
                scaleY = scale
                translationY = stackTranslationY + dragY
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            .draggable(
                state = draggableState,
                orientation = Orientation.Vertical,
                onDragStarted = { dragY = 0f },
                onDragStopped = { velocity ->
                    if (isSwipedUpToDismiss(velocity = velocity, dragY = dragY, heightPx = cardHeightPx)) {
                        onRequestDismiss()
                    } else {
                        animate(
                            initialValue = dragY,
                            targetValue = 0f,
                            animationSpec = tween(durationMillis = TOAST_EXIT_DURATION_MS),
                        ) { value, _ ->
                            dragY = value
                        }
                    }
                },
            ),
    ) {
        CompositionLocalProvider(
            LocalToastBorderStroke provides borderStroke,
            LocalToastBackground provides backgroundBrush,
            LocalToastContentColor provides colors.content,
        ) {
            Box(modifier = Modifier.padding(TOAST_OUTER_PADDING)) {
                Row(
                    modifier = Modifier
                        .widthIn(max = TOAST_MAX_WIDTH)
                        .fillMaxWidth()
                        .shadow(
                            elevation = TOAST_ELEVATION,
                            shape = ToasterDefaults.Shape,
                            ambientColor = shadowColor,
                            spotColor = shadowColor,
                        )
                        .border(
                            width = borderStroke.width,
                            brush = borderStroke.brush,
                            shape = ToasterDefaults.Shape,
                        )
                        .background(
                            brush = backgroundBrush,
                            shape = ToasterDefaults.Shape,
                        )
                        .padding(PaddingValues(16.dp)),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f, fill = false),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ToasterDefaults.iconSlot(toast)
                        messageSlot(toast)
                    }
                    ToasterDefaults.actionSlot(toast)
                }

                if (showCloseButton) {
                    ToastCloseButton(onClick = onRequestDismiss)
                }
            }
        }
    }
}

private fun isSwipedUpToDismiss(velocity: Float, dragY: Float, heightPx: Int): Boolean {
    if (heightPx <= 0) return false
    val swipedDistance = -dragY
    val upwardVelocity = -velocity
    if (upwardVelocity > 600f && swipedDistance >= heightPx / 5f) return true
    if (upwardVelocity > 300f && swipedDistance >= heightPx / 3f) return true
    if (upwardVelocity > 100f && swipedDistance >= heightPx / 2f) return true
    return swipedDistance > heightPx * 0.8f
}

@Immutable
private data class InWindowToastPalette(
    val background: Color,
    val content: Color,
    val border: Color,
)

private fun resolveToastPalette(
    type: ToastType,
    darkTheme: Boolean,
): InWindowToastPalette = if (darkTheme) {
    when (type) {
        ToastType.Normal -> InWindowToastPalette(
            background = Color.Black,
            content = Color(0xFFFCFCFC),
            border = Color(0xFF333333),
        )

        ToastType.Success -> InWindowToastPalette(
            background = Color(0xFF001F0F),
            content = Color(0xFF59F3A6),
            border = Color(0xFF003D1C),
        )

        ToastType.Info -> InWindowToastPalette(
            background = Color(0xFF000D1F),
            content = Color(0xFF5896F3),
            border = Color(0xFF00113D),
        )

        ToastType.Warning -> InWindowToastPalette(
            background = Color(0xFF1D1F00),
            content = Color(0xFFF3CF58),
            border = Color(0xFF3D3D00),
        )

        ToastType.Error -> InWindowToastPalette(
            background = Color(0xFF2D0607),
            content = Color(0xFFFF9EA1),
            border = Color(0xFF4D0408),
        )
    }
} else {
    when (type) {
        ToastType.Normal -> InWindowToastPalette(
            background = Color.White,
            content = Color(0xFF171717),
            border = Color(0xFFEDEDED),
        )

        ToastType.Success -> InWindowToastPalette(
            background = Color(0xFFECFDF3),
            content = Color(0xFF008A2E),
            border = Color(0xFFD3FDE5),
        )

        ToastType.Info -> InWindowToastPalette(
            background = Color(0xFFF0F8FF),
            content = Color(0xFF0973DC),
            border = Color(0xFFD3E0FD),
        )

        ToastType.Warning -> InWindowToastPalette(
            background = Color(0xFFFFFCF0),
            content = Color(0xFFDC7609),
            border = Color(0xFFFDF5D3),
        )

        ToastType.Error -> InWindowToastPalette(
            background = Color(0xFFFFF0F0),
            content = Color(0xFFE60000),
            border = Color(0xFFFFE0E1),
        )
    }
}
