package com.mrl.pixiv.manga

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import com.mrl.pixiv.common.compose.IllustGridDefaults
import com.mrl.pixiv.common.compose.IllustGridSpacing
import com.mrl.pixiv.common.compose.layout.LocalPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.effectiveBottomBaseline
import com.mrl.pixiv.common.compose.ui.ContentPullToRefreshBox
import com.mrl.pixiv.common.compose.ui.PagingAppendState
import com.mrl.pixiv.common.compose.ui.PagingContentState
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.manga.MangaSeriesDetail
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.reading_manga_chapters_empty
import org.jetbrains.compose.resources.stringResource

internal val MangaSeriesWideSidebarWidth = 320.dp
internal val MangaSeriesWidePaneSpacing = 24.dp
internal const val MANGA_SERIES_WIDE_SIDEBAR_TAG = "manga_series_wide_sidebar"
internal const val MANGA_SERIES_WIDE_CHAPTERS_TAG = "manga_series_wide_chapters"
internal const val MANGA_SERIES_NARROW_GRID_TAG = "manga_series_narrow_grid"

/**
 * 宽窗格（>= 840dp）漫画系列横向双区布局：
 * - 左侧固定 320dp 粘性系列信息栏，支持独立纵向滚动以防矮窗口裁切；
 * - 右侧章节网格重新注入扣除左栏与间距后的 [LocalPaneLayoutInfo]，驱动精确列数与卡片间距。
 */
@Composable
internal fun MangaSeriesWideBody(
    detail: MangaSeriesDetail,
    updating: Boolean,
    mutationError: String?,
    works: LazyPagingItems<Illust>,
    gridState: LazyGridState,
    sidebarBottomPadding: Dp,
    chaptersBottomPadding: Dp,
    onAuthorClick: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    chapterContent: @Composable (Illust, Int) -> Unit,
) {
    val paneInfo = currentPaneLayoutInfo()
    val edgePadding = IllustGridSpacing.edgePadding(paneInfo)
    val bottomBaseline = effectiveBottomBaseline()
    // 向右侧章节网格注入扣除左栏 320dp、起始边距与栏间空隙后的实际可用窗格尺寸。
    val chaptersPaneInfo = remember(paneInfo, edgePadding) {
        paneInfo.withSizeProvider {
            val parentSize = paneInfo.size
            DpSize(
                width = (parentSize.width - edgePadding - MangaSeriesWideSidebarWidth - MangaSeriesWidePaneSpacing)
                    .coerceAtLeast(0.dp),
                height = parentSize.height,
            )
        }.copy(isSplit = true)
    }

    Row(
        modifier = modifier
            .fillMaxSize()
            .padding(start = edgePadding),
        horizontalArrangement = Arrangement.spacedBy(MangaSeriesWidePaneSpacing),
    ) {
        Column(
            modifier = Modifier
                .width(MangaSeriesWideSidebarWidth)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(top = 8.dp, bottom = sidebarBottomPadding)
                .testTag(MANGA_SERIES_WIDE_SIDEBAR_TAG),
        ) {
            MangaSeriesHeader(
                series = detail,
                updating = updating,
                error = mutationError,
                onAuthorClick = onAuthorClick,
                onToggleWatchlist = onToggleWatchlist,
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .testTag(MANGA_SERIES_WIDE_CHAPTERS_TAG),
        ) {
            CompositionLocalProvider(LocalPaneLayoutInfo provides chaptersPaneInfo) {
                val rightPaneInfo = currentPaneLayoutInfo()
                // 横/竖屏列数偏好沿用外层窗格方向，避免扣除 320dp 左栏后把横屏宽窗格误判为竖屏并锁死 2 列；
                // 同时标记 isSplit = true，确保固定列数偏好受最小 150dp 单元宽约束。
                val chapterLayout = IllustGridDefaults.relatedLayoutParameters(paneInfo.copy(isSplit = true))
                val chapterCardGap = IllustGridSpacing.cardGap(rightPaneInfo)

                ContentPullToRefreshBox(
                    scrollableState = gridState,
                    modifier = Modifier.fillMaxSize(),
                    isRefreshing = works.loadState.refresh is LoadState.Loading,
                    hasContent = works.itemCount > 0,
                    onRefresh = onRefresh,
                ) {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = chapterLayout.gridCells,
                        horizontalArrangement = Arrangement.spacedBy(chapterCardGap),
                        verticalArrangement = Arrangement.spacedBy(chapterCardGap),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            top = 8.dp,
                            end = edgePadding,
                            bottom = chaptersBottomPadding,
                        ),
                    ) {
                        items(
                            count = works.itemCount,
                            key = { index -> "chapter_${index}_${works.peek(index)?.id}" },
                        ) { index ->
                            works[index]?.let { illust ->
                                chapterContent(illust, index)
                            }
                        }
                        if (
                            works.itemCount > 0 &&
                            works.loadState.refresh is LoadState.NotLoading &&
                            works.loadState.append !is LoadState.NotLoading
                        ) {
                            item(key = "append_state", span = { GridItemSpan(maxLineSpan) }) {
                                PagingAppendState(
                                    loadStates = works.loadState,
                                    itemCount = works.itemCount,
                                    onRetry = works::retry,
                                )
                            }
                        }
                    }
                    PagingContentState(
                        loadStates = works.loadState,
                        itemCount = works.itemCount,
                        onRetry = works::retry,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                end = edgePadding,
                                bottom = if (works.itemCount > 0) chaptersBottomPadding else bottomBaseline,
                            ),
                        emptyMessage = stringResource(RStrings.reading_manga_chapters_empty),
                    )
                    VerticalScrollbar(
                        state = gridState,
                        modifier = Modifier.align(Alignment.CenterEnd),
                    )
                }
            }
        }
    }
}
