@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.mrl.pixiv.novel.series

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.mrl.pixiv.common.compose.CardListSpacing
import com.mrl.pixiv.common.compose.layout.pageViewportPadding
import com.mrl.pixiv.common.compose.ui.ContentPullToRefreshBox
import com.mrl.pixiv.common.compose.ui.InfoGroup
import com.mrl.pixiv.common.compose.ui.PagingAppendState
import com.mrl.pixiv.common.compose.ui.PagingContentState
import com.mrl.pixiv.common.compose.ui.SeriesWatchButton
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.compose.ui.image.UserAvatar
import com.mrl.pixiv.common.compose.ui.novel.NovelGrid
import com.mrl.pixiv.common.compose.ui.novel.NovelItem
import com.mrl.pixiv.common.data.Novel
import com.mrl.pixiv.common.data.novel.NovelSeriesDetail
import com.mrl.pixiv.common.repository.BlockingRepositoryV2
import com.mrl.pixiv.common.repository.viewmodel.bookmark.BookmarkState
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.novel_series_chapter_count
import com.mrl.pixiv.strings.novel_series_chapters_hidden
import com.mrl.pixiv.strings.novel_series_current_chapter
import com.mrl.pixiv.strings.novel_series_last_read
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.math.roundToInt

@Composable
fun NovelSeriesScreen(
    seriesId: Long,
    modifier: Modifier = Modifier,
    viewModel: NovelSeriesViewModel = koinViewModel { parametersOf(seriesId) },
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val novels = viewModel.novels.collectAsLazyPagingItems()
    val gridState = rememberLazyGridState()
    val pullRefreshState = rememberPullToRefreshState()
    val isRefreshing = novels.loadState.refresh is LoadState.Loading
    val detail = state.detail
    var headerCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var titleCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var titleBottomInItem by remember { mutableStateOf<Int?>(null) }

    // 头部与标题的放置回调先后不定，任一方放置后都重算标题底边在头部内的位置。
    fun updateTitleBottom() {
        val header = headerCoordinates
        val title = titleCoordinates
        if (header != null && title != null && header.isAttached && title.isAttached) {
            titleBottomInItem = header.localPositionOf(title, Offset.Zero).y.roundToInt() + title.size.height
        }
    }
    val headerTitleVisible by remember(gridState) {
        derivedStateOf {
            val layoutInfo = gridState.layoutInfo
            val headerItemOffset = layoutInfo.visibleItemsInfo.firstOrNull { it.key == SERIES_HEADER_KEY }?.offset?.y
            layoutInfo.totalItemsCount == 0 || isSeriesHeaderTitleVisible(
                headerItemOffset = headerItemOffset,
                titleBottomInItem = titleBottomInItem,
                viewportStartOffset = layoutInfo.viewportStartOffset,
            )
        }
    }
    val showTitle = shouldShowSeriesTopBarTitle(detail != null, headerTitleVisible)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    AnimatedVisibility(
                        visible = showTitle,
                        enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
                        exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
                    ) {
                        if (detail != null) {
                            Text(
                                text = detail.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = navigationManager::popBackStack,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(RStrings.back),
                        )
                    }
                },
            )
        },
    ) { paddingValues ->
        ContentPullToRefreshBox(
            isRefreshing = isRefreshing,
            hasContent = novels.itemCount > 0,
            onRefresh = novels::refresh,
            state = pullRefreshState,
            modifier = Modifier
                .fillMaxSize()
                .pageViewportPadding(paddingValues),
        ) {
            NovelSeriesList(
                state = state,
                novels = novels,
                gridState = gridState,
                contentPadding = PaddingValues(
                    start = CardListSpacing.edgePadding(),
                    top = 8.dp,
                    end = CardListSpacing.edgePadding(),
                    bottom = paddingValues.calculateBottomPadding() + 24.dp,
                ),
                onChapterClick = navigationManager::navigateToNovelDetailScreen,
                onAuthorClick = navigationManager::navigateToProfileDetailScreen,
                onToggleWatchlist = viewModel::toggleWatchlist,
                modifier = Modifier.fillMaxSize(),
                overlayStateBottomPadding = paddingValues.calculateBottomPadding(),
                headerModifier = Modifier.onPlaced {
                    headerCoordinates = it
                    updateTitleBottom()
                },
                titleModifier = Modifier.onPlaced {
                    titleCoordinates = it
                    updateTitleBottom()
                },
            )
        }
    }
}

/**
 * 系列页和阅读器目录弹层共用的章节列表：头部、继续阅读卡、章节和分页状态。
 *
 * @param currentNovelId 阅读器里正在读的章节。传入后这一章标为「当前章节」，首次加载时滚到它附近。
 * @param inlineContentState 加载、空和错误状态始终排在头部下方的列表项里，不铺满整个视口。
 *   弹层高度跟随内容，用这种方式。
 */
@Composable
internal fun NovelSeriesList(
    state: NovelSeriesState,
    novels: LazyPagingItems<Novel>,
    gridState: LazyGridState,
    contentPadding: PaddingValues,
    onChapterClick: (Long) -> Unit,
    onAuthorClick: (Long) -> Unit,
    onToggleWatchlist: () -> Unit,
    modifier: Modifier = Modifier,
    currentNovelId: Long? = null,
    inlineContentState: Boolean = false,
    overlayStateBottomPadding: Dp = 0.dp,
    headerModifier: Modifier = Modifier,
    titleModifier: Modifier = Modifier,
) {
    val detail = state.detail
    val lastRead = state.lastRead
    val isLastReadBlocked = if (lastRead != null) {
        BlockingRepositoryV2.collectNovelBlockAsState(lastRead.novelId)
    } else {
        false
    }
    val readingTarget = continueReadingTarget(
        lastRead = lastRead,
        hasDetail = detail != null,
        hiddenNovelIds = state.hiddenNovelIds,
        isLastReadBlocked = isLastReadBlocked,
        currentNovelId = currentNovelId,
    )
    val latestReadingTarget by rememberUpdatedState(readingTarget)
    // 只在第一次拿到章节时定位一次，之后加载的分页不再改动用户的滚动位置。
    var initialScrollHandled by remember { mutableStateOf(currentNovelId == null) }
    LaunchedEffect(novels.itemCount > 0) {
        if (initialScrollHandled || novels.itemCount == 0) return@LaunchedEffect
        initialScrollHandled = true
        val chapterIndex = (0 until novels.itemCount).indexOfFirst { novels.peek(it)?.id == currentNovelId }
        val firstChapterItemIndex = 1 + if (latestReadingTarget != null) 1 else 0
        novelSeriesInitialScrollIndex(chapterIndex, firstChapterItemIndex)?.let {
            gridState.scrollToItem(it)
        }
    }

    Box(modifier = modifier) {
        val showStateBelowHeader = novels.itemCount == 0 && (detail != null || inlineContentState)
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
        NovelGrid(
            modifier = if (inlineContentState) Modifier.fillMaxWidth() else Modifier.fillMaxSize(),
            state = gridState,
            contentPadding = contentPadding,
        ) {
            // 首帧保留头部槽位，避免数据到达时改变列表的滚动锚点。
            item(key = SERIES_HEADER_KEY, span = { GridItemSpan(maxLineSpan) }) {
                if (detail != null) {
                    NovelSeriesHeader(
                        detail = detail,
                        isUpdatingWatchlist = state.isUpdatingWatchlist,
                        onAuthorClick = onAuthorClick,
                        onToggleWatchlist = onToggleWatchlist,
                        modifier = headerModifier,
                        titleModifier = titleModifier,
                    )
                }
            }

            if (readingTarget != null) {
                item(key = "continue_reading", span = { GridItemSpan(maxLineSpan) }) {
                    NovelSeriesContinueReadingCard(
                        progress = readingTarget,
                        onClick = { onChapterClick(readingTarget.novelId) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            if (showStateBelowHeader) {
                item(key = "content_state", span = { GridItemSpan(maxLineSpan) }) {
                    PagingContentState(
                        loadStates = novels.loadState,
                        itemCount = novels.itemCount,
                        onRetry = novels::retry,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 240.dp),
                        emptyMessage = emptyMessage,
                    )
                }
            }

            items(
                count = novels.itemCount,
                key = novels.itemKey { it.id },
            ) { index ->
                val novel = novels[index] ?: return@items
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    when (novelSeriesChapterMark(novel.id, currentNovelId, lastRead?.novelId)) {
                        NovelSeriesChapterMark.Current -> RStrings.novel_series_current_chapter
                        NovelSeriesChapterMark.LastRead -> RStrings.novel_series_last_read
                        null -> null
                    }?.let { mark ->
                        Text(
                            stringResource(mark),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                    NovelItem(
                        novel = novel,
                        showSeriesTitle = false,
                        onNovelClick = onChapterClick,
                        // 系列内的卡片不显示系列名，用不到系列链接。
                        onSeriesClick = {},
                        onBookmarkClick = { isBookmarked, restrict, tags ->
                            if (isBookmarked) {
                                BookmarkState.deleteBookmarkNovel(novel.id)
                            } else {
                                BookmarkState.bookmarkNovel(novel.id, restrict, tags)
                            }
                        },
                    )
                }
            }

            if (
                novels.itemCount > 0 &&
                novels.loadState.refresh is LoadState.NotLoading &&
                novels.loadState.append !is LoadState.NotLoading
            ) {
                item(key = "append_state", span = { GridItemSpan(maxLineSpan) }) {
                    PagingAppendState(novels.loadState, novels.itemCount, novels::retry)
                }
            }
        }
        if (!showStateBelowHeader && !inlineContentState) {
            PagingContentState(
                loadStates = novels.loadState,
                itemCount = novels.itemCount,
                onRetry = novels::retry,
                modifier = Modifier.fillMaxSize().padding(bottom = overlayStateBottomPadding),
                emptyMessage = emptyMessage,
            )
        }
        // 跟随列表的实际高度，弹层里不会把列表撑满。
        Box(modifier = Modifier.matchParentSize()) {
            VerticalScrollbar(
                state = gridState,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

@Composable
private fun NovelSeriesHeader(
    detail: NovelSeriesDetail,
    isUpdatingWatchlist: Boolean,
    onAuthorClick: (Long) -> Unit,
    onToggleWatchlist: () -> Unit,
    modifier: Modifier = Modifier,
    titleModifier: Modifier = Modifier,
) {
    InfoGroup(modifier = modifier) {
        Text(
            text = detail.title,
            style = MaterialTheme.typography.headlineSmall,
            modifier = titleModifier,
        )
        if (detail.caption.isNotBlank()) {
            Text(
                text = detail.caption,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val onAuthorRowClick = { onAuthorClick(detail.user.id) }
            Row(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(end = 12.dp)
                    .clip(MaterialTheme.shapes.small)
                    .clickable(onClick = onAuthorRowClick)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                UserAvatar(
                    url = detail.user.profileImageUrls.medium,
                    modifier = Modifier.size(28.dp),
                    onClick = onAuthorRowClick,
                )
                Text(
                    text = detail.user.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = stringResource(
                    RStrings.novel_series_chapter_count,
                    detail.contentCount,
                ),
                style = MaterialTheme.typography.labelLarge,
            )
        }
        SeriesWatchButton(
            isWatching = detail.watchlistAdded,
            onClick = onToggleWatchlist,
            modifier = Modifier.fillMaxWidth(),
            isUpdating = isUpdatingWatchlist,
        )
    }
}
