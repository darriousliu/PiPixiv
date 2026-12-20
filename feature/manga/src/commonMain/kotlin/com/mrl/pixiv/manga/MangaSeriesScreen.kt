package com.mrl.pixiv.manga

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import be.digitalia.compose.htmlconverter.htmlToAnnotatedString
import com.mrl.pixiv.common.compose.IllustGridDefaults
import com.mrl.pixiv.common.compose.IllustGridSpacing
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.effectiveBottomBaseline
import com.mrl.pixiv.common.compose.layout.fabContentBottomPadding
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastExpanded
import com.mrl.pixiv.common.compose.ui.BackToTopButton
import com.mrl.pixiv.common.compose.ui.ContentPullToRefreshBox
import com.mrl.pixiv.common.compose.ui.InfoGroup
import com.mrl.pixiv.common.compose.ui.PagingAppendState
import com.mrl.pixiv.common.compose.ui.PagingContentState
import com.mrl.pixiv.common.compose.ui.SeriesWatchButton
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.compose.ui.image.UserAvatar
import com.mrl.pixiv.common.compose.ui.rememberPixivLinkHandler
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.manga.MangaSeriesDetail
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.load_failed
import com.mrl.pixiv.strings.reading_manga_chapters_empty
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.math.roundToInt

@Composable
fun MangaSeriesScreen(
    seriesId: Long,
    modifier: Modifier = Modifier,
    viewModel: MangaSeriesViewModel = koinViewModel { parametersOf(seriesId) },
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val detail by viewModel.detail.collectAsStateWithLifecycle()
    val updating by viewModel.updating.collectAsStateWithLifecycle()
    val mutationError by viewModel.error.collectAsStateWithLifecycle()
    val works = viewModel.works.collectAsLazyPagingItems()
    MangaSeriesContent(
        detail = detail,
        updating = updating,
        mutationError = mutationError,
        works = works,
        onBack = navigationManager::popBackStack,
        onRefresh = works::refresh,
        onAuthorClick = navigationManager::navigateToProfileDetailScreen,
        onToggleWatchlist = viewModel::toggleWatchlist,
        onChapterClick = { items, index ->
            navigationManager.navigateToPictureScreen(items, index)
        },
        modifier = modifier,
    )
}

/** 漫画系列页纯状态内容组件，供正式页面、单元测试与离线视觉审查复用。 */
@Composable
internal fun MangaSeriesContent(
    detail: MangaSeriesDetail?,
    updating: Boolean,
    mutationError: String?,
    works: LazyPagingItems<Illust>,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onAuthorClick: (Long) -> Unit,
    onToggleWatchlist: () -> Unit,
    onChapterClick: (List<Illust>, Int) -> Unit,
    modifier: Modifier = Modifier,
    gridState: LazyGridState = rememberLazyGridState(),
    chapterContent: @Composable (Illust, Int) -> Unit = { illust, index ->
        MangaChapter(illust = illust) {
            onChapterClick(works.itemSnapshotList.items, index)
        }
    },
) {
    val paneInfo = currentPaneLayoutInfo()
    val useWideLayout = paneInfo.sizeClass.isWidthAtLeastExpanded
    val bottomBaseline = effectiveBottomBaseline()
    val chaptersBottomPadding = bottomBaseline.fabContentBottomPadding(fabCount = 1)
    var headerCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var titleCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var titleBottomInItem by remember { mutableStateOf<Int?>(null) }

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
            val headerItemOffset = layoutInfo.visibleItemsInfo
                .firstOrNull { it.key == MANGA_SERIES_HEADER_KEY }?.offset?.y
            layoutInfo.totalItemsCount == 0 || isMangaSeriesHeaderTitleVisible(
                headerItemOffset = headerItemOffset,
                titleBottomInItem = titleBottomInItem,
                viewportStartOffset = layoutInfo.viewportStartOffset,
            )
        }
    }

    MangaListScaffold(
        title = detail?.title.orEmpty(),
        onBack = onBack,
        onRefresh = onRefresh,
        modifier = modifier,
        titleVisible = shouldShowMangaSeriesTopBarTitle(
            hasDetail = detail != null,
            headerTitleVisible = headerTitleVisible,
            isWideLayout = useWideLayout,
        ),
        floatingActionButton = {
            BackToTopButton(
                visibility = gridState.canScrollBackward,
                onBackToTop = { gridState.scrollToItem(0) },
                modifier = Modifier.padding(bottom = bottomBaseline),
                onRefresh = onRefresh,
            )
        },
    ) { contentModifier, sidebarBottomPadding ->
        when {
            useWideLayout && detail != null -> {
                MangaSeriesWideBody(
                    detail = detail,
                    updating = updating,
                    mutationError = mutationError,
                    works = works,
                    gridState = gridState,
                    sidebarBottomPadding = sidebarBottomPadding,
                    chaptersBottomPadding = chaptersBottomPadding,
                    onAuthorClick = { onAuthorClick(detail.user.id) },
                    onToggleWatchlist = onToggleWatchlist,
                    onRefresh = onRefresh,
                    modifier = contentModifier,
                    chapterContent = chapterContent,
                )
            }

            useWideLayout -> {
                ContentPullToRefreshBox(
                    scrollableState = gridState,
                    modifier = contentModifier.fillMaxSize(),
                    isRefreshing = works.loadState.refresh is LoadState.Loading,
                    hasContent = works.itemCount > 0,
                    onRefresh = onRefresh,
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        PagingContentState(
                            loadStates = works.loadState,
                            itemCount = works.itemCount,
                            onRetry = works::retry,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = bottomBaseline),
                            emptyMessage = stringResource(RStrings.reading_manga_chapters_empty),
                        )
                    }
                }
            }

            else -> {
                MangaSeriesNarrowBody(
                    detail = detail,
                    updating = updating,
                    mutationError = mutationError,
                    works = works,
                    gridState = gridState,
                    chaptersBottomPadding = chaptersBottomPadding,
                    onAuthorClick = onAuthorClick,
                    onToggleWatchlist = onToggleWatchlist,
                    onRefresh = onRefresh,
                    onHeaderPlaced = {
                        headerCoordinates = it
                        updateTitleBottom()
                    },
                    onTitlePlaced = {
                        titleCoordinates = it
                        updateTitleBottom()
                    },
                    modifier = contentModifier,
                    chapterContent = chapterContent,
                )
            }
        }
    }
}

@Composable
private fun MangaSeriesNarrowBody(
    detail: MangaSeriesDetail?,
    updating: Boolean,
    mutationError: String?,
    works: LazyPagingItems<Illust>,
    gridState: LazyGridState,
    chaptersBottomPadding: Dp,
    onAuthorClick: (Long) -> Unit,
    onToggleWatchlist: () -> Unit,
    onRefresh: () -> Unit,
    onHeaderPlaced: (LayoutCoordinates) -> Unit,
    onTitlePlaced: (LayoutCoordinates) -> Unit,
    modifier: Modifier = Modifier,
    chapterContent: @Composable (Illust, Int) -> Unit,
) {
    val paneInfo = currentPaneLayoutInfo()
    val layout = IllustGridDefaults.relatedLayoutParameters(paneInfo)
    val cardGap = IllustGridSpacing.cardGap(paneInfo)
    val edgePadding = layout.edgePadding

    ContentPullToRefreshBox(
        scrollableState = gridState,
        modifier = modifier.fillMaxSize(),
        isRefreshing = works.loadState.refresh is LoadState.Loading,
        hasContent = works.itemCount > 0,
        onRefresh = onRefresh,
    ) {
        LazyVerticalGrid(
            state = gridState,
            columns = layout.gridCells,
            horizontalArrangement = Arrangement.spacedBy(cardGap),
            verticalArrangement = Arrangement.spacedBy(cardGap),
            modifier = Modifier
                .fillMaxSize()
                .testTag(MANGA_SERIES_NARROW_GRID_TAG),
            contentPadding = PaddingValues(
                start = edgePadding,
                end = edgePadding,
                bottom = chaptersBottomPadding,
            ),
        ) {
            // 首帧保留头部槽位，避免详情到达时改变网格的滚动锚点。
            item(key = MANGA_SERIES_HEADER_KEY, span = { GridItemSpan(maxLineSpan) }) {
                detail?.let { series ->
                    MangaSeriesHeader(
                        series = series,
                        updating = updating,
                        error = mutationError,
                        onAuthorClick = { onAuthorClick(series.user.id) },
                        onToggleWatchlist = onToggleWatchlist,
                        modifier = Modifier.onPlaced(onHeaderPlaced),
                        titleModifier = Modifier.onPlaced(onTitlePlaced),
                    )
                }
            }
            if (works.itemCount == 0) {
                item(key = "refresh_state", span = { GridItemSpan(maxLineSpan) }) {
                    PagingContentState(
                        loadStates = works.loadState,
                        itemCount = works.itemCount,
                        onRetry = works::retry,
                        emptyMessage = stringResource(RStrings.reading_manga_chapters_empty),
                    )
                }
            } else if (works.loadState.refresh is LoadState.Error) {
                item(key = "refresh_error", span = { GridItemSpan(maxLineSpan) }) {
                    PagingContentState(
                        loadStates = works.loadState,
                        itemCount = works.itemCount,
                        onRetry = works::retry,
                    )
                }
            }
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
        VerticalScrollbar(
            state = gridState,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
}

@Composable
internal fun MangaSeriesHeader(
    series: MangaSeriesDetail,
    updating: Boolean,
    error: String?,
    onAuthorClick: () -> Unit,
    onToggleWatchlist: () -> Unit,
    modifier: Modifier = Modifier,
    titleModifier: Modifier = Modifier,
) {
    InfoGroup(modifier = modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            MangaCover(
                url = series.coverImageUrls.medium,
                modifier = Modifier
                    .width(96.dp)
                    .height(136.dp),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = series.title,
                    modifier = titleModifier,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier = Modifier
                        .clip(MaterialTheme.shapes.small)
                        .clickable(onClick = onAuthorClick)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    UserAvatar(
                        url = series.user.profileImageUrls.medium,
                        modifier = Modifier.size(28.dp),
                        onClick = onAuthorClick,
                    )
                    Text(
                        text = series.user.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                MangaEpisodeCount(series.seriesWorkCount)
            }
        }
        if (series.caption.isNotBlank()) {
            val onLinkClick = if (LocalInspectionMode.current) {
                remember { { _: String -> } }
            } else {
                rememberPixivLinkHandler()
            }
            val caption = remember(series.caption, onLinkClick) {
                htmlToAnnotatedString(
                    series.caption,
                    compactMode = true,
                    linkInteractionListener = LinkInteractionListener { link ->
                        (link as? LinkAnnotation.Url)?.url?.let(onLinkClick)
                    },
                )
            }
            Text(
                text = caption,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SeriesWatchButton(
            isWatching = series.watchlistAdded,
            onClick = onToggleWatchlist,
            modifier = Modifier.fillMaxWidth(),
            isUpdating = updating,
        )
        error?.let {
            Text(
                text = stringResource(RStrings.load_failed, it),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}
