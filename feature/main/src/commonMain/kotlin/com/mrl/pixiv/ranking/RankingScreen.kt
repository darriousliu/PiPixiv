package com.mrl.pixiv.ranking

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EditCalendar
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import com.mrl.pixiv.MainPageFloatingActions
import com.mrl.pixiv.MainPageScrollableTabRow
import com.mrl.pixiv.common.analytics.trackTab
import com.mrl.pixiv.common.compose.CardListSpacing
import com.mrl.pixiv.common.compose.RecommendGridDefaults
import com.mrl.pixiv.common.compose.layout.AdaptiveVerticalStaggeredGrid
import com.mrl.pixiv.common.compose.layout.effectiveBottomBaseline
import com.mrl.pixiv.common.compose.layout.fabContentBottomPadding
import com.mrl.pixiv.common.compose.layout.pageContentWindowInsets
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
import com.mrl.pixiv.common.data.AppViewMode
import com.mrl.pixiv.common.kts.HSpacer
import com.mrl.pixiv.common.kts.itemIndexKey
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.SettingRepository.collectAsStateWithLifecycle
import com.mrl.pixiv.common.repository.requireUserPreferenceFlow
import com.mrl.pixiv.common.repository.viewmodel.bookmark.BookmarkState
import com.mrl.pixiv.common.router.NavigateToHorizontalPictureScreen
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.viewmodel.asState
import com.mrl.pixiv.strings.cancel
import com.mrl.pixiv.strings.confirm
import com.mrl.pixiv.strings.r18
import com.mrl.pixiv.strings.ranking
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

@Composable
fun RankingScreen(
    modifier: Modifier = Modifier,
    viewModel: RankingViewModel = koinViewModel(),
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val state = viewModel.asState()
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val appViewMode by SettingRepository.userPreferenceFlow.collectAsStateWithLifecycle { appViewMode }
    val availableModes = state.availableModes(appViewMode)

    var showDatePicker by rememberSaveable { mutableStateOf(false) }

    if (showDatePicker) {
        val selectableDates = remember {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    return utcTimeMillis <= Clock.System.now().minus(1.days).toEpochMilliseconds()
                }

                override fun isSelectableYear(year: Int): Boolean {
                    return year <= Clock.System.now()
                        .toLocalDateTime(TimeZone.currentSystemDefault()).year
                }
            }
        }
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = when (appViewMode) {
                AppViewMode.ILLUST -> viewModel.getIllustRankingDate(state.currentMode)
                AppViewMode.NOVEL -> viewModel.getNovelRankingDate(state.currentMode)
            }?.atTime(0, 0)?.toInstant(TimeZone.UTC)?.toEpochMilliseconds(),
            selectableDates = selectableDates
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            val date = Instant.fromEpochMilliseconds(millis)
                                .toLocalDateTime(TimeZone.UTC)
                                .date
                            viewModel.changeDate(date, appViewMode)
                        }
                        showDatePicker = false
                    },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(text = stringResource(RStrings.confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDatePicker = false },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(text = stringResource(RStrings.cancel))
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    val pagerState = key(availableModes) {
        rememberPagerState(
            initialPage = 0,
            pageCount = { availableModes.size }
        )
    }

    SyncRankingPagerWithMode(
        pagerState = pagerState,
        availableModes = availableModes,
        currentMode = state.currentMode,
        onSelectMode = viewModel::selectMode,
    )

    LaunchedEffect(lifecycleOwner, pagerState, availableModes) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snapshotFlow { availableModes.getOrNull(pagerState.currentPage) }.collectLatest { mode ->
                if (mode != null) {
                    trackTab("Ranking", mode)
                }
            }
        }
    }

    val r18Enabled by requireUserPreferenceFlow.collectAsStateWithLifecycle { isR18Enabled }
    LaunchedEffect(Unit) {
        requireUserPreferenceFlow.map { it.isR18Enabled }.distinctUntilChanged().collect { enabled ->
            if (!enabled && state.showR18) viewModel.toggleR18()
        }
    }
    val settledMode = availableModes.getOrNull(pagerState.settledPage)
    val activeRankingDate = settledMode?.let { mode ->
        when (appViewMode) {
            AppViewMode.ILLUST -> viewModel.getIllustRankingDate(mode)
            AppViewMode.NOVEL -> viewModel.getNovelRankingDate(mode)
        }
    }

    IllustBatchSelectionHost(
        scopeKey = listOf(navigationManager.currentMainPage, appViewMode, state.showR18, settledMode, activeRankingDate),
        modifier = modifier,
    ) { batchController, selectionActive, toolbarOverlayHeight, _ ->
        RankingScaffold(
            appViewMode = appViewMode,
            r18Enabled = r18Enabled,
            showR18 = state.showR18,
            availableModes = availableModes,
            selectedIndex = pagerState.currentPage,
            onSelectTab = { index -> scope.launch { pagerState.scrollToPage(index) } },
            onToggleR18 = viewModel::toggleR18,
            onSelectDate = { showDatePicker = true },
            onModeChange = viewModel::switchViewMode,
            backToTop = {
                val mode = availableModes.getOrNull(pagerState.currentPage)
                if (mode != null) {
                    BackToTopButton(
                        visibility = when (appViewMode) {
                            AppViewMode.ILLUST -> viewModel.getLazyStaggeredGridState(mode).canScrollBackward
                            AppViewMode.NOVEL -> viewModel.getNovelGridState(mode).canScrollBackward
                        },
                        onBackToTop = {
                            when (appViewMode) {
                                AppViewMode.ILLUST -> viewModel.getLazyStaggeredGridState(mode).scrollToItem(0)
                                AppViewMode.NOVEL -> viewModel.getNovelGridState(mode).scrollToItem(0)
                            }
                        },
                        onRefresh = { viewModel.refresh(mode) },
                    )
                }
            },
            showFloatingActions = !selectionActive,
        ) { paddingValues ->
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .padding(paddingValues)
                    .fillMaxSize()
            ) { page ->
                val mode = availableModes.getOrNull(page) ?: return@HorizontalPager

                when (appViewMode) {
                    AppViewMode.ILLUST -> {
                        IllustMode(
                            mode = mode,
                            navigateToPictureScreen = navigationManager::navigateToPictureScreen,
                            batchController = batchController,
                            isBatchActive = mode == settledMode,
                            selectionActive = selectionActive,
                            toolbarOverlayHeight = toolbarOverlayHeight,
                            viewModel = viewModel,
                        )
                    }

                    AppViewMode.NOVEL -> {
                        NovelMode(
                            mode = mode,
                            navigateToNovelDetailScreen = navigationManager::navigateToNovelDetailScreen,
                            navigateToNovelSeriesScreen = navigationManager::navigateToNovelSeriesScreen,
                            viewModel = viewModel,
                        )
                    }
                }
            }
        }
    }
}

/** 让分页位置与 ViewModel 当前的榜单模式双向同步。 */
@Composable
internal fun SyncRankingPagerWithMode(
    pagerState: PagerState,
    availableModes: List<RankingMode>,
    currentMode: RankingMode,
    onSelectMode: (RankingMode) -> Unit,
) {
    // 分页收集器会长期运行，必须读取最新模式。若沿用进入页面时的旧值，
    // 切回首个榜单时会被误判为未变化而跳过更新，返回页面后又被切回 ViewModel 里的旧榜单。
    val latestMode by rememberUpdatedState(currentMode)
    val latestOnSelectMode by rememberUpdatedState(onSelectMode)

    LaunchedEffect(currentMode, availableModes) {
        val index = availableModes.indexOf(currentMode)
        if (index >= 0 && pagerState.currentPage != index) {
            pagerState.scrollToPage(index)
        }
    }

    LaunchedEffect(pagerState, availableModes) {
        snapshotFlow { pagerState.currentPage }.collectLatest { page ->
            val mode = availableModes.getOrNull(page) ?: return@collectLatest
            if (latestMode != mode) {
                latestOnSelectMode(mode)
            }
        }
    }
}

@Composable
internal fun RankingScaffold(
    appViewMode: AppViewMode,
    r18Enabled: Boolean,
    showR18: Boolean,
    availableModes: List<RankingMode>,
    selectedIndex: Int,
    onSelectTab: (Int) -> Unit,
    onToggleR18: () -> Unit,
    onSelectDate: () -> Unit,
    onModeChange: (AppViewMode) -> Unit,
    backToTop: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    showFloatingActions: Boolean = true,
    content: @Composable (PaddingValues) -> Unit,
) {
    // 框架调整时同步 feature/setting/.../appearance/MainPageSkeletons.kt 中的 RankingSkeleton。
    Scaffold(
        modifier = modifier,
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(text = stringResource(RStrings.ranking)) },
                    actions = {
                        if (r18Enabled) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(text = stringResource(RStrings.r18))
                                5.HSpacer
                                Switch(checked = showR18, onCheckedChange = { onToggleR18() })
                                8.HSpacer
                            }
                        }
                        IconButton(onClick = onSelectDate, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Rounded.EditCalendar, contentDescription = null)
                        }
                    },
                )
                MainPageScrollableTabRow(
                    selectedIndex = selectedIndex.coerceAtMost(availableModes.lastIndex.coerceAtLeast(0)),
                ) {
                    availableModes.forEachIndexed { index, mode ->
                        Tab(
                            selected = selectedIndex == index,
                            onClick = { onSelectTab(index) },
                            text = { Text(text = stringResource(mode.title)) },
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (showFloatingActions) {
                MainPageFloatingActions(
                    currentMode = appViewMode,
                    onModeChange = onModeChange,
                    backToTop = backToTop,
                )
            }
        },
        contentWindowInsets = pageContentWindowInsets(),
        content = content,
    )
}

@Composable
private fun IllustMode(
    mode: RankingMode,
    navigateToPictureScreen: NavigateToHorizontalPictureScreen,
    batchController: IllustBatchSelectionController,
    isBatchActive: Boolean,
    selectionActive: Boolean,
    toolbarOverlayHeight: Dp,
    modifier: Modifier = Modifier,
    viewModel: RankingViewModel = koinViewModel(),
) {
    val lazyStaggeredGridState = viewModel.getLazyStaggeredGridState(mode)
    val rankingList = viewModel.getIllustRankingFlow(mode).collectAsLazyPagingItems()
    val pullRefreshState = rememberPullToRefreshState()
    val onRefresh: () -> Unit = {
        if (isBatchActive) batchController.exit()
        rankingList.refresh()
    }
    val isRefreshing = rankingList.loadState.refresh is LoadState.Loading
    val controller = remember {
        keyboardScrollerController(lazyStaggeredGridState) {
            lazyStaggeredGridState.layoutInfo.viewportSize.height.toFloat()
        }
    }

    KeyEventListener(controller)

    RegisterIllustBatchItems(
        controller = batchController,
        token = "ranking:${mode.value}",
        active = isBatchActive,
    ) {
        rankingList.itemSnapshotList.items
    }

    val latestBatchActive by rememberUpdatedState(isBatchActive)
    LaunchedEffect(mode) {
        viewModel.sideEffect.collect { sideEffect ->
            when (sideEffect) {
                is RankingSideEffect.Refresh -> {
                    if (sideEffect.mode == mode) {
                        if (latestBatchActive) batchController.exit()
                        rankingList.refresh()
                    }
                }
            }
        }
    }

    val baseline = effectiveBottomBaseline()
    val bottomContentPadding = if (selectionActive) {
        baseline.fabContentBottomPadding(fabCount = 0, overlayHeight = toolbarOverlayHeight)
    } else {
        baseline.fabContentBottomPadding(fabCount = 2)
    }
    ContentPullToRefreshBox(
        scrollableState = lazyStaggeredGridState,
        hasContent = rankingList.itemCount > 0,
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize(),
        state = pullRefreshState,
    ) {
        val layoutParams = RecommendGridDefaults.coverLayoutParameters()
        ProvideIllustBatchSelection(if (isBatchActive) batchController else null) {
            AdaptiveVerticalStaggeredGrid(
                state = lazyStaggeredGridState,
                contentPadding = PaddingValues(
                    start = layoutParams.edgePadding,
                    top = 12.dp,
                    end = layoutParams.edgePadding,
                    bottom = bottomContentPadding,
                ),
                columns = layoutParams.gridCells,
                verticalItemSpacing = layoutParams.verticalArrangement.spacing,
                horizontalArrangement = layoutParams.horizontalArrangement,
                modifier = Modifier.fillMaxSize()
            ) {
                illustGrid(
                    illusts = rankingList,
                    navToPictureScreen = navigateToPictureScreen,
                    sharedElementGroup = "ranking:${mode.value}",
                    showRank = true,
                )

                if (
                    rankingList.itemCount > 0 &&
                    rankingList.loadState.refresh is LoadState.NotLoading &&
                    rankingList.loadState.append !is LoadState.NotLoading
                ) {
                    item(key = "append_state", span = StaggeredGridItemSpan.FullLine) {
                        PagingAppendState(
                            loadStates = rankingList.loadState,
                            itemCount = rankingList.itemCount,
                            onRetry = rankingList::retry,
                        )
                    }
                }
            }
        }
        PagingContentState(
            loadStates = rankingList.loadState,
            itemCount = rankingList.itemCount,
            onRetry = rankingList::retry,
            modifier = Modifier.padding(
                bottom = if (rankingList.itemCount > 0) bottomContentPadding else baseline,
            ),
        )
        VerticalScrollbar(
            state = lazyStaggeredGridState,
            modifier = Modifier.align(Alignment.CenterEnd)
        )
    }
}

@Composable
private fun NovelMode(
    mode: RankingMode,
    navigateToNovelDetailScreen: (Long) -> Unit,
    navigateToNovelSeriesScreen: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: RankingViewModel = koinViewModel(),
) {
    val novelGridState = viewModel.getNovelGridState(mode)
    val rankingList = viewModel.getNovelRankingFlow(mode).collectAsLazyPagingItems()
    val pullRefreshState = rememberPullToRefreshState()
    val onRefresh = rankingList::refresh
    val isRefreshing = rankingList.loadState.refresh is LoadState.Loading
    val controller = remember(novelGridState) {
        keyboardScrollerController(novelGridState) {
            novelGridState.layoutInfo.viewportSize.height.toFloat()
        }
    }

    KeyEventListener(controller)

    LaunchedEffect(mode) {
        viewModel.sideEffect.collect { sideEffect ->
            when (sideEffect) {
                is RankingSideEffect.Refresh -> {
                    if (sideEffect.mode == mode) {
                        rankingList.refresh()
                    }
                }
            }
        }
    }

    val baseline = effectiveBottomBaseline()
    val bottomContentPadding = baseline.fabContentBottomPadding(fabCount = 2)
    ContentPullToRefreshBox(
        scrollableState = novelGridState,
        hasContent = rankingList.itemCount > 0,
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize(),
        state = pullRefreshState,
    ) {
        val edgePadding = CardListSpacing.edgePadding()
        NovelGrid(
            modifier = Modifier.fillMaxSize(),
            state = novelGridState,
            contentPadding = PaddingValues(
                start = edgePadding,
                top = 8.dp,
                end = edgePadding,
                bottom = bottomContentPadding,
            ),
        ) {
            items(
                count = rankingList.itemCount,
                key = rankingList.itemIndexKey { index, item -> "${index}_${item.id}" }
            ) { index ->
                rankingList[index]?.let { novel ->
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
                rankingList.itemCount > 0 &&
                rankingList.loadState.refresh is LoadState.NotLoading &&
                rankingList.loadState.append !is LoadState.NotLoading
            ) {
                item(key = "append_state", span = { GridItemSpan(maxLineSpan) }) {
                    PagingAppendState(
                        loadStates = rankingList.loadState,
                        itemCount = rankingList.itemCount,
                        onRetry = rankingList::retry,
                    )
                }
            }
        }
        PagingContentState(
            loadStates = rankingList.loadState,
            itemCount = rankingList.itemCount,
            onRetry = rankingList::retry,
            modifier = Modifier.padding(
                bottom = if (rankingList.itemCount > 0) bottomContentPadding else baseline,
            ),
        )
        VerticalScrollbar(
            state = novelGridState,
            modifier = Modifier.align(Alignment.CenterEnd)
        )
    }
}
