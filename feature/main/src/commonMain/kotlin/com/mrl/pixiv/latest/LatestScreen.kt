package com.mrl.pixiv.latest

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.mrl.pixiv.MainPageFloatingActions
import com.mrl.pixiv.MainPageScrollableTabRow
import com.mrl.pixiv.common.analytics.trackTab
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.effectiveBottomBaseline
import com.mrl.pixiv.common.compose.layout.fabContentBottomPadding
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastMedium
import com.mrl.pixiv.common.compose.layout.pageContentWindowInsets
import com.mrl.pixiv.common.compose.ui.BackToTopButton
import com.mrl.pixiv.common.compose.ui.illust.IllustBatchSelectionHost
import com.mrl.pixiv.common.data.AppViewMode
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.SettingRepository.collectAsStateWithLifecycle
import com.mrl.pixiv.common.repository.requireUserInfoFlow
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.collection
import com.mrl.pixiv.strings.latest_tab_following
import com.mrl.pixiv.strings.latest_tab_trend
import com.mrl.pixiv.strings.new_artworks
import com.mrl.pixiv.strings.novel_new
import com.mrl.pixiv.strings.novel_watchlist
import com.mrl.pixiv.strings.reading_manga_watchlist
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun LatestScreen(
    modifier: Modifier = Modifier,
    viewModel: LatestViewModel = koinViewModel(),
) {
    val userInfo by requireUserInfoFlow.collectAsStateWithLifecycle()
    val navigationManager = currentNavigationManager()
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val paneSizeClass = currentPaneLayoutInfo().sizeClass
    val refreshFlow = remember { MutableSharedFlow<LatestPage>() }
    val isWidthAtLeastMedium = paneSizeClass.isWidthAtLeastMedium
    val appViewMode by SettingRepository.userPreferenceFlow.collectAsStateWithLifecycle { appViewMode }
    val trendingFilter by viewModel.trendingFilter.collectAsStateWithLifecycle()
    val pages = remember(appViewMode) { LatestPage.pagesFor(appViewMode) }
    val pagerState = viewModel.pagerStateFor(appViewMode)
    val page = pages[pagerState.currentPage.coerceIn(pages.indices)]
    val settledPage = pages[pagerState.settledPage.coerceIn(pages.indices)]
    val scrollState = when (page) {
        LatestPage.Trend -> when (appViewMode) {
            AppViewMode.ILLUST -> viewModel.trendingLazyGirdState
            AppViewMode.NOVEL -> viewModel.trendingNovelGridState
        }

        LatestPage.Collection -> when (appViewMode) {
            AppViewMode.ILLUST -> viewModel.collectionLazyGirdState
            AppViewMode.NOVEL -> viewModel.collectionNovelGridState
        }

        LatestPage.Following -> when (appViewMode) {
            AppViewMode.ILLUST -> if (isWidthAtLeastMedium) {
                viewModel.followingLazyGirdState
            } else {
                viewModel.followingLazyListState
            }

            AppViewMode.NOVEL -> if (isWidthAtLeastMedium) {
                viewModel.followingLazyGirdState
            } else {
                viewModel.followingLazyListState
            }
        }

        LatestPage.NovelNew -> viewModel.newNovelGridState
        LatestPage.NovelWatchlist -> viewModel.watchlistNovelGridState
        LatestPage.MangaWatchlist -> viewModel.watchlistMangaGridState
    }

    LaunchedEffect(lifecycleOwner, pagerState, pages) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snapshotFlow { pages[pagerState.currentPage.coerceIn(pages.indices)] }
                .collectLatest { visiblePage ->
                    trackTab("Latest", visiblePage)
                }
        }
    }

    IllustBatchSelectionHost(
        scopeKey = listOf(navigationManager.currentMainPage, appViewMode, settledPage, trendingFilter, userInfo.user.id),
        modifier = modifier,
    ) { batchController, selectionActive, toolbarOverlayHeight, _ ->
        LatestScreenContent(
            appViewMode = appViewMode,
            selectedIndex = pagerState.currentPage,
            onSelectPage = { index -> scope.launch { pagerState.animateScrollToPage(index) } },
            onModeChange = viewModel::switchViewMode,
            canScrollBackward = scrollState.canScrollBackward,
            onBackToTop = {
                when (scrollState) {
                    is LazyListState -> scrollState.scrollToItem(0)
                    is LazyGridState -> scrollState.scrollToItem(0)
                    is LazyStaggeredGridState -> scrollState.scrollToItem(0)
                }
            },
            onRefresh = { scope.launch { refreshFlow.emit(page) } },
            showFloatingActions = !selectionActive,
            toolbarOverlayHeight = toolbarOverlayHeight,
        ) { bottomContentPadding ->
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f)
            ) { index ->
                val itemPage = pages[index]
                when (itemPage) {
                    LatestPage.Trend -> {
                        TrendingPage(
                            refreshFlow = refreshFlow,
                            bottomContentPadding = bottomContentPadding,
                            batchController = batchController,
                            isBatchActive = settledPage == LatestPage.Trend && appViewMode == AppViewMode.ILLUST,
                        )
                    }

                    LatestPage.Collection -> {
                        CollectionPage(
                            uid = userInfo.user.id,
                            refreshFlow = refreshFlow,
                            bottomContentPadding = bottomContentPadding,
                            batchController = batchController,
                            isBatchActive = settledPage == LatestPage.Collection && appViewMode == AppViewMode.ILLUST,
                        )
                    }

                    LatestPage.Following -> {
                        // 关注画师页含用户 3 图预览卡，明确不提供多选控制器。
                        FollowingPage(
                            uid = userInfo.user.id,
                            refreshFlow = refreshFlow,
                            bottomContentPadding = bottomContentPadding,
                        )
                    }

                    LatestPage.NovelNew -> {
                        NewNovelPage(refreshFlow = refreshFlow, bottomContentPadding = bottomContentPadding)
                    }

                    LatestPage.NovelWatchlist -> {
                        NovelWatchlistPage(refreshFlow = refreshFlow, bottomContentPadding = bottomContentPadding)
                    }

                    LatestPage.MangaWatchlist -> {
                        MangaWatchlistPage(refreshFlow = refreshFlow, bottomContentPadding = bottomContentPadding)
                    }
                }
            }
        }
    }
}

@Composable
internal fun LatestScreenContent(
    appViewMode: AppViewMode,
    selectedIndex: Int,
    onSelectPage: (Int) -> Unit,
    onModeChange: (AppViewMode) -> Unit,
    canScrollBackward: Boolean,
    onBackToTop: suspend () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    showFloatingActions: Boolean = true,
    toolbarOverlayHeight: Dp = 0.dp,
    content: @Composable ColumnScope.(bottomContentPadding: Dp) -> Unit,
) {
    val baseline = effectiveBottomBaseline()
    val bottomContentPadding = if (showFloatingActions) {
        baseline.fabContentBottomPadding(fabCount = 2)
    } else {
        baseline.fabContentBottomPadding(fabCount = 0, overlayHeight = toolbarOverlayHeight)
    }
    // 框架调整时同步 feature/setting/.../appearance/MainPageSkeletons.kt 中的 LatestSkeleton。
    Scaffold(
        modifier = modifier,
        topBar = { TopAppBar(title = { Text(stringResource(RStrings.new_artworks)) }) },
        floatingActionButton = {
            if (showFloatingActions) {
                MainPageFloatingActions(currentMode = appViewMode, onModeChange = onModeChange) {
                    BackToTopButton(
                        visibility = canScrollBackward,
                        onBackToTop = onBackToTop,
                        onRefresh = onRefresh,
                    )
                }
            }
        },
        contentWindowInsets = pageContentWindowInsets(),
    ) { padding ->
        Column(modifier = Modifier.padding(padding)) {
            key(appViewMode) {
                LatestTabs(
                    pages = LatestPage.pagesFor(appViewMode),
                    selectedIndex = selectedIndex,
                    onSelect = onSelectPage,
                )
            }
            content(bottomContentPadding)
        }
    }
}

@Composable
internal fun LatestTabs(pages: List<LatestPage>, selectedIndex: Int, onSelect: (Int) -> Unit) {
    MainPageScrollableTabRow(selectedIndex = selectedIndex) {
        pages.forEachIndexed { index, page ->
            Tab(
                selected = selectedIndex == index,
                onClick = { onSelect(index) },
                text = {
                    Text(
                        text = stringResource(
                            when (page) {
                                LatestPage.Trend -> RStrings.latest_tab_trend
                                LatestPage.Collection -> RStrings.collection
                                LatestPage.Following -> RStrings.latest_tab_following
                                LatestPage.NovelNew -> RStrings.novel_new
                                LatestPage.NovelWatchlist -> RStrings.novel_watchlist
                                LatestPage.MangaWatchlist -> RStrings.reading_manga_watchlist
                            }
                        ),
                        maxLines = 1,
                        softWrap = false,
                    )
                },
            )
        }
    }
}
