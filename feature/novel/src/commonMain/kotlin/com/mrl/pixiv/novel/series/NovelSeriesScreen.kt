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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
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
import com.mrl.pixiv.common.repository.BlockingRepositoryV2
import com.mrl.pixiv.common.repository.viewmodel.bookmark.BookmarkState
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.novel_series_chapter_count
import com.mrl.pixiv.strings.novel_series_chapters_hidden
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
    )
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
            Box(modifier = Modifier.fillMaxSize()) {
                val showStateBelowHeader = novels.itemCount == 0 && detail != null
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
                    modifier = Modifier.fillMaxSize(),
                    state = gridState,
                    contentPadding = PaddingValues(
                        start = CardListSpacing.edgePadding(),
                        top = 8.dp,
                        end = CardListSpacing.edgePadding(),
                        bottom = paddingValues.calculateBottomPadding() + 24.dp,
                    ),
                ) {
                    // 首帧保留头部槽位，避免数据到达时改变列表的滚动锚点。
                    item(key = SERIES_HEADER_KEY, span = { GridItemSpan(maxLineSpan) }) {
                        if (detail != null) {
                            InfoGroup(
                                modifier = Modifier.onPlaced {
                                    headerCoordinates = it
                                    updateTitleBottom()
                                },
                            ) {
                                Text(
                                    text = detail.title,
                                    style = MaterialTheme.typography.headlineSmall,
                                    modifier = Modifier.onPlaced {
                                        titleCoordinates = it
                                        updateTitleBottom()
                                    },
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
                                    val onAuthorClick = {
                                        navigationManager.navigateToProfileDetailScreen(detail.user.id)
                                    }
                                    Row(
                                        modifier = Modifier
                                            .weight(1f, fill = false)
                                            .padding(end = 12.dp)
                                            .clip(MaterialTheme.shapes.small)
                                            .clickable(onClick = onAuthorClick)
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        UserAvatar(
                                            url = detail.user.profileImageUrls.medium,
                                            modifier = Modifier.size(28.dp),
                                            onClick = onAuthorClick,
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
                                    onClick = viewModel::toggleWatchlist,
                                    modifier = Modifier.fillMaxWidth(),
                                    isUpdating = state.isUpdatingWatchlist,
                                )
                            }
                        }
                    }

                    if (readingTarget != null) {
                        item(key = "continue_reading", span = { GridItemSpan(maxLineSpan) }) {
                            NovelSeriesContinueReadingCard(
                                progress = readingTarget,
                                onClick = {
                                    navigationManager.navigateToNovelDetailScreen(readingTarget.novelId)
                                },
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
                            if (lastRead?.novelId == novel.id) {
                                Text(
                                    stringResource(RStrings.novel_series_last_read),
                                    color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                            NovelItem(
                                novel = novel,
                                showSeriesTitle = false,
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
                if (!showStateBelowHeader) {
                    PagingContentState(
                        loadStates = novels.loadState,
                        itemCount = novels.itemCount,
                        onRetry = novels::retry,
                        modifier = Modifier.fillMaxSize().padding(bottom = paddingValues.calculateBottomPadding()),
                        emptyMessage = emptyMessage,
                    )
                }
                VerticalScrollbar(
                    state = gridState,
                    modifier = Modifier.align(Alignment.CenterEnd),
                )
            }
        }
    }
}
