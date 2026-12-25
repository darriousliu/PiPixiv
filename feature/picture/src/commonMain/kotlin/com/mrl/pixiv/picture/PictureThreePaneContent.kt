package com.mrl.pixiv.picture

import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import com.mrl.pixiv.common.compose.IllustGridDefaults
import com.mrl.pixiv.common.compose.IllustGridSpacing
import com.mrl.pixiv.common.compose.layout.LocalPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.ResizableThreePaneLayout
import com.mrl.pixiv.common.compose.layout.ThreePaneSlot
import com.mrl.pixiv.common.compose.layout.ThreePaneSplitState
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastExpanded
import com.mrl.pixiv.common.compose.ui.PagingAppendState
import com.mrl.pixiv.common.compose.ui.PagingContentState
import com.mrl.pixiv.common.compose.ui.SectionHeader
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.compose.ui.illust.illustGrid
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.setting.PictureDetailLayout
import com.mrl.pixiv.common.router.NavigateToHorizontalPictureScreen
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.related_artworks
import kotlinx.coroutines.flow.collectLatest
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

internal val PictureThreePaneMinInfoWidth = 280.dp
internal val PictureThreePaneMinImageWidth = 420.dp
internal val PictureThreePaneMinRelatedWidth = 264.dp
internal val PictureThreePaneMinTotalWidth = 1040.dp
internal val PictureCompactAuthorHeaderMaxWidth = 360.dp

internal const val PICTURE_THREE_PANE_INFO_TAG = "picture_three_pane_info"
internal const val PICTURE_THREE_PANE_IMAGE_TAG = "picture_three_pane_image"
internal const val PICTURE_THREE_PANE_RELATED_TAG = "picture_three_pane_related"

/** 作品详情页最终生效的布局模式。 */
internal enum class PicturePaneMode {
    SINGLE,
    TWO_PANE,
    THREE_PANE,
}

/** 根据当前窗格逻辑宽度、外层是否已分栏及用户偏好，判定作品详情页实际使用的布局模式。 */
internal fun resolvePicturePaneMode(
    paneLayoutInfo: PaneLayoutInfo,
    preferredLayout: PictureDetailLayout,
): PicturePaneMode = when {
    !paneLayoutInfo.sizeClass.isWidthAtLeastExpanded -> PicturePaneMode.SINGLE
    preferredLayout == PictureDetailLayout.THREE_PANE &&
        !paneLayoutInfo.isSplit &&
        paneLayoutInfo.size.width >= PictureThreePaneMinTotalWidth -> PicturePaneMode.THREE_PANE

    else -> PicturePaneMode.TWO_PANE
}

/** 三栏左栏信息窗的离散化排版参数；未跨断点或列数阈值时保持结构相等避免冗余重组。 */
internal data class PictureInfoLayoutMetrics(
    val margin: Dp,
    val userSpanCount: Int,
    val compactAuthorHeader: Boolean,
)

internal fun computePictureInfoLayoutMetrics(
    paneWidth: Dp,
    density: Density,
    narrowMargin: Dp,
    authorWorkCells: GridCells = IllustGridDefaults.compactUserWorkCells(),
): PictureInfoLayoutMetrics {
    val safeWidth = paneWidth.coerceAtLeast(0.dp)
    val margin = if (safeWidth >= 600.dp) 24.dp else narrowMargin
    val userSpanCount = calculateArtworkAuthorColumnCount(
        paneWidth = safeWidth,
        edgePadding = margin,
        density = density,
        cells = authorWorkCells,
    ).coerceAtLeast(1)
    return PictureInfoLayoutMetrics(
        margin = margin,
        userSpanCount = userSpanCount,
        compactAuthorHeader = safeWidth < PictureCompactAuthorHeaderMaxWidth,
    )
}

@Composable
internal fun rememberPictureInfoLayoutMetrics(
    paneInfo: PaneLayoutInfo,
    narrowMargin: Dp,
    authorWorkCells: GridCells = IllustGridDefaults.compactUserWorkCells(),
): State<PictureInfoLayoutMetrics> {
    val density = LocalDensity.current
    return remember(paneInfo, density, narrowMargin, authorWorkCells) {
        derivedStateOf {
            computePictureInfoLayoutMetrics(
                paneWidth = paneInfo.size.width,
                density = density,
                narrowMargin = narrowMargin,
                authorWorkCells = authorWorkCells,
            )
        }
    }
}

internal data class ThreePaneRelatedGridMetrics(
    val spanCount: Int,
    val rowStridePx: Int,
)

internal fun computeThreePaneRelatedGridMetrics(
    paneWidth: Dp,
    rightInsetPx: Int,
    edgePadding: Dp,
    cardGap: Dp,
    gridCells: GridCells,
    density: Density,
): ThreePaneRelatedGridMetrics = with(density) {
    val safeWidthPx = paneWidth.coerceAtLeast(0.dp).roundToPx()
    val horizontalPaddingPx = edgePadding.roundToPx() * 2 + rightInsetPx.coerceAtLeast(0)
    val availablePx = (safeWidthPx - horizontalPaddingPx).coerceAtLeast(0)
    val spacingPx = cardGap.roundToPx()
    val cellSizes = with(gridCells) {
        calculateCrossAxisCellSizes(availablePx, spacingPx)
    }
    val spanCount = cellSizes.size.coerceAtLeast(1)
    val cellWidthPx = cellSizes.firstOrNull()?.coerceAtLeast(1) ?: availablePx.coerceAtLeast(1)
    ThreePaneRelatedGridMetrics(
        spanCount = spanCount,
        rowStridePx = cellWidthPx + spacingPx,
    )
}

/**
 * 计算多图作品当前正在阅读的页码索引：
 * - 若列表已可向上滚动且已贴底，且末页完整处于视口内，则判为末页；
 * - 否则取视口内可见垂直像素最多的图片项索引（相等时取更靠前的页）。
 */
internal fun resolveCurrentArtworkPage(
    layoutInfo: LazyListLayoutInfo,
    pageCount: Int,
    canScrollBackward: Boolean,
    canScrollForward: Boolean,
    fallbackIndex: Int,
): Int {
    if (pageCount <= 1) return 0
    val safeFallback = fallbackIndex.coerceIn(0, pageCount - 1)
    val imageItems = layoutInfo.visibleItemsInfo.filter { it.index in 0 until pageCount }
    if (imageItems.isEmpty()) return safeFallback

    val viewportStart = layoutInfo.viewportStartOffset
    val viewportEnd = layoutInfo.viewportEndOffset
    val lastIndex = pageCount - 1
    if (canScrollBackward && !canScrollForward) {
        val lastItem = imageItems.lastOrNull { it.index == lastIndex }
        if (lastItem != null && lastItem.offset + lastItem.size <= viewportEnd) {
            return lastIndex
        }
    }

    var bestIndex = safeFallback
    var bestVisiblePx = -1
    for (item in imageItems) {
        val visibleStart = maxOf(item.offset, viewportStart)
        val visibleEnd = minOf(item.offset + item.size, viewportEnd)
        val visiblePx = (visibleEnd - visibleStart).coerceAtLeast(0)
        if (visiblePx > bestVisiblePx) {
            bestVisiblePx = visiblePx
            bestIndex = item.index
        }
    }
    return bestIndex
}

/** 主图列表切换布局模式前捕获的阅读锚点。 */
internal data class ArtworkImageScrollAnchor(
    val pageIndex: Int,
    val centerInPageFraction: Float,
    val isAtLastPageBottom: Boolean,
)

internal fun captureArtworkImageScrollAnchor(
    listState: LazyListState,
    pageCount: Int,
    currentPage: Int,
): ArtworkImageScrollAnchor? {
    if (pageCount <= 1) return null
    val layoutInfo = listState.layoutInfo
    val imageItems = layoutInfo.visibleItemsInfo.filter { it.index in 0 until pageCount }
    if (imageItems.isEmpty()) return null

    val viewportStart = layoutInfo.viewportStartOffset
    val viewportEnd = layoutInfo.viewportEndOffset
    val lastIndex = pageCount - 1
    if (listState.canScrollBackward && !listState.canScrollForward) {
        val lastItem = imageItems.lastOrNull { it.index == lastIndex }
        if (lastItem != null && lastItem.offset + lastItem.size <= viewportEnd) {
            return ArtworkImageScrollAnchor(
                pageIndex = lastIndex,
                centerInPageFraction = 1f,
                isAtLastPageBottom = true,
            )
        }
    }

    val anchorItem = imageItems.firstOrNull { it.index == currentPage } ?: imageItems.first()
    val viewportCenter = (viewportStart + viewportEnd) / 2f
    val centerFraction = if (anchorItem.size > 0) {
        ((viewportCenter - anchorItem.offset) / anchorItem.size.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    return ArtworkImageScrollAnchor(
        pageIndex = anchorItem.index,
        centerInPageFraction = centerFraction,
        isAtLastPageBottom = false,
    )
}

/**
 * 计算主图在新画布宽度下对应的带符号滚动偏移量（保留负偏移不截零），
 * 依赖 Compose LazyListState 支持负偏移向前补项，避免居中横页或靠下竖页变窄后跳到下一页。
 */
internal fun calculateRestoredImageScrollOffset(
    centerInPageFraction: Float,
    newItemSize: Int,
    viewportHeight: Int,
): Int = (centerInPageFraction.coerceIn(0f, 1f) * newItemSize - viewportHeight / 2f).roundToInt()

/**
 * 计算单栏混合列表（图片 + 信息 + 推荐）恢复至末图底部时的滚动偏移：
 * 末图高于视口时按差值贴齐末图底边，短于或等于视口时停在末图顶部，避免超大正偏移滚过末图进入后续信息与推荐区。
 */
internal fun calculateSinglePaneLastImageBottomOffset(
    newItemSize: Int,
    viewportHeight: Int,
): Int = (newItemSize - viewportHeight).coerceAtLeast(0)

internal data class InfoScrollAnchor(
    val itemKey: Any?,
    val index: Int,
    val scrollOffset: Int,
)

internal data class RelatedScrollAnchor(
    val workId: Long?,
    val workIndex: Int,
    val offsetFraction: Float = 0f,
)

/**
 * 协调作品详情页在单栏 / 双栏 / 三栏切换及跨页回收重载后的主图、信息区与相关作品滚动锚点。
 */
@Composable
internal fun PictureScrollSyncEffect(
    illustId: Long,
    pageCount: Int,
    isUgoira: Boolean,
    paneMode: PicturePaneMode,
    infoItemCount: Int,
    relatedRowKeyPrefix: String,
    lazyListState: LazyListState,
    rightListState: LazyListState,
    relatedGridState: LazyGridState,
    currPageState: State<Int>,
    relatedIllusts: LazyPagingItems<Illust>,
    loadedPageAspectRatios: Map<Int, Float>,
    twoPaneRelatedSpanCount: () -> Int,
) {
    // 按作品页持久化三栏相关作品锚点，避免 HorizontalPager 回收后重载首批数据时网格位置被标题项夹回顶部。
    var savedRelatedWorkId by rememberSaveable(illustId) { mutableLongStateOf(-1L) }
    var savedRelatedWorkIndex by rememberSaveable(illustId) { mutableIntStateOf(-1) }
    val scrollSyncTracker = remember(illustId) {
        object {
            var lastMode: PicturePaneMode = paneMode
            var isRestoringMode: Boolean = false
            var lastImageAnchor: ArtworkImageScrollAnchor? = null
            var lastInfoAnchor: InfoScrollAnchor = InfoScrollAnchor(null, 0, 0)
            var lastTwoPaneRelatedAnchor: RelatedScrollAnchor? = null
            var lastThreePaneRelatedAnchor: RelatedScrollAnchor? = null
            var inRelatedSectionInTwoPane: Boolean = false
            var pendingRelatedAnchor: RelatedScrollAnchor? = if (savedRelatedWorkIndex >= 0) {
                RelatedScrollAnchor(
                    workId = savedRelatedWorkId.takeIf { it > 0L },
                    workIndex = savedRelatedWorkIndex,
                )
            } else {
                null
            }
        }
    }

    fun sampleImageAnchor() {
        if (pageCount <= 1 || isUgoira) return
        captureArtworkImageScrollAnchor(
            listState = lazyListState,
            pageCount = pageCount,
            currentPage = currPageState.value,
        )?.let { scrollSyncTracker.lastImageAnchor = it }
    }

    fun sampleRightListAnchor() {
        val firstKey = rightListState.layoutInfo.visibleItemsInfo.firstOrNull()?.key
        val isInRelated = firstKey == KEY_ILLUST_RELATED_TITLE ||
            (firstKey is String && firstKey.startsWith(relatedRowKeyPrefix))
        val safeInfoIndex = rightListState.firstVisibleItemIndex.coerceIn(0, (infoItemCount - 1).coerceAtLeast(0))
        if (paneMode == PicturePaneMode.TWO_PANE) {
            scrollSyncTracker.inRelatedSectionInTwoPane = isInRelated
            if (isInRelated) {
                val rowIndex = (firstKey as? String)
                    ?.removePrefix(relatedRowKeyPrefix)
                    ?.toIntOrNull()
                    ?: 0
                val workIndex = rowIndex * twoPaneRelatedSpanCount().coerceAtLeast(1)
                val workId = relatedIllusts.itemSnapshotList.items.getOrNull(workIndex)?.id
                scrollSyncTracker.lastTwoPaneRelatedAnchor = RelatedScrollAnchor(
                    workId = workId,
                    workIndex = workIndex,
                )
            } else {
                scrollSyncTracker.lastTwoPaneRelatedAnchor = null
                scrollSyncTracker.lastInfoAnchor = InfoScrollAnchor(
                    itemKey = firstKey,
                    index = safeInfoIndex,
                    scrollOffset = rightListState.firstVisibleItemScrollOffset,
                )
            }
        } else if (paneMode == PicturePaneMode.THREE_PANE) {
            scrollSyncTracker.inRelatedSectionInTwoPane = false
            scrollSyncTracker.lastTwoPaneRelatedAnchor = null
            scrollSyncTracker.lastInfoAnchor = InfoScrollAnchor(
                itemKey = firstKey,
                index = safeInfoIndex,
                scrollOffset = rightListState.firstVisibleItemScrollOffset,
            )
        }
    }

    fun sampleRelatedGridAnchor() {
        if (
            paneMode != PicturePaneMode.THREE_PANE ||
            scrollSyncTracker.pendingRelatedAnchor != null ||
            relatedIllusts.itemCount <= 0
        ) {
            return
        }
        val firstIndex = relatedGridState.firstVisibleItemIndex
        if (firstIndex >= 1) {
            val workIndex = firstIndex - 1
            val workId = relatedIllusts.itemSnapshotList.items.getOrNull(workIndex)?.id
            scrollSyncTracker.lastThreePaneRelatedAnchor = RelatedScrollAnchor(
                workId = workId,
                workIndex = workIndex,
            )
            savedRelatedWorkId = workId ?: -1L
            savedRelatedWorkIndex = workIndex
        } else {
            val firstWorkId = relatedIllusts.itemSnapshotList.items.firstOrNull()?.id
            scrollSyncTracker.lastThreePaneRelatedAnchor = RelatedScrollAnchor(
                workId = firstWorkId,
                workIndex = 0,
            )
            savedRelatedWorkId = -1L
            savedRelatedWorkIndex = -1
        }
    }

    // 持续记录当前布局下的主图阅读锚点与信息/相关区滚动位置，供布局模式切换恢复。
    LaunchedEffect(lazyListState, illustId, pageCount, paneMode) {
        if (pageCount <= 1 || isUgoira) return@LaunchedEffect
        snapshotFlow {
            Triple(
                lazyListState.firstVisibleItemIndex,
                lazyListState.firstVisibleItemScrollOffset,
                lazyListState.layoutInfo.viewportSize,
            )
        }.collectLatest {
            if (!scrollSyncTracker.isRestoringMode && scrollSyncTracker.lastMode == paneMode) {
                sampleImageAnchor()
            }
        }
    }
    LaunchedEffect(rightListState, illustId, paneMode) {
        snapshotFlow {
            Pair(
                rightListState.firstVisibleItemIndex,
                rightListState.firstVisibleItemScrollOffset,
            )
        }.collectLatest {
            if (!scrollSyncTracker.isRestoringMode && scrollSyncTracker.lastMode == paneMode) {
                sampleRightListAnchor()
            }
        }
    }
    LaunchedEffect(relatedGridState, illustId, paneMode) {
        if (paneMode != PicturePaneMode.THREE_PANE) return@LaunchedEffect
        snapshotFlow {
            Pair(
                relatedGridState.firstVisibleItemIndex,
                relatedIllusts.itemCount,
            )
        }.collectLatest {
            if (!scrollSyncTracker.isRestoringMode && scrollSyncTracker.lastMode == PicturePaneMode.THREE_PANE) {
                sampleRelatedGridAnchor()
            }
        }
    }
    LaunchedEffect(paneMode) {
        val previousMode = scrollSyncTracker.lastMode
        if (previousMode == paneMode) return@LaunchedEffect
        val imageAnchor = scrollSyncTracker.lastImageAnchor
        val wasInRelatedInTwoPane = scrollSyncTracker.inRelatedSectionInTwoPane
        val twoPaneRelatedAnchor = scrollSyncTracker.lastTwoPaneRelatedAnchor
        val savedInfoAnchor = scrollSyncTracker.lastInfoAnchor
        scrollSyncTracker.isRestoringMode = true
        scrollSyncTracker.lastMode = paneMode
        try {
            // 等待新布局完成一次测量后再执行锚点恢复。
            withFrameNanos {}
            if (imageAnchor != null && pageCount > 1 && !isUgoira) {
                if (imageAnchor.isAtLastPageBottom && paneMode != PicturePaneMode.SINGLE) {
                    lazyListState.scrollToItem(pageCount - 1, Int.MAX_VALUE / 4)
                } else {
                    val targetIndex = if (imageAnchor.isAtLastPageBottom) {
                        pageCount - 1
                    } else {
                        imageAnchor.pageIndex
                    }
                    var measuredItem = lazyListState.layoutInfo.visibleItemsInfo
                        .firstOrNull { it.index == targetIndex }
                    if (measuredItem == null) {
                        lazyListState.scrollToItem(targetIndex, 0)
                        withFrameNanos {}
                        measuredItem = lazyListState.layoutInfo.visibleItemsInfo
                            .firstOrNull { it.index == targetIndex }
                    }
                    val viewportHeight = (
                        lazyListState.layoutInfo.viewportEndOffset -
                            lazyListState.layoutInfo.viewportStartOffset
                        ).takeIf { it > 0 } ?: lazyListState.layoutInfo.viewportSize.height
                    val newItemSize = measuredItem?.size
                        ?: loadedPageAspectRatios[targetIndex]
                            ?.takeIf { it > 0f }
                            ?.let { ratio ->
                                (lazyListState.layoutInfo.viewportSize.width / ratio).roundToInt()
                            }
                    if (newItemSize != null && newItemSize > 0 && viewportHeight > 0) {
                        val targetOffset = if (imageAnchor.isAtLastPageBottom) {
                            calculateSinglePaneLastImageBottomOffset(
                                newItemSize = newItemSize,
                                viewportHeight = viewportHeight,
                            )
                        } else {
                            calculateRestoredImageScrollOffset(
                                centerInPageFraction = imageAnchor.centerInPageFraction,
                                newItemSize = newItemSize,
                                viewportHeight = viewportHeight,
                            )
                        }
                        lazyListState.scrollToItem(targetIndex, targetOffset)
                    } else if (imageAnchor.isAtLastPageBottom) {
                        lazyListState.scrollToItem(targetIndex, 0)
                    }
                }
            }

            if (previousMode == PicturePaneMode.TWO_PANE && paneMode == PicturePaneMode.THREE_PANE) {
                // 移交后立即清空双栏相关区标记，避免后续开关侧栏未滚动信息栏时被旧锚点拉回。
                scrollSyncTracker.inRelatedSectionInTwoPane = false
                scrollSyncTracker.lastTwoPaneRelatedAnchor = null
                if (wasInRelatedInTwoPane && twoPaneRelatedAnchor != null) {
                    val safeInfoIndex = savedInfoAnchor.index.coerceIn(0, (infoItemCount - 1).coerceAtLeast(0))
                    rightListState.scrollToItem(safeInfoIndex, savedInfoAnchor.scrollOffset.coerceAtLeast(0))
                    val items = relatedIllusts.itemSnapshotList.items
                    val resolvedIndex = twoPaneRelatedAnchor.workId
                        ?.let { id -> items.indexOfFirst { it.id == id }.takeIf { it >= 0 } }
                        ?: twoPaneRelatedAnchor.workIndex
                    if (resolvedIndex in 0 until relatedIllusts.itemCount) {
                        relatedGridState.scrollToItem(resolvedIndex + 1, 0)
                        savedRelatedWorkIndex = resolvedIndex
                        savedRelatedWorkId = items.getOrNull(resolvedIndex)?.id ?: -1L
                        scrollSyncTracker.pendingRelatedAnchor = null
                    } else if (
                        relatedIllusts.itemCount == 0 &&
                        relatedIllusts.loadState.refresh is LoadState.Loading
                    ) {
                        scrollSyncTracker.pendingRelatedAnchor = twoPaneRelatedAnchor
                        savedRelatedWorkIndex = twoPaneRelatedAnchor.workIndex
                        savedRelatedWorkId = twoPaneRelatedAnchor.workId ?: -1L
                    } else {
                        scrollSyncTracker.pendingRelatedAnchor = null
                    }
                } else if (rightListState.firstVisibleItemIndex >= infoItemCount) {
                    rightListState.scrollToItem((infoItemCount - 1).coerceAtLeast(0), 0)
                }
            }

            // 等待恢复滚动提交完成一帧测量，再按实际可见首项刷新锚点，避免恢复期跳过首帧采样留下过期状态。
            withFrameNanos {}
            scrollSyncTracker.isRestoringMode = false
            sampleImageAnchor()
            sampleRightListAnchor()
            sampleRelatedGridAnchor()
        } finally {
            scrollSyncTracker.isRestoringMode = false
        }
    }
    // 跨页回收或整页返回重建后，首批数据就绪时仅尝试恢复一次，命中则对齐，否则清理过期锚点。
    LaunchedEffect(relatedIllusts.itemCount, relatedIllusts.loadState.refresh, paneMode) {
        if (paneMode != PicturePaneMode.THREE_PANE) return@LaunchedEffect
        val pending = scrollSyncTracker.pendingRelatedAnchor ?: return@LaunchedEffect
        if (relatedIllusts.itemCount > 0) {
            val items = relatedIllusts.itemSnapshotList.items
            val resolvedIndex = pending.workId
                ?.let { id -> items.indexOfFirst { it.id == id }.takeIf { it >= 0 } }
                ?: pending.workIndex
            if (resolvedIndex in 0 until relatedIllusts.itemCount) {
                val targetGridIndex = resolvedIndex + 1
                if (relatedGridState.firstVisibleItemIndex != targetGridIndex) {
                    relatedGridState.scrollToItem(targetGridIndex, 0)
                }
                savedRelatedWorkIndex = resolvedIndex
                savedRelatedWorkId = items.getOrNull(resolvedIndex)?.id ?: -1L
            } else {
                savedRelatedWorkIndex = -1
                savedRelatedWorkId = -1L
            }
            scrollSyncTracker.pendingRelatedAnchor = null
        } else if (relatedIllusts.loadState.refresh !is LoadState.Loading) {
            savedRelatedWorkIndex = -1
            savedRelatedWorkId = -1L
            scrollSyncTracker.pendingRelatedAnchor = null
        }
    }
}

/** 生成不随 RTL 镜像翻转的物理四边安全区内边距。 */
@Composable
internal fun rememberAbsoluteSafePadding(
    top: Dp = 0.dp,
    bottom: Dp = 0.dp,
    left: Dp = 0.dp,
    right: Dp = 0.dp,
    insets: WindowInsets = WindowInsets(0),
): PaddingValues {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    return with(density) {
        PaddingValues.Absolute(
            left = left + insets.getLeft(this, layoutDirection).toDp(),
            top = top + insets.getTop(this).toDp(),
            right = right + insets.getRight(this, layoutDirection).toDp(),
            bottom = bottom + insets.getBottom(this).toDp(),
        )
    }
}

/**
 * 宽屏三栏作品详情布局：左栏信息窗（含底部悬浮操作栏）、中栏居中主图（含悬浮顶栏）、右栏独立相关作品网格。
 */
@Composable
internal fun PictureThreePaneContent(
    illust: Illust,
    pictureIndex: Int,
    threePaneSplitState: ThreePaneSplitState,
    lazyListState: LazyListState,
    infoListState: LazyListState,
    relatedGridState: LazyGridState,
    currPageState: State<Int>,
    isBarVisible: Boolean,
    isAnyBlocked: Boolean,
    showPreviewControls: Boolean,
    innerBottomPadding: Dp,
    relatedIllusts: LazyPagingItems<Illust>,
    relatedGridCells: GridCells,
    navToPictureScreen: NavigateToHorizontalPictureScreen,
    onCommitThreePaneSplit: (leftFraction: Float, rightFraction: Float) -> Unit,
    onBack: () -> Unit,
    popBackToHomeScreen: () -> Unit,
    onMore: () -> Unit,
    toolbar: @Composable () -> Unit,
    imageItems: LazyListScope.() -> Unit,
    infoItems: LazyListScope.(
        margin: Dp,
        userSpanCount: Int,
        compactAuthorHeader: Boolean,
    ) -> Unit,
    modifier: Modifier = Modifier,
) {
    val outerPaneInfo = currentPaneLayoutInfo()
    val density = LocalDensity.current
    val leftPaneInfo = remember(outerPaneInfo, density, threePaneSplitState) {
        outerPaneInfo.splitThreePaneChild(
            pane = ThreePaneSlot.Left,
            density = density,
            minLeftWidth = PictureThreePaneMinInfoWidth,
            minCenterWidth = PictureThreePaneMinImageWidth,
            minRightWidth = PictureThreePaneMinRelatedWidth,
            leftFractionProvider = { threePaneSplitState.leftFraction },
            rightFractionProvider = { threePaneSplitState.rightFraction },
        )
    }
    val centerPaneInfo = remember(outerPaneInfo, density, threePaneSplitState) {
        outerPaneInfo.splitThreePaneChild(
            pane = ThreePaneSlot.Center,
            density = density,
            minLeftWidth = PictureThreePaneMinInfoWidth,
            minCenterWidth = PictureThreePaneMinImageWidth,
            minRightWidth = PictureThreePaneMinRelatedWidth,
            leftFractionProvider = { threePaneSplitState.leftFraction },
            rightFractionProvider = { threePaneSplitState.rightFraction },
        )
    }
    val rightPaneInfo = remember(outerPaneInfo, density, threePaneSplitState) {
        outerPaneInfo.splitThreePaneChild(
            pane = ThreePaneSlot.Right,
            density = density,
            minLeftWidth = PictureThreePaneMinInfoWidth,
            minCenterWidth = PictureThreePaneMinImageWidth,
            minRightWidth = PictureThreePaneMinRelatedWidth,
            leftFractionProvider = { threePaneSplitState.leftFraction },
            rightFractionProvider = { threePaneSplitState.rightFraction },
        )
    }
    val expectedWidth = outerPaneInfo.size.width
        .takeIf { it.isSpecified && it.value.isFinite() && it > 0.dp }
        ?: Dp.Unspecified

    ResizableThreePaneLayout(
        state = threePaneSplitState,
        minLeftWidth = PictureThreePaneMinInfoWidth,
        minCenterWidth = PictureThreePaneMinImageWidth,
        minRightWidth = PictureThreePaneMinRelatedWidth,
        modifier = modifier,
        expectedWidth = expectedWidth,
        onCommit = onCommitThreePaneSplit,
        left = {
            CompositionLocalProvider(LocalPaneLayoutInfo provides leftPaneInfo) {
                PictureThreePaneInfoColumn(
                    infoListState = infoListState,
                    toolbar = toolbar,
                    infoItems = infoItems,
                    modifier = Modifier.testTag(PICTURE_THREE_PANE_INFO_TAG),
                )
            }
        },
        center = {
            CompositionLocalProvider(LocalPaneLayoutInfo provides centerPaneInfo) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag(PICTURE_THREE_PANE_IMAGE_TAG),
                ) {
                    LazyColumn(
                        state = lazyListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = innerBottomPadding + 16.dp),
                        content = imageItems,
                    )
                    CapturedAnimatedVisibility(
                        visible = showPreviewControls,
                        enter = fadeIn(),
                        exit = fadeOut(),
                    ) {
                        PictureTopBar(
                            illust = illust,
                            currPageState = currPageState,
                            isBarVisible = isBarVisible,
                            isBlocked = isAnyBlocked,
                            onBack = onBack,
                            popBackToHomeScreen = popBackToHomeScreen,
                            onMore = onMore,
                            applyHorizontalCutout = false,
                        )
                    }
                }
            }
        },
        right = {
            CompositionLocalProvider(LocalPaneLayoutInfo provides rightPaneInfo) {
                PictureThreePaneRelatedColumn(
                    pictureIndex = pictureIndex,
                    relatedGridState = relatedGridState,
                    relatedIllusts = relatedIllusts,
                    relatedGridCells = relatedGridCells,
                    navToPictureScreen = navToPictureScreen,
                    modifier = Modifier.testTag(PICTURE_THREE_PANE_RELATED_TAG),
                )
            }
        },
    )
}

@Composable
private fun PictureThreePaneInfoColumn(
    infoListState: LazyListState,
    toolbar: @Composable () -> Unit,
    infoItems: LazyListScope.(
        margin: Dp,
        userSpanCount: Int,
        compactAuthorHeader: Boolean,
    ) -> Unit,
    modifier: Modifier = Modifier,
) {
    val metrics by rememberPictureInfoLayoutMetrics(
        paneInfo = currentPaneLayoutInfo(),
        narrowMargin = 16.dp,
    )
    // 三栏左栏位于物理最左侧，按物理 Top + Left 消费状态栏与挖孔安全区，避免 RTL 下避让错边。
    val leftSafeInsets = WindowInsets.statusBars
        .only(WindowInsetsSides.Top)
        .union(WindowInsets.displayCutout.only(WindowInsetsSides.Top + WindowInsetsSides.Left))
    val leftToolbarCutout = WindowInsets.displayCutout.only(WindowInsetsSides.Left)
    ArtworkDetailList(
        state = infoListState,
        toolbar = toolbar,
        modifier = modifier,
        safeAreaInsets = leftSafeInsets,
        toolbarSafeAreaInsets = leftToolbarCutout,
    ) {
        infoItems(
            metrics.margin,
            metrics.userSpanCount,
            metrics.compactAuthorHeader,
        )
    }
}

@Composable
private fun PictureThreePaneRelatedColumn(
    pictureIndex: Int,
    relatedGridState: LazyGridState,
    relatedIllusts: LazyPagingItems<Illust>,
    relatedGridCells: GridCells,
    navToPictureScreen: NavigateToHorizontalPictureScreen,
    modifier: Modifier = Modifier,
) {
    val rightPaneInfo = currentPaneLayoutInfo()
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    // 三栏右栏位于物理最右侧且无底部悬浮工具栏，需独立消费顶部、物理右侧与底部导航栏安全区。
    val rightSafeInsets = WindowInsets.statusBars
        .only(WindowInsetsSides.Top)
        .union(WindowInsets.displayCutout.only(WindowInsetsSides.Top + WindowInsetsSides.Right))
        .union(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
    val rightCutoutInsets = WindowInsets.displayCutout.only(WindowInsetsSides.Right)

    val gridMetrics by remember(
        rightPaneInfo,
        relatedGridCells,
        density,
        layoutDirection,
        rightCutoutInsets,
    ) {
        derivedStateOf {
            computeThreePaneRelatedGridMetrics(
                paneWidth = rightPaneInfo.size.width,
                rightInsetPx = rightCutoutInsets.getRight(density, layoutDirection),
                edgePadding = 16.dp,
                cardGap = IllustGridSpacing.Thumbnail,
                gridCells = relatedGridCells,
                density = density,
            )
        }
    }

    // 追踪变列前的首个可见项与行内相对偏移，避免 2↔3 列行高骤降时沿用旧像素偏移整行跳过。
    val scrollSnapshot = remember {
        object {
            var spanCount: Int = 0
            var rowStridePx: Int = 0
            var firstIndex: Int = 0
            var firstOffset: Int = 0
        }
    }
    LaunchedEffect(relatedGridState) {
        snapshotFlow {
            Triple(
                relatedGridState.firstVisibleItemIndex,
                relatedGridState.firstVisibleItemScrollOffset,
                gridMetrics,
            )
        }.collectLatest { (index, offset, currentMetrics) ->
            if (scrollSnapshot.spanCount == 0 || scrollSnapshot.spanCount == currentMetrics.spanCount) {
                scrollSnapshot.spanCount = currentMetrics.spanCount
                scrollSnapshot.rowStridePx = currentMetrics.rowStridePx
                scrollSnapshot.firstIndex = index
                scrollSnapshot.firstOffset = offset
            }
        }
    }
    LaunchedEffect(gridMetrics.spanCount) {
        val oldSpan = scrollSnapshot.spanCount
        val oldStride = scrollSnapshot.rowStridePx
        if (oldSpan > 0 && oldSpan != gridMetrics.spanCount) {
            val anchorIndex = scrollSnapshot.firstIndex
            val oldOffset = scrollSnapshot.firstOffset
            scrollSnapshot.spanCount = gridMetrics.spanCount
            scrollSnapshot.rowStridePx = gridMetrics.rowStridePx
            if (anchorIndex >= 1 && oldStride > 0) {
                val fraction = (oldOffset.toFloat() / oldStride.toFloat()).coerceIn(0f, 1f)
                val targetOffset = (fraction * gridMetrics.rowStridePx).roundToInt().coerceAtLeast(0)
                relatedGridState.scrollToItem(anchorIndex, targetOffset)
                scrollSnapshot.firstOffset = targetOffset
            }
        } else if (oldSpan == 0) {
            scrollSnapshot.spanCount = gridMetrics.spanCount
            scrollSnapshot.rowStridePx = gridMetrics.rowStridePx
        }
    }

    val contentPadding = rememberAbsoluteSafePadding(
        top = 12.dp,
        bottom = 16.dp,
        left = 16.dp,
        right = 16.dp,
        insets = rightSafeInsets,
    )
    val overlaySafePadding = rememberAbsoluteSafePadding(insets = rightSafeInsets)

    Box(modifier = modifier.fillMaxSize()) {
        LazyVerticalGrid(
            state = relatedGridState,
            columns = relatedGridCells,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(IllustGridSpacing.Thumbnail),
            horizontalArrangement = Arrangement.spacedBy(IllustGridSpacing.Thumbnail),
        ) {
            item(
                key = KEY_ILLUST_RELATED_TITLE,
                span = { GridItemSpan(maxLineSpan) },
            ) {
                SectionHeader(
                    text = stringResource(RStrings.related_artworks),
                    modifier = Modifier.padding(start = 4.dp, bottom = 4.dp),
                )
            }
            illustGrid(
                illusts = relatedIllusts,
                navToPictureScreen = navToPictureScreen,
                sharedElementGroup = "picture:$pictureIndex:related",
                enableLoading = false,
            )
            if (
                relatedIllusts.itemCount > 0 &&
                relatedIllusts.loadState.refresh is LoadState.NotLoading &&
                relatedIllusts.loadState.append !is LoadState.NotLoading
            ) {
                item(
                    key = "related_append_state",
                    span = { GridItemSpan(maxLineSpan) },
                ) {
                    PagingAppendState(
                        loadStates = relatedIllusts.loadState,
                        itemCount = relatedIllusts.itemCount,
                        onRetry = relatedIllusts::retry,
                    )
                }
            }
        }
        PagingContentState(
            loadStates = relatedIllusts.loadState,
            itemCount = relatedIllusts.itemCount,
            onRetry = relatedIllusts::retry,
            modifier = Modifier
                .fillMaxSize()
                .padding(overlaySafePadding),
        )
        VerticalScrollbar(
            state = relatedGridState,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(overlaySafePadding),
        )
    }
}
