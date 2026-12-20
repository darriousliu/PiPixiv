package com.mrl.pixiv.novel.series

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.pulltorefresh.PullToRefreshState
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
import androidx.paging.compose.itemKey
import com.mrl.pixiv.common.compose.IllustGridSpacing
import com.mrl.pixiv.common.compose.layout.LocalPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.effectiveBottomBaseline
import com.mrl.pixiv.common.compose.ui.ContentPullToRefreshBox
import com.mrl.pixiv.common.compose.ui.PagingAppendState
import com.mrl.pixiv.common.compose.ui.PagingContentState
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.compose.ui.novel.NovelGrid
import com.mrl.pixiv.common.data.Novel
import com.mrl.pixiv.common.data.Restrict
import com.mrl.pixiv.common.data.novel.NovelSeriesDetail
import com.mrl.pixiv.common.repository.NovelSeriesReadingProgress
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.novel_series_chapters_hidden
import org.jetbrains.compose.resources.stringResource

internal val NovelSeriesWideSidebarWidth = 320.dp
internal val NovelSeriesWidePaneSpacing = 24.dp
internal const val NOVEL_SERIES_WIDE_SIDEBAR_TAG = "novel_series_wide_sidebar"
internal const val NOVEL_SERIES_WIDE_CHAPTERS_TAG = "novel_series_wide_chapters"
internal const val NOVEL_SERIES_NARROW_LIST_TAG = "novel_series_narrow_list"

/**
 * 独立宽窗格（>= 840dp）小说系列横向双区布局：
 * - 左侧固定 320dp 粘性信息栏（独立纵向滚动），复用真实无封面 [NovelSeriesHeader] 与纯文字 [NovelSeriesContinueReadingCard]；
 * - 右侧通过 [com.mrl.pixiv.common.compose.layout.PaneLayoutInfo.withSizeProvider] 注入扣除左栏与间距后的
 *   [LocalPaneLayoutInfo]，使用 [NovelGrid] 自适应排布章节并保留卡片正上方外部的当前/上次阅读标记。
 */
@Composable
internal fun NovelSeriesWideBody(
    state: NovelSeriesState,
    detail: NovelSeriesDetail,
    readingTarget: NovelSeriesReadingProgress?,
    novels: LazyPagingItems<Novel>,
    gridState: LazyGridState,
    pullRefreshState: PullToRefreshState,
    sidebarBottomPadding: Dp,
    chaptersBottomPadding: Dp,
    onChapterClick: (Long) -> Unit,
    onAuthorClick: (Long) -> Unit,
    onToggleWatchlist: () -> Unit,
    onRefresh: () -> Unit,
    onBookmarkClick: (Novel, Boolean, Restrict, List<String>?) -> Unit,
    modifier: Modifier = Modifier,
    currentNovelId: Long? = null,
) {
    val paneInfo = currentPaneLayoutInfo()
    val edgePadding = IllustGridSpacing.edgePadding(paneInfo)
    val bottomBaseline = effectiveBottomBaseline()
    val emptyMessage = if (
        shouldExplainHiddenChapters(
            refreshDone = novels.loadState.refresh is LoadState.NotLoading,
            visibleCount = novels.itemCount,
            hiddenCount = state.hiddenNovelIds.size,
        )
    ) {
        stringResource(RStrings.novel_series_chapters_hidden)
    } else {
        null
    }
    // 向右侧小说章节网格注入扣除左栏 320dp、起始边距与栏间空隙后的实际可用窗格尺寸。
    val chaptersPaneInfo = remember(paneInfo, edgePadding) {
        paneInfo.withSizeProvider {
            val parentSize = paneInfo.size
            DpSize(
                width = (parentSize.width - edgePadding - NovelSeriesWideSidebarWidth - NovelSeriesWidePaneSpacing)
                    .coerceAtLeast(0.dp),
                height = parentSize.height,
            )
        }.copy(isSplit = true)
    }

    Row(
        modifier = modifier
            .fillMaxSize()
            .padding(start = edgePadding),
        horizontalArrangement = Arrangement.spacedBy(NovelSeriesWidePaneSpacing),
    ) {
        Column(
            modifier = Modifier
                .width(NovelSeriesWideSidebarWidth)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(top = 8.dp, bottom = sidebarBottomPadding)
                .testTag(NOVEL_SERIES_WIDE_SIDEBAR_TAG),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            NovelSeriesHeader(
                detail = detail,
                isUpdatingWatchlist = state.isUpdatingWatchlist,
                onAuthorClick = onAuthorClick,
                onToggleWatchlist = onToggleWatchlist,
            )
            if (readingTarget != null) {
                NovelSeriesContinueReadingCard(
                    progress = readingTarget,
                    onClick = { onChapterClick(readingTarget.novelId) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .testTag(NOVEL_SERIES_WIDE_CHAPTERS_TAG),
        ) {
            CompositionLocalProvider(LocalPaneLayoutInfo provides chaptersPaneInfo) {
                ContentPullToRefreshBox(
                    scrollableState = gridState,
                    isRefreshing = novels.loadState.refresh is LoadState.Loading,
                    hasContent = novels.itemCount > 0,
                    onRefresh = onRefresh,
                    state = pullRefreshState,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    NovelGrid(
                        contentPadding = PaddingValues(
                            top = 8.dp,
                            end = edgePadding,
                            bottom = chaptersBottomPadding,
                        ),
                        modifier = Modifier.fillMaxSize(),
                        state = gridState,
                    ) {
                        items(
                            count = novels.itemCount,
                            key = novels.itemKey { it.id },
                        ) { index ->
                            val novel = novels[index] ?: return@items
                            NovelSeriesChapterItem(
                                novel = novel,
                                currentNovelId = currentNovelId,
                                lastReadNovelId = state.lastRead?.novelId,
                                onChapterClick = onChapterClick,
                                onBookmarkClick = onBookmarkClick,
                            )
                        }
                        if (
                            novels.itemCount > 0 &&
                            novels.loadState.refresh is LoadState.NotLoading &&
                            novels.loadState.append !is LoadState.NotLoading
                        ) {
                            item(key = "append_state", span = { GridItemSpan(maxLineSpan) }) {
                                PagingAppendState(
                                    loadStates = novels.loadState,
                                    itemCount = novels.itemCount,
                                    onRetry = novels::retry,
                                )
                            }
                        }
                    }
                    PagingContentState(
                        loadStates = novels.loadState,
                        itemCount = novels.itemCount,
                        onRetry = novels::retry,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                end = edgePadding,
                                bottom = if (novels.itemCount > 0) chaptersBottomPadding else bottomBaseline,
                            ),
                        emptyMessage = emptyMessage,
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
