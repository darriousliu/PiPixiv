package com.mrl.pixiv.common.compose.adaptive

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.get
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay
import androidx.navigationevent.NavigationEvent
import com.mrl.pixiv.common.adaptive.PaneSpec
import com.mrl.pixiv.common.adaptive.canSplitPanes
import com.mrl.pixiv.common.compose.layout.PaneHost
import com.mrl.pixiv.common.compose.layout.PaneInputState
import com.mrl.pixiv.common.compose.layout.PaneRole
import com.mrl.pixiv.common.compose.layout.ResizableSplitLayout
import com.mrl.pixiv.common.compose.layout.SplitPaneDividerWidth
import com.mrl.pixiv.common.compose.layout.SplitPaneState
import com.mrl.pixiv.common.compose.layout.resolveSplitPaneDpSize
import com.mrl.pixiv.common.util.isAndroid
import com.mrl.pixiv.common.util.platform

enum class TransitionKind {
    Forward,
    Back,
    Predictive,
}

/**
 * 标记双栏场景中正在进行预测式返回手势的一对场景，保证按住手指期间详情栏保持不透明。
 */
@Stable
internal class PredictiveDetailSession(
    private val initialKey: Any,
    private val targetKey: Any,
) {
    fun contains(key: Any): Boolean = key == initialKey || key == targetKey

    fun matches(initial: Any, target: Any): Boolean =
        initial == initialKey && target == targetKey

    fun involvesPair(first: Any, second: Any): Boolean =
        (first == initialKey && second == targetKey) ||
            (first == targetKey && second == initialKey)
}

private data class SuppressedPaneSegment(
    val initialKey: Any,
    val targetKey: Any,
)

private data class DetailPopSegment(
    val exitingKey: Any,
    val enteringKey: Any,
)

/**
 * 管理自适应单双栏场景过渡期间的纯 UI 瞬态状态（窗口缩放动画抑制、单栏返回卡片会话、双栏返回方向）。
 *
 * 对常规单栏/双栏前进导航避免无效快照写入与对象分配。
 */
@Stable
class AdaptivePaneTransitionState(
    val enablePredictiveBackCard: Boolean = platform.isAndroid(),
) {
    // 维护非快照原始字段用于写入前比对，避免在 AnimatedContent transitionSpec 组合求值时发生 Read -> Write 反向写入。
    private var rawSuppressedSegment: SuppressedPaneSegment? = null
    private var rawBackCard: PredictiveBackCardTransition? = null
    private var rawPredictiveDetail: PredictiveDetailSession? = null
    private var rawDetailPopSegment: DetailPopSegment? = null

    private var suppressedSegmentState by mutableStateOf<SuppressedPaneSegment?>(null)
    private var backCardState by mutableStateOf<PredictiveBackCardTransition?>(null)
    private var predictiveDetailState by mutableStateOf<PredictiveDetailSession?>(null)
    private var detailPopSegmentState by mutableStateOf<DetailPopSegment?>(null)

    private fun setSuppressedSegment(next: SuppressedPaneSegment?) {
        if (rawSuppressedSegment != next) {
            rawSuppressedSegment = next
            suppressedSegmentState = next
        }
    }

    private fun setBackCard(next: PredictiveBackCardTransition?) {
        if (rawBackCard !== next) {
            rawBackCard = next
            backCardState = next
        }
    }

    private fun setPredictiveDetail(next: PredictiveDetailSession?) {
        if (rawPredictiveDetail !== next) {
            rawPredictiveDetail = next
            predictiveDetailState = next
        }
    }

    private fun setDetailPopSegment(next: DetailPopSegment?) {
        if (rawDetailPopSegment != next) {
            rawDetailPopSegment = next
            detailPopSegmentState = next
        }
    }

    fun update(
        initial: AdaptivePanelScene<*>?,
        target: AdaptivePanelScene<*>?,
        kind: TransitionKind = TransitionKind.Forward,
        swipeEdge: Int = NavigationEvent.EDGE_NONE,
    ) {
        // NavDisplay 可能在空闲状态下对同一场景查询转场规格，此时不得清空尚未结束的手势状态。
        if (initial?.key == target?.key) return

        val keepsSamePage = initial != null && target != null &&
            initial.top.contentKey == target.top.contentKey
        setSuppressedSegment(
            if (keepsSamePage) SuppressedPaneSegment(initial.key, target.key) else null
        )

        if (initial == null || target == null) {
            setBackCard(null)
            setPredictiveDetail(null)
            setDetailPopSegment(null)
            return
        }

        val involvesSplit = initial.source != null || target.source != null
        if (!involvesSplit) {
            setPredictiveDetail(null)
            setDetailPopSegment(null)
            if (!enablePredictiveBackCard) {
                setBackCard(null)
            } else if (kind == TransitionKind.Predictive) {
                val currentCard = rawBackCard
                if (currentCard?.matches(initial.key, target.key) != true ||
                    currentCard.swipeEdge != swipeEdge
                ) {
                    setBackCard(PredictiveBackCardTransition(initial.key, target.key, swipeEdge))
                }
            } else if (rawBackCard?.matches(initial.key, target.key) != true) {
                setBackCard(null)
            }
            return
        }

        // 双栏或单双栏切换场景不使用单栏缩放卡片。
        setBackCard(null)

        if (kind == TransitionKind.Predictive) {
            if (rawPredictiveDetail?.matches(initial.key, target.key) != true) {
                setPredictiveDetail(PredictiveDetailSession(initial.key, target.key))
            }
            setDetailPopSegment(null)
        } else if (rawPredictiveDetail?.involvesPair(initial.key, target.key) == true) {
            // 预测式手势松手确认或取消后的收尾阶段维持同一手势会话，直至离开场景销毁。
            setDetailPopSegment(null)
        } else {
            setPredictiveDetail(null)
            setDetailPopSegment(
                if (kind == TransitionKind.Back && !keepsSamePage) {
                    DetailPopSegment(exitingKey = initial.key, enteringKey = target.key)
                } else {
                    null
                }
            )
        }
    }

    fun backCardFor(scene: AdaptivePanelScene<*>): PredictiveBackCardTransition? =
        backCardState?.takeIf { it.contains(scene.key) }

    internal fun hasRawBackCardFor(scene: AdaptivePanelScene<*>): Boolean =
        rawBackCard?.contains(scene.key) == true

    fun isBackCardActive(transition: PredictiveBackCardTransition): Boolean =
        backCardState === transition

    fun finishBackCard(transition: PredictiveBackCardTransition) {
        if (rawBackCard === transition) {
            setBackCard(null)
        }
    }

    fun suppressesAnimationFor(scene: AdaptivePanelScene<*>): Boolean =
        suppressedSegmentState?.let { scene.key == it.initialKey || scene.key == it.targetKey } ?: false

    internal fun predictiveDetailFor(scene: AdaptivePanelScene<*>): PredictiveDetailSession? =
        predictiveDetailState?.takeIf { it.contains(scene.key) }

    internal fun finishPredictiveDetail(session: PredictiveDetailSession) {
        if (rawPredictiveDetail === session) {
            setPredictiveDetail(null)
        }
    }

    internal fun isPopExitingDetail(scene: AdaptivePanelScene<*>): Boolean =
        detailPopSegmentState?.exitingKey == scene.key

    internal fun isPopEnteringDetail(scene: AdaptivePanelScene<*>): Boolean =
        detailPopSegmentState?.enteringKey == scene.key
}

/**
 * 通用自适应单双栏场景计算策略，完全独立于业务层路由定义。
 *
 * 同时托管单栏与双栏展示，保证窗口跨断点缩放前后遵循一致的场景键与过渡规则；
 * 场景级转场元数据在此处一次性构建并复用，避免每次栈计算重复分配 Map 与闭包。
 */
class AdaptivePanelSceneStrategy<T : Any>(
    private val availableWidth: Dp,
    private val availableHeight: Dp,
    private val splitState: SplitPaneState,
    private val inputState: PaneInputState,
    private val paneTransitionState: AdaptivePaneTransitionState,
    private val allowSplit: Boolean = true,
    motionScheme: MotionScheme = MotionScheme.expressive(),
    private val metadataOf: (NavEntry<T>) -> AdaptiveEntryMetadata? = { it.adaptiveMetadata },
) : SceneStrategy<T> {
    private val motionSpecs = AdaptivePanelMotionSpecs(motionScheme)
    private val sharedSceneMetadata: Map<String, Any> =
        NavDisplay.transitionSpec {
            adaptivePanelTransform(TransitionKind.Forward, paneTransitionState, motionSpecs)
        } +
            NavDisplay.popTransitionSpec {
                adaptivePanelTransform(TransitionKind.Back, paneTransitionState, motionSpecs)
            } +
            NavDisplay.predictivePopTransitionSpec { edge ->
                adaptivePanelTransform(
                    TransitionKind.Predictive,
                    paneTransitionState,
                    motionSpecs,
                    edge,
                )
            }

    override fun SceneStrategyScope<T>.calculateScene(
        entries: List<NavEntry<T>>,
    ): Scene<T>? {
        val top = entries.lastOrNull() ?: return null
        val topMeta = metadataOf(top)
        val ownerId = topMeta?.ownerEntryId
        var sourceIndex = -1
        if (ownerId != null) {
            for (index in entries.lastIndex - 1 downTo 0) {
                if (metadataOf(entries[index])?.entryId == ownerId) {
                    sourceIndex = index
                    break
                }
            }
        }
        val sourceCandidate = entries.getOrNull(sourceIndex)
        val sourceMeta = sourceCandidate?.let(metadataOf)
        val source = if (
            sourceCandidate != null &&
            sourceMeta != null &&
            topMeta != null &&
            canSplitPanes(
                sourceSpec = sourceMeta.paneSpec,
                detailSpec = topMeta.paneSpec,
                availableWidth = availableWidth,
                availableHeight = availableHeight,
                dividerWidth = SplitPaneDividerWidth,
                allowSplit = allowSplit,
            ) &&
            allIntermediateBelongToOwner(entries, sourceIndex, sourceMeta.entryId)
        ) {
            sourceCandidate
        } else {
            null
        }
        val activeDetailPayloads = if (source != null) {
            buildList(entries.size - sourceIndex - 1) {
                for (index in sourceIndex + 1 until entries.size) {
                    metadataOf(entries[index])?.destination?.let(::add)
                }
            }
        } else {
            emptyList()
        }
        return AdaptivePanelScene(
            previousEntries = entries.subList(0, entries.lastIndex).toList(),
            source = source,
            top = top,
            sourceSpec = if (source != null) sourceMeta?.paneSpec else null,
            topSpec = topMeta?.paneSpec ?: PaneSpec.Detail,
            topHasSharedElementFromOpener = topMeta?.hasSharedElementFromOpener == true,
            activeDetailPayloads = activeDetailPayloads,
            availableWidth = availableWidth,
            availableHeight = availableHeight,
            splitState = splitState,
            inputState = inputState,
            paneTransitionState = paneTransitionState,
            motionSpecs = motionSpecs,
            metadata = sharedSceneMetadata,
        )
    }

    private fun allIntermediateBelongToOwner(
        entries: List<NavEntry<T>>,
        sourceIndex: Int,
        ownerEntryId: String,
    ): Boolean {
        for (index in sourceIndex + 1 until entries.size) {
            if (metadataOf(entries[index])?.ownerEntryId != ownerEntryId) {
                return false
            }
        }
        return true
    }
}

/**
 * 通用自适应导航场景，支持全宽单栏与可调比例主从双栏两种形态。
 */
@Stable
data class AdaptivePanelScene<T : Any>(
    override val previousEntries: List<NavEntry<T>>,
    val source: NavEntry<T>?,
    val top: NavEntry<T>,
    val sourceSpec: PaneSpec?,
    val topSpec: PaneSpec,
    val topHasSharedElementFromOpener: Boolean,
    val activeDetailPayloads: List<Any> = emptyList(),
    val availableWidth: Dp,
    val availableHeight: Dp,
    val splitState: SplitPaneState,
    val inputState: PaneInputState,
    val paneTransitionState: AdaptivePaneTransitionState,
    private val motionSpecs: AdaptivePanelMotionSpecs,
    override val metadata: Map<String, Any>,
) : Scene<T> {
    override val key: Any = Pair(source?.contentKey, top.contentKey)
    override val entries: List<NavEntry<T>> =
        if (source != null) listOf(source, top) else listOf(top)

    private val hasDeterministicViewport: Boolean =
        availableWidth.isSpecified && availableWidth.value.isFinite() && availableWidth > 0.dp &&
            availableHeight.isSpecified && availableHeight.value.isFinite() && availableHeight > 0.dp

    override val content: @Composable () -> Unit = {
        if (source == null) {
            val singleSizeProvider = if (hasDeterministicViewport) {
                remember(availableWidth, availableHeight) {
                    { DpSize(availableWidth, availableHeight) }
                }
            } else {
                null
            }
            PredictiveBackCard(
                sceneKey = key,
                card = paneTransitionState.backCardFor(this),
                isActive = paneTransitionState::isBackCardActive,
                onFinished = paneTransitionState::finishBackCard,
            ) {
                PaneHost(
                    role = PaneRole.Single,
                    isSplit = false,
                    sizeProvider = singleSizeProvider,
                ) {
                    top.Content()
                }
            }
        } else {
            val scope = LocalNavAnimatedContentScope.current
            val density = LocalDensity.current
            val minSourceWidth = sourceSpec?.minSourceWidth ?: PaneSpec.DefaultMinSourceWidth
            val minDetailWidth = topSpec.minDetailWidth
            val sourceSizeProvider = if (hasDeterministicViewport) {
                remember(
                    availableWidth,
                    availableHeight,
                    density,
                    minSourceWidth,
                    minDetailWidth,
                    splitState,
                ) {
                    {
                        resolveSplitPaneDpSize(
                            role = PaneRole.Source,
                            availableWidth = availableWidth,
                            availableHeight = availableHeight,
                            density = density,
                            minSourceWidth = minSourceWidth,
                            minDetailWidth = minDetailWidth,
                            fraction = splitState.fraction,
                        )
                    }
                }
            } else {
                null
            }
            val detailSizeProvider = if (hasDeterministicViewport) {
                remember(
                    availableWidth,
                    availableHeight,
                    density,
                    minSourceWidth,
                    minDetailWidth,
                    splitState,
                ) {
                    {
                        resolveSplitPaneDpSize(
                            role = PaneRole.Detail,
                            availableWidth = availableWidth,
                            availableHeight = availableHeight,
                            density = density,
                            minSourceWidth = minSourceWidth,
                            minDetailWidth = minDetailWidth,
                            fraction = splitState.fraction,
                        )
                    }
                }
            } else {
                null
            }
            val activePredictiveDetail = paneTransitionState.predictiveDetailFor(this)
            if (activePredictiveDetail != null) {
                DisposableEffect(activePredictiveDetail) {
                    onDispose { paneTransitionState.finishPredictiveDetail(activePredictiveDetail) }
                }
            }

            ResizableSplitLayout(
                state = splitState,
                minSourceWidth = minSourceWidth,
                minDetailWidth = minDetailWidth,
                expectedWidth = if (hasDeterministicViewport) availableWidth else Dp.Unspecified,
                onDividerFocusChanged = { inputState.dividerFocused = it },
                source = {
                    PaneHost(
                        role = PaneRole.Source,
                        isSplit = true,
                        sizeProvider = sourceSizeProvider,
                        activeDetailPayloads = activeDetailPayloads,
                    ) {
                        source.Content()
                    }
                },
                detail = {
                    val suppressAnimation = paneTransitionState.suppressesAnimationFor(this)
                    val isPopExiting = paneTransitionState.isPopExitingDetail(this)
                    val isPopEntering = paneTransitionState.isPopEnteringDetail(this)
                    val detailEnter = when {
                        suppressAnimation -> EnterTransition.None
                        activePredictiveDetail != null -> EnterTransition.None
                        isPopEntering -> motionSpecs.detailPopEnter
                        else -> motionSpecs.detailForwardEnter
                    }
                    val detailExit = when {
                        suppressAnimation -> ExitTransition.None
                        // 预测式返回手势按住期间保持离开详情页完全不透明，支持随时取消回退。
                        activePredictiveDetail != null -> ExitTransition.None
                        // 普通按钮/键盘返回时，顶层离开详情页首帧即滑出并淡出，彻底消除返回冻结延迟。
                        isPopExiting -> motionSpecs.detailPopExit
                        else -> motionSpecs.detailForwardExit
                    }
                    PaneHost(
                        role = PaneRole.Detail,
                        isSplit = true,
                        modifier = with(scope) {
                            Modifier.fillMaxSize().animateEnterExit(
                                enter = detailEnter,
                                exit = detailExit,
                            )
                        },
                        sizeProvider = detailSizeProvider,
                    ) {
                        top.Content()
                    }
                },
            )
        }
    }
}

/**
 * 判断当前单栏场景是否携带打开方传入的共享元素并正在直接返回该打开方场景。
 * 上一场景本身可以是分栏形态（缩略图位于左栏或右栏内）。
 */
fun Scene<*>.returnsWithSharedElement(target: Scene<*>?): Boolean {
    return this is AdaptivePanelScene<*> &&
        target is AdaptivePanelScene<*> &&
        source == null &&
        topHasSharedElementFromOpener &&
        target.top.contentKey == previousEntries.lastOrNull()?.contentKey
}

private fun AnimatedContentTransitionScope<Scene<*>>.adaptivePanelTransform(
    transitionKind: TransitionKind,
    paneTransitionState: AdaptivePaneTransitionState,
    motionSpecs: AdaptivePanelMotionSpecs,
    swipeEdge: Int = 0,
): ContentTransform {
    val initial = initialState as? AdaptivePanelScene<*>
    val target = targetState as? AdaptivePanelScene<*>
    // 返回到共享元素的来源页时，按常规返回转场驱动共享元素归位，不启用会禁用共享元素的缩放卡片。
    val kind = if (
        transitionKind == TransitionKind.Predictive &&
        paneTransitionState.enablePredictiveBackCard &&
        initialState.returnsWithSharedElement(targetState)
    ) {
        TransitionKind.Back
    } else {
        transitionKind
    }
    paneTransitionState.update(initial, target, kind, swipeEdge)
    if (initial != null && target != null) {
        val samePage = initial.top.contentKey == target.top.contentKey
        val sameSource = initial.source != null &&
            initial.source.contentKey == target.source?.contentKey
        val openingSidePage = target.source?.contentKey == initial.top.contentKey
        val closingSidePage = initial.source?.contentKey == target.top.contentKey
        if (samePage || sameSource || openingSidePage || closingSidePage) {
            return EnterTransition.None togetherWith ExitTransition.None
        }
    }
    // 预测式返回卡片在松手确认或取消后的收尾阶段维持统一的无外层动画，交由卡片内部图层完成过渡。
    if (initial != null && paneTransitionState.hasRawBackCardFor(initial)) {
        return EnterTransition.None togetherWith ExitTransition.None
    }
    // 优先应用目标或离开条目自定义的整页转场（例如作品详情页与大图预览页）。
    val navigatingEntry = if (kind == TransitionKind.Forward) target?.top else initial?.top
    val entryMetadata = navigatingEntry?.metadata
    val entryTransform = when (kind) {
        TransitionKind.Forward -> entryMetadata?.get(NavDisplay.TransitionKey)?.invoke(this)
        TransitionKind.Back -> entryMetadata?.get(NavDisplay.PopTransitionKey)?.invoke(this)
        TransitionKind.Predictive ->
            entryMetadata?.get(NavDisplay.PredictivePopTransitionKey)?.invoke(this, swipeEdge)
    }
    return entryTransform ?: (fadeIn(motionSpecs.defaultEffectsSpec) togetherWith
        fadeOut(motionSpecs.fastEffectsSpec))
}
