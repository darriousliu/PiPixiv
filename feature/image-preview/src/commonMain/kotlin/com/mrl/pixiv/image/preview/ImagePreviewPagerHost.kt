package com.mrl.pixiv.image.preview

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.isBackPressed
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isForwardPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.github.panpf.zoomimage.CoilZoomState
import com.github.panpf.zoomimage.compose.zoom.ZoomableState
import com.github.panpf.zoomimage.compose.zoom.platformDefaultReverseMouseWheelScale
import com.github.panpf.zoomimage.rememberCoilZoomState
import com.github.panpf.zoomimage.zoom.GestureType
import com.mrl.pixiv.common.compose.listener.KeyEventListener
import com.mrl.pixiv.common.compose.listener.hasNoCommandModifiers
import com.mrl.pixiv.common.compose.listener.isPrimaryModifierOnly
import com.mrl.pixiv.common.data.setting.BrowsingSettings
import com.mrl.pixiv.common.data.setting.FullscreenClickPagingMode
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.isDesktop
import com.mrl.pixiv.common.util.platform
import com.mrl.pixiv.strings.fullscreen_next_image
import com.mrl.pixiv.strings.fullscreen_previous_image
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.time.TimeSource

internal const val IMAGE_PREVIEW_PAGER_HOST_TAG = "image_preview_pager_host"
internal const val IMAGE_PREVIEW_PREV_BUTTON_TAG = "image_preview_prev_button"
internal const val IMAGE_PREVIEW_NEXT_BUTTON_TAG = "image_preview_next_button"

private const val EDGE_TAP_FRACTION = 0.25f
private const val ZOOMED_THRESHOLD = 1.02f
private const val WHEEL_PAGE_THRESHOLD = 0.5f
private const val WHEEL_ACCUMULATOR_RESET_MS = 300L
internal const val DEFAULT_WHEEL_PAGE_THROTTLE_MS = 180L
private const val DESKTOP_ARROWS_AUTO_HIDE_MS = 2500L

/** 判断当前图片是否处于放大态（预留 2% 浮点容差）。 */
internal fun ZoomableState.isImageZoomed(): Boolean =
    userTransform.scaleX > ZOOMED_THRESHOLD ||
        (minScale > 0f && transform.scaleX > minScale * ZOOMED_THRESHOLD)

/** 判断滚轮缩放修饰键：支持 Windows/Linux/macOS 的 `Ctrl + 滚轮` 以及 macOS 的 `Cmd + 滚轮`。 */
private fun PointerKeyboardModifiers.isWheelZoomModifier(): Boolean =
    isPrimaryModifierOnly() ||
        (isCtrlPressed && !isMetaPressed && !isAltPressed && !isShiftPressed)

/**
 * 全屏图片预览统一翻页与缩放宿主：
 * - 统一托管普通预览与漫画预览的 `HorizontalPager`、每页 `CoilZoomState` 生命周期与离屏复位；
 * - 桌面端支持左右翻页按钮（移动端不渲染）、鼠标无修饰键滚轮翻页（单/多图一致）、`Ctrl/Cmd + 滚轮` 与触控板双指捏合（`ScaleChange`）缩放、
 *   触控板双指左右滑动原生翻页、鼠标左右键与侧键翻页，以及精简键盘翻页（`←`/`→`）；
 * - 三端均支持 `EDGE_TAP` 边缘点击翻页与顶栏显隐切换。
 */
@Composable
internal fun ImagePreviewPagerHost(
    pagerState: PagerState,
    pageCount: Int,
    browsingSettings: BrowsingSettings,
    isOverlayOpen: Boolean,
    onToggleControls: () -> Unit,
    modifier: Modifier = Modifier,
    isDesktop: Boolean = platform.isDesktop(),
    wheelThrottleMs: Long = DEFAULT_WHEEL_PAGE_THROTTLE_MS,
    clockMillis: (() -> Long)? = null,
    pageKey: ((Int) -> Any)? = null,
    pageContent: @Composable (
        page: Int,
        zoomState: CoilZoomState,
        onCanvasTap: (Offset) -> Unit,
    ) -> Unit,
) {
    val coroutineScope = rememberCoroutineScope()
    val effectiveClockMillis = remember(clockMillis) { clockMillis ?: defaultMonotonicClockMillis() }
    val pageZoomStates = remember { mutableMapOf<Int, CoilZoomState>() }
    var canvasWidthPx by remember { mutableIntStateOf(0) }
    var activeScrollJob by remember { mutableStateOf<Job?>(null) }
    var pendingTargetPage by remember { mutableIntStateOf(pagerState.currentPage) }

    LaunchedEffect(pagerState.settledPage) {
        if (activeScrollJob?.isActive != true) {
            pendingTargetPage = pagerState.settledPage
        }
        pageZoomStates.forEach { (page, state) ->
            if (page != pagerState.settledPage && state.zoomable.isImageZoomed()) {
                state.zoomable.reset()
            }
        }
    }

    val latestPageCount by rememberUpdatedState(pageCount)
    val latestOverlayOpen by rememberUpdatedState(isOverlayOpen)
    val latestSettings by rememberUpdatedState(browsingSettings)
    val latestIsDesktop by rememberUpdatedState(isDesktop)
    val latestOnToggleControls by rememberUpdatedState(onToggleControls)
    val latestWheelThrottleMs by rememberUpdatedState(wheelThrottleMs)
    val latestClockMillis by rememberUpdatedState(effectiveClockMillis)

    fun moveTo(targetPage: Int): Boolean {
        val count = latestPageCount
        if (count <= 1) return false
        val clamped = targetPage.coerceIn(0, count - 1)
        val basePage = if (activeScrollJob?.isActive == true) pendingTargetPage else pagerState.currentPage
        if (clamped == basePage && !pagerState.isScrollInProgress) return false
        pendingTargetPage = clamped
        activeScrollJob?.cancel()
        activeScrollJob = coroutineScope.launch {
            pagerState.animateScrollToPage(clamped)
        }
        return true
    }

    fun moveBy(delta: Int): Boolean {
        val basePage = if (activeScrollJob?.isActive == true) pendingTargetPage else pagerState.currentPage
        return moveTo(basePage + delta)
    }

    fun currentZoomable(): ZoomableState? = pageZoomStates[pagerState.currentPage]?.zoomable

    // 桌面端固定鼠标无修饰键滚轮翻页（单/多图一致），缩放统一走 Ctrl/Cmd + 滚轮与触控板捏合。
    val disableDefaultWheelScale = isDesktop

    fun handleCanvasTap(tapOffset: Offset) {
        if (latestOverlayOpen) return
        val mode = if (
            !latestIsDesktop &&
            latestSettings.fullscreenClickPagingMode == FullscreenClickPagingMode.MOUSE_BUTTONS
        ) {
            FullscreenClickPagingMode.OFF
        } else {
            latestSettings.fullscreenClickPagingMode
        }
        val isZoomed = currentZoomable()?.isImageZoomed() == true
        when (mode) {
            FullscreenClickPagingMode.OFF -> latestOnToggleControls()

            FullscreenClickPagingMode.EDGE_TAP -> {
                val width = canvasWidthPx.toFloat()
                if (width > 0f && latestPageCount > 1 && !isZoomed) {
                    when {
                        tapOffset.x < width * EDGE_TAP_FRACTION -> moveBy(-1)
                        tapOffset.x > width * (1f - EDGE_TAP_FRACTION) -> moveBy(+1)
                        else -> latestOnToggleControls()
                    }
                } else {
                    latestOnToggleControls()
                }
            }

            FullscreenClickPagingMode.MOUSE_BUTTONS -> {
                if (!isZoomed) {
                    moveBy(+1)
                }
            }
        }
    }

    // 全屏键盘快捷键仅保留最常用的无修饰键左右方向键翻页（退出由全局 Esc 负责）。
    KeyEventListener { event ->
        if (latestOverlayOpen || event.type != KeyEventType.KeyDown) return@KeyEventListener
        if (!event.hasNoCommandModifiers()) return@KeyEventListener
        when (event.key) {
            Key.DirectionLeft -> moveBy(-1)
            Key.DirectionRight -> moveBy(+1)
        }
    }

    // 桌面端悬停显示左右箭头，指针静止后柔和淡出，悬停在按钮上时保持常亮。
    var pointerActivityVersion by remember { mutableIntStateOf(0) }
    var arrowsVisibleByPointer by remember { mutableStateOf(true) }
    val leftArrowInteractionSource = remember { MutableInteractionSource() }
    val rightArrowInteractionSource = remember { MutableInteractionSource() }
    val isLeftArrowHovered by leftArrowInteractionSource.collectIsHoveredAsState()
    val isRightArrowHovered by rightArrowInteractionSource.collectIsHoveredAsState()

    LaunchedEffect(isDesktop, pointerActivityVersion, isOverlayOpen) {
        if (!isDesktop || isOverlayOpen) {
            arrowsVisibleByPointer = true
            return@LaunchedEffect
        }
        delay(DESKTOP_ARROWS_AUTO_HIDE_MS)
        arrowsVisibleByPointer = false
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag(IMAGE_PREVIEW_PAGER_HOST_TAG)
            .onSizeChanged { canvasWidthPx = it.width }
            .pointerInput(isDesktop) {
                if (!isDesktop) return@pointerInput
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Move || event.type == PointerEventType.Enter) {
                            arrowsVisibleByPointer = true
                            pointerActivityVersion++
                        }
                    }
                }
            },
    ) {
        // 画布指针事件挂在 HorizontalPager 容器上，位于左右箭头与顶栏之下，避免按钮点击误触发画布翻页。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(isDesktop) {
                    if (!isDesktop) return@pointerInput
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (
                                !latestOverlayOpen &&
                                event.type == PointerEventType.Scroll &&
                                event.keyboardModifiers.isShiftPressed
                            ) {
                                // macOS 会将 Shift + 纵向滚轮转为横向 Scroll，在 Initial 阶段拦截以免穿透到 HorizontalPager 误翻页；触控板 PanMove 不受影响。
                                event.changes.forEach { it.consume() }
                            }
                        }
                    }
                }
                .pointerInput(isDesktop) {
                    if (!isDesktop) return@pointerInput
                    var pointerPosition = Offset.Zero
                    var secondaryPressPosition: Offset? = null
                    var wheelAccumulator = 0f
                    var lastWheelSampleAtMs = 0L
                    var lastWheelPageAtMs = Long.MIN_VALUE / 2

                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val firstChange = event.changes.firstOrNull()
                            if (firstChange != null) {
                                pointerPosition = firstChange.position
                            }
                            if (latestOverlayOpen) {
                                secondaryPressPosition = null
                                continue
                            }

                            when (event.type) {
                                // 触控板双指捏合（macOS/Windows/Linux）以及 Windows/Linux 的 Ctrl+滚轮在 Tao 下均分发为 ScaleChange。
                                PointerEventType.ScaleChange -> {
                                    val zoomable = currentZoomable() ?: continue
                                    var scaleDelta = 1f
                                    event.changes.forEach { change ->
                                        scaleDelta *= change.scaleFactor
                                        change.historical.forEach { sample ->
                                            scaleDelta *= sample.scaleFactor
                                        }
                                    }
                                    if (!scaleDelta.isFinite() || scaleDelta <= 0f || scaleDelta == 1f) continue
                                    val focusPosition = pointerPosition
                                    event.changes.forEach { it.consume() }
                                    coroutineScope.launch {
                                        val contentPoint = zoomable.touchPointToContentPointF(focusPosition)
                                        zoomable.scale(
                                            targetScale = zoomable.transform.scaleX * scaleDelta,
                                            animated = false,
                                            centroidContentPointF = contentPoint,
                                        )
                                    }
                                }

                                // 鼠标滚轮：无修饰键翻页（排除 Shift 等修饰键），Ctrl/Cmd + 滚轮缩放；不拦截触控板 PanMove 以保留双指左右滑翻页。
                                PointerEventType.Scroll -> {
                                    val scrollDeltaY = event.changes.fold(0f) { acc, change ->
                                        acc + change.scrollDelta.y
                                    }
                                    if (scrollDeltaY == 0f) continue
                                    val mods = event.keyboardModifiers
                                    if (mods.isWheelZoomModifier()) {
                                        val zoomable = currentZoomable() ?: continue
                                        val platformReverse = if (platformDefaultReverseMouseWheelScale()) -1f else 1f
                                        val reverse = if (zoomable.reverseMouseWheelScale) -1f else 1f
                                        val focusPosition = pointerPosition
                                        event.changes.forEach { it.consume() }
                                        coroutineScope.launch {
                                            val targetScale = zoomable.mouseWheelScaleCalculator.calculateScale(
                                                currentScale = zoomable.transform.scaleX,
                                                scrollDelta = scrollDeltaY * platformReverse * reverse,
                                            )
                                            val contentPoint = zoomable.touchPointToContentPointF(focusPosition)
                                            zoomable.scale(
                                                targetScale = targetScale,
                                                animated = false,
                                                centroidContentPointF = contentPoint,
                                            )
                                        }
                                    } else if (mods.hasNoCommandModifiers()) {
                                        event.changes.forEach { it.consume() }
                                        val nowMs = latestClockMillis()
                                        if (
                                            nowMs - lastWheelSampleAtMs > WHEEL_ACCUMULATOR_RESET_MS ||
                                            (wheelAccumulator != 0f && wheelAccumulator * scrollDeltaY < 0f)
                                        ) {
                                            wheelAccumulator = 0f
                                        }
                                        lastWheelSampleAtMs = nowMs
                                        wheelAccumulator += scrollDeltaY
                                        if (
                                            abs(wheelAccumulator) >= WHEEL_PAGE_THRESHOLD &&
                                            nowMs - lastWheelPageAtMs >= latestWheelThrottleMs
                                        ) {
                                            val delta = if (wheelAccumulator > 0f) 1 else -1
                                            wheelAccumulator = 0f
                                            lastWheelPageAtMs = nowMs
                                            moveBy(delta)
                                        }
                                    }
                                }

                                PointerEventType.Press -> {
                                    when {
                                        event.buttons.isBackPressed -> {
                                            event.changes.forEach { it.consume() }
                                            moveBy(-1)
                                        }

                                        event.buttons.isForwardPressed -> {
                                            event.changes.forEach { it.consume() }
                                            moveBy(+1)
                                        }

                                        latestSettings.fullscreenClickPagingMode == FullscreenClickPagingMode.MOUSE_BUTTONS &&
                                            event.buttons.isSecondaryPressed -> {
                                            secondaryPressPosition = firstChange?.position
                                            event.changes.forEach { it.consume() }
                                        }
                                    }
                                }

                                PointerEventType.Move -> {
                                    val pressPos = secondaryPressPosition
                                    if (pressPos != null && firstChange != null) {
                                        if ((firstChange.position - pressPos).getDistance() > viewConfiguration.touchSlop) {
                                            secondaryPressPosition = null
                                        }
                                    }
                                }

                                PointerEventType.Release -> {
                                    val pressPos = secondaryPressPosition
                                    if (pressPos != null && !event.buttons.isSecondaryPressed) {
                                        secondaryPressPosition = null
                                        val releasePos = firstChange?.position ?: pressPos
                                        if ((releasePos - pressPos).getDistance() <= viewConfiguration.touchSlop) {
                                            event.changes.forEach { it.consume() }
                                            moveBy(-1)
                                        }
                                    }
                                }

                                PointerEventType.Exit -> {
                                    secondaryPressPosition = null
                                }
                            }
                        }
                    }
                },
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                key = pageKey,
            ) { page ->
                val zoomState = rememberCoilZoomState()
                DisposableEffect(page, zoomState) {
                    pageZoomStates[page] = zoomState
                    onDispose {
                        if (pageZoomStates[page] === zoomState) {
                            pageZoomStates.remove(page)
                        }
                    }
                }
                LaunchedEffect(zoomState, disableDefaultWheelScale) {
                    zoomState.zoomable.setDisabledGestureTypes(
                        if (disableDefaultWheelScale) GestureType.MOUSE_WHEEL_SCALE else 0,
                    )
                }
                pageContent(page, zoomState, ::handleCanvasTap)
            }
        }

        // 左右翻页箭头按钮仅在桌面端多图且开启配置时显示，按物理左右定位，不随 RTL 镜像反转。
        if (isDesktop && pageCount > 1 && browsingSettings.fullscreenShowArrowButtons) {
            val showArrows = (arrowsVisibleByPointer || isLeftArrowHovered || isRightArrowHovered) &&
                !isOverlayOpen
            val arrowColors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            AnimatedVisibility(
                visible = showArrows && pagerState.currentPage > 0,
                modifier = Modifier
                    .align(AbsoluteAlignment.CenterLeft)
                    .padding(horizontal = 16.dp),
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                FilledTonalIconButton(
                    onClick = { moveBy(-1) },
                    modifier = Modifier
                        .size(48.dp)
                        .hoverable(interactionSource = leftArrowInteractionSource)
                        .testTag(IMAGE_PREVIEW_PREV_BUTTON_TAG),
                    shape = CircleShape,
                    colors = arrowColors,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronLeft,
                        contentDescription = stringResource(RStrings.fullscreen_previous_image),
                    )
                }
            }

            AnimatedVisibility(
                visible = showArrows && pagerState.currentPage < pageCount - 1,
                modifier = Modifier
                    .align(AbsoluteAlignment.CenterRight)
                    .padding(horizontal = 16.dp),
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                FilledTonalIconButton(
                    onClick = { moveBy(+1) },
                    modifier = Modifier
                        .size(48.dp)
                        .hoverable(interactionSource = rightArrowInteractionSource)
                        .testTag(IMAGE_PREVIEW_NEXT_BUTTON_TAG),
                    shape = CircleShape,
                    colors = arrowColors,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = stringResource(RStrings.fullscreen_next_image),
                    )
                }
            }
        }
    }
}

private fun defaultMonotonicClockMillis(): () -> Long {
    val startMark = TimeSource.Monotonic.markNow()
    return { startMark.elapsedNow().inWholeMilliseconds }
}
