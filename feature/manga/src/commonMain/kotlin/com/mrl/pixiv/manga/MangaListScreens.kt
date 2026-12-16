package com.mrl.pixiv.manga

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import coil3.compose.AsyncImage
import com.mrl.pixiv.common.compose.CardListSpacing
import com.mrl.pixiv.common.compose.IllustGridSpacing
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.effectiveBottomBaseline
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastMedium
import com.mrl.pixiv.common.compose.layout.pageContentWindowInsets
import com.mrl.pixiv.common.compose.layout.pageViewportPadding
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.theme.workCardColors
import com.mrl.pixiv.common.compose.theme.workCardInset
import com.mrl.pixiv.common.compose.ui.ContentPullToRefreshBox
import com.mrl.pixiv.common.compose.ui.PagingAppendState
import com.mrl.pixiv.common.compose.ui.PagingContentState
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.data.manga.MangaSeriesDetail
import com.mrl.pixiv.common.data.manga.MangaWatchlistEntry
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.convertUtcStringToLocalDateTime
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.reading_manga_empty
import com.mrl.pixiv.strings.reading_manga_episode_count
import com.mrl.pixiv.strings.reading_manga_latest
import com.mrl.pixiv.strings.reading_manga_user_series
import com.mrl.pixiv.strings.reading_manga_watchlist
import com.mrl.pixiv.strings.reading_manga_watchlist_empty
import com.mrl.pixiv.strings.reading_refresh
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

private val MangaListBottomPadding = 24.dp
private val MangaGridMinCellWidth = 320.dp
private val MangaGridMaxCellWidth = 460.dp

@Composable
fun MangaWatchlistScreen(
    modifier: Modifier = Modifier,
    viewModel: MangaWatchlistViewModel = koinViewModel(),
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val series = viewModel.series.collectAsLazyPagingItems()
    MangaListScaffold(
        title = stringResource(RStrings.reading_manga_watchlist),
        modifier = modifier,
        onBack = navigationManager::popBackStack,
        onRefresh = series::refresh,
    ) { contentModifier, bottomContentPadding ->
        MangaWatchlistContent(
            watchlist = series,
            bottomContentPadding = bottomContentPadding,
            modifier = contentModifier,
            navigationManager = navigationManager,
        )
    }
}

/** 宿主传入列表的完整尾距，动态页额外覆盖两颗悬浮按钮。 */
@Composable
fun MangaWatchlistContent(
    watchlist: LazyPagingItems<MangaWatchlistEntry>,
    modifier: Modifier = Modifier,
    gridState: LazyGridState = rememberLazyGridState(),
    navigationManager: NavigationManager = currentNavigationManager(),
    bottomContentPadding: Dp = MangaListBottomPadding,
) {
    MangaWatchlistList(
        watchlist = watchlist,
        onSeriesClick = navigationManager::navigateToMangaSeriesScreen,
        onLatestClick = navigationManager::navigateToSinglePictureScreen,
        modifier = modifier,
        gridState = gridState,
        bottomContentPadding = bottomContentPadding,
    )
}

@Composable
fun MangaWatchlistList(
    watchlist: LazyPagingItems<MangaWatchlistEntry>,
    onSeriesClick: (Long) -> Unit,
    onLatestClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    gridState: LazyGridState = rememberLazyGridState(),
    bottomContentPadding: Dp = MangaListBottomPadding,
) {
    MangaPagedListContent(
        emptyText = stringResource(RStrings.reading_manga_watchlist_empty),
        items = watchlist,
        bottomContentPadding = bottomContentPadding,
        modifier = modifier,
        gridState = gridState,
    ) { entry ->
        MangaWatchlistCard(
            entry = entry,
            onSeriesClick = onSeriesClick,
            onLatestClick = onLatestClick,
        )
    }
}

@Composable
fun UserMangaSeriesScreen(
    userId: Long,
    modifier: Modifier = Modifier,
    viewModel: UserMangaSeriesViewModel = koinViewModel { parametersOf(userId) },
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val series = viewModel.series.collectAsLazyPagingItems()
    MangaListScaffold(
        title = stringResource(RStrings.reading_manga_user_series),
        modifier = modifier,
        onBack = navigationManager::popBackStack,
        onRefresh = series::refresh,
    ) { contentModifier, bottomContentPadding ->
        MangaPagedListContent(
            emptyText = stringResource(RStrings.reading_manga_empty),
            items = series,
            bottomContentPadding = bottomContentPadding,
            modifier = contentModifier,
        ) { entry ->
            MangaSeriesCard(entry) { navigationManager.navigateToMangaSeriesScreen(entry.id) }
        }
    }
}

@Composable
internal fun MangaListScaffold(
    title: String,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    titleVisible: Boolean = true,
    floatingActionButton: @Composable () -> Unit = {},
    content: @Composable (viewportModifier: Modifier, bottomContentPadding: Dp) -> Unit,
) {
    val bottomBaseline = effectiveBottomBaseline()
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    AnimatedVisibility(
                        visible = titleVisible,
                        enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
                        exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
                    ) {
                        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            stringResource(RStrings.back)
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.Refresh, stringResource(RStrings.reading_refresh))
                    }
                },
            )
        },
        floatingActionButton = floatingActionButton,
        contentWindowInsets = pageContentWindowInsets(),
    ) { padding ->
        content(
            Modifier.pageViewportPadding(padding),
            bottomBaseline + MangaListBottomPadding,
        )
    }
}

@Composable
private fun <T : Any> MangaPagedListContent(
    emptyText: String,
    items: LazyPagingItems<T>,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
    gridState: LazyGridState = rememberLazyGridState(),
    content: @Composable (T) -> Unit,
) {
    val isRefreshing = items.loadState.refresh is LoadState.Loading
    ContentPullToRefreshBox(
        scrollableState = gridState,
        modifier = modifier.fillMaxSize(),
        isRefreshing = isRefreshing,
        hasContent = items.itemCount > 0,
        onRefresh = items::refresh,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            MangaListGrid(
                bottomContentPadding = bottomContentPadding,
                state = gridState,
            ) {
                if (items.itemCount > 0 && items.loadState.refresh is LoadState.Error) {
                    item(key = "refresh_error", span = { GridItemSpan(maxLineSpan) }) {
                        PagingContentState(items.loadState, items.itemCount, items::retry)
                    }
                }
                // 屏蔽条目没有稳定的服务端 ID，统一按分页索引排布。
                items(count = items.itemCount) { index ->
                    items[index]?.let { content(it) }
                }
                if (items.itemCount > 0 &&
                    items.loadState.refresh is LoadState.NotLoading &&
                    items.loadState.append !is LoadState.NotLoading
                ) {
                    item(key = "append_state", span = { GridItemSpan(maxLineSpan) }) {
                        PagingAppendState(
                            items.loadState,
                            items.itemCount,
                            items::retry,
                        )
                    }
                }
            }
            if (items.itemCount == 0) {
                PagingContentState(
                    loadStates = items.loadState,
                    itemCount = items.itemCount,
                    onRetry = items::retry,
                    modifier = Modifier.padding(bottom = effectiveBottomBaseline()),
                    emptyMessage = emptyText,
                )
            }
        }
    }
}

/**
 * 漫画列表自适应列计算：
 * - 窄窗格（< 600dp）保持单列铺满可用宽度；
 * - 宽窗格（>= 600dp）按最小 320dp 自适应多列，单卡最宽 460dp 并水平居中分配余量。
 */
private data class MangaAdaptiveGridCells(
    val allowMultipleColumns: Boolean,
) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        if (!allowMultipleColumns) {
            return listOf(availableSize.coerceAtLeast(0))
        }
        val maxWidth = MangaGridMaxCellWidth.roundToPx()
        return with(GridCells.Adaptive(MangaGridMinCellWidth)) {
            calculateCrossAxisCellSizes(availableSize, spacing)
        }.map { it.coerceAtMost(maxWidth) }
    }
}

/** 漫画追更与作者漫画系列共用的窗格自适应网格容器。 */
@Composable
internal fun MangaListGrid(
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    content: LazyGridScope.() -> Unit,
) {
    val paneInfo = currentPaneLayoutInfo()
    val allowMultipleColumns = paneInfo.sizeClass.isWidthAtLeastMedium
    val gap = IllustGridSpacing.cardGap(paneInfo)
    val edgePadding = CardListSpacing.edgePadding()
    val columns = remember(allowMultipleColumns) {
        MangaAdaptiveGridCells(allowMultipleColumns = allowMultipleColumns)
    }
    Box(modifier = modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = columns,
            modifier = Modifier.fillMaxSize(),
            state = state,
            contentPadding = PaddingValues(
                start = edgePadding,
                top = 8.dp,
                end = edgePadding,
                bottom = bottomContentPadding,
            ),
            horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(gap),
            content = content,
        )
        VerticalScrollbar(
            state = state,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
}

@Composable
internal fun MangaWatchlistCard(
    entry: MangaWatchlistEntry,
    onSeriesClick: (Long) -> Unit,
    onLatestClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    ElevatedCard(
        onClick = { entry.navigableSeriesId?.let(onSeriesClick) },
        modifier = modifier.fillMaxWidth(),
        enabled = entry.navigableSeriesId != null,
        shape = MaterialTheme.shapes.large,
        colors = workCardColors(),
    ) {
        Column {
            if (entry.isMasked) {
                Row(
                    Modifier.padding(20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.VisibilityOff,
                        null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        entry.maskText.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    MangaCover(entry.url, Modifier.width(88.dp).height(124.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            entry.title.orEmpty(),
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        entry.user?.let { MangaAuthorLabel(it.name) }
                        entry.publishedContentCount?.let { MangaEpisodeCount(it) }
                        entry.lastPublishedContentDatetime?.takeIf { it.isNotBlank() }?.let { date ->
                            Text(
                                remember(date) {
                                    runCatching { convertUtcStringToLocalDateTime(date) }.getOrDefault(
                                        date
                                    )
                                },
                                style = MaterialTheme.typography.labelSmall.tabularNumbers,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                entry.navigableLatestId?.let { id ->
                    FilledTonalButton(
                        onClick = { onLatestClick(id) },
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier
                            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text(stringResource(RStrings.reading_manga_latest))
                    }
                }
            }
        }
    }
}

@Composable
internal fun MangaSeriesCard(
    entry: MangaSeriesDetail,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    ElevatedCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = workCardColors(),
    ) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            MangaCover(entry.coverImageUrls.medium, Modifier.width(80.dp).height(112.dp))
            Column(
                modifier = Modifier.weight(1f).padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    entry.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                MangaAuthorLabel(entry.user.name)
                MangaEpisodeCount(entry.seriesWorkCount)
            }
        }
    }
}

@Composable
internal fun MangaCover(url: String?, modifier: Modifier = Modifier) {
    Box(
        modifier.clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.workCardInset),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.AutoMirrored.Rounded.MenuBook,
            null,
            Modifier.size(28.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!url.isNullOrBlank()) {
            AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
private fun MangaAuthorLabel(name: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            Icons.Rounded.Person,
            null,
            Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            name,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun MangaEpisodeCount(count: Int) {
    Text(
        stringResource(RStrings.reading_manga_episode_count, count),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
    )
}
