package com.mrl.pixiv.artwork

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.mrl.pixiv.common.compose.CardListSpacing
import com.mrl.pixiv.common.compose.IllustGridDefaults
import com.mrl.pixiv.common.compose.IllustGridSpacing
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.effectiveBottomBaseline
import com.mrl.pixiv.common.compose.layout.fabContentBottomPadding
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastMedium
import com.mrl.pixiv.common.compose.layout.pageContentWindowInsets
import com.mrl.pixiv.common.compose.layout.pageViewportPadding
import com.mrl.pixiv.common.compose.listener.KeyEventListener
import com.mrl.pixiv.common.compose.listener.keyboardScrollerController
import com.mrl.pixiv.common.compose.ui.BackToTopButton
import com.mrl.pixiv.common.compose.ui.ContentPullToRefreshBox
import com.mrl.pixiv.common.compose.ui.PagingAppendState
import com.mrl.pixiv.common.compose.ui.PagingContentState
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.compose.ui.illust.IllustBatchSelectionController
import com.mrl.pixiv.common.compose.ui.illust.IllustBatchSelectionHost
import com.mrl.pixiv.common.compose.ui.illust.ProvideIllustBatchSelection
import com.mrl.pixiv.common.compose.ui.illust.RegisterIllustBatchItems
import com.mrl.pixiv.common.compose.ui.illust.illustGrid
import com.mrl.pixiv.common.compose.ui.novel.NovelGrid
import com.mrl.pixiv.common.compose.ui.novel.NovelItem
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.Novel
import com.mrl.pixiv.common.data.Type
import com.mrl.pixiv.common.kts.itemIndexKey
import com.mrl.pixiv.common.repository.viewmodel.bookmark.BookmarkState
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.artworks
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.batch_select_enter
import com.mrl.pixiv.strings.illustrations
import com.mrl.pixiv.strings.manga
import com.mrl.pixiv.strings.novels
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Stable
internal enum class ArtworkPage(
    val type: Type?,
    val title: org.jetbrains.compose.resources.StringResource,
) {
    Illust(Type.Illust, RStrings.illustrations),
    Novel(null, RStrings.novels),
    Manga(Type.Manga, RStrings.manga);
}

internal fun resolveArtworkInitialPage(
    initialType: Type,
    initialNovel: Boolean,
): Int = when {
    initialNovel -> 1
    initialType == Type.Manga -> 2
    else -> 0
}

@Composable
fun ArtworkScreen(
    userId: Long,
    initialType: Type = Type.Illust,
    modifier: Modifier = Modifier,
    viewModel: ArtworkViewModel = koinViewModel { parametersOf(userId) },
    navigationManager: NavigationManager = currentNavigationManager(),
    initialNovel: Boolean = false,
) {
    val userIllusts = viewModel.userIllusts.collectAsLazyPagingItems()
    val userNovels = viewModel.userNovels.collectAsLazyPagingItems()
    val userMangas = viewModel.userMangas.collectAsLazyPagingItems()
    val pages = remember { ArtworkPage.entries }
    val initialPage = remember(initialType, initialNovel) {
        resolveArtworkInitialPage(initialType, initialNovel)
    }
    val pagerState = rememberPagerState(initialPage = initialPage) { pages.size }
    val scope = rememberCoroutineScope()
    val illustGridState = rememberLazyGridState()
    val novelGridState = rememberLazyGridState()
    val mangaGridState = rememberLazyGridState()
    val bottomBaseline = effectiveBottomBaseline()
    val settledPage = pages[pagerState.settledPage]
    val controller = remember(pagerState.currentPage) {
        when (pages[pagerState.currentPage]) {
            ArtworkPage.Illust -> keyboardScrollerController(illustGridState) {
                illustGridState.layoutInfo.viewportSize.height.toFloat()
            }

            ArtworkPage.Novel -> keyboardScrollerController(novelGridState) {
                novelGridState.layoutInfo.viewportSize.height.toFloat()
            }

            ArtworkPage.Manga -> keyboardScrollerController(mangaGridState) {
                mangaGridState.layoutInfo.viewportSize.height.toFloat()
            }
        }
    }

    KeyEventListener(controller)

    IllustBatchSelectionHost(
        scopeKey = Pair(userId, settledPage),
        modifier = modifier,
    ) { batchController, selectionActive, toolbarOverlayHeight, _ ->
        val bottomContentPadding = if (selectionActive) {
            bottomBaseline.fabContentBottomPadding(fabCount = 0, overlayHeight = toolbarOverlayHeight)
        } else {
            bottomBaseline.fabContentBottomPadding(fabCount = 1)
        }

        Scaffold(
            topBar = {
                CollectionTopAppBar(
                    onBack = {
                        if (selectionActive) {
                            batchController.exit()
                        } else {
                            navigationManager.popBackStack()
                        }
                    },
                    onEnterBatchSelect = if (pages[pagerState.currentPage] != ArtworkPage.Novel && !selectionActive) {
                        { batchController.enter() }
                    } else {
                        null
                    },
                )
            },
            floatingActionButton = {
                if (!selectionActive) {
                    val canScrollBackward = when (pages[pagerState.currentPage]) {
                        ArtworkPage.Illust -> illustGridState.canScrollBackward
                        ArtworkPage.Novel -> novelGridState.canScrollBackward
                        ArtworkPage.Manga -> mangaGridState.canScrollBackward
                    }
                    BackToTopButton(
                        visibility = canScrollBackward,
                        modifier = Modifier.padding(bottom = bottomBaseline),
                        onBackToTop = {
                            when (pages[pagerState.currentPage]) {
                                ArtworkPage.Illust -> illustGridState.scrollToItem(0)
                                ArtworkPage.Novel -> novelGridState.scrollToItem(0)
                                ArtworkPage.Manga -> mangaGridState.scrollToItem(0)
                            }
                        },
                        onRefresh = {
                            when (pages[pagerState.currentPage]) {
                                ArtworkPage.Illust -> userIllusts.refresh()
                                ArtworkPage.Novel -> userNovels.refresh()
                                ArtworkPage.Manga -> userMangas.refresh()
                            }
                        }
                    )
                }
            },
            contentWindowInsets = pageContentWindowInsets(),
        ) { paddingValues ->
            Column(
                modifier = Modifier
                    .pageViewportPadding(paddingValues)
                    .fillMaxSize(),
            ) {
                ArtworkTabs(
                    selectedIndex = pagerState.currentPage,
                    pages = pages,
                    onSelect = { index -> scope.launch { pagerState.animateScrollToPage(index) } },
                )
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                ) { page ->
                    when (pages[page]) {
                        ArtworkPage.Illust -> UserIllustPage(
                            illusts = userIllusts,
                            gridState = illustGridState,
                            bottomContentPadding = bottomContentPadding,
                            navToPictureScreen = navigationManager::navigateToPictureScreen,
                            sharedElementGroup = "user-illusts",
                            batchController = batchController,
                            isBatchActive = settledPage == ArtworkPage.Illust,
                        )

                        ArtworkPage.Novel -> UserNovelPage(
                            novels = userNovels,
                            gridState = novelGridState,
                            bottomContentPadding = bottomContentPadding,
                            navToNovelDetailScreen = navigationManager::navigateToNovelDetailScreen,
                            navToNovelSeriesScreen = navigationManager::navigateToNovelSeriesScreen,
                        )

                        ArtworkPage.Manga -> UserIllustPage(
                            illusts = userMangas,
                            gridState = mangaGridState,
                            bottomContentPadding = bottomContentPadding,
                            navToPictureScreen = navigationManager::navigateToPictureScreen,
                            sharedElementGroup = "user-manga",
                            batchController = batchController,
                            isBatchActive = settledPage == ArtworkPage.Manga,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UserIllustPage(
    illusts: LazyPagingItems<Illust>,
    gridState: LazyGridState,
    bottomContentPadding: Dp,
    navToPictureScreen: com.mrl.pixiv.common.router.NavigateToHorizontalPictureScreen,
    sharedElementGroup: String,
    batchController: IllustBatchSelectionController,
    isBatchActive: Boolean,
) {
    val layoutParams = IllustGridDefaults.relatedLayoutParameters()
    val pullRefreshState = rememberPullToRefreshState()
    val isRefreshing = illusts.loadState.refresh is LoadState.Loading

    RegisterIllustBatchItems(
        controller = batchController,
        token = sharedElementGroup,
        active = isBatchActive,
    ) {
        illusts.itemSnapshotList.items
    }

    ContentPullToRefreshBox(
        scrollableState = gridState,
        isRefreshing = isRefreshing,
        hasContent = illusts.itemCount > 0,
        onRefresh = {
            if (isBatchActive) batchController.exit()
            illusts.refresh()
        },
        state = pullRefreshState,
        modifier = Modifier.fillMaxSize(),
    ) {
        ProvideIllustBatchSelection(if (isBatchActive) batchController else null) {
            LazyVerticalGrid(
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                columns = layoutParams.gridCells,
                verticalArrangement = layoutParams.verticalArrangement,
                horizontalArrangement = layoutParams.horizontalArrangement,
                contentPadding = PaddingValues(
                    start = layoutParams.edgePadding,
                    top = 12.dp,
                    end = layoutParams.edgePadding,
                    bottom = bottomContentPadding,
                ),
            ) {
                illustGrid(
                    illusts = illusts,
                    navToPictureScreen = navToPictureScreen,
                    sharedElementGroup = sharedElementGroup,
                    enableLoading = false,
                )
                if (
                    illusts.itemCount > 0 &&
                    illusts.loadState.refresh is LoadState.NotLoading &&
                    illusts.loadState.append !is LoadState.NotLoading
                ) {
                    item(key = "append_state", span = { GridItemSpan(maxLineSpan) }) {
                        PagingAppendState(illusts.loadState, illusts.itemCount, illusts::retry)
                    }
                }
            }
        }
        PagingContentState(
            loadStates = illusts.loadState,
            itemCount = illusts.itemCount,
            onRetry = illusts::retry,
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    bottom = if (illusts.itemCount > 0) bottomContentPadding else effectiveBottomBaseline(),
                ),
        )
        VerticalScrollbar(
            state = gridState,
            modifier = Modifier.align(Alignment.CenterEnd)
        )
    }
}

@Composable
private fun UserNovelPage(
    novels: LazyPagingItems<Novel>,
    gridState: LazyGridState,
    bottomContentPadding: Dp,
    navToNovelDetailScreen: (Long) -> Unit,
    navToNovelSeriesScreen: (Long) -> Unit,
) {
    val pullRefreshState = rememberPullToRefreshState()
    val isRefreshing = novels.loadState.refresh is LoadState.Loading

    ContentPullToRefreshBox(
        scrollableState = gridState,
        isRefreshing = isRefreshing,
        hasContent = novels.itemCount > 0,
        onRefresh = novels::refresh,
        state = pullRefreshState,
        modifier = Modifier.fillMaxSize(),
    ) {
        NovelGrid(
            modifier = Modifier.fillMaxSize(),
            state = gridState,
            contentPadding = PaddingValues(
                start = CardListSpacing.edgePadding(),
                top = 8.dp,
                end = CardListSpacing.edgePadding(),
                bottom = bottomContentPadding,
            ),
        ) {
            items(
                count = novels.itemCount,
                key = novels.itemIndexKey { index, item -> "${index}_${item.id}" }
            ) { index ->
                novels[index]?.let { novel ->
                    NovelItem(
                        novel = novel,
                        onNovelClick = navToNovelDetailScreen,
                        onSeriesClick = navToNovelSeriesScreen,
                        onBookmarkClick = { isBookmarked, restrict, tags ->
                            if (isBookmarked) {
                                BookmarkState.deleteBookmarkNovel(novel.id)
                            } else {
                                BookmarkState.bookmarkNovel(novel.id, restrict, tags)
                            }
                        }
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
        PagingContentState(
            loadStates = novels.loadState,
            itemCount = novels.itemCount,
            onRetry = novels::retry,
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    bottom = if (novels.itemCount > 0) bottomContentPadding else effectiveBottomBaseline(),
                ),
        )
        VerticalScrollbar(
            state = gridState,
            modifier = Modifier.align(Alignment.CenterEnd)
        )
    }
}

/** 作品集三栏 Tab：中宽屏（>= 600dp）切换左对齐自然宽度滚动 Tab 栏，窄屏保持等分全宽。 */
@Composable
internal fun ArtworkTabs(
    selectedIndex: Int,
    pages: List<ArtworkPage>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val paneInfo = currentPaneLayoutInfo()
    val tabs: @Composable () -> Unit = {
        pages.forEachIndexed { index, page ->
            Tab(
                selected = selectedIndex == index,
                onClick = { onSelect(index) },
                text = { Text(text = stringResource(page.title)) },
            )
        }
    }
    if (paneInfo.sizeClass.isWidthAtLeastMedium) {
        PrimaryScrollableTabRow(
            selectedTabIndex = selectedIndex,
            modifier = modifier.fillMaxWidth(),
            edgePadding = IllustGridSpacing.edgePadding(paneInfo),
            minTabWidth = 48.dp,
            tabs = tabs,
        )
    } else {
        PrimaryTabRow(
            selectedTabIndex = selectedIndex,
            modifier = modifier.fillMaxWidth(),
            tabs = tabs,
        )
    }
}

@Composable
internal fun CollectionTopAppBar(
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onEnterBatchSelect: (() -> Unit)? = null,
) {
    TopAppBar(
        title = {
            Text(text = stringResource(RStrings.artworks))
        },
        modifier = modifier,
        navigationIcon = {
            IconButton(
                onClick = onBack,
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(RStrings.back),
                )
            }
        },
        actions = {
            if (onEnterBatchSelect != null) {
                IconButton(
                    onClick = onEnterBatchSelect,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SelectAll,
                        contentDescription = stringResource(RStrings.batch_select_enter),
                    )
                }
            }
        },
    )
}
