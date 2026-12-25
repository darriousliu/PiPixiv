package com.mrl.pixiv.history

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.HistoryToggleOff
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.CombinedLoadStates
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.mrl.pixiv.common.compose.CardListSpacing
import com.mrl.pixiv.common.compose.IllustGridDefaults
import com.mrl.pixiv.common.compose.IllustGridSpacing
import com.mrl.pixiv.common.compose.layout.PageFabBottomSpacing
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.effectiveBottomBaseline
import com.mrl.pixiv.common.compose.layout.fabContentBottomPadding
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastMedium
import com.mrl.pixiv.common.compose.layout.pageContentWindowInsets
import com.mrl.pixiv.common.compose.layout.pageViewportPadding
import com.mrl.pixiv.common.compose.listener.KeyEventListener
import com.mrl.pixiv.common.compose.listener.keyboardScrollerController
import com.mrl.pixiv.common.compose.ui.BackToTopButton
import com.mrl.pixiv.common.compose.ui.ContentEmptyState
import com.mrl.pixiv.common.compose.ui.ContentPullToRefreshBox
import com.mrl.pixiv.common.compose.ui.PageFloatingActions
import com.mrl.pixiv.common.compose.ui.PagingAppendState
import com.mrl.pixiv.common.compose.ui.PagingContentState
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.compose.ui.ViewModeToggleButton
import com.mrl.pixiv.common.compose.ui.illust.IllustBatchActionToolbar
import com.mrl.pixiv.common.compose.ui.illust.IllustBatchSelectionController
import com.mrl.pixiv.common.compose.ui.illust.IllustBatchSelectionHost
import com.mrl.pixiv.common.compose.ui.illust.ProvideIllustBatchSelection
import com.mrl.pixiv.common.compose.ui.illust.RegisterIllustBatchItems
import com.mrl.pixiv.common.compose.ui.illust.illustGrid
import com.mrl.pixiv.common.compose.ui.novel.NovelGrid
import com.mrl.pixiv.common.compose.ui.novel.NovelItem
import com.mrl.pixiv.common.data.AppViewMode
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.Novel
import com.mrl.pixiv.common.kts.itemIndexKey
import com.mrl.pixiv.common.repository.SettingRepository.collectAsStateWithLifecycle
import com.mrl.pixiv.common.repository.viewmodel.bookmark.BookmarkState
import com.mrl.pixiv.common.router.Destination
import com.mrl.pixiv.common.router.NavigateToHorizontalPictureScreen
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.viewmodel.asState
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.clear
import com.mrl.pixiv.strings.cloud_history
import com.mrl.pixiv.strings.enable_history_now
import com.mrl.pixiv.strings.history_disabled_empty_desc
import com.mrl.pixiv.strings.history_disabled_empty_title
import com.mrl.pixiv.strings.history_setting
import com.mrl.pixiv.strings.local_history
import com.mrl.pixiv.strings.no_history_records
import com.mrl.pixiv.strings.search_by_title_author
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

internal const val HISTORY_SETTINGS_BUTTON_TAG = "history_settings_button"

internal enum class HistorySource {
    Local,
    Cloud,
}

// Holds the active page's paging items rather than a `::refresh` reference: HotSwan's interpreter
// writes an interpreted callable reference into this field without proxying it, which throws.
private class ActivePagingHolder {
    var items: LazyPagingItems<*>? = null
}

@Composable
fun HistoryScreen(
    modifier: Modifier = Modifier,
    viewModel: HistoryViewModel = koinViewModel(),
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val state = viewModel.asState()
    val isPremium by viewModel.isPremiumFlow.collectAsStateWithLifecycle()
    val historySettings by viewModel.userPreferenceFlow.collectAsStateWithLifecycle { historySettings }
    val historyEnabled = historySettings.enabled
    val cloudHistoryEnabled = historySettings.cloudEnabled
    val localIllustCount by viewModel.localIllustCount.collectAsStateWithLifecycle(0)
    val localNovelCount by viewModel.localNovelCount.collectAsStateWithLifecycle(0)
    val searchState = rememberTextFieldState(state.currentSearch)
    val scope = rememberCoroutineScope()
    val activePaging = remember { ActivePagingHolder() }
    val sources = remember(isPremium, historyEnabled, cloudHistoryEnabled) {
        if (isPremium && historyEnabled && cloudHistoryEnabled) {
            listOf(HistorySource.Local, HistorySource.Cloud)
        } else {
            listOf(HistorySource.Local)
        }
    }
    val pagerState = rememberPagerState { sources.size }
    val selectedTabIndex = pagerState.currentPage.coerceIn(0, sources.lastIndex)
    val settledTabIndex = pagerState.settledPage.coerceIn(0, sources.lastIndex)
    val activeSource = sources.getOrElse(selectedTabIndex) { sources.last() }
    val settledSource = sources.getOrElse(settledTabIndex) { sources.last() }

    LaunchedEffect(sources.size) {
        if (pagerState.currentPage >= sources.size) {
            pagerState.scrollToPage(sources.lastIndex.coerceAtLeast(0))
        }
    }
    // 输入框文本变化时同步搜索词；仅移动光标不会触发。
    LaunchedEffect(searchState) {
        snapshotFlow { searchState.text.toString() }
            .collect { viewModel.dispatch(HistoryAction.UpdateSearch(it)) }
    }

    IllustBatchSelectionHost(
        scopeKey = Triple(settledSource, state.mode, state.currentSearch),
        modifier = modifier,
        showOverlayToolbar = false,
    ) { batchController, selectionActive, _, onRequestDownload ->
        HistoryLayout(
            topBar = {
                Column {
                    HistoryAppBar(
                        searchState = searchState,
                        onSettings = navigationManager::navigateToHistorySettingScreen,
                        isSettingsActive = currentPaneLayoutInfo().activeDetailRoot == Destination.HistorySetting,
                        onBack = {
                            if (selectionActive) {
                                batchController.exit()
                            } else {
                                navigationManager.popBackStack()
                            }
                        },
                    )
                    HistorySourceTabs(
                        sources = sources,
                        selectedIndex = selectedTabIndex,
                        onSelect = { index -> scope.launch { pagerState.animateScrollToPage(index) } },
                    )
                }
            },
            floatingActionButton = {
                val canScrollBackward = when (activeSource) {
                    HistorySource.Local -> when (state.mode) {
                        AppViewMode.ILLUST -> viewModel.localIllustGridState.canScrollBackward
                        AppViewMode.NOVEL -> viewModel.localNovelGridState.canScrollBackward
                    }

                    HistorySource.Cloud -> historyEnabled && when (state.mode) {
                        AppViewMode.ILLUST -> viewModel.cloudIllustGridState.canScrollBackward
                        AppViewMode.NOVEL -> viewModel.cloudNovelGridState.canScrollBackward
                    }
                }
                PageFloatingActions {
                    BackToTopButton(
                        visibility = canScrollBackward,
                        onBackToTop = {
                            when (activeSource) {
                                HistorySource.Local -> when (state.mode) {
                                    AppViewMode.ILLUST -> viewModel.localIllustGridState.scrollToItem(0)
                                    AppViewMode.NOVEL -> viewModel.localNovelGridState.scrollToItem(0)
                                }

                                HistorySource.Cloud -> if (historyEnabled) {
                                    when (state.mode) {
                                        AppViewMode.ILLUST -> viewModel.cloudIllustGridState.scrollToItem(0)
                                        AppViewMode.NOVEL -> viewModel.cloudNovelGridState.scrollToItem(0)
                                    }
                                }
                            }
                        },
                        onRefresh = { activePaging.items?.refresh() },
                    )
                    ViewModeToggleButton(
                        currentMode = state.mode,
                        onModeChange = { viewModel.dispatch(HistoryAction.UpdateMode(it)) },
                    )
                }
            },
            showBatchToolbar = selectionActive,
            batchToolbar = {
                IllustBatchActionToolbar(
                    controller = batchController,
                    onRequestDownload = onRequestDownload,
                )
            },
        ) { bottomContentPadding ->
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                beyondViewportPageCount = sources.lastIndex.coerceAtLeast(0),
            ) { page ->
                val isActivePage = page == selectedTabIndex
                val isBatchActive = page == settledTabIndex && state.mode == AppViewMode.ILLUST
                when (sources.getOrElse(page) { sources.last() }) {
                    HistorySource.Local -> {
                        when (state.mode) {
                            AppViewMode.ILLUST -> {
                                val illusts = viewModel.localIllusts.collectAsLazyPagingItems()
                                if (isActivePage) {
                                    SideEffect { activePaging.items = illusts }
                                }
                                IllustHistoryPage(
                                    illusts = illusts,
                                    lazyGridState = viewModel.localIllustGridState,
                                    bottomContentPadding = bottomContentPadding,
                                    isActive = isActivePage,
                                    showDisabledShortcut = !historyEnabled && localIllustCount == 0,
                                    onOpenHistorySettings = navigationManager::navigateToHistorySettingScreen,
                                    navToPictureScreen = navigationManager::navigateToPictureScreen,
                                    source = HistorySource.Local,
                                    batchController = batchController,
                                    isBatchActive = isBatchActive,
                                )
                            }

                            AppViewMode.NOVEL -> {
                                val novels = viewModel.localNovels.collectAsLazyPagingItems()
                                if (isActivePage) {
                                    SideEffect { activePaging.items = novels }
                                }
                                NovelHistoryPage(
                                    novels = novels,
                                    lazyGridState = viewModel.localNovelGridState,
                                    bottomContentPadding = bottomContentPadding,
                                    isActive = isActivePage,
                                    showDisabledShortcut = !historyEnabled && localNovelCount == 0,
                                    onOpenHistorySettings = navigationManager::navigateToHistorySettingScreen,
                                    navToNovelDetailScreen = navigationManager::navigateToNovelDetailScreen,
                                    navToNovelSeriesScreen = navigationManager::navigateToNovelSeriesScreen,
                                    source = HistorySource.Local,
                                )
                            }
                        }
                    }

                    HistorySource.Cloud -> {
                        if (!historyEnabled) {
                            if (isActivePage) {
                                SideEffect { activePaging.items = null }
                            }
                            DisabledHistoryShortcut(
                                onOpenHistorySettings = navigationManager::navigateToHistorySettingScreen,
                            )
                        } else {
                            when (state.mode) {
                                AppViewMode.ILLUST -> {
                                    val illusts = viewModel.cloudIllusts.collectAsLazyPagingItems()
                                    if (isActivePage) {
                                        SideEffect { activePaging.items = illusts }
                                    }
                                    IllustHistoryPage(
                                        illusts = illusts,
                                        lazyGridState = viewModel.cloudIllustGridState,
                                        bottomContentPadding = bottomContentPadding,
                                        isActive = isActivePage,
                                        showDisabledShortcut = false,
                                        onOpenHistorySettings = navigationManager::navigateToHistorySettingScreen,
                                        navToPictureScreen = navigationManager::navigateToPictureScreen,
                                        source = HistorySource.Cloud,
                                        batchController = batchController,
                                        isBatchActive = isBatchActive,
                                    )
                                }

                                AppViewMode.NOVEL -> {
                                    val novels = viewModel.cloudNovels.collectAsLazyPagingItems()
                                    if (isActivePage) {
                                        SideEffect { activePaging.items = novels }
                                    }
                                    NovelHistoryPage(
                                        novels = novels,
                                        lazyGridState = viewModel.cloudNovelGridState,
                                        bottomContentPadding = bottomContentPadding,
                                        isActive = isActivePage,
                                        showDisabledShortcut = false,
                                        onOpenHistorySettings = navigationManager::navigateToHistorySettingScreen,
                                        navToNovelDetailScreen = navigationManager::navigateToNovelDetailScreen,
                                        navToNovelSeriesScreen = navigationManager::navigateToNovelSeriesScreen,
                                        source = HistorySource.Cloud,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun HistoryLayout(
    topBar: @Composable () -> Unit,
    floatingActionButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    showBatchToolbar: Boolean = false,
    batchToolbar: (@Composable () -> Unit)? = null,
    content: @Composable (bottomContentPadding: Dp) -> Unit,
) {
    val density = LocalDensity.current
    var measuredToolbarHeight by remember { mutableStateOf(0.dp) }
    val toolbarActive = showBatchToolbar && batchToolbar != null

    Scaffold(
        modifier = modifier.imePadding(),
        topBar = topBar,
        floatingActionButton = {
            if (!toolbarActive) {
                floatingActionButton()
            }
        },
        contentWindowInsets = pageContentWindowInsets().union(WindowInsets(bottom = effectiveBottomBaseline())),
    ) { innerPadding ->
        val baseline = innerPadding.calculateBottomPadding()
        val overlayHeight = if (toolbarActive && measuredToolbarHeight > 0.dp) {
            measuredToolbarHeight + PageFabBottomSpacing
        } else {
            0.dp
        }
        val bottomContentPadding = if (toolbarActive) {
            baseline.fabContentBottomPadding(fabCount = 0, overlayHeight = overlayHeight)
        } else {
            baseline.fabContentBottomPadding(fabCount = 2)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pageViewportPadding(innerPadding),
        ) {
            content(bottomContentPadding)
            AnimatedVisibility(
                visible = toolbarActive,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = baseline + PageFabBottomSpacing)
                    .onSizeChanged { size ->
                        measuredToolbarHeight = with(density) { size.height.toDp() }
                    },
                enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) +
                    slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { it / 2 },
                exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) +
                    slideOutVertically(MaterialTheme.motionScheme.fastSpatialSpec()) { it / 2 },
            ) {
                batchToolbar?.invoke()
            }
        }
    }
}

@Composable
private fun IllustHistoryPage(
    illusts: LazyPagingItems<Illust>,
    lazyGridState: LazyGridState,
    bottomContentPadding: Dp,
    isActive: Boolean,
    showDisabledShortcut: Boolean,
    onOpenHistorySettings: () -> Unit,
    navToPictureScreen: NavigateToHorizontalPictureScreen,
    source: HistorySource,
    batchController: IllustBatchSelectionController,
    isBatchActive: Boolean,
) {
    val controller = remember(lazyGridState) {
        keyboardScrollerController(lazyGridState) {
            lazyGridState.layoutInfo.viewportSize.height.toFloat()
        }
    }
    if (isActive) {
        KeyEventListener(controller)
    }

    RegisterIllustBatchItems(
        controller = batchController,
        token = "history:${source.name}",
        active = isBatchActive,
    ) {
        illusts.itemSnapshotList.items
    }

    val layoutParams = IllustGridDefaults.relatedLayoutParameters()
    ContentPullToRefreshBox(
        scrollableState = lazyGridState,
        isRefreshing = illusts.loadState.refresh is LoadState.Loading,
        hasContent = illusts.itemCount > 0,
        showRefreshIndicator = source == HistorySource.Cloud,
        onRefresh = {
            if (isBatchActive) batchController.exit()
            illusts.refresh()
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        ProvideIllustBatchSelection(if (isBatchActive) batchController else null) {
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
                    bottom = bottomContentPadding,
                ),
            ) {
                illustGrid(
                    illusts = illusts,
                    navToPictureScreen = navToPictureScreen,
                    sharedElementGroup = "history:${source.name}",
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
        HistoryPageOverlay(
            loadStates = illusts.loadState,
            itemCount = illusts.itemCount,
            bottomContentPadding = bottomContentPadding,
            onRetry = illusts::retry,
            showDisabledShortcut = showDisabledShortcut,
            onOpenHistorySettings = onOpenHistorySettings,
        )
        VerticalScrollbar(
            state = lazyGridState,
            modifier = Modifier.align(Alignment.CenterEnd)
        )
    }
}

@Composable
private fun NovelHistoryPage(
    novels: LazyPagingItems<Novel>,
    lazyGridState: LazyGridState,
    bottomContentPadding: Dp,
    isActive: Boolean,
    showDisabledShortcut: Boolean,
    onOpenHistorySettings: () -> Unit,
    navToNovelDetailScreen: (Long) -> Unit,
    navToNovelSeriesScreen: (Long) -> Unit,
    source: HistorySource,
) {
    val controller = remember(lazyGridState) {
        keyboardScrollerController(lazyGridState) {
            lazyGridState.layoutInfo.viewportSize.height.toFloat()
        }
    }
    if (isActive) {
        KeyEventListener(controller)
    }

    ContentPullToRefreshBox(
        scrollableState = lazyGridState,
        isRefreshing = novels.loadState.refresh is LoadState.Loading,
        hasContent = novels.itemCount > 0,
        showRefreshIndicator = source == HistorySource.Cloud,
        onRefresh = novels::refresh,
        modifier = Modifier.fillMaxSize(),
    ) {
        NovelGrid(
            modifier = Modifier.fillMaxSize(),
            state = lazyGridState,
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
        HistoryPageOverlay(
            loadStates = novels.loadState,
            itemCount = novels.itemCount,
            bottomContentPadding = bottomContentPadding,
            onRetry = novels::retry,
            showDisabledShortcut = showDisabledShortcut,
            onOpenHistorySettings = onOpenHistorySettings,
        )
        VerticalScrollbar(
            state = lazyGridState,
            modifier = Modifier.align(Alignment.CenterEnd)
        )
    }
}

@Composable
private fun HistoryPageOverlay(
    loadStates: CombinedLoadStates,
    itemCount: Int,
    bottomContentPadding: Dp,
    onRetry: () -> Unit,
    showDisabledShortcut: Boolean,
    onOpenHistorySettings: () -> Unit,
) {
    if (
        showDisabledShortcut && itemCount == 0 &&
        loadStates.refresh is LoadState.NotLoading && loadStates.append is LoadState.NotLoading
    ) {
        DisabledHistoryShortcut(onOpenHistorySettings = onOpenHistorySettings)
    } else {
        PagingContentState(
            loadStates = loadStates,
            itemCount = itemCount,
            onRetry = onRetry,
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    bottom = if (itemCount > 0) bottomContentPadding else effectiveBottomBaseline(),
                ),
            emptyMessage = stringResource(RStrings.no_history_records),
        )
    }
}

@Composable
private fun DisabledHistoryShortcut(
    onOpenHistorySettings: () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        ContentEmptyState(
            message = stringResource(RStrings.history_disabled_empty_title),
            description = stringResource(RStrings.history_disabled_empty_desc),
            icon = Icons.Rounded.HistoryToggleOff,
            action = {
                FilledTonalButton(
                    onClick = onOpenHistorySettings,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(text = stringResource(RStrings.enable_history_now))
                }
            },
        )
    }
}

/** 历史记录来源 Tab：包含多个来源且窗格宽 >= 600dp 时切换左对齐自然宽度滚动 Tab 栏。 */
@Composable
internal fun HistorySourceTabs(
    sources: List<HistorySource>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val paneInfo = currentPaneLayoutInfo()
    val tabs: @Composable () -> Unit = {
        sources.forEachIndexed { index, source ->
            Tab(
                selected = selectedIndex == index,
                onClick = { onSelect(index) },
                text = {
                    Text(
                        text = stringResource(
                            when (source) {
                                HistorySource.Local -> RStrings.local_history
                                HistorySource.Cloud -> RStrings.cloud_history
                            }
                        )
                    )
                },
            )
        }
    }
    if (sources.size > 1 && paneInfo.sizeClass.isWidthAtLeastMedium) {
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
internal fun HistoryAppBar(
    searchState: TextFieldState,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
    isSettingsActive: Boolean = currentPaneLayoutInfo().activeDetailRoot == Destination.HistorySetting,
    onBack: () -> Unit = {},
) {
    val focusManager = LocalFocusManager.current
    TopAppBar(
        title = {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                BasicTextField(
                    state = searchState,
                    modifier = Modifier.fillMaxSize(),
                    lineLimits = TextFieldLineLimits.SingleLine,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    onKeyboardAction = { focusManager.clearFocus() },
                    decorator = { innerTextField ->
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(
                                    start = 16.dp,
                                    end = if (searchState.text.isNotEmpty()) 4.dp else 16.dp,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                if (searchState.text.isEmpty()) {
                                    Text(
                                        text = stringResource(RStrings.search_by_title_author),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                innerTextField()
                            }
                            if (searchState.text.isNotEmpty()) {
                                IconButton(
                                    onClick = { searchState.clearText() },
                                    shapes = IconButtonDefaults.shapes(),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Clear,
                                        contentDescription = stringResource(RStrings.clear),
                                    )
                                }
                            }
                        }
                    },
                )
            }
        },
        modifier = modifier,
        actions = {
            if (isSettingsActive) {
                FilledTonalIconButton(
                    onClick = onSettings,
                    modifier = Modifier
                        .testTag(HISTORY_SETTINGS_BUTTON_TAG)
                        .semantics { selected = true },
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = stringResource(RStrings.history_setting),
                    )
                }
            } else {
                IconButton(
                    onClick = onSettings,
                    modifier = Modifier
                        .testTag(HISTORY_SETTINGS_BUTTON_TAG)
                        .semantics { selected = false },
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = stringResource(RStrings.history_setting),
                    )
                }
            }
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
    )
}
