package com.mrl.pixiv.latest

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import coil3.compose.AsyncImage
import com.mrl.pixiv.common.compose.layout.effectiveBottomBaseline
import com.mrl.pixiv.common.compose.listener.KeyEventListener
import com.mrl.pixiv.common.compose.listener.keyboardScrollerController
import com.mrl.pixiv.common.compose.theme.workCardInset
import com.mrl.pixiv.common.compose.ui.ContentPullToRefreshBox
import com.mrl.pixiv.common.compose.ui.PagingAppendState
import com.mrl.pixiv.common.compose.ui.PagingContentState
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.compose.ui.novel.NovelGrid
import com.mrl.pixiv.common.compose.ui.novel.NovelItem
import com.mrl.pixiv.common.data.Novel
import com.mrl.pixiv.common.data.novel.NovelWatchlistSeries
import com.mrl.pixiv.common.kts.itemIndexKey
import com.mrl.pixiv.common.repository.viewmodel.bookmark.BookmarkState
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.novel_series_chapter_count
import com.mrl.pixiv.strings.novel_watchlist_empty
import com.mrl.pixiv.strings.switch_to_latest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun NewNovelPage(
    refreshFlow: SharedFlow<LatestPage>,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
    viewModel: LatestViewModel = koinViewModel(),
) {
    NovelFeedPage(
        page = LatestPage.NovelNew,
        novels = viewModel.newNovels,
        gridState = viewModel.newNovelGridState,
        refreshFlow = refreshFlow,
        bottomContentPadding = bottomContentPadding,
        modifier = modifier,
    )
}

@Composable
private fun NovelFeedPage(
    page: LatestPage,
    novels: Flow<PagingData<Novel>>,
    gridState: LazyGridState,
    refreshFlow: SharedFlow<LatestPage>,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val pagingItems = novels.collectAsLazyPagingItems()
    val pullRefreshState = rememberPullToRefreshState()
    val isRefreshing = pagingItems.loadState.refresh is LoadState.Loading
    val controller = remember(gridState) {
        keyboardScrollerController(gridState) {
            gridState.layoutInfo.viewportSize.height.toFloat()
        }
    }

    KeyEventListener(controller)

    LaunchedEffect(refreshFlow, page) {
        refreshFlow.collect { refreshedPage ->
            if (refreshedPage == page) {
                pagingItems.refresh()
            }
        }
    }

    ContentPullToRefreshBox(
        scrollableState = gridState,
        hasContent = pagingItems.itemCount > 0,
        isRefreshing = isRefreshing,
        onRefresh = pagingItems::refresh,
        modifier = modifier.fillMaxSize(),
        state = pullRefreshState,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            NovelGrid(
                modifier = Modifier.fillMaxSize(),
                state = gridState,
                contentPadding = latestNovelListPadding(bottomContentPadding),
            ) {
                items(
                    count = pagingItems.itemCount,
                    key = pagingItems.itemKey { it.id },
                ) { index ->
                    val novel = pagingItems[index] ?: return@items
                    NovelItem(
                        novel = novel,
                        onNovelClick = navigationManager::navigateToNovelDetailScreen,
                        onSeriesClick = navigationManager::navigateToNovelSeriesScreen,
                        onBookmarkClick = { isBookmarked, restrict, tags ->
                            if (isBookmarked) {
                                BookmarkState.deleteBookmarkNovel(novel.id)
                            } else {
                                BookmarkState.bookmarkNovel(novel.id, restrict, tags)
                            }
                        },
                    )
                }

                if (
                    pagingItems.itemCount > 0 &&
                    pagingItems.loadState.refresh is LoadState.NotLoading &&
                    pagingItems.loadState.append !is LoadState.NotLoading
                ) {
                    item(key = "append_state", span = { GridItemSpan(maxLineSpan) }) {
                        PagingAppendState(
                            loadStates = pagingItems.loadState,
                            itemCount = pagingItems.itemCount,
                            onRetry = pagingItems::retry,
                        )
                    }
                }
            }
            PagingContentState(
                loadStates = pagingItems.loadState,
                itemCount = pagingItems.itemCount,
                onRetry = pagingItems::retry,
                modifier = Modifier.padding(
                    bottom = if (pagingItems.itemCount > 0) bottomContentPadding else effectiveBottomBaseline(),
                ),
            )
            VerticalScrollbar(
                state = gridState,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

@Composable
fun NovelWatchlistPage(
    refreshFlow: SharedFlow<LatestPage>,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
    viewModel: LatestViewModel = koinViewModel(),
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val watchlist = viewModel.novelWatchlist.collectAsLazyPagingItems()
    val gridState = viewModel.watchlistNovelGridState
    val pullRefreshState = rememberPullToRefreshState()
    val isRefreshing = watchlist.loadState.refresh is LoadState.Loading
    val controller = remember(gridState) {
        keyboardScrollerController(gridState) {
            gridState.layoutInfo.viewportSize.height.toFloat()
        }
    }

    KeyEventListener(controller)

    LaunchedEffect(refreshFlow) {
        refreshFlow.collect { page ->
            if (page == LatestPage.NovelWatchlist) {
                watchlist.refresh()
            }
        }
    }

    ContentPullToRefreshBox(
        scrollableState = gridState,
        hasContent = watchlist.itemCount > 0,
        isRefreshing = isRefreshing,
        onRefresh = watchlist::refresh,
        modifier = modifier.fillMaxSize(),
        state = pullRefreshState,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            NovelGrid(
                modifier = Modifier.fillMaxSize(),
                state = gridState,
                contentPadding = latestNovelListPadding(bottomContentPadding),
            ) {
                items(
                    count = watchlist.itemCount,
                    key = watchlist.itemIndexKey { index, item ->
                        item.id ?: "masked_${index}_${item.maskText.orEmpty()}"
                    },
                ) { index ->
                    val series = watchlist[index] ?: return@items
                    NovelWatchlistItem(
                        series = series,
                        onSeriesClick = navigationManager::navigateToNovelSeriesScreen,
                        onLatestNovelClick = navigationManager::navigateToNovelDetailScreen,
                    )
                }

                if (
                    watchlist.itemCount > 0 &&
                    watchlist.loadState.refresh is LoadState.NotLoading &&
                    watchlist.loadState.append !is LoadState.NotLoading
                ) {
                    item(key = "append_state", span = { GridItemSpan(maxLineSpan) }) {
                        PagingAppendState(
                            loadStates = watchlist.loadState,
                            itemCount = watchlist.itemCount,
                            onRetry = watchlist::retry,
                        )
                    }
                }
            }
            PagingContentState(
                loadStates = watchlist.loadState,
                itemCount = watchlist.itemCount,
                onRetry = watchlist::retry,
                modifier = Modifier.padding(
                    bottom = if (watchlist.itemCount > 0) bottomContentPadding else effectiveBottomBaseline(),
                ),
                emptyMessage = stringResource(RStrings.novel_watchlist_empty),
            )
            VerticalScrollbar(
                state = gridState,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

@Composable
internal fun NovelWatchlistItem(
    series: NovelWatchlistSeries,
    onSeriesClick: (Long) -> Unit,
    onLatestNovelClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val seriesId = series.id?.takeIf { it > 0L }
    val canOpenSeries = seriesId != null && !series.isMasked

    ElevatedCard(
        onClick = { seriesId?.let(onSeriesClick) },
        modifier = modifier.fillMaxWidth(),
        enabled = canOpenSeries,
        shape = MaterialTheme.shapes.large,
    ) {
        if (series.isMasked) {
            Text(
                text = series.maskText.orEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@ElevatedCard
        }

        Box(modifier = Modifier.fillMaxWidth()) {
            // 前景内容决定卡片自然高度，避免 IntrinsicSize.Min 被 AsyncImage 解码位图高度撑高。
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp)
                    .padding(start = 96.dp, top = 12.dp, end = 12.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = series.title.orEmpty(),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                series.user?.let { user ->
                    Text(
                        text = user.name,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            RStrings.novel_series_chapter_count,
                            series.publishedContentCount ?: 0,
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    series.lastPublishedContentDatetime
                        ?.takeIf(String::isNotBlank)
                        ?.take(10)
                        ?.let { date ->
                            Text(
                                text = date,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                }
                series.latestContentId?.takeIf { it > 0L }?.let { novelId ->
                    TextButton(
                        onClick = { onLatestNovelClick(novelId) },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.align(Alignment.End),
                        contentPadding = ButtonDefaults.TextButtonContentPadding,
                    ) {
                        Text(text = stringResource(RStrings.switch_to_latest))
                    }
                }
            }

            // 左侧封面贴合卡片实测高度，不参与整卡高度测量。
            Box(modifier = Modifier.matchParentSize()) {
                if (series.url.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(84.dp)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.workCardInset),
                    )
                } else {
                    AsyncImage(
                        model = series.url,
                        contentDescription = series.title,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(84.dp)
                            .fillMaxHeight(),
                        contentScale = ContentScale.Crop,
                    )
                }
            }
        }
    }
}
