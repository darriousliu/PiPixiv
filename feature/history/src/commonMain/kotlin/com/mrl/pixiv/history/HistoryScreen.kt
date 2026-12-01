package com.mrl.pixiv.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.HistoryToggleOff
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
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
import com.mrl.pixiv.common.compose.layout.SingleColumnWidths
import com.mrl.pixiv.common.compose.layout.centeredColumnWidth
import com.mrl.pixiv.common.compose.layout.effectiveBottomBaseline
import com.mrl.pixiv.common.compose.layout.fabContentBottomPadding
import com.mrl.pixiv.common.compose.layout.pageContentWindowInsets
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
import com.mrl.pixiv.common.compose.ui.illust.illustGrid
import com.mrl.pixiv.common.compose.ui.novel.NovelItem
import com.mrl.pixiv.common.data.AppViewMode
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.Novel
import com.mrl.pixiv.common.kts.itemIndexKey
import com.mrl.pixiv.common.repository.SettingRepository.collectAsStateWithLifecycle
import com.mrl.pixiv.common.repository.viewmodel.bookmark.BookmarkState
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

private enum class HistorySource {
    Local,
    Cloud,
}

private class ActiveRefreshHolder {
    var onRefresh: () -> Unit = {}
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
    var searchValue by remember { mutableStateOf(TextFieldValue(state.currentSearch)) }
    val scope = rememberCoroutineScope()
    val activeRefresh = remember { ActiveRefreshHolder() }
    val sources = remember(isPremium, historyEnabled, cloudHistoryEnabled) {
        if (isPremium && historyEnabled && cloudHistoryEnabled) {
            listOf(HistorySource.Local, HistorySource.Cloud)
        } else {
            listOf(HistorySource.Local)
        }
    }
    val pagerState = rememberPagerState { sources.size }
    val selectedTabIndex = pagerState.currentPage.coerceIn(0, sources.lastIndex)
    val activeSource = sources.getOrElse(selectedTabIndex) { sources.last() }
    val bottomBaseline = effectiveBottomBaseline()
    val bottomContentPadding = bottomBaseline.fabContentBottomPadding(fabCount = 2)

    LaunchedEffect(sources.size) {
        if (pagerState.currentPage >= sources.size) {
            pagerState.scrollToPage(sources.lastIndex.coerceAtLeast(0))
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            Column {
                HistoryAppBar(
                    searchValue = searchValue,
                    onValueChange = {
                        searchValue = it
                        viewModel.dispatch(HistoryAction.UpdateSearch(it.text))
                    },
                    onBack = { navigationManager.popBackStack() },
                    onSettings = navigationManager::navigateToHistorySettingScreen,
                )
                PrimaryTabRow(selectedTabIndex = selectedTabIndex) {
                    sources.forEachIndexed { index, source ->
                        Tab(
                            selected = selectedTabIndex == index,
                            onClick = { scope.launch { pagerState.animateScrollToPage(index) } },
                            text = {
                                Text(
                                    text = stringResource(
                                        when (source) {
                                            HistorySource.Local -> RStrings.local_history
                                            HistorySource.Cloud -> RStrings.cloud_history
                                        }
                                    )
                                )
                            }
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            val canScrollBackward = when (activeSource) {
                HistorySource.Local -> when (state.mode) {
                    AppViewMode.ILLUST -> viewModel.localIllustGridState.canScrollBackward
                    AppViewMode.NOVEL -> viewModel.localNovelListState.canScrollBackward
                }

                HistorySource.Cloud -> if (!historyEnabled) {
                    false
                } else when (state.mode) {
                    AppViewMode.ILLUST -> viewModel.cloudIllustGridState.canScrollBackward
                    AppViewMode.NOVEL -> viewModel.cloudNovelListState.canScrollBackward
                }
            }
            PageFloatingActions(modifier = Modifier.padding(bottom = bottomBaseline)) {
                BackToTopButton(
                    visibility = canScrollBackward,
                    onBackToTop = {
                        when (activeSource) {
                            HistorySource.Local -> when (state.mode) {
                                AppViewMode.ILLUST -> viewModel.localIllustGridState.scrollToItem(0)
                                AppViewMode.NOVEL -> viewModel.localNovelListState.scrollToItem(0)
                            }

                            HistorySource.Cloud -> if (historyEnabled) {
                                when (state.mode) {
                                    AppViewMode.ILLUST -> viewModel.cloudIllustGridState.scrollToItem(0)
                                    AppViewMode.NOVEL -> viewModel.cloudNovelListState.scrollToItem(0)
                                }
                            }
                        }
                    },
                    onRefresh = { activeRefresh.onRefresh() },
                )
                ViewModeToggleButton(
                    currentMode = state.mode,
                    onModeChange = { viewModel.dispatch(HistoryAction.UpdateMode(it)) },
                )
            }
        },
        contentWindowInsets = pageContentWindowInsets(),
    ) { paddingValues ->
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize().padding(paddingValues),
            beyondViewportPageCount = sources.lastIndex.coerceAtLeast(0),
        ) { page ->
            val isActivePage = page == selectedTabIndex
            when (sources.getOrElse(page) { sources.last() }) {
                HistorySource.Local -> {
                    when (state.mode) {
                        AppViewMode.ILLUST -> {
                            val illusts = viewModel.localIllusts.collectAsLazyPagingItems()
                            if (isActivePage) {
                                SideEffect { activeRefresh.onRefresh = illusts::refresh }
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
                            )
                        }

                        AppViewMode.NOVEL -> {
                            val novels = viewModel.localNovels.collectAsLazyPagingItems()
                            if (isActivePage) {
                                SideEffect { activeRefresh.onRefresh = novels::refresh }
                            }
                            NovelHistoryPage(
                                novels = novels,
                                lazyListState = viewModel.localNovelListState,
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
                            SideEffect { activeRefresh.onRefresh = {} }
                        }
                        DisabledHistoryShortcut(
                            onOpenHistorySettings = navigationManager::navigateToHistorySettingScreen,
                        )
                    } else {
                        when (state.mode) {
                            AppViewMode.ILLUST -> {
                                val illusts = viewModel.cloudIllusts.collectAsLazyPagingItems()
                                if (isActivePage) {
                                    SideEffect { activeRefresh.onRefresh = illusts::refresh }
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
                                )
                            }

                            AppViewMode.NOVEL -> {
                                val novels = viewModel.cloudNovels.collectAsLazyPagingItems()
                                if (isActivePage) {
                                    SideEffect { activeRefresh.onRefresh = novels::refresh }
                                }
                                NovelHistoryPage(
                                    novels = novels,
                                    lazyListState = viewModel.cloudNovelListState,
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
) {
    val controller = remember(lazyGridState) {
        keyboardScrollerController(lazyGridState) {
            lazyGridState.layoutInfo.viewportSize.height.toFloat()
        }
    }
    if (isActive) {
        KeyEventListener(controller)
    }

    val layoutParams = IllustGridDefaults.relatedLayoutParameters()
    ContentPullToRefreshBox(
        isRefreshing = illusts.loadState.refresh is LoadState.Loading,
        hasContent = illusts.itemCount > 0,
        showRefreshIndicator = source == HistorySource.Cloud,
        onRefresh = illusts::refresh,
        modifier = Modifier.fillMaxSize(),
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
    lazyListState: LazyListState,
    bottomContentPadding: Dp,
    isActive: Boolean,
    showDisabledShortcut: Boolean,
    onOpenHistorySettings: () -> Unit,
    navToNovelDetailScreen: (Long) -> Unit,
    navToNovelSeriesScreen: (Long) -> Unit,
    source: HistorySource,
) {
    val controller = remember(lazyListState) {
        keyboardScrollerController(lazyListState) {
            lazyListState.layoutInfo.viewportSize.height.toFloat()
        }
    }
    if (isActive) {
        KeyEventListener(controller)
    }

    ContentPullToRefreshBox(
        isRefreshing = novels.loadState.refresh is LoadState.Loading,
        hasContent = novels.itemCount > 0,
        showRefreshIndicator = source == HistorySource.Cloud,
        onRefresh = novels::refresh,
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.centeredColumnWidth(SingleColumnWidths.NovelList).fillMaxHeight(),
            state = lazyListState,
            contentPadding = PaddingValues(
                start = CardListSpacing.edgePadding(),
                top = 8.dp,
                end = CardListSpacing.edgePadding(),
                bottom = bottomContentPadding,
            ),
            verticalArrangement = CardListSpacing.itemArrangement(),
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
                item(key = "append_state") {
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
            state = lazyListState,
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
            modifier = Modifier.fillMaxSize().padding(
                bottom = if (itemCount > 0) bottomContentPadding else 0.dp,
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
                Button(
                    onClick = onOpenHistorySettings,
                    colors = ButtonDefaults.filledTonalButtonColors(),
                ) {
                    Text(text = stringResource(RStrings.enable_history_now))
                }
            },
        )
    }
}

@Composable
internal fun HistoryAppBar(
    searchValue: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    onSettings: () -> Unit,
    onBack: () -> Unit = {},
) {
    val focusManager = LocalFocusManager.current
    TopAppBar(
        title = {
            Surface(
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                BasicTextField(
                    value = searchValue,
                    onValueChange = onValueChange,
                    modifier = Modifier.fillMaxSize(),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    decorationBox = { innerTextField ->
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(
                                    start = 16.dp,
                                    end = if (searchValue.text.isNotEmpty()) 4.dp else 16.dp,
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
                                if (searchValue.text.isEmpty()) {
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
                            if (searchValue.text.isNotEmpty()) {
                                IconButton(
                                    onClick = { onValueChange(TextFieldValue()) },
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
        actions = {
            IconButton(onClick = onSettings, shapes = IconButtonDefaults.shapes()) {
                Icon(
                    Icons.Rounded.Settings,
                    contentDescription = stringResource(RStrings.history_setting)
                )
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
        }
    )
}
