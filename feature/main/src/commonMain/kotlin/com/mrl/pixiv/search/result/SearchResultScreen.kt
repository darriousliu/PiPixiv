package com.mrl.pixiv.search.result

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import com.mrl.pixiv.common.analytics.trackTab
import com.mrl.pixiv.common.compose.CardListSpacing
import com.mrl.pixiv.common.compose.IllustGridDefaults
import com.mrl.pixiv.common.compose.RecommendGridDefaults
import com.mrl.pixiv.common.compose.layout.AdaptiveVerticalStaggeredGrid
import com.mrl.pixiv.common.compose.layout.PageFabBottomSpacing
import com.mrl.pixiv.common.compose.layout.effectiveBottomBaseline
import com.mrl.pixiv.common.compose.layout.fabContentBottomPadding
import com.mrl.pixiv.common.compose.layout.pageContentWindowInsets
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
import com.mrl.pixiv.common.compose.ui.novel.NovelGrid
import com.mrl.pixiv.common.compose.ui.novel.NovelItem
import com.mrl.pixiv.common.data.AppViewMode
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.Novel
import com.mrl.pixiv.common.data.search.SearchType
import com.mrl.pixiv.common.data.setting.SearchResultDisplayMode
import com.mrl.pixiv.common.data.setting.SearchResultIllustLayout
import com.mrl.pixiv.common.data.user.UserPreview
import com.mrl.pixiv.common.kts.itemIndexKey
import com.mrl.pixiv.common.paged.PageControls
import com.mrl.pixiv.common.paged.PagedIllustGrid
import com.mrl.pixiv.common.paged.PagedNovelList
import com.mrl.pixiv.common.paged.PagedUserList
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.SettingRepository.collectAsStateWithLifecycle
import com.mrl.pixiv.common.repository.feed.FeedCapability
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
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

internal enum class SearchResultContentLayout {
    SQUARE_ILLUST,
    ORIGINAL_ASPECT_RATIO_ILLUST,
    NOVEL_GRID,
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

        AppViewMode.NOVEL -> SearchResultContentLayout.NOVEL_GRID
    }

/** 用户搜索没有作品 Tab，用户卡片按插画模式展示作品预览。 */
internal val SearchType.contentMode: AppViewMode
    get() = viewMode ?: AppViewMode.ILLUST

@Composable
fun SearchResultsScreen(
    searchWords: String,
    searchType: SearchType,
    modifier: Modifier = Modifier,
    isIdSearch: Boolean = false,
    viewModel: SearchResultViewModel = koinViewModel {
        parametersOf(
            searchWords,
            searchType,
            isIdSearch
        )
    },
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val searchMode = searchType.contentMode
    val state = viewModel.asState()
    val searchResultDisplayMode by SettingRepository.userPreferenceFlow.collectAsStateWithLifecycle {
        searchSettings.searchResultDisplayMode
    }
    val searchResultIllustLayout by SettingRepository.userPreferenceFlow.collectAsStateWithLifecycle {
        browsingSettings.searchResultIllustLayout
    }
    val isPremium by viewModel.isPremium.collectAsStateWithLifecycle()
    val usePagedSearchResults = searchResultDisplayMode == SearchResultDisplayMode.PAGED
    // ID 搜索只有一项结果，固定用手动加载，复用它的加载、空、错误状态。
    val useManualResults = usePagedSearchResults || isIdSearch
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
    val illustScrollState = when (searchResultIllustLayout) {
        SearchResultIllustLayout.SQUARE -> squareIllustGridState
        SearchResultIllustLayout.ORIGINAL_ASPECT_RATIO -> originalAspectRatioIllustGridState
    }
    val novelsGridState = rememberLazyGridState()
    val usersListState = rememberLazyListState()
    val idResultListState = rememberLazyListState()
    if (!usePagedSearchResults) {
        LaunchedEffect(viewModel) {
            // 跳过当前搜索条件，保留从详情返回时恢复的滚动位置。
            viewModel.uiState.drop(1).collect {
                squareIllustGridState.requestScrollToItem(0)
                originalAspectRatioIllustGridState.requestScrollToItem(0)
                novelsGridState.requestScrollToItem(0)
            }
        }
    }
    var refreshIllustResults by remember { mutableStateOf<(() -> Unit)?>(null) }
    var refreshNovelResults by remember { mutableStateOf<(() -> Unit)?>(null) }
    var refreshUserResults by remember { mutableStateOf<(() -> Unit)?>(null) }
    var lastConsumedIllustScrollEventId by rememberSaveable { mutableStateOf<Long?>(null) }
    var lastConsumedNovelScrollEventId by rememberSaveable { mutableStateOf<Long?>(null) }
    var lastConsumedUserScrollEventId by rememberSaveable { mutableStateOf<Long?>(null) }

    // 用户搜索只有用户结果；ID 搜索只有所选类型的一项结果。
    val pages = remember(searchType, isIdSearch) {
        when {
            searchType == SearchType.USER -> listOf(SearchResultsPage.Users)
            isIdSearch -> listOf(SearchResultsPage.IllustsOrNovel)
            else -> SearchResultsPage.entries
        }
    }
    val pagerState = rememberPagerState { pages.size }
    val page = pages[pagerState.currentPage]
    val scope = rememberCoroutineScope()
    val controller = remember(page, searchMode, searchResultIllustLayout, isIdSearch) {
        if (isIdSearch) {
            keyboardScrollerController(idResultListState) {
                idResultListState.layoutInfo.viewportSize.height.toFloat()
            }
        } else when (page) {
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

                    AppViewMode.NOVEL -> keyboardScrollerController(novelsGridState) {
                        novelsGridState.layoutInfo.viewportSize.height.toFloat()
                    }
                }
            }

            SearchResultsPage.Users -> keyboardScrollerController(usersListState) {
                usersListState.layoutInfo.viewportSize.height.toFloat()
            }
        }
    }

    val manualIllustResults = if (useManualResults && searchMode == AppViewMode.ILLUST) {
        viewModel.manualIllustResults.collectAsStateWithLifecycle().value
    } else null
    val manualNovelResults = if (useManualResults && searchMode == AppViewMode.NOVEL) {
        viewModel.manualNovelResults.collectAsStateWithLifecycle().value
    } else null
    val manualUserResults = if (useManualResults) {
        viewModel.manualUserResults.collectAsStateWithLifecycle().value
    } else null
    val activeManualResults = when (page) {
        SearchResultsPage.IllustsOrNovel -> manualIllustResults ?: manualNovelResults
        SearchResultsPage.Users -> manualUserResults
    }
    val showPopularNotice = activeManualResults != null && page == SearchResultsPage.IllustsOrNovel &&
            viewModel.isPopularPreview(isPremium)

    KeyEventListener(controller)

    LaunchedEffect(page) {
        trackTab("SearchResults", page)
    }

    SearchResultLayout(
        modifier = modifier,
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
                    onSearchClick = {
                        navigationManager.navigateToSearchFromResults(state.searchWords, searchType)
                    },
                    showBottomSheet = {
                        showBottomSheet = true
                    },
                    showFilterAction = !isIdSearch && page == SearchResultsPage.IllustsOrNovel
                )
                if (pages.size > 1) {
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
            }
        },
        pagingControls = {
            if (activeManualResults != null) {
                if (activeManualResults.capability != FeedCapability.SINGLE_PAGE) {
                    key(page) {
                        PageControls(
                            state = activeManualResults.copy(error = null),
                            onPreviousPage = { viewModel.loadPreviousManualPage(page) },
                            onNextPage = { viewModel.loadNextManualPage(page) },
                            onLoadPage = { viewModel.loadManualPage(page, it) },
                            onRetry = { viewModel.refreshManualPage(page) },
                        )
                    }
                } else if (showPopularNotice) {
                    PopularPreviewNotice(onSwitchToLatest = viewModel::switchToLatestSort)
                }
            }
        },
        floatingActionButton = {
            val onRefresh: () -> Unit = if (useManualResults) {
                { viewModel.refreshManualPage(page) }
            } else {
                when (page) {
                    SearchResultsPage.IllustsOrNovel -> {
                        when (searchMode) {
                            AppViewMode.ILLUST -> refreshIllustResults ?: {}
                            AppViewMode.NOVEL -> refreshNovelResults ?: {}
                        }
                    }

                    SearchResultsPage.Users -> refreshUserResults ?: {}
                }
            }
            val scrollState = if (isIdSearch) idResultListState else when (page) {
                SearchResultsPage.IllustsOrNovel -> {
                    when (searchMode) {
                        AppViewMode.ILLUST -> illustScrollState
                        AppViewMode.NOVEL -> novelsGridState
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
    ) { bottomContentPadding ->
        if (isIdSearch && activeManualResults != null) {
            // ID 唯一对应一个作品或用户，不分 Tab、不用网格，直接展示这一项。
            LaunchedEffect(isPremium) {
                viewModel.ensureManualPage(page = page, isPremium = isPremium)
            }
            ContentPullToRefreshBox(
                scrollableState = idResultListState,
                hasContent = activeManualResults.items.isNotEmpty(),
                isRefreshing = activeManualResults.isLoading,
                onRefresh = { viewModel.refreshManualPage(page) },
                state = pullRefreshState,
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = idResultListState,
                    contentPadding = PaddingValues(
                        start = CardListSpacing.edgePadding(),
                        top = 10.dp,
                        end = CardListSpacing.edgePadding(),
                        bottom = bottomContentPadding,
                    ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    items(activeManualResults.items) { item ->
                        // 与小说卡片的最大宽度一致。
                        val itemModifier = Modifier.widthIn(max = 440.dp)
                        when (item) {
                            is Illust -> {
                                val isBookmarked = item.isBookmark
                                RectangleIllustItem(
                                    illust = item,
                                    isBookmarked = isBookmarked,
                                    onBookmarkClick = { restrict, tags, isEdit ->
                                        if (isEdit || !isBookmarked) {
                                            BookmarkState.bookmarkIllust(item.id, restrict, tags)
                                        } else {
                                            BookmarkState.deleteBookmarkIllust(item.id)
                                        }
                                    },
                                    navToPictureScreen = { cover ->
                                        navigationManager.navigateToPictureScreen(listOf(item), 0, cover)
                                    },
                                    sharedElementSlot = "search-id:${item.id}",
                                    modifier = itemModifier,
                                )
                            }

                            is Novel -> NovelItem(
                                novel = item,
                                onNovelClick = navigationManager::navigateToNovelDetailScreen,
                                onSeriesClick = navigationManager::navigateToNovelSeriesScreen,
                                onBookmarkClick = { isBookmarked, restrict, tags ->
                                    if (isBookmarked) {
                                        BookmarkState.deleteBookmarkNovel(item.id)
                                    } else {
                                        BookmarkState.bookmarkNovel(item.id, restrict, tags)
                                    }
                                },
                                modifier = itemModifier,
                            )

                            is UserPreview -> FollowingUserCard(
                                illusts = item.illusts.toImmutableList(),
                                userName = item.user.name,
                                userId = item.user.id,
                                userAvatar = item.user.profileImageUrls.medium,
                                isFollowed = item.user.isFollowing,
                                navToPictureScreen = navigationManager::navigateToPictureScreen,
                                navToUserProfile = {
                                    navigationManager.navigateToProfileDetailScreen(item.user.id)
                                },
                                sharedElementGroup = "search-id-user:${item.user.id}",
                                modifier = itemModifier,
                            )
                        }
                    }
                }
                ManualSearchResultsStatus(
                    state = activeManualResults,
                    onRetry = { viewModel.refreshManualPage(page) },
                    modifier = Modifier.padding(bottom = bottomContentPadding),
                )
            }
        } else HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
        ) { index ->
            when (pages[index]) {
                SearchResultsPage.IllustsOrNovel -> {
                    when (contentLayout) {
                        SearchResultContentLayout.SQUARE_ILLUST,
                        SearchResultContentLayout.ORIGINAL_ASPECT_RATIO_ILLUST -> {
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

                            val isRefreshing = manualIllustResults?.isLoading
                                ?: (searchResults?.loadState?.refresh is LoadState.Loading)
                            ContentPullToRefreshBox(
                                scrollableState = illustScrollState,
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
                                        modifier = Modifier.padding(bottom = bottomContentPadding),
                                    )
                                } else if (searchResults != null) {
                                    PagingContentState(
                                        loadStates = searchResults.loadState,
                                        itemCount = searchResults.itemCount,
                                        onRetry = searchResults::retry,
                                        modifier = Modifier.padding(bottom = bottomContentPadding),
                                    )
                                }
                            }
                        }

                        SearchResultContentLayout.NOVEL_GRID -> {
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
                                    onScrollToTop = { novelsGridState.scrollToItem(0) },
                                )
                            }
                            if (novelSearchResults != null) {
                                LaunchedEffect(novelSearchResults) {
                                    refreshNovelResults = { novelSearchResults.refresh() }
                                }
                            }

                            val isNovelRefreshing = manualNovelResults?.isLoading
                                ?: (novelSearchResults?.loadState?.refresh is LoadState.Loading)
                            ContentPullToRefreshBox(
                                scrollableState = novelsGridState,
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
                                NovelGrid(
                                    modifier = Modifier.fillMaxSize(),
                                    state = novelsGridState,
                                    contentPadding = PaddingValues(
                                        start = CardListSpacing.edgePadding(),
                                        top = 10.dp,
                                        end = CardListSpacing.edgePadding(),
                                        bottom = bottomContentPadding,
                                    ),
                                ) {
                                    if (manualNovelResults != null) {
                                        PagedNovelList(
                                            state = manualNovelResults,
                                            onNovelClick = navigationManager::navigateToNovelDetailScreen,
                                            onSeriesClick = navigationManager::navigateToNovelSeriesScreen,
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
                                            item(key = "append_state", span = { GridItemSpan(maxLineSpan) }) {
                                                PagingAppendState(
                                                    loadStates = novelSearchResults.loadState,
                                                    itemCount = novelSearchResults.itemCount,
                                                    onRetry = novelSearchResults::retry,
                                                )
                                            }
                                        }
                                    }
                                }
                                VerticalScrollbar(
                                    state = novelsGridState,
                                    modifier = Modifier.align(Alignment.CenterEnd)
                                )
                                if (manualNovelResults != null) {
                                    ManualSearchResultsStatus(
                                        state = manualNovelResults,
                                        onRetry = { viewModel.refreshManualPage(SearchResultsPage.IllustsOrNovel) },
                                        modifier = Modifier.padding(bottom = bottomContentPadding),
                                    )
                                } else if (novelSearchResults != null) {
                                    PagingContentState(
                                        loadStates = novelSearchResults.loadState,
                                        itemCount = novelSearchResults.itemCount,
                                        onRetry = novelSearchResults::retry,
                                        modifier = Modifier.padding(bottom = bottomContentPadding),
                                    )
                                }
                            }
                        }
                    }
                }

                SearchResultsPage.Users -> {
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
                    ContentPullToRefreshBox(
                        scrollableState = usersListState,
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
                                modifier = Modifier.padding(bottom = bottomContentPadding),
                            )
                        } else if (userSearchResults != null) {
                            PagingContentState(
                                loadStates = userSearchResults.loadState,
                                itemCount = userSearchResults.itemCount,
                                onRetry = userSearchResults::retry,
                                modifier = Modifier.padding(bottom = bottomContentPadding),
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
internal fun SearchResultLayout(
    topBar: @Composable () -> Unit,
    pagingControls: @Composable () -> Unit,
    floatingActionButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (bottomContentPadding: Dp) -> Unit,
) {
    val baseline = maxOf(
        effectiveBottomBaseline(),
        WindowInsets.ime.asPaddingValues().calculateBottomPadding(),
    )
    val viewportInsets = pageContentWindowInsets()
    val direction = LocalLayoutDirection.current

    Scaffold(
        modifier = modifier,
        topBar = topBar,
        contentWindowInsets = viewportInsets,
        bottomBar = {
            // 页码栏与提示只使用 FAB 旁的剩余宽度，两侧拥有独立的点击区。
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(viewportInsets.only(WindowInsetsSides.Horizontal))
                    .padding(end = PageFabBottomSpacing, bottom = baseline),
                verticalAlignment = Alignment.Bottom,
            ) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.BottomCenter) { pagingControls() }
                Box(Modifier.padding(bottom = PageFabBottomSpacing)) { floatingActionButton() }
            }
        },
    ) { innerPadding ->
        // Scaffold 已测得整行高度；仅把底部占位传入列表，让结果仍可滚过透明底栏。
        val controlsHeight = innerPadding.calculateBottomPadding() - baseline
        Box(
            Modifier.fillMaxSize().padding(
                start = innerPadding.calculateStartPadding(direction),
                top = innerPadding.calculateTopPadding(),
                end = innerPadding.calculateEndPadding(direction),
            ),
        ) {
            content(baseline.fabContentBottomPadding(fabCount = 1, overlayHeight = controlsHeight))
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
    InfoGroup(modifier = modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp)) {
        Text(
            text = stringResource(RStrings.popular_preview_paging_unavailable),
            style = MaterialTheme.typography.bodyMedium,
        )
        TextButton(
            onClick = onSwitchToLatest,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.align(Alignment.End),
            contentPadding = ButtonDefaults.TextButtonContentPadding,
        ) {
            Text(text = stringResource(RStrings.switch_to_latest))
        }
    }
}
