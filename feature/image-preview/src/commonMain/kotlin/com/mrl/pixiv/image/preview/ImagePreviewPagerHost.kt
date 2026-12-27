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
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEvent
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
import kotlinx.coroutines.CoroutineScope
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
    val controller = rememberImagePreviewPagerController(
        pagerState = pagerState,
        pageCount = pageCount,
        browsingSettings = browsingSettings,
        isOverlayOpen = isOverlayOpen,
        onToggleControls = onToggleControls,
        isDesktop = isDesktop,
        wheelThrottleMs = wheelThrottleMs,
        clockMillis = clockMillis,
    )
    val pointerActivityVersion = remember { mutableIntStateOf(0) }

    ImagePreviewKeyboardPagingEffect(controller = controller)

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag(IMAGE_PREVIEW_PAGER_HOST_TAG)
            .onSizeChanged { controller.canvasWidthPx = it.width }
            .desktopPointerActivityTracker(
                isDesktop = isDesktop,
                onPointerActivity = { pointerActivityVersion.intValue++ },
            ),
    ) {
        // 画布指针事件挂在 HorizontalPager 容器上，位于左右箭头与顶栏之下，避免按钮点击误触发画布翻页。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .desktopPreviewCanvasPointerInput(
                    isDesktop = isDesktop,
                    controller = controller,
                ),
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                key = pageKey,
            ) { page ->
                ImagePreviewPagerPage(
                    page = page,
                    disableDefaultWheelScale = isDesktop,
                    controller = controller,
                    pageContent = pageContent,
                )
            }
        }

        // 左右翻页箭头按钮仅在桌面端多图且开启配置时显示，按物理左右定位，不随 RTL 镜像反转。
        if (isDesktop && pageCount > 1 && browsingSettings.fullscreenShowArrowButtons) {
            ImagePreviewDesktopArrowsOverlay(
                pagerState = pagerState,
                pageCount = pageCount,
                isOverlayOpen = isOverlayOpen,
                pointerActivityVersionProvider = { pointerActivityVersion.intValue },
                onMoveBy = controller::moveBy,
            )
        }
    }
}

/** 托管单页 `CoilZoomState` 生命周期与桌面端默认滚轮缩放禁用配置。 */
@Composable
private fun ImagePreviewPagerPage(
    page: Int,
    disableDefaultWheelScale: Boolean,
    controller: ImagePreviewPagerController,
    pageContent: @Composable (
        page: Int,
        zoomState: CoilZoomState,
        onCanvasTap: (Offset) -> Unit,
    ) -> Unit,
) {
    val zoomState = rememberCoilZoomState()
    DisposableEffect(page, zoomState) {
        controller.registerZoomState(page, zoomState)
        onDispose {
            controller.unregisterZoomState(page, zoomState)
        }
    }
    LaunchedEffect(zoomState, disableDefaultWheelScale) {
        zoomState.zoomable.setDisabledGestureTypes(
            if (disableDefaultWheelScale) GestureType.MOUSE_WHEEL_SCALE else 0,
        )
    }
    pageContent(page, zoomState, controller::handleCanvasTap)
}

/** 全屏键盘快捷键监听：仅保留最常用的无修饰键左右方向键翻页（退出由全局 Esc 负责）。 */
@Composable
private fun ImagePreviewKeyboardPagingEffect(controller: ImagePreviewPagerController) {
    KeyEventListener { event ->
        if (controller.isOverlayOpen || event.type != KeyEventType.KeyDown) return@KeyEventListener
        if (!event.hasNoCommandModifiers()) return@KeyEventListener
        when (event.key) {
            Key.DirectionLeft -> controller.moveBy(-1)
            Key.DirectionRight -> controller.moveBy(+1)
        }
    }
}

/** 桌面端全屏左右翻页箭头浮层：独立维护悬停态与自动淡出定时器，避免指针移动触发外层 Pager 重组。 */
@Composable
private fun ImagePreviewDesktopArrowsOverlay(
    pagerState: PagerState,
    pageCount: Int,
    isOverlayOpen: Boolean,
    pointerActivityVersionProvider: () -> Int,
    onMoveBy: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pointerActivityVersion = pointerActivityVersionProvider()
    var arrowsVisibleByPointer by remember { mutableStateOf(true) }
    val leftArrowInteractionSource = remember { MutableInteractionSource() }
    val rightArrowInteractionSource = remember { MutableInteractionSource() }
    val isLeftArrowHovered by leftArrowInteractionSource.collectIsHoveredAsState()
    val isRightArrowHovered by rightArrowInteractionSource.collectIsHoveredAsState()

    LaunchedEffect(pointerActivityVersion, isOverlayOpen) {
        arrowsVisibleByPointer = true
        if (isOverlayOpen) return@LaunchedEffect
        delay(DESKTOP_ARROWS_AUTO_HIDE_MS)
        arrowsVisibleByPointer = false
    }

    val showArrows = (arrowsVisibleByPointer || isLeftArrowHovered || isRightArrowHovered) &&
        !isOverlayOpen
    val arrowColors = IconButtonDefaults.filledTonalIconButtonColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Box(modifier = modifier.fillMaxSize()) {
        ImagePreviewArrowButton(
            visible = showArrows && pagerState.currentPage > 0,
            icon = Icons.Rounded.ChevronLeft,
            contentDescription = stringResource(RStrings.fullscreen_previous_image),
            testTag = IMAGE_PREVIEW_PREV_BUTTON_TAG,
            interactionSource = leftArrowInteractionSource,
            colors = arrowColors,
            onClick = { onMoveBy(-1) },
            modifier = Modifier
                .align(AbsoluteAlignment.CenterLeft)
                .padding(horizontal = 16.dp),
        )

        ImagePreviewArrowButton(
            visible = showArrows && pagerState.currentPage < pageCount - 1,
            icon = Icons.Rounded.ChevronRight,
            contentDescription = stringResource(RStrings.fullscreen_next_image),
            testTag = IMAGE_PREVIEW_NEXT_BUTTON_TAG,
            interactionSource = rightArrowInteractionSource,
            colors = arrowColors,
            onClick = { onMoveBy(+1) },
            modifier = Modifier
                .align(AbsoluteAlignment.CenterRight)
                .padding(horizontal = 16.dp),
        )
    }
}

/** 单个全屏翻页箭头按钮。 */
@Composable
private fun ImagePreviewArrowButton(
    visible: Boolean,
    icon: ImageVector,
    contentDescription: String,
    testTag: String,
    interactionSource: MutableInteractionSource,
    colors: IconButtonColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        FilledTonalIconButton(
            onClick = onClick,
            modifier = Modifier
                .size(48.dp)
                .hoverable(interactionSource = interactionSource)
                .testTag(testTag),
            shape = CircleShape,
            colors = colors,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
            )
        }
    }
}

/** 创建并同步 [ImagePreviewPagerController]，同时在切页稳定后自动重置离屏页缩放态。 */
@Composable
private fun rememberImagePreviewPagerController(
    pagerState: PagerState,
    pageCount: Int,
    browsingSettings: BrowsingSettings,
    isOverlayOpen: Boolean,
    onToggleControls: () -> Unit,
    isDesktop: Boolean,
    wheelThrottleMs: Long,
    clockMillis: (() -> Long)?,
): ImagePreviewPagerController {
    val coroutineScope = rememberCoroutineScope()
    val effectiveClockMillis = remember(clockMillis) { clockMillis ?: defaultMonotonicClockMillis() }
    val controller = remember(pagerState, coroutineScope) {
        ImagePreviewPagerController(
            pagerState = pagerState,
            coroutineScope = coroutineScope,
        )
    }
    controller.pageCount = pageCount
    controller.browsingSettings = browsingSettings
    controller.isOverlayOpen = isOverlayOpen
    controller.onToggleControls = onToggleControls
    controller.isDesktop = isDesktop
    controller.wheelThrottleMs = wheelThrottleMs
    controller.clockMillis = effectiveClockMillis

    LaunchedEffect(pagerState.settledPage, controller) {
        controller.onSettledPageChanged(pagerState.settledPage)
    }
    return controller
}

/** 全屏预览翻页与缩放状态控制器：集中管理页内缩放注册表、翻页协程、点击判定与滚轮/捏合缩放逻辑。 */
@Stable
private class ImagePreviewPagerController(
    private val pagerState: PagerState,
    private val coroutineScope: CoroutineScope,
) {
    private val pageZoomStates = mutableMapOf<Int, CoilZoomState>()
    private var activeScrollJob: Job? = null
    private var pendingTargetPage: Int = pagerState.currentPage

    var pageCount: Int = 0
    var browsingSettings: BrowsingSettings = BrowsingSettings()
    var isOverlayOpen: Boolean = false
    var onToggleControls: () -> Unit = {}
    var isDesktop: Boolean = false
    var wheelThrottleMs: Long = DEFAULT_WHEEL_PAGE_THROTTLE_MS
    var clockMillis: () -> Long = defaultMonotonicClockMillis()
    var canvasWidthPx: Int = 0

    fun registerZoomState(page: Int, zoomState: CoilZoomState) {
        pageZoomStates[page] = zoomState
    }

    fun unregisterZoomState(page: Int, zoomState: CoilZoomState) {
        if (pageZoomStates[page] === zoomState) {
            pageZoomStates.remove(page)
        }
    }

    fun onSettledPageChanged(settledPage: Int) {
        if (activeScrollJob?.isActive != true) {
            pendingTargetPage = settledPage
        }
        pageZoomStates.forEach { (page, state) ->
            if (page != settledPage && state.zoomable.isImageZoomed()) {
                state.zoomable.reset()
            }
        }
    }

    fun moveTo(targetPage: Int) {
        if (pageCount <= 1) return
        val clamped = targetPage.coerceIn(0, pageCount - 1)
        val basePage = if (activeScrollJob?.isActive == true) pendingTargetPage else pagerState.currentPage
        if (clamped == basePage && !pagerState.isScrollInProgress) return
        pendingTargetPage = clamped
        activeScrollJob?.cancel()
        activeScrollJob = coroutineScope.launch {
            pagerState.animateScrollToPage(clamped)
        }
    }

    fun moveBy(delta: Int) {
        val basePage = if (activeScrollJob?.isActive == true) pendingTargetPage else pagerState.currentPage
        moveTo(basePage + delta)
    }

    fun currentZoomable(): ZoomableState? = pageZoomStates[pagerState.currentPage]?.zoomable

    fun scaleCurrentByFactor(scaleDelta: Float, focusPosition: Offset) {
        val zoomable = currentZoomable() ?: return
        coroutineScope.launch {
            val contentPoint = zoomable.touchPointToContentPointF(focusPosition)
            zoomable.scale(
                targetScale = zoomable.transform.scaleX * scaleDelta,
                animated = false,
                centroidContentPointF = contentPoint,
            )
        }
    }

    fun scaleCurrentByWheelDelta(scrollDeltaY: Float, focusPosition: Offset) {
        val zoomable = currentZoomable() ?: return
        val platformReverse = if (platformDefaultReverseMouseWheelScale()) -1f else 1f
        val reverse = if (zoomable.reverseMouseWheelScale) -1f else 1f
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
    }

    fun handleCanvasTap(tapOffset: Offset) {
        if (isOverlayOpen) return
        val mode = if (
            !isDesktop &&
            browsingSettings.fullscreenClickPagingMode == FullscreenClickPagingMode.MOUSE_BUTTONS
        ) {
            FullscreenClickPagingMode.OFF
        } else {
            browsingSettings.fullscreenClickPagingMode
        }
        val isZoomed = currentZoomable()?.isImageZoomed() == true
        when (mode) {
            FullscreenClickPagingMode.OFF -> onToggleControls()

            FullscreenClickPagingMode.EDGE_TAP -> {
                val width = canvasWidthPx.toFloat()
                if (width > 0f && pageCount > 1 && !isZoomed) {
                    when {
                        tapOffset.x < width * EDGE_TAP_FRACTION -> moveBy(-1)
                        tapOffset.x > width * (1f - EDGE_TAP_FRACTION) -> moveBy(+1)
                        else -> onToggleControls()
                    }
                } else {
                    onToggleControls()
                }
            }

            FullscreenClickPagingMode.MOUSE_BUTTONS -> {
                if (!isZoomed) {
                    moveBy(+1)
                }
            }
        }
    }
}

/** 桌面端全屏滚轮累计翻页与右键单击判定的纯状态容器。 */
private class DesktopCanvasPointerState {
    var pointerPosition: Offset = Offset.Zero
    var secondaryPressPosition: Offset? = null
    private var wheelAccumulator: Float = 0f
    private var lastWheelSampleAtMs: Long = 0L
    private var lastWheelPageAtMs: Long = Long.MIN_VALUE / 2

    fun resetSecondaryPress() {
        secondaryPressPosition = null
    }

    fun consumeWheelStep(scrollDeltaY: Float, nowMs: Long, throttleMs: Long): Int? {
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
            nowMs - lastWheelPageAtMs >= throttleMs
        ) {
            val delta = if (wheelAccumulator > 0f) 1 else -1
            wheelAccumulator = 0f
            lastWheelPageAtMs = nowMs
            return delta
        }
        return null
    }
}

/** 监听桌面端指针移动与进入事件，用于唤醒左右翻页箭头。 */
private fun Modifier.desktopPointerActivityTracker(
    isDesktop: Boolean,
    onPointerActivity: () -> Unit,
): Modifier = pointerInput(isDesktop) {
    if (!isDesktop) return@pointerInput
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.type == PointerEventType.Move || event.type == PointerEventType.Enter) {
                onPointerActivity()
            }
        }
    }
}

/**
 * 桌面端全屏画布指针交互：
 * - `Initial` 阶段拦截带 `Shift` 修饰键的 `Scroll` 事件，阻止 macOS 将 `Shift + 纵向滚轮` 转为横向滚动后穿透至 `HorizontalPager`；
 * - `Main` 阶段处理触控板捏合与 Windows/Linux `Ctrl + 滚轮`（`ScaleChange`）、鼠标无修饰键滚轮翻页与 `Ctrl/Cmd + 滚轮` 缩放、
 *   以及鼠标侧键与右键翻页；不拦截触控板 `PanMove`，保留 `HorizontalPager` 原生双指左右滑翻页。
 */
private fun Modifier.desktopPreviewCanvasPointerInput(
    isDesktop: Boolean,
    controller: ImagePreviewPagerController,
): Modifier = this
    .pointerInput(isDesktop, controller) {
        if (!isDesktop) return@pointerInput
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (
                    !controller.isOverlayOpen &&
                    event.type == PointerEventType.Scroll &&
                    event.keyboardModifiers.isShiftPressed
                ) {
                    event.changes.forEach { it.consume() }
                }
            }
        }
    }
    .pointerInput(isDesktop, controller) {
        if (!isDesktop) return@pointerInput
        val state = DesktopCanvasPointerState()
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                val firstChange = event.changes.firstOrNull()
                if (firstChange != null) {
                    state.pointerPosition = firstChange.position
                }
                if (controller.isOverlayOpen) {
                    state.resetSecondaryPress()
                    continue
                }
                handleDesktopCanvasPointerEvent(
                    event = event,
                    state = state,
                    controller = controller,
                    touchSlop = viewConfiguration.touchSlop,
                )
            }
        }
    }

private fun handleDesktopCanvasPointerEvent(
    event: PointerEvent,
    state: DesktopCanvasPointerState,
    controller: ImagePreviewPagerController,
    touchSlop: Float,
) {
    when (event.type) {
        PointerEventType.ScaleChange -> handleScaleChangeEvent(event, state, controller)
        PointerEventType.Scroll -> handleScrollEvent(event, state, controller)
        PointerEventType.Press -> handlePressEvent(event, state, controller)
        PointerEventType.Move -> handleMoveEvent(event, state, touchSlop)
        PointerEventType.Release -> handleReleaseEvent(event, state, controller, touchSlop)
        PointerEventType.Exit -> state.resetSecondaryPress()
    }
}

private fun handleScaleChangeEvent(
    event: PointerEvent,
    state: DesktopCanvasPointerState,
    controller: ImagePreviewPagerController,
) {
    var scaleDelta = 1f
    event.changes.forEach { change ->
        scaleDelta *= change.scaleFactor
        change.historical.forEach { sample ->
            scaleDelta *= sample.scaleFactor
        }
    }
    if (!scaleDelta.isFinite() || scaleDelta <= 0f || scaleDelta == 1f) return
    event.changes.forEach { it.consume() }
    controller.scaleCurrentByFactor(scaleDelta = scaleDelta, focusPosition = state.pointerPosition)
}

private fun handleScrollEvent(
    event: PointerEvent,
    state: DesktopCanvasPointerState,
    controller: ImagePreviewPagerController,
) {
    val scrollDeltaY = event.changes.fold(0f) { acc, change ->
        acc + change.scrollDelta.y
    }
    if (scrollDeltaY == 0f) return
    val mods = event.keyboardModifiers
    if (mods.isWheelZoomModifier()) {
        event.changes.forEach { it.consume() }
        controller.scaleCurrentByWheelDelta(
            scrollDeltaY = scrollDeltaY,
            focusPosition = state.pointerPosition,
        )
    } else if (mods.hasNoCommandModifiers()) {
        event.changes.forEach { it.consume() }
        val delta = state.consumeWheelStep(
            scrollDeltaY = scrollDeltaY,
            nowMs = controller.clockMillis(),
            throttleMs = controller.wheelThrottleMs,
        )
        if (delta != null) {
            controller.moveBy(delta)
        }
    }
}

private fun handlePressEvent(
    event: PointerEvent,
    state: DesktopCanvasPointerState,
    controller: ImagePreviewPagerController,
) {
    when {
        event.buttons.isBackPressed -> {
            event.changes.forEach { it.consume() }
            controller.moveBy(-1)
        }

        event.buttons.isForwardPressed -> {
            event.changes.forEach { it.consume() }
            controller.moveBy(+1)
        }

        controller.browsingSettings.fullscreenClickPagingMode == FullscreenClickPagingMode.MOUSE_BUTTONS &&
            event.buttons.isSecondaryPressed -> {
            state.secondaryPressPosition = event.changes.firstOrNull()?.position
            event.changes.forEach { it.consume() }
        }
    }
}

private fun handleMoveEvent(
    event: PointerEvent,
    state: DesktopCanvasPointerState,
    touchSlop: Float,
) {
    val pressPos = state.secondaryPressPosition ?: return
    val currentPos = event.changes.firstOrNull()?.position ?: return
    if ((currentPos - pressPos).getDistance() > touchSlop) {
        state.resetSecondaryPress()
    }
}

private fun handleReleaseEvent(
    event: PointerEvent,
    state: DesktopCanvasPointerState,
    controller: ImagePreviewPagerController,
    touchSlop: Float,
) {
    val pressPos = state.secondaryPressPosition ?: return
    if (event.buttons.isSecondaryPressed) return
    state.resetSecondaryPress()
    val releasePos = event.changes.firstOrNull()?.position ?: pressPos
    if ((releasePos - pressPos).getDistance() <= touchSlop) {
        event.changes.forEach { it.consume() }
        controller.moveBy(-1)
    }
}

private fun defaultMonotonicClockMillis(): () -> Long {
    val startMark = TimeSource.Monotonic.markNow()
    return { startMark.elapsedNow().inWholeMilliseconds }
}
