package com.mrl.pixiv.search.result

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import com.mrl.pixiv.common.analytics.trackTab
import com.mrl.pixiv.common.compose.CardListSpacing
import com.mrl.pixiv.common.compose.IllustGridDefaults
import com.mrl.pixiv.common.compose.RecommendGridDefaults
import com.mrl.pixiv.common.compose.layout.AdaptiveVerticalStaggeredGrid
import com.mrl.pixiv.common.compose.listener.KeyEventListener
import com.mrl.pixiv.common.compose.listener.keyboardScrollerController
import com.mrl.pixiv.common.compose.ui.BackToTopButton
import com.mrl.pixiv.common.compose.ui.ContentPullToRefreshBox
import com.mrl.pixiv.common.compose.ui.InfoGroup
import com.mrl.pixiv.common.compose.ui.PagingAppendState
import com.mrl.pixiv.common.compose.ui.PagingContentState
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.compose.ui.illust.RectangleIllustItem
import com.mrl.pixiv.common.compose.ui.illust.illustGrid
import com.mrl.pixiv.common.compose.ui.isPagingInitialLoading
import com.mrl.pixiv.common.compose.ui.novel.NovelItem
import com.mrl.pixiv.common.compose.ui.novelCardPlaceholders
import com.mrl.pixiv.common.compose.ui.workCardPlaceholders
import com.mrl.pixiv.common.data.AppViewMode
import com.mrl.pixiv.common.data.setting.SearchResultDisplayMode
import com.mrl.pixiv.common.data.setting.SearchResultIllustLayout
import com.mrl.pixiv.common.kts.itemIndexKey
import com.mrl.pixiv.common.paged.PageControls
import com.mrl.pixiv.common.paged.PagedIllustGrid
import com.mrl.pixiv.common.paged.PagedNovelList
import com.mrl.pixiv.common.paged.PagedUserList
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.SettingRepository.collectAsStateWithLifecycle
import com.mrl.pixiv.common.repository.feed.FeedCapability
import com.mrl.pixiv.common.repository.feed.PagedFeedState
import com.mrl.pixiv.common.repository.viewmodel.bookmark.BookmarkState
import com.mrl.pixiv.common.repository.viewmodel.bookmark.isBookmark
import com.mrl.pixiv.common.repository.viewmodel.follow.isFollowing
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.viewmodel.asState
import com.mrl.pixiv.follow.FollowingUserCard
import com.mrl.pixiv.search.result.components.FilterBottomSheet
import com.mrl.pixiv.search.result.components.SearchResultAppBar
import com.mrl.pixiv.strings.illusts
import com.mrl.pixiv.strings.novels
import com.mrl.pixiv.strings.popular_preview_paging_unavailable
import com.mrl.pixiv.strings.switch_to_latest
import com.mrl.pixiv.strings.users
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

internal enum class SearchResultContentLayout(
    val compactNovelTitle: Boolean = false,
) {
    SQUARE_ILLUST,
    ORIGINAL_ASPECT_RATIO_ILLUST,
    COMPACT_NOVEL_LIST(compactNovelTitle = true),
}

internal fun resolveSearchResultContentLayout(
    searchMode: AppViewMode,
    illustLayout: SearchResultIllustLayout = SearchResultIllustLayout.SQUARE,
): SearchResultContentLayout =
    when (searchMode) {
        AppViewMode.ILLUST -> when (illustLayout) {
            SearchResultIllustLayout.SQUARE -> SearchResultContentLayout.SQUARE_ILLUST
            SearchResultIllustLayout.ORIGINAL_ASPECT_RATIO ->
                SearchResultContentLayout.ORIGINAL_ASPECT_RATIO_ILLUST
        }

        AppViewMode.NOVEL -> SearchResultContentLayout.COMPACT_NOVEL_LIST
    }

@Composable
fun SearchResultsScreen(
    searchWords: String,
    searchMode: AppViewMode,
    modifier: Modifier = Modifier,
    isIdSearch: Boolean = false,
    viewModel: SearchResultViewModel = koinViewModel {
        parametersOf(
            searchWords,
            searchMode,
            isIdSearch
        )
    },
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val state = viewModel.asState()
    val searchResultDisplayMode by SettingRepository.userPreferenceFlow.collectAsStateWithLifecycle {
        searchSettings.searchResultDisplayMode
    }
    val searchResultIllustLayout by SettingRepository.userPreferenceFlow.collectAsStateWithLifecycle {
        browsingSettings.searchResultIllustLayout
    }
    val isPremium by viewModel.isPremium.collectAsStateWithLifecycle()
    val usePagedSearchResults = searchResultDisplayMode == SearchResultDisplayMode.PAGED
    var showBottomSheet by rememberSaveable { mutableStateOf(false) }
    val bottomSheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val squareLayoutParams = IllustGridDefaults.relatedLayoutParameters()
    val originalAspectRatioLayoutParams = RecommendGridDefaults.coverLayoutParameters()
    val contentLayout = resolveSearchResultContentLayout(searchMode, searchResultIllustLayout)
    val pullRefreshState = rememberPullToRefreshState()
    val novelPullRefreshState = rememberPullToRefreshState()
    val userPullRefreshState = rememberPullToRefreshState()

    val squareIllustGridState = rememberLazyGridState()
    val originalAspectRatioIllustGridState = rememberLazyStaggeredGridState()
    val novelsListState = rememberLazyListState()
    val usersListState = rememberLazyListState()
    LaunchedEffect(
        state.searchFilter,
        state.bookmarkNumRange,
        state.bookmarkStringRange,
        state.searchDateRange
    ) {
        if (!usePagedSearchResults) {
            squareIllustGridState.scrollToItem(0)
            originalAspectRatioIllustGridState.scrollToItem(0)
            novelsListState.scrollToItem(0)
        }
    }
    var refreshIllustResults by remember { mutableStateOf<(() -> Unit)?>(null) }
    var refreshNovelResults by remember { mutableStateOf<(() -> Unit)?>(null) }
    var refreshUserResults by remember { mutableStateOf<(() -> Unit)?>(null) }
    var lastConsumedIllustScrollEventId by rememberSaveable { mutableStateOf<Long?>(null) }
    var lastConsumedNovelScrollEventId by rememberSaveable { mutableStateOf<Long?>(null) }
    var lastConsumedUserScrollEventId by rememberSaveable { mutableStateOf<Long?>(null) }

    val pages = remember { SearchResultsPage.entries }
    val pagerState = rememberPagerState { SearchResultsPage.entries.size }
    val page = pages[pagerState.currentPage]
    val scope = rememberCoroutineScope()
    val controller = remember(page, searchMode, searchResultIllustLayout) {
        when (page) {
            SearchResultsPage.IllustsOrNovel -> {
                when (searchMode) {
                    AppViewMode.ILLUST -> when (searchResultIllustLayout) {
                        SearchResultIllustLayout.SQUARE ->
                            keyboardScrollerController(squareIllustGridState) {
                                squareIllustGridState.layoutInfo.viewportSize.height.toFloat()
                            }

                        SearchResultIllustLayout.ORIGINAL_ASPECT_RATIO ->
                            keyboardScrollerController(originalAspectRatioIllustGridState) {
                                originalAspectRatioIllustGridState.layoutInfo.viewportSize.height
                                    .toFloat()
                            }
                    }

                    AppViewMode.NOVEL -> keyboardScrollerController(novelsListState) {
                        novelsListState.layoutInfo.viewportSize.height.toFloat()
                    }
                }
            }

            SearchResultsPage.Users -> keyboardScrollerController(usersListState) {
                usersListState.layoutInfo.viewportSize.height.toFloat()
            }
        }
    }

    @Composable
    fun ManualPagingToolbar(
        state: PagedFeedState<*>,
        page: SearchResultsPage,
        modifier: Modifier = Modifier,
    ) {
        PageControls(
            // The page status owns failure feedback and its retry action.
            state = state.copy(error = null),
            onPreviousPage = { viewModel.loadPreviousManualPage(page) },
            onNextPage = { viewModel.loadNextManualPage(page) },
            onLoadPage = { viewModel.loadManualPage(page, it) },
            onRetry = { viewModel.refreshManualPage(page) },
            modifier = modifier,
        )
    }

    KeyEventListener(controller)

    LaunchedEffect(pagerState.currentPage) {
        val page = SearchResultsPage.entries[pagerState.currentPage]
        trackTab("SearchResults", page)
    }

    Scaffold(
        topBar = {
            Column {
                SearchResultAppBar(
                    searchWords = state.searchWords,
                    bookmarkNumRange = state.bookmarkNumRange,
                    bookmarkStringRange = state.bookmarkStringRange,
                    searchDateRange = state.searchDateRange,
                    onBookmarkNumRangeChanged = {
                        viewModel.dispatch(SearchResultAction.UpdateBookmarkNumRange(it))
                    },
                    onBookmarkStringRangeChanged = {
                        viewModel.updateBookmarkStringRange(it)
                    },
                    onSearchDateRangeChanged = {
                        viewModel.dispatch(SearchResultAction.UpdateSearchDateRange(it))
                    },
                    popBack = navigationManager::popBackStack,
                    showBottomSheet = {
                        showBottomSheet = true
                    },
                    showFilterAction = pagerState.currentPage == 0
                )
                PrimaryTabRow(selectedTabIndex = pagerState.currentPage) {
                    Tab(
                        selected = pagerState.currentPage == 0,
                        onClick = { scope.launch { pagerState.animateScrollToPage(0) } },
                        text = {
                            Text(
                                text = when (searchMode) {
                                    AppViewMode.ILLUST -> stringResource(RStrings.illusts)
                                    AppViewMode.NOVEL -> stringResource(RStrings.novels)
                                }
                            )
                        }
                    )
                    Tab(
                        selected = pagerState.currentPage == 1,
                        onClick = { scope.launch { pagerState.animateScrollToPage(1) } },
                        text = { Text(text = stringResource(RStrings.users)) }
                    )
                }
            }
        },
        floatingActionButton = {
            val currentPage = pages[pagerState.currentPage]
            val onRefresh: () -> Unit = if (usePagedSearchResults) {
                { viewModel.refreshManualPage(currentPage) }
            } else {
                when (currentPage) {
                    SearchResultsPage.IllustsOrNovel -> {
                        when (searchMode) {
                            AppViewMode.ILLUST -> refreshIllustResults ?: {}
                            AppViewMode.NOVEL -> refreshNovelResults ?: {}
                        }
                    }

                    SearchResultsPage.Users -> refreshUserResults ?: {}
                }
            }
            val scrollState = when (currentPage) {
                SearchResultsPage.IllustsOrNovel -> {
                    when (searchMode) {
                        AppViewMode.ILLUST -> when (searchResultIllustLayout) {
                            SearchResultIllustLayout.SQUARE -> squareIllustGridState
                            SearchResultIllustLayout.ORIGINAL_ASPECT_RATIO ->
                                originalAspectRatioIllustGridState
                        }

                        AppViewMode.NOVEL -> novelsListState
                    }
                }

                SearchResultsPage.Users -> usersListState
            }
            BackToTopButton(
                visibility = scrollState.canScrollBackward,
                modifier = Modifier,
                onBackToTop = {
                    when (scrollState) {
                        is LazyGridState -> scope.launch { scrollState.scrollToItem(0) }
                        is LazyStaggeredGridState -> scope.launch { scrollState.scrollToItem(0) }
                        is LazyListState -> scope.launch { scrollState.scrollToItem(0) }
                    }
                },
                onRefresh = onRefresh,
            )
        },
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.exclude(WindowInsets.navigationBars),
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = modifier.padding(it),
        ) { index ->
            val navigationBarBottomPadding = WindowInsets.navigationBars.asPaddingValues()
                .calculateBottomPadding()

            when (pages[index]) {
                SearchResultsPage.IllustsOrNovel -> {
                    val density = LocalDensity.current
                    var popularNoticeHeight by remember { mutableStateOf(0.dp) }
                    when (contentLayout) {
                        SearchResultContentLayout.SQUARE_ILLUST,
                        SearchResultContentLayout.ORIGINAL_ASPECT_RATIO_ILLUST -> {
                            val manualIllustResults = if (usePagedSearchResults) {
                                viewModel.manualIllustResults.collectAsStateWithLifecycle().value
                            } else {
                                null
                            }
                            val searchResults = if (usePagedSearchResults) {
                                null
                            } else {
                                viewModel.searchResults.collectAsLazyPagingItems()
                            }

                            if (manualIllustResults != null) {
                                LaunchedEffect(
                                    state.searchFilter,
                                    state.bookmarkNumRange,
                                    state.bookmarkStringRange,
                                    state.searchDateRange,
                                    isPremium,
                                ) {
                                    viewModel.ensureManualPage(
                                        page = SearchResultsPage.IllustsOrNovel,
                                        isPremium = isPremium,
                                    )
                                }
                                ScrollToTopOnPageChange(
                                    eventId = manualIllustResults.scrollToTopEventId,
                                    lastConsumedEventId = lastConsumedIllustScrollEventId,
                                    onEventConsumed = { lastConsumedIllustScrollEventId = it },
                                    onScrollToTop = {
                                        when (searchResultIllustLayout) {
                                            SearchResultIllustLayout.SQUARE ->
                                                squareIllustGridState.scrollToItem(0)

                                            SearchResultIllustLayout.ORIGINAL_ASPECT_RATIO ->
                                                originalAspectRatioIllustGridState.scrollToItem(0)
                                        }
                                    },
                                )
                            }
                            if (searchResults != null) {
                                LaunchedEffect(searchResults) {
                                    refreshIllustResults = { searchResults.refresh() }
                                }
                            }

                            val showInitialLoading = if (manualIllustResults != null) {
                                manualIllustResults.items.isEmpty() && manualIllustResults.isLoading
                            } else {
                                searchResults != null &&
                                    isPagingInitialLoading(searchResults.loadState, searchResults.itemCount)
                            }
                            val isRefreshing = manualIllustResults?.isLoading
                                ?: (searchResults?.loadState?.refresh is LoadState.Loading)
                            val showPopularPreviewNotice =
                                manualIllustResults != null &&
                                        viewModel.isPopularPreview(isPremium)
                            val showPagingControls =
                                manualIllustResults?.capability != null &&
                                        manualIllustResults.capability != FeedCapability.SINGLE_PAGE
                            val bottomContentPadding = navigationBarBottomPadding +
                                    when {
                                        showPagingControls -> 88.dp
                                        showPopularPreviewNotice -> maxOf(88.dp, popularNoticeHeight)
                                        else -> 0.dp
                                    }

                            ContentPullToRefreshBox(
                                hasContent = (manualIllustResults?.items?.size
                                    ?: searchResults?.itemCount ?: 0) > 0,
                                isRefreshing = isRefreshing,
                                onRefresh = {
                                    if (manualIllustResults != null) {
                                        viewModel.refreshManualPage(SearchResultsPage.IllustsOrNovel)
                                    } else {
                                        searchResults?.refresh()
                                    }
                                },
                                state = pullRefreshState,
                            ) {
                                when (searchResultIllustLayout) {
                                    SearchResultIllustLayout.SQUARE -> {
                                        LazyVerticalGrid(
                                            modifier = Modifier.fillMaxSize(),
                                            state = squareIllustGridState,
                                            columns = squareLayoutParams.gridCells,
                                            verticalArrangement =
                                                squareLayoutParams.verticalArrangement,
                                            horizontalArrangement =
                                                squareLayoutParams.horizontalArrangement,
                                            contentPadding = PaddingValues(
                                                start = squareLayoutParams.edgePadding,
                                                top = 12.dp,
                                                end = squareLayoutParams.edgePadding,
                                                bottom = bottomContentPadding,
                                            ),
                                        ) {
                                            if (showInitialLoading) {
                                                workCardPlaceholders()
                                            }
                                            if (manualIllustResults != null) {
                                                PagedIllustGrid(
                                                    state = manualIllustResults,
                                                    navToPictureScreen =
                                                        navigationManager::navigateToPictureScreen,
                                                    sharedElementGroup = "search-square-manual",
                                                )
                                            } else if (searchResults != null) {
                                                illustGrid(
                                                    illusts = searchResults,
                                                    navToPictureScreen =
                                                        navigationManager::navigateToPictureScreen,
                                                    sharedElementGroup = "search-square",
                                                )
                                            }

                                            if (searchResults != null) {
                                                if (
                                                    searchResults.itemCount > 0 &&
                                                    searchResults.loadState.refresh is LoadState.NotLoading &&
                                                    searchResults.loadState.append !is LoadState.NotLoading
                                                ) {
                                                    item(
                                                        key = "append_state",
                                                        span = { GridItemSpan(maxLineSpan) }) {
                                                        PagingAppendState(
                                                            loadStates = searchResults.loadState,
                                                            itemCount = searchResults.itemCount,
                                                            onRetry = searchResults::retry,
                                                            modifier = Modifier.padding(bottom = 72.dp),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        VerticalScrollbar(
                                            state = squareIllustGridState,
                                            modifier = Modifier.align(Alignment.CenterEnd),
                                        )
                                    }

                                    SearchResultIllustLayout.ORIGINAL_ASPECT_RATIO -> {
                                        AdaptiveVerticalStaggeredGrid(
                                            modifier = Modifier.fillMaxSize(),
                                            state = originalAspectRatioIllustGridState,
                                            columns = originalAspectRatioLayoutParams.gridCells,
                                            verticalItemSpacing =
                                                originalAspectRatioLayoutParams.verticalArrangement
                                                    .spacing,
                                            horizontalArrangement =
                                                originalAspectRatioLayoutParams.horizontalArrangement,
                                            contentPadding = PaddingValues(
                                                start = originalAspectRatioLayoutParams.edgePadding,
                                                top = 12.dp,
                                                end = originalAspectRatioLayoutParams.edgePadding,
                                                bottom = bottomContentPadding,
                                            ),
                                        ) {
                                            if (showInitialLoading) {
                                                workCardPlaceholders()
                                            }
                                            if (manualIllustResults != null) {
                                                PagedIllustGrid(
                                                    state = manualIllustResults,
                                                    navToPictureScreen =
                                                        navigationManager::navigateToPictureScreen,
                                                    sharedElementGroup = "search-waterfall-manual",
                                                )
                                            } else if (searchResults != null) {
                                                items(
                                                    count = searchResults.itemCount,
                                                    key = searchResults.itemIndexKey { index, item ->
                                                        "${index}_${item.id}"
                                                    },
                                                ) { index ->
                                                    val illust =
                                                        searchResults[index] ?: return@items
                                                    val isBookmarked = illust.isBookmark
                                                    RectangleIllustItem(
                                                        illust = illust,
                                                        isBookmarked = isBookmarked,
                                                        onBookmarkClick = { restrict, tags, isEdit ->
                                                            if (isEdit || !isBookmarked) {
                                                                BookmarkState.bookmarkIllust(
                                                                    illust.id,
                                                                    restrict,
                                                                    tags,
                                                                )
                                                            } else {
                                                                BookmarkState.deleteBookmarkIllust(
                                                                    illust.id
                                                                )
                                                            }
                                                        },
                                                        navToPictureScreen = { cover ->
                                                            navigationManager.navigateToPictureScreen(
                                                                searchResults.itemSnapshotList.items,
                                                                index,
                                                                cover,
                                                            )
                                                        },
                                                        sharedElementSlot = "search-waterfall:$index",
                                                        shouldShowTip = index == 0,
                                                    )
                                                }
                                            }

                                            if (searchResults != null) {
                                                if (
                                                    searchResults.itemCount > 0 &&
                                                    searchResults.loadState.refresh is LoadState.NotLoading &&
                                                    searchResults.loadState.append !is LoadState.NotLoading
                                                ) {
                                                    item(
                                                        key = "append_state",
                                                        span = StaggeredGridItemSpan.FullLine
                                                    ) {
                                                        PagingAppendState(
                                                            loadStates = searchResults.loadState,
                                                            itemCount = searchResults.itemCount,
                                                            onRetry = searchResults::retry,
                                                            modifier = Modifier.padding(bottom = 72.dp),
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        VerticalScrollbar(
                                            state = originalAspectRatioIllustGridState,
                                            modifier = Modifier.align(Alignment.CenterEnd),
                                        )
                                    }
                                }
                                if (manualIllustResults != null) {
                                    ManualSearchResultsStatus(
                                        state = manualIllustResults,
                                        onRetry = { viewModel.refreshManualPage(SearchResultsPage.IllustsOrNovel) },
                                        showLoading = false,
                                        modifier = Modifier.padding(
                                            bottom = maxOf(
                                                bottomContentPadding,
                                                navigationBarBottomPadding + 80.dp
                                            )
                                        ),
                                    )
                                } else if (searchResults != null) {
                                    PagingContentState(
                                        loadStates = searchResults.loadState,
                                        itemCount = searchResults.itemCount,
                                        onRetry = searchResults::retry,
                                        showLoading = false,
                                        modifier = Modifier.padding(
                                            bottom = maxOf(
                                                bottomContentPadding,
                                                navigationBarBottomPadding + 80.dp
                                            )
                                        ),
                                    )
                                }
                                if (manualIllustResults != null && showPagingControls) {
                                    ManualPagingToolbar(
                                        state = manualIllustResults,
                                        page = SearchResultsPage.IllustsOrNovel,
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .navigationBarsPadding()
                                    )
                                } else if (showPopularPreviewNotice) {
                                    PopularPreviewNotice(
                                        onSwitchToLatest = viewModel::switchToLatestSort,
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .navigationBarsPadding()
                                            .onSizeChanged { popularNoticeHeight = with(density) { it.height.toDp() } },
                                    )
                                }
                            }
                        }

                        SearchResultContentLayout.COMPACT_NOVEL_LIST -> {
                            val manualNovelResults = if (usePagedSearchResults) {
                                viewModel.manualNovelResults.collectAsStateWithLifecycle().value
                            } else {
                                null
                            }
                            val novelSearchResults = if (usePagedSearchResults) {
                                null
                            } else {
                                viewModel.novelSearchResults.collectAsLazyPagingItems()
                            }

                            if (manualNovelResults != null) {
                                LaunchedEffect(
                                    state.searchFilter,
                                    state.bookmarkNumRange,
                                    state.bookmarkStringRange,
                                    state.searchDateRange,
                                    isPremium,
                                ) {
                                    viewModel.ensureManualPage(
                                        page = SearchResultsPage.IllustsOrNovel,
                                        isPremium = isPremium,
                                    )
                                }
                                ScrollToTopOnPageChange(
                                    eventId = manualNovelResults.scrollToTopEventId,
                                    lastConsumedEventId = lastConsumedNovelScrollEventId,
                                    onEventConsumed = { lastConsumedNovelScrollEventId = it },
                                    onScrollToTop = { novelsListState.scrollToItem(0) },
                                )
                            }
                            if (novelSearchResults != null) {
                                LaunchedEffect(novelSearchResults) {
                                    refreshNovelResults = { novelSearchResults.refresh() }
                                }
                            }

                            val showInitialLoading = if (manualNovelResults != null) {
                                manualNovelResults.items.isEmpty() && manualNovelResults.isLoading
                            } else {
                                novelSearchResults != null &&
                                    isPagingInitialLoading(novelSearchResults.loadState, novelSearchResults.itemCount)
                            }
                            val isNovelRefreshing = manualNovelResults?.isLoading
                                ?: (novelSearchResults?.loadState?.refresh is LoadState.Loading)
                            val showPopularPreviewNotice =
                                manualNovelResults != null &&
                                        viewModel.isPopularPreview(isPremium)
                            val showPagingControls =
                                manualNovelResults?.capability != null &&
                                        manualNovelResults.capability != FeedCapability.SINGLE_PAGE
                            val bottomContentPadding = navigationBarBottomPadding +
                                    when {
                                        showPagingControls -> 88.dp
                                        showPopularPreviewNotice -> maxOf(88.dp, popularNoticeHeight)
                                        else -> 0.dp
                                    }

                            ContentPullToRefreshBox(
                                hasContent = (manualNovelResults?.items?.size
                                    ?: novelSearchResults?.itemCount ?: 0) > 0,
                                isRefreshing = isNovelRefreshing,
                                onRefresh = {
                                    if (manualNovelResults != null) {
                                        viewModel.refreshManualPage(SearchResultsPage.IllustsOrNovel)
                                    } else {
                                        novelSearchResults?.refresh()
                                    }
                                },
                                state = novelPullRefreshState,
                            ) {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    state = novelsListState,
                                    contentPadding = PaddingValues(
                                        start = CardListSpacing.edgePadding(),
                                        top = 10.dp,
                                        end = CardListSpacing.edgePadding(),
                                        bottom = bottomContentPadding,
                                    ),
                                    verticalArrangement = CardListSpacing.itemArrangement(),
                                ) {
                                    if (showInitialLoading) {
                                        novelCardPlaceholders()
                                    }
                                    if (manualNovelResults != null) {
                                        PagedNovelList(
                                            state = manualNovelResults,
                                            onNovelClick = navigationManager::navigateToNovelDetailScreen,
                                            onSeriesClick = navigationManager::navigateToNovelSeriesScreen,
                                            compactTitle = contentLayout.compactNovelTitle,
                                        )
                                    } else if (novelSearchResults != null) {
                                        items(
                                            count = novelSearchResults.itemCount,
                                            key = novelSearchResults.itemIndexKey { index, item ->
                                                "${index}_${item.id}"
                                            }
                                        ) { index ->
                                            novelSearchResults[index]?.let { novel ->
                                                NovelItem(
                                                    novel = novel,
                                                    onNovelClick = { novelId ->
                                                        navigationManager.navigateToNovelDetailScreen(
                                                            novelId
                                                        )
                                                    },
                                                    onSeriesClick = navigationManager::navigateToNovelSeriesScreen,
                                                    compactTitle = contentLayout.compactNovelTitle,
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
                                    }

                                    if (novelSearchResults != null) {
                                        if (
                                            novelSearchResults.itemCount > 0 &&
                                            novelSearchResults.loadState.refresh is LoadState.NotLoading &&
                                            novelSearchResults.loadState.append !is LoadState.NotLoading
                                        ) {
                                            item(key = "append_state") {
                                                PagingAppendState(
                                                    loadStates = novelSearchResults.loadState,
                                                    itemCount = novelSearchResults.itemCount,
                                                    onRetry = novelSearchResults::retry,
                                                    modifier = Modifier.padding(bottom = 72.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                                VerticalScrollbar(
                                    state = novelsListState,
                                    modifier = Modifier.align(Alignment.CenterEnd)
                                )
                                if (manualNovelResults != null) {
                                    ManualSearchResultsStatus(
                                        state = manualNovelResults,
                                        onRetry = { viewModel.refreshManualPage(SearchResultsPage.IllustsOrNovel) },
                                        showLoading = false,
                                        modifier = Modifier.padding(
                                            bottom = maxOf(
                                                bottomContentPadding,
                                                navigationBarBottomPadding + 80.dp
                                            )
                                        ),
                                    )
                                } else if (novelSearchResults != null) {
                                    PagingContentState(
                                        loadStates = novelSearchResults.loadState,
                                        itemCount = novelSearchResults.itemCount,
                                        onRetry = novelSearchResults::retry,
                                        showLoading = false,
                                        modifier = Modifier.padding(
                                            bottom = maxOf(
                                                bottomContentPadding,
                                                navigationBarBottomPadding + 80.dp
                                            )
                                        ),
                                    )
                                }
                                if (manualNovelResults != null && showPagingControls) {
                                    ManualPagingToolbar(
                                        state = manualNovelResults,
                                        page = SearchResultsPage.IllustsOrNovel,
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .navigationBarsPadding()
                                    )
                                } else if (showPopularPreviewNotice) {
                                    PopularPreviewNotice(
                                        onSwitchToLatest = viewModel::switchToLatestSort,
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .navigationBarsPadding()
                                            .onSizeChanged { popularNoticeHeight = with(density) { it.height.toDp() } },
                                    )
                                }
                            }
                        }
                    }
                }

                SearchResultsPage.Users -> {
                    val manualUserResults = if (usePagedSearchResults) {
                        viewModel.manualUserResults.collectAsStateWithLifecycle().value
                    } else {
                        null
                    }
                    val userSearchResults = if (usePagedSearchResults) {
                        null
                    } else {
                        viewModel.userSearchResults.collectAsLazyPagingItems()
                    }

                    if (manualUserResults != null) {
                        LaunchedEffect(state.searchWords, isPremium) {
                            viewModel.ensureManualPage(
                                page = SearchResultsPage.Users,
                                isPremium = isPremium,
                            )
                        }
                        ScrollToTopOnPageChange(
                            eventId = manualUserResults.scrollToTopEventId,
                            lastConsumedEventId = lastConsumedUserScrollEventId,
                            onEventConsumed = { lastConsumedUserScrollEventId = it },
                            onScrollToTop = { usersListState.scrollToItem(0) },
                        )
                    }
                    if (userSearchResults != null) {
                        LaunchedEffect(userSearchResults) {
                            refreshUserResults = { userSearchResults.refresh() }
                        }
                    }

                    val isUserRefreshing = manualUserResults?.isLoading
                        ?: (userSearchResults?.loadState?.refresh is LoadState.Loading)
                    val showPagingControls =
                        manualUserResults?.capability != null &&
                                manualUserResults.capability != FeedCapability.SINGLE_PAGE
                    val bottomContentPadding = navigationBarBottomPadding +
                            if (showPagingControls) 88.dp else 0.dp

                    ContentPullToRefreshBox(
                        hasContent = (manualUserResults?.items?.size ?: userSearchResults?.itemCount
                        ?: 0) > 0,
                        isRefreshing = isUserRefreshing,
                        onRefresh = {
                            if (manualUserResults != null) {
                                viewModel.refreshManualPage(SearchResultsPage.Users)
                            } else {
                                userSearchResults?.refresh()
                            }
                        },
                        state = userPullRefreshState,
                    ) {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            state = usersListState,
                            contentPadding = PaddingValues(
                                start = CardListSpacing.edgePadding(),
                                top = 10.dp,
                                end = CardListSpacing.edgePadding(),
                                bottom = bottomContentPadding,
                            ),
                            verticalArrangement = CardListSpacing.itemArrangement(),
                        ) {
                            if (manualUserResults != null) {
                                PagedUserList(
                                    state = manualUserResults,
                                    navToPictureScreen = navigationManager::navigateToPictureScreen,
                                    navToUserProfile = navigationManager::navigateToProfileDetailScreen,
                                    showIllusts = searchMode == AppViewMode.ILLUST,
                                )
                            } else if (userSearchResults != null) {
                                items(
                                    count = userSearchResults.itemCount,
                                    key = userSearchResults.itemIndexKey { index, item ->
                                        "${index}_${item.user.id}"
                                    }
                                ) { index ->
                                    val userPreview = userSearchResults[index] ?: return@items
                                    FollowingUserCard(
                                        illusts = when (searchMode) {
                                            AppViewMode.ILLUST -> userPreview.illusts.toImmutableList()
                                            AppViewMode.NOVEL -> persistentListOf()
                                        },
                                        userName = userPreview.user.name,
                                        userId = userPreview.user.id,
                                        userAvatar = userPreview.user.profileImageUrls.medium,
                                        isFollowed = userPreview.user.isFollowing,
                                        navToPictureScreen = navigationManager::navigateToPictureScreen,
                                        navToUserProfile = {
                                            navigationManager.navigateToProfileDetailScreen(
                                                userPreview.user.id
                                            )
                                        },
                                        sharedElementGroup = "search-user:$index:${userPreview.user.id}",
                                    )
                                }
                            }

                            if (userSearchResults != null) {
                                if (
                                    userSearchResults.itemCount > 0 &&
                                    userSearchResults.loadState.refresh is LoadState.NotLoading &&
                                    userSearchResults.loadState.append !is LoadState.NotLoading
                                ) {
                                    item(key = "append_state") {
                                        PagingAppendState(
                                            loadStates = userSearchResults.loadState,
                                            itemCount = userSearchResults.itemCount,
                                            onRetry = userSearchResults::retry,
                                            modifier = Modifier.padding(bottom = 72.dp),
                                        )
                                    }
                                }
                            }
                        }
                        VerticalScrollbar(
                            state = usersListState,
                            modifier = Modifier.align(Alignment.CenterEnd)
                        )
                        if (manualUserResults != null) {
                            ManualSearchResultsStatus(
                                state = manualUserResults,
                                onRetry = { viewModel.refreshManualPage(SearchResultsPage.Users) },
                                modifier = Modifier.padding(
                                    bottom = maxOf(
                                        bottomContentPadding,
                                        navigationBarBottomPadding + 80.dp
                                    )
                                ),
                            )
                        } else if (userSearchResults != null) {
                            PagingContentState(
                                loadStates = userSearchResults.loadState,
                                itemCount = userSearchResults.itemCount,
                                onRetry = userSearchResults::retry,
                                modifier = Modifier.padding(
                                    bottom = maxOf(
                                        bottomContentPadding,
                                        navigationBarBottomPadding + 80.dp
                                    )
                                ),
                            )
                        }
                        if (manualUserResults != null && showPagingControls) {
                            ManualPagingToolbar(
                                state = manualUserResults,
                                page = SearchResultsPage.Users,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding(),
                            )
                        }
                    }
                }
            }
        }

        if (showBottomSheet) {
            val searchOptions by viewModel.searchOptions.collectAsStateWithLifecycle()
            FilterBottomSheet(
                bottomSheetState = bottomSheetState,
                searchFilter = state.searchFilter,
                onDismissRequest = {
                    showBottomSheet = false
                },
                onUpdateFilter = {
                    viewModel.dispatch(SearchResultAction.UpdateFilter(it))
                },
                isNovelMode = searchMode == AppViewMode.NOVEL,
                options = searchOptions,
                onLoadOptions = viewModel::loadSearchOptions,
            )
        }
    }
}

@Composable
private fun ScrollToTopOnPageChange(
    eventId: Long,
    lastConsumedEventId: Long?,
    onEventConsumed: (Long) -> Unit,
    onScrollToTop: suspend () -> Unit,
) {
    LaunchedEffect(eventId, lastConsumedEventId) {
        when {
            lastConsumedEventId == null || eventId == 0L -> onEventConsumed(eventId)
            eventId != lastConsumedEventId -> {
                onScrollToTop()
                onEventConsumed(eventId)
            }
        }
    }
}

@Composable
internal fun PopularPreviewNotice(
    onSwitchToLatest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    InfoGroup(modifier = modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
        Text(
            text = stringResource(RStrings.popular_preview_paging_unavailable),
            style = MaterialTheme.typography.bodyMedium,
        )
        TextButton(
            onClick = onSwitchToLatest,
            modifier = Modifier.align(Alignment.End),
        ) {
            Text(text = stringResource(RStrings.switch_to_latest))
        }
    }
}
