package com.mrl.pixiv.collection

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import com.mrl.pixiv.common.compose.CardListSpacing
import com.mrl.pixiv.common.compose.IllustGridDefaults
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastMedium
import com.mrl.pixiv.common.compose.listener.KeyEventListener
import com.mrl.pixiv.common.compose.listener.keyboardScrollerController
import com.mrl.pixiv.common.compose.ui.BackToTopButton
import com.mrl.pixiv.common.compose.ui.ContentPullToRefreshBox
import com.mrl.pixiv.common.compose.ui.PageFloatingActions
import com.mrl.pixiv.common.compose.ui.PagingAppendState
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.compose.ui.ViewModeToggleButton
import com.mrl.pixiv.common.compose.ui.illust.illustGrid
import com.mrl.pixiv.common.compose.ui.isPagingInitialLoading
import com.mrl.pixiv.common.compose.ui.novel.NovelItem
import com.mrl.pixiv.common.compose.ui.novelCardPlaceholders
import com.mrl.pixiv.common.compose.ui.workCardPlaceholders
import com.mrl.pixiv.common.data.AppViewMode
import com.mrl.pixiv.common.kts.itemIndexKey
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.isSelf
import com.mrl.pixiv.common.repository.viewmodel.bookmark.BookmarkState
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.viewmodel.asState
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.collection
import com.mrl.pixiv.strings.discovery_collection_filters
import com.mrl.pixiv.strings.illusts
import com.mrl.pixiv.strings.novels
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun CollectionScreen(
    uid: Long,
    isNovel: Boolean,
    modifier: Modifier = Modifier,
    viewModel: CollectionViewModel = koinViewModel { parametersOf(uid) },
    navigationManager: NavigationManager = currentNavigationManager()
) {
    val state = viewModel.asState()
    val userBookmarksIllusts = viewModel.userBookmarksIllusts.collectAsLazyPagingItems()
    val userBookmarksNovels = viewModel.userBookmarksNovels.collectAsLazyPagingItems()
    var showFilterDialog by rememberSaveable { mutableStateOf(false) }
    val lazyGridState = rememberLazyGridState()
    val lazyListState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val pagerState = rememberCollectionPagerState(if (isNovel) 1 else 0, navigationManager)
    LaunchedEffect(pagerState, uid) {
        if (uid.isSelf) {
            snapshotFlow { pagerState.settledPage }.drop(1).collect { page ->
                SettingRepository.updateSettings {
                    copy(collectionViewMode = if (page == 1) AppViewMode.NOVEL else AppViewMode.ILLUST)
                }
            }
        }
    }
    val isIllustPage = pagerState.currentPage == 0
    val useViewModeFab = currentPaneLayoutInfo().sizeClass.isWidthAtLeastMedium

    val illustController = remember {
        keyboardScrollerController(lazyGridState) {
            lazyGridState.layoutInfo.viewportSize.height.toFloat()
        }
    }
    val novelController = remember {
        keyboardScrollerController(lazyListState) {
            lazyListState.layoutInfo.viewportSize.height.toFloat()
        }
    }
    val activeController = if (isIllustPage) illustController else novelController
    KeyEventListener(activeController)

    Scaffold(
        modifier = modifier,
        topBar = {
            Column {
                CollectionTopAppBar(
                    showFilterDialog = { showFilterDialog = true },
                    onBack = { navigationManager.popBackStack() }
                )
                if (!useViewModeFab) {
                    PrimaryTabRow(selectedTabIndex = pagerState.currentPage) {
                        Tab(
                            selected = isIllustPage,
                            onClick = { scope.launch { pagerState.animateScrollToPage(0) } },
                            text = { Text(text = stringResource(RStrings.illusts)) }
                        )
                        Tab(
                            selected = !isIllustPage,
                            onClick = { scope.launch { pagerState.animateScrollToPage(1) } },
                            text = { Text(text = stringResource(RStrings.novels)) }
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            val canScrollBackward = if (isIllustPage)
                lazyGridState.canScrollBackward
            else
                lazyListState.canScrollBackward
            PageFloatingActions {
                BackToTopButton(
                    visibility = canScrollBackward,
                    modifier = Modifier,
                    onBackToTop = {
                        scope.launch {
                            if (isIllustPage) lazyGridState.scrollToItem(0)
                            else lazyListState.scrollToItem(0)
                        }
                    },
                    onRefresh = {
                        if (isIllustPage) userBookmarksIllusts.refresh()
                        else userBookmarksNovels.refresh()
                    }
                )
                if (useViewModeFab) {
                    ViewModeToggleButton(
                        currentMode = if (isIllustPage) AppViewMode.ILLUST else AppViewMode.NOVEL,
                        onModeChange = { mode ->
                            scope.launch {
                                pagerState.scrollToPage(if (mode == AppViewMode.ILLUST) 0 else 1)
                            }
                        }
                    )
                }
            }
        },
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.exclude(WindowInsets.navigationBars),
    ) { paddingValues ->
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.padding(paddingValues),
        ) { page ->
            when (page) {
                0 -> {
                    val layoutParams = IllustGridDefaults.relatedLayoutParameters()
                    val pullRefreshState = rememberPullToRefreshState()
                    val isRefreshing = userBookmarksIllusts.loadState.refresh is LoadState.Loading
                    ContentPullToRefreshBox(
                        hasContent = userBookmarksIllusts.itemCount > 0,
                        isRefreshing = isRefreshing,
                        onRefresh = { userBookmarksIllusts.refresh() },
                        state = pullRefreshState,
                    ) {
                        LazyVerticalGrid(
                            state = lazyGridState,
                            modifier = Modifier.fillMaxSize(),
                            columns = layoutParams.gridCells,
                            verticalArrangement = layoutParams.verticalArrangement,
                            horizontalArrangement = layoutParams.horizontalArrangement,
                            contentPadding = PaddingValues(
                                start = layoutParams.edgePadding,
                                top = 12.dp,
                                end = layoutParams.edgePadding,
                                bottom = WindowInsets.navigationBars.asPaddingValues()
                                    .calculateBottomPadding()
                            ),
                        ) {
                            if (isPagingInitialLoading(userBookmarksIllusts.loadState, userBookmarksIllusts.itemCount)) {
                                workCardPlaceholders()
                            }
                            illustGrid(
                                illusts = userBookmarksIllusts,
                                navToPictureScreen = navigationManager::navigateToPictureScreen,
                                sharedElementGroup = "bookmarks",
                            )

                            if (
                                userBookmarksIllusts.itemCount > 0 &&
                                userBookmarksIllusts.loadState.refresh is LoadState.NotLoading &&
                                userBookmarksIllusts.loadState.append !is LoadState.NotLoading
                            ) {
                                item(key = "append_state", span = { GridItemSpan(maxLineSpan) }) {
                                    PagingAppendState(
                                        loadStates = userBookmarksIllusts.loadState,
                                        itemCount = userBookmarksIllusts.itemCount,
                                        onRetry = userBookmarksIllusts::retry,
                                        modifier = Modifier.padding(bottom = if (useViewModeFab) 136.dp else 72.dp),
                                    )
                                }
                            }
                        }
                        CollectionResultsStatus(
                            loadStates = userBookmarksIllusts.loadState,
                            itemCount = userBookmarksIllusts.itemCount,
                            onRetry = userBookmarksIllusts::retry,
                            showLoading = false,
                            modifier = Modifier.padding(bottom = if (userBookmarksIllusts.itemCount > 0) if (useViewModeFab) 136.dp else 72.dp else 0.dp),
                        )
                        VerticalScrollbar(
                            state = lazyGridState,
                            modifier = Modifier.align(Alignment.CenterEnd)
                        )
                    }
                }

                1 -> {
                    val novelPullRefreshState = rememberPullToRefreshState()
                    val isNovelRefreshing =
                        userBookmarksNovels.loadState.refresh is LoadState.Loading
                    ContentPullToRefreshBox(
                        hasContent = userBookmarksNovels.itemCount > 0,
                        isRefreshing = isNovelRefreshing,
                        onRefresh = { userBookmarksNovels.refresh() },
                        state = novelPullRefreshState,
                    ) {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            state = lazyListState,
                            contentPadding = PaddingValues(
                                start = CardListSpacing.edgePadding(),
                                top = 8.dp,
                                end = CardListSpacing.edgePadding(),
                                bottom = WindowInsets.navigationBars.asPaddingValues()
                                    .calculateBottomPadding()
                            ),
                            verticalArrangement = CardListSpacing.itemArrangement(),
                        ) {
                            if (isPagingInitialLoading(userBookmarksNovels.loadState, userBookmarksNovels.itemCount)) {
                                novelCardPlaceholders()
                            }
                            items(
                                count = userBookmarksNovels.itemCount,
                                key = userBookmarksNovels.itemIndexKey { index, item ->
                                    "${index}_${item.id}"
                                }
                            ) { index ->
                                userBookmarksNovels[index]?.let { novel ->
                                    NovelItem(
                                        novel = novel,
                                        onNovelClick = { novelId ->
                                            navigationManager.navigateToNovelDetailScreen(novelId)
                                        },
                                        onSeriesClick = navigationManager::navigateToNovelSeriesScreen,
                                        onBookmarkClick = { isBookmarked, restrict, tags ->
                                            if (isBookmarked) {
                                                BookmarkState.deleteBookmarkNovel(novel.id)
                                            } else {
                                                BookmarkState.bookmarkNovel(
                                                    novel.id,
                                                    restrict,
                                                    tags
                                                )
                                            }
                                        }
                                    )
                                }
                            }

                            if (
                                userBookmarksNovels.itemCount > 0 &&
                                userBookmarksNovels.loadState.refresh is LoadState.NotLoading &&
                                userBookmarksNovels.loadState.append !is LoadState.NotLoading
                            ) {
                                item(key = "append_state") {
                                    PagingAppendState(
                                        loadStates = userBookmarksNovels.loadState,
                                        itemCount = userBookmarksNovels.itemCount,
                                        onRetry = userBookmarksNovels::retry,
                                        modifier = Modifier.padding(bottom = if (useViewModeFab) 136.dp else 72.dp),
                                    )
                                }
                            }
                        }
                        CollectionResultsStatus(
                            loadStates = userBookmarksNovels.loadState,
                            itemCount = userBookmarksNovels.itemCount,
                            onRetry = userBookmarksNovels::retry,
                            showLoading = false,
                            modifier = Modifier.padding(bottom = if (userBookmarksNovels.itemCount > 0) if (useViewModeFab) 136.dp else 72.dp else 0.dp),
                        )
                        VerticalScrollbar(
                            state = lazyListState,
                            modifier = Modifier.align(Alignment.CenterEnd)
                        )
                    }
                }
            }
        }

        if (showFilterDialog) {
            CollectionFilterSheet(
                uid = uid,
                query = if (isIllustPage) state.illustQuery else state.novelQuery,
                collectionViewModel = viewModel,
                onDismiss = { showFilterDialog = false },
                onApply = { query ->
                    val previous = if (isIllustPage) state.illustQuery else state.novelQuery
                    viewModel.applyFilter(query)
                    if (query != previous) scope.launch {
                        if (isIllustPage) lazyGridState.scrollToItem(0) else lazyListState.scrollToItem(
                            0
                        )
                    }
                },
            )
        }
    }
}

@Composable
private fun CollectionTopAppBar(
    showFilterDialog: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    TopAppBar(
        title = {
            Text(text = stringResource(RStrings.collection))
        },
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
            IconButton(
                onClick = showFilterDialog,
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(
                    Icons.Rounded.FilterList,
                    contentDescription = stringResource(RStrings.discovery_collection_filters)
                )
            }
        }
    )
}
