package com.mrl.pixiv.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import com.mrl.pixiv.MainPageFloatingActions
import com.mrl.pixiv.MainPageScrollableTabRow
import com.mrl.pixiv.common.analytics.logScreenView
import com.mrl.pixiv.common.analytics.trackTab
import com.mrl.pixiv.common.compose.CardListSpacing
import com.mrl.pixiv.common.compose.layout.LocalMainNavigationBottomInset
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastMedium
import com.mrl.pixiv.common.compose.layout.withMainNavigationBottomInset
import com.mrl.pixiv.common.compose.listener.KeyEventListener
import com.mrl.pixiv.common.compose.listener.keyboardScrollerController
import com.mrl.pixiv.common.compose.ui.BackToTopButton
import com.mrl.pixiv.common.compose.ui.ContentPullToRefreshBox
import com.mrl.pixiv.common.compose.ui.PagingAppendState
import com.mrl.pixiv.common.compose.ui.PagingContentState
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.compose.ui.novel.NovelItem
import com.mrl.pixiv.common.data.AppViewMode
import com.mrl.pixiv.common.kts.itemIndexKey
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.SettingRepository.collectAsStateWithLifecycle
import com.mrl.pixiv.common.repository.viewmodel.bookmark.BookmarkState
import com.mrl.pixiv.common.router.NavigateToHorizontalPictureScreen
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.home.components.RecommendGrid
import com.mrl.pixiv.strings.app_name
import com.mrl.pixiv.strings.community_recommended_users
import com.mrl.pixiv.strings.illustrations
import com.mrl.pixiv.strings.manga
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = koinViewModel(),
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val lazyStaggeredGridState = viewModel.lazyStaggeredGridState
    val mangaLazyStaggeredGridState = viewModel.mangaLazyStaggeredGridState
    val lazyListState = viewModel.lazyListState
    val imageFeedMode = viewModel.imageFeedMode
    val appViewMode by SettingRepository.userPreferenceFlow.collectAsStateWithLifecycle { appViewMode }
    val onRefresh = { viewModel.refresh(appViewMode) }
    val scrollToTop = suspend {
        when (appViewMode) {
            AppViewMode.ILLUST -> when (imageFeedMode) {
                HomeImageFeedMode.Illust -> lazyStaggeredGridState.scrollToItem(0)
                HomeImageFeedMode.Manga -> mangaLazyStaggeredGridState.scrollToItem(0)
            }

            AppViewMode.NOVEL -> lazyListState.scrollToItem(0)
        }
    }

    HomeScaffold(
        appViewMode = appViewMode,
        canScrollBackward = when (appViewMode) {
            AppViewMode.ILLUST -> when (imageFeedMode) {
                HomeImageFeedMode.Illust -> lazyStaggeredGridState.canScrollBackward
                HomeImageFeedMode.Manga -> mangaLazyStaggeredGridState.canScrollBackward
            }

            AppViewMode.NOVEL -> lazyListState.canScrollBackward
        },
        onRecommendedUsers = navigationManager::navigateToRecommendedUsers,
        onBackToTop = scrollToTop,
        onRefresh = onRefresh,
        onModeChange = viewModel::switchViewMode,
        modifier = modifier,
    ) { paddingValues ->
        when (appViewMode) {
            AppViewMode.ILLUST -> {
                IllustMode(
                    navigateToPictureScreen = navigationManager::navigateToPictureScreen,
                    modifier = Modifier.padding(paddingValues),
                    viewModel = viewModel,
                    imageFeedMode = imageFeedMode,
                )
            }

            AppViewMode.NOVEL -> {
                NovelMode(
                    navigateToNovelDetailScreen = navigationManager::navigateToNovelDetailScreen,
                    navigateToNovelSeriesScreen = navigationManager::navigateToNovelSeriesScreen,
                    modifier = Modifier.padding(paddingValues),
                    viewModel = viewModel,
                )
            }
        }
    }
}

@Composable
internal fun HomeScaffold(
    appViewMode: AppViewMode,
    canScrollBackward: Boolean,
    onRecommendedUsers: () -> Unit,
    onBackToTop: suspend () -> Unit,
    onRefresh: () -> Unit,
    onModeChange: (AppViewMode) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (PaddingValues) -> Unit,
) {
    val scope = rememberCoroutineScope()

    // 框架调整时同步 feature/setting/.../appearance/MainPageSkeletons.kt 中的 HomeSkeleton。
    Scaffold(
        modifier = modifier,
        topBar = {
            HomeTopBar(
                onRecommendedUsers = onRecommendedUsers,
                onRefresh = {
                    scope.launch { onBackToTop() }
                    onRefresh()
                },
            )
        },
        floatingActionButton = {
            MainPageFloatingActions(currentMode = appViewMode, onModeChange = onModeChange) {
                BackToTopButton(
                    visibility = canScrollBackward,
                    onBackToTop = onBackToTop,
                    onRefresh = onRefresh
                )
            }
        },
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.exclude(WindowInsets.navigationBars),
        content = content,
    )
}

@Composable
private fun IllustMode(
    navigateToPictureScreen: NavigateToHorizontalPictureScreen,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = koinViewModel(),
    imageFeedMode: HomeImageFeedMode = viewModel.imageFeedMode,
) {
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val pagerState = rememberPagerState(initialPage = imageFeedMode.ordinal) {
        HomeImageFeedMode.entries.size
    }
    val currentImageFeedMode = HomeImageFeedMode.entries[pagerState.currentPage]
    val lazyStaggeredGridState = when (currentImageFeedMode) {
        HomeImageFeedMode.Illust -> viewModel.lazyStaggeredGridState
        HomeImageFeedMode.Manga -> viewModel.mangaLazyStaggeredGridState
    }
    val controller = remember(currentImageFeedMode) {
        keyboardScrollerController(lazyStaggeredGridState) {
            lazyStaggeredGridState.layoutInfo.viewportSize.height.toFloat()
        }
    }

    KeyEventListener(controller)

    LaunchedEffect(currentImageFeedMode) {
        viewModel.switchImageFeedMode(currentImageFeedMode)
    }

    LaunchedEffect(lifecycleOwner, pagerState) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snapshotFlow { HomeImageFeedMode.entries[pagerState.currentPage] }.collectLatest { mode ->
                trackTab("Home", mode)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .fillMaxWidth(),
    ) {
        HomeFeedTabs(
            selectedIndex = pagerState.currentPage,
            onSelect = { index -> scope.launch { pagerState.animateScrollToPage(index) } },
        )

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            HomeImageFeedPage(
                mode = HomeImageFeedMode.entries[it],
                navigateToPictureScreen = navigateToPictureScreen,
                viewModel = viewModel,
            )
        }
    }
}

@Composable
private fun HomeImageFeedPage(
    mode: HomeImageFeedMode,
    navigateToPictureScreen: NavigateToHorizontalPictureScreen,
    viewModel: HomeViewModel,
) {
    val recommendImageList = when (mode) {
        HomeImageFeedMode.Illust -> viewModel.recommendImageList.collectAsLazyPagingItems()
        HomeImageFeedMode.Manga -> viewModel.recommendMangaList.collectAsLazyPagingItems()
    }
    val lazyStaggeredGridState = when (mode) {
        HomeImageFeedMode.Illust -> viewModel.lazyStaggeredGridState
        HomeImageFeedMode.Manga -> viewModel.mangaLazyStaggeredGridState
    }
    val pullRefreshState = rememberPullToRefreshState()
    val isRefreshing = recommendImageList.loadState.refresh is LoadState.Loading

    LaunchedEffect(mode) {
        viewModel.sideEffect.collect { sideEffect ->
            when (sideEffect) {
                is HomeSideEffect.RefreshImage -> {
                    if (sideEffect.mode == mode) {
                        recommendImageList.refresh()
                    }
                }

                HomeSideEffect.RefreshNovel -> Unit
            }
        }
    }

    ContentPullToRefreshBox(
        hasContent = recommendImageList.itemCount > 0,
        isRefreshing = isRefreshing,
        onRefresh = recommendImageList::refresh,
        modifier = Modifier.fillMaxSize(),
        state = pullRefreshState,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .fillMaxWidth()
        ) {
            RecommendGrid(
                recommendImageList = recommendImageList,
                navToPictureScreen = navigateToPictureScreen,
                lazyStaggeredGridState = lazyStaggeredGridState,
                sharedElementGroup = "home:${mode.name}",
            )
            PagingContentState(
                loadStates = recommendImageList.loadState,
                itemCount = recommendImageList.itemCount,
                onRetry = recommendImageList::retry,
                modifier = Modifier.padding(
                    bottom = LocalMainNavigationBottomInset.current +
                            if (recommendImageList.itemCount > 0) 136.dp else 0.dp,
                ),
            )
            VerticalScrollbar(
                state = lazyStaggeredGridState,
                modifier = Modifier.align(Alignment.CenterEnd)
            )
        }
    }
}

@Composable
private fun NovelMode(
    navigateToNovelDetailScreen: (Long) -> Unit,
    navigateToNovelSeriesScreen: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = koinViewModel(),
) {
    val recommendNovelList = viewModel.recommendNovelList.collectAsLazyPagingItems()
    val lifecycleOwner = LocalLifecycleOwner.current
    val lazyListState = viewModel.lazyListState
    val pullRefreshState = rememberPullToRefreshState()
    val onRefresh = recommendNovelList::refresh
    val isRefreshing = recommendNovelList.loadState.refresh is LoadState.Loading
    val controller = remember {
        keyboardScrollerController(lazyListState) {
            lazyListState.layoutInfo.viewportSize.height.toFloat()
        }
    }

    KeyEventListener(controller)

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            logScreenView("Home")
        }
    }

    LaunchedEffect(Unit) {
        viewModel.sideEffect.collect { sideEffect ->
            when (sideEffect) {
                is HomeSideEffect.RefreshImage -> Unit
                HomeSideEffect.RefreshNovel -> recommendNovelList.refresh()
            }
        }
    }

    ContentPullToRefreshBox(
        hasContent = recommendNovelList.itemCount > 0,
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier,
        state = pullRefreshState,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = lazyListState,
            contentPadding = PaddingValues(
                horizontal = CardListSpacing.edgePadding(),
                vertical = 8.dp,
            ).withMainNavigationBottomInset(),
            verticalArrangement = CardListSpacing.itemArrangement(),
        ) {
            items(
                count = recommendNovelList.itemCount,
                key = recommendNovelList.itemIndexKey { index, item -> "${index}_${item.id}" }
            ) { index ->
                recommendNovelList[index]?.let { novel ->
                    NovelItem(
                        novel = novel,
                        onNovelClick = { novelId ->
                            navigateToNovelDetailScreen(novelId)
                        },
                        onSeriesClick = navigateToNovelSeriesScreen,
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
                recommendNovelList.itemCount > 0 &&
                recommendNovelList.loadState.refresh is LoadState.NotLoading &&
                recommendNovelList.loadState.append !is LoadState.NotLoading
            ) {
                item(key = "append_state") {
                    PagingAppendState(
                        loadStates = recommendNovelList.loadState,
                        itemCount = recommendNovelList.itemCount,
                        onRetry = recommendNovelList::retry,
                        modifier = Modifier.padding(bottom = 136.dp),
                    )
                }
            }
        }
        PagingContentState(
            loadStates = recommendNovelList.loadState,
            itemCount = recommendNovelList.itemCount,
            onRetry = recommendNovelList::retry,
            modifier = Modifier.padding(
                bottom = LocalMainNavigationBottomInset.current +
                        if (recommendNovelList.itemCount > 0) 136.dp else 0.dp,
            ),
        )
    }
}

@Composable
internal fun HomeTopBar(onRecommendedUsers: () -> Unit, onRefresh: () -> Unit) {
    TopAppBar(
        title = { Text(text = stringResource(RStrings.app_name)) },
        actions = {
            IconButton(onClick = onRecommendedUsers, shapes = IconButtonDefaults.shapes()) {
                Icon(
                    Icons.Rounded.PersonSearch,
                    contentDescription = stringResource(RStrings.community_recommended_users)
                )
            }
            IconButton(onClick = onRefresh, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Refresh, contentDescription = null)
            }
        },
    )
}

@Composable
internal fun HomeFeedTabs(selectedIndex: Int, onSelect: (Int) -> Unit) {
    val tabs: @Composable () -> Unit = {
        HomeImageFeedMode.entries.forEachIndexed { index, mode ->
            Tab(
                selected = selectedIndex == index,
                onClick = { onSelect(index) },
                text = {
                    Text(
                        stringResource(
                            when (mode) {
                                HomeImageFeedMode.Illust -> RStrings.illustrations
                                HomeImageFeedMode.Manga -> RStrings.manga
                            }
                        )
                    )
                },
            )
        }
    }
    if (currentPaneLayoutInfo().sizeClass.isWidthAtLeastMedium) {
        MainPageScrollableTabRow(selectedIndex = selectedIndex, tabs = tabs)
    } else {
        PrimaryTabRow(selectedTabIndex = selectedIndex, modifier = Modifier.fillMaxWidth(), tabs = tabs)
    }
}
