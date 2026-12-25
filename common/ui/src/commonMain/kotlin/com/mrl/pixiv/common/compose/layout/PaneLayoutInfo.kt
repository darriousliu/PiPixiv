package com.mrl.pixiv.common.compose.layout

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.window.core.layout.WindowSizeClass
import androidx.window.core.layout.computeWindowSizeClass
import com.mrl.pixiv.common.router.Destination
import kotlin.math.ceil
import kotlin.math.roundToInt

enum class PaneRole {
    Single,
    Source,
    Detail,
}

/**
 * 当前页面在场景分配完单栏或双栏空间后实际拥有的窗格布局信息。
 *
 * 采用惰性尺寸读取与 [derivedStateOf] 断点缓存：
 * - 拖拽分隔条改变像素宽度时，仅读取 [sizeClass] 的页面在未跨越响应式断点前保持零重组；
 * - 直接读取 [size] 的页面按需订阅尺寸状态，始终获得精确的窗格宽高；
 * - 当当前窗格作为分栏左侧来源页且右侧处于分栏展示态时，惰性提供右侧活跃详情分支路由信息。
 */
@Stable
class PaneLayoutInfo internal constructor(
    private val sizeProvider: () -> DpSize,
    val role: PaneRole,
    val isSplit: Boolean,
    private val activeDetailPayloadsProvider: () -> List<Any> = { emptyList() },
) {
    constructor(
        size: DpSize,
        @Suppress("UNUSED_PARAMETER") sizeClass: WindowSizeClass,
        role: PaneRole,
        isSplit: Boolean,
        activeDetailPayloads: List<Any> = emptyList(),
    ) : this({ size }, role, isSplit, { activeDetailPayloads })

    constructor(
        size: DpSize,
        role: PaneRole,
        isSplit: Boolean,
        activeDetailPayloads: List<Any> = emptyList(),
    ) : this({ size }, role, isSplit, { activeDetailPayloads })

    /** 当前窗格的精确可用尺寸。 */
    val size: DpSize
        get() = sizeProvider()

    /** 当前窗格对应的响应式断点等级；未跨断点时不会通知观察者重组。 */
    val sizeClass: WindowSizeClass by derivedStateOf {
        val current = sizeProvider()
        WindowSizeClass.BREAKPOINTS_V2.computeWindowSizeClass(
            widthDp = current.width.value,
            heightDp = current.height.value,
        )
    }

    /**
     * 当前窗格作为双栏左侧来源页时，右侧详情分支的原始路由载荷列表（按从根到顶顺序排列）。
     * 未分栏、回退单栏或当前窗格不是来源页时返回空列表。
     */
    val activeDetailPayloads: List<Any> by derivedStateOf {
        if (isSplit && role == PaneRole.Source) {
            activeDetailPayloadsProvider()
        } else {
            emptyList()
        }
    }

    /** 当前双栏右侧详情分支的业务路由列表（按从根到顶顺序排列）。 */
    val activeDetailDestinations: List<Destination> by derivedStateOf {
        activeDetailPayloads.filterIsInstance<Destination>()
    }

    /** 当前双栏右侧详情分支的根路由（右栏继续下钻子页时保持稳定，适合左侧导航项高亮）。 */
    val activeDetailRoot: Destination? by derivedStateOf {
        activeDetailDestinations.firstOrNull()
    }

    /** 当前双栏右侧详情分支的栈顶路由。 */
    val activeDetailTop: Destination? by derivedStateOf {
        activeDetailDestinations.lastOrNull()
    }

    /** 派生新的窗格信息实例并保留底层惰性尺寸与详情分支提供器，避免提前触发快照读取。 */
    fun copy(
        role: PaneRole = this.role,
        isSplit: Boolean = this.isSplit,
    ): PaneLayoutInfo = PaneLayoutInfo(
        sizeProvider = sizeProvider,
        role = role,
        isSplit = isSplit,
        activeDetailPayloadsProvider = activeDetailPayloadsProvider,
    )

    /** 使用显式指定的固定尺寸派生新的窗格信息实例。 */
    fun copy(
        size: DpSize,
        role: PaneRole = this.role,
        isSplit: Boolean = this.isSplit,
        activeDetailPayloads: List<Any> = this.activeDetailPayloads,
    ): PaneLayoutInfo = PaneLayoutInfo(
        size = size,
        role = role,
        isSplit = isSplit,
        activeDetailPayloads = activeDetailPayloads,
    )

    /** 基于当前窗格语义派生子内容区窗格信息（例如扣除主导航侧栏后），完整继承分栏角色与右侧详情分支。 */
    fun withSizeProvider(sizeProvider: () -> DpSize): PaneLayoutInfo = PaneLayoutInfo(
        sizeProvider = sizeProvider,
        role = role,
        isSplit = isSplit,
        activeDetailPayloadsProvider = activeDetailPayloadsProvider,
    )

    /**
     * 基于内部嵌套的 [ResizableSplitLayout] 派生左/右子栏窗格信息：
     * - 尺寸与 [ResizableSplitLayout] 测量阶段的像素取整严格一致；
     * - 保持惰性求值并完整继承外层分栏角色与右侧详情分支（如三栏场景下左栏内的详情高亮）。
     */
    fun splitChild(
        pane: PaneRole,
        density: Density,
        minSourceWidth: Dp,
        minDetailWidth: Dp,
        fractionProvider: () -> Float,
    ): PaneLayoutInfo = withSizeProvider {
        val current = sizeProvider()
        resolveSplitPaneDpSize(
            role = pane,
            availableWidth = current.width,
            availableHeight = current.height,
            density = density,
            minSourceWidth = minSourceWidth,
            minDetailWidth = minDetailWidth,
            fraction = fractionProvider(),
        )
    }

    /**
     * 基于内部嵌套的 [ResizableThreePaneLayout] 派生左/中/右子栏窗格信息：
     * - 尺寸与 [ResizableThreePaneLayout] 测量阶段的像素取整严格一致；
     * - 保持惰性求值并完整继承外层分栏角色与右侧详情分支。
     */
    fun splitThreePaneChild(
        pane: ThreePaneSlot,
        density: Density,
        minLeftWidth: Dp,
        minCenterWidth: Dp,
        minRightWidth: Dp,
        leftFractionProvider: () -> Float,
        rightFractionProvider: () -> Float,
    ): PaneLayoutInfo = withSizeProvider {
        val current = sizeProvider()
        resolveThreePaneDpSize(
            slot = pane,
            availableWidth = current.width,
            availableHeight = current.height,
            density = density,
            minLeftWidth = minLeftWidth,
            minCenterWidth = minCenterWidth,
            minRightWidth = minRightWidth,
            leftFraction = leftFractionProvider(),
            rightFraction = rightFractionProvider(),
        )
    }

    override fun toString(): String =
        "PaneLayoutInfo(size=$size, sizeClass=$sizeClass, role=$role, isSplit=$isSplit, activeDetailPayloads=$activeDetailPayloads)"
}

val LocalPaneLayoutInfo = compositionLocalOf<PaneLayoutInfo?> { null }

/**
 * 为单栏或分栏子页面注入专属的 [LocalPaneLayoutInfo]。
 *
 * 当外层场景已知视口及分栏规格时，通过 [sizeProvider] 在首帧组合阶段即提供确定性尺寸，
 * 彻底消除 `onSizeChanged -> MutableState` 跨阶段回写引发的第二帧全树重排与分隔条拖拽逐帧重组。
 */
@Composable
fun PaneHost(
    role: PaneRole,
    isSplit: Boolean,
    modifier: Modifier = Modifier,
    sizeProvider: (() -> DpSize)? = null,
    activeDetailPayloads: List<Any> = emptyList(),
    content: @Composable () -> Unit,
) {
    // 不使用 BoxWithConstraints/SubcomposeLayout，避免在导航场景切换时把条目内容拆到独立子组合，
    // 导致退出场景的排除状态晚于新场景测量生效而触发 SaveableStateHolder 重复 key 崩溃。
    val density = LocalDensity.current
    val fallbackSize = if (sizeProvider == null) currentPaneLayoutInfo().size else DpSize.Zero
    val holder = remember(role, isSplit) {
        PaneSizeHolder(
            initialSizeProvider = sizeProvider,
            initialFallbackSize = fallbackSize,
            initialDensity = density,
            initialActiveDetailPayloads = activeDetailPayloads,
        )
    }
    holder.update(
        nextSizeProvider = sizeProvider,
        nextFallbackSize = fallbackSize,
        nextDensity = density,
        nextActiveDetailPayloads = activeDetailPayloads,
    )
    val info = remember(holder, role, isSplit) {
        PaneLayoutInfo(
            sizeProvider = holder::resolveSize,
            role = role,
            isSplit = isSplit,
            activeDetailPayloadsProvider = holder::resolveActiveDetailPayloads,
        )
    }
    val boxModifier = if (sizeProvider != null) {
        modifier.fillMaxSize()
    } else {
        modifier
            .fillMaxSize()
            .onSizeChanged { intSize ->
                holder.updateMeasuredSize(intSize)
            }
    }
    Box(
        modifier = boxModifier,
        propagateMinConstraints = true,
    ) {
        CompositionLocalProvider(LocalPaneLayoutInfo provides info, content = content)
    }
}

/** 在 [PaneHost] 外部（如独立页面测试或预览）回退为宿主窗口的整体尺寸。 */
@Composable
fun currentPaneLayoutInfo(): PaneLayoutInfo {
    LocalPaneLayoutInfo.current?.let { return it }
    val density = LocalDensity.current
    val windowSize = LocalWindowInfo.current.containerSize
    val size = with(density) {
        DpSize(windowSize.width.toDp(), windowSize.height.toDp())
    }
    return remember(size) { PaneLayoutInfo(size = size, role = PaneRole.Single, isSplit = false) }
}

/**
 * 与 [ResizableSplitLayout] 测量阶段保持严格一致的像素取整计算，在首帧组合即可得到分栏精确尺寸。
 */
internal fun resolveSplitPaneDpSize(
    role: PaneRole,
    availableWidth: Dp,
    availableHeight: Dp,
    density: Density,
    minSourceWidth: Dp,
    minDetailWidth: Dp,
    fraction: Float,
): DpSize = with(density) {
    val totalWidthPx = availableWidth.roundToPx().coerceAtLeast(0)
    val heightPx = availableHeight.roundToPx().coerceAtLeast(0)
    val sourceMinPx = ceil(minSourceWidth.toPx()).takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    val detailMinPx = ceil(minDetailWidth.toPx()).takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    val dividerPx = SplitPaneDividerWidth.roundToPx().toFloat()
    val widths = calculateSplitWidths(
        totalWidth = totalWidthPx.toFloat(),
        dividerWidth = dividerPx,
        minSourceWidth = sourceMinPx,
        minDetailWidth = detailMinPx,
        fraction = fraction,
    )
    val dividerInt = widths.dividerWidth.roundToInt().coerceIn(0, totalWidthPx)
    val sourceInt = widths.sourceWidth.roundToInt().coerceIn(0, totalWidthPx - dividerInt)
    val detailInt = totalWidthPx - sourceInt - dividerInt
    val paneWidthPx = if (role == PaneRole.Source) sourceInt else detailInt
    DpSize(paneWidthPx.toDp(), heightPx.toDp())
}

/**
 * 与 [ResizableThreePaneLayout] 测量阶段保持严格一致的像素取整计算，在首帧组合即可得到三栏精确尺寸。
 */
internal fun resolveThreePaneDpSize(
    slot: ThreePaneSlot,
    availableWidth: Dp,
    availableHeight: Dp,
    density: Density,
    minLeftWidth: Dp,
    minCenterWidth: Dp,
    minRightWidth: Dp,
    leftFraction: Float,
    rightFraction: Float,
): DpSize = with(density) {
    val totalWidthPx = availableWidth.roundToPx().coerceAtLeast(0)
    val heightPx = availableHeight.roundToPx().coerceAtLeast(0)
    val leftMinPx = ceil(minLeftWidth.toPx()).takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    val centerMinPx = ceil(minCenterWidth.toPx()).takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    val rightMinPx = ceil(minRightWidth.toPx()).takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    val dividerPx = SplitPaneDividerWidth.roundToPx().toFloat()
    val widths = calculateThreePaneWidths(
        totalWidth = totalWidthPx.toFloat(),
        dividerWidth = dividerPx,
        minLeftWidth = leftMinPx,
        minCenterWidth = centerMinPx,
        minRightWidth = rightMinPx,
        leftFraction = leftFraction,
        rightFraction = rightFraction,
    )
    val pixels = resolveThreePanePixelWidths(totalWidthPx, widths)
    val paneWidthPx = when (slot) {
        ThreePaneSlot.Left -> pixels.leftPx
        ThreePaneSlot.Center -> pixels.centerPx
        ThreePaneSlot.Right -> pixels.rightPx
    }
    DpSize(paneWidthPx.toDp(), heightPx.toDp())
}

private class PaneSizeHolder(
    initialSizeProvider: (() -> DpSize)?,
    initialFallbackSize: DpSize,
    initialDensity: Density,
    initialActiveDetailPayloads: List<Any>,
) {
    // 使用原始后备字段做变更比对，避免在组合或布局回调中先读后写 MutableState 引发反向写入重组。
    private var rawSizeProvider: (() -> DpSize)? = initialSizeProvider
    private var rawFallbackSize: DpSize = initialFallbackSize
    private var rawMeasuredIntSize: IntSize? = null
    private var rawDensity: Density = initialDensity
    private var rawActiveDetailPayloads: List<Any> = initialActiveDetailPayloads

    private var sizeProviderState by mutableStateOf(initialSizeProvider)
    private var fallbackSizeState by mutableStateOf(initialFallbackSize)
    private var measuredIntSizeState by mutableStateOf<IntSize?>(null)
    private var densityState by mutableStateOf(initialDensity)
    private var activeDetailPayloadsState by mutableStateOf(initialActiveDetailPayloads)

    fun update(
        nextSizeProvider: (() -> DpSize)?,
        nextFallbackSize: DpSize,
        nextDensity: Density,
        nextActiveDetailPayloads: List<Any>,
    ) {
        if (rawSizeProvider !== nextSizeProvider) {
            rawSizeProvider = nextSizeProvider
            sizeProviderState = nextSizeProvider
        }
        if (nextSizeProvider == null) {
            if (rawFallbackSize != nextFallbackSize) {
                rawFallbackSize = nextFallbackSize
                fallbackSizeState = nextFallbackSize
            }
            if (rawDensity != nextDensity) {
                rawDensity = nextDensity
                densityState = nextDensity
            }
        }
        if (rawActiveDetailPayloads != nextActiveDetailPayloads) {
            rawActiveDetailPayloads = nextActiveDetailPayloads
            activeDetailPayloadsState = nextActiveDetailPayloads
        }
    }

    fun updateMeasuredSize(intSize: IntSize) {
        if (intSize.width > 0 && intSize.height > 0 && rawMeasuredIntSize != intSize) {
            rawMeasuredIntSize = intSize
            measuredIntSizeState = intSize
        }
    }

    fun resolveSize(): DpSize {
        sizeProviderState?.let { return it() }
        val intSize = measuredIntSizeState
        return if (intSize != null) {
            with(densityState) { DpSize(intSize.width.toDp(), intSize.height.toDp()) }
        } else {
            fallbackSizeState
        }
    }

    fun resolveActiveDetailPayloads(): List<Any> = activeDetailPayloadsState
}
