package com.mrl.pixiv.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.placeCursorAtEnd
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SearchBarState
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSearchBarState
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.compose.IllustGridSpacing
import com.mrl.pixiv.common.compose.layout.centeredColumnWidth
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.fabContentBottomPadding
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastMedium
import com.mrl.pixiv.common.compose.layout.pageContentWindowInsets
import com.mrl.pixiv.common.compose.layout.pageViewportPadding
import com.mrl.pixiv.common.compose.rememberThrottleClick
import com.mrl.pixiv.common.compose.theme.groupContainer
import com.mrl.pixiv.common.compose.ui.PillFilterChip
import com.mrl.pixiv.common.compose.ui.SectionHeader
import com.mrl.pixiv.common.data.AppViewMode
import com.mrl.pixiv.common.data.Tag
import com.mrl.pixiv.common.data.search.SearchType
import com.mrl.pixiv.common.data.search.toSearchType
import com.mrl.pixiv.common.repository.SearchRepository
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.SettingRepository.collectAsStateWithLifecycle
import com.mrl.pixiv.common.router.DestinationsDeepLink
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.PixivLinkTarget
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.clipboardChangeCount
import com.mrl.pixiv.common.util.copyToClipboard
import com.mrl.pixiv.common.util.readLinkTextFromClipboard
import com.mrl.pixiv.common.viewmodel.asState
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.cancel
import com.mrl.pixiv.strings.clear
import com.mrl.pixiv.strings.delete
import com.mrl.pixiv.strings.enter_keywords
import com.mrl.pixiv.strings.find_for
import com.mrl.pixiv.strings.id_search
import com.mrl.pixiv.strings.illust
import com.mrl.pixiv.strings.illusts
import com.mrl.pixiv.strings.novel
import com.mrl.pixiv.strings.novels
import com.mrl.pixiv.strings.search_history
import com.mrl.pixiv.strings.select_pixiv_link
import com.mrl.pixiv.strings.users
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun SearchScreen(
    modifier: Modifier = Modifier,
    initialQuery: String = "",
    searchType: SearchType? = null,
    viewModel: SearchViewModel = koinViewModel(),
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val dispatch = viewModel::dispatch
    val state = viewModel.asState()
    val preferredMode by SettingRepository.userPreferenceFlow.collectAsStateWithLifecycle { appViewMode }
    var entrySearchType by rememberSaveable { mutableStateOf(searchType) }
    val currentSearchType = entrySearchType ?: preferredMode.toSearchType()
    val appViewMode = currentSearchType.viewMode
    val readClipboardOnSearch by SettingRepository.userPreferenceFlow
        .collectAsStateWithLifecycle { readClipboardOnSearch }
    val searchHistory by remember(appViewMode) {
        when (appViewMode) {
            AppViewMode.ILLUST -> SearchRepository.searchHistoryFlow.map { history ->
                history.searchHistoryList.map { it.keyword }
            }

            AppViewMode.NOVEL -> SearchRepository.novelSearchHistoryFlow.map { history ->
                history.novelSearchHistory.map { it.keyword }
            }

            // 用户搜索不记录历史。
            null -> flowOf(emptyList())
        }
    }.collectAsStateWithLifecycle(emptyList())
    val searchIdHistory by remember(appViewMode) {
        when (appViewMode) {
            AppViewMode.ILLUST -> SearchRepository.searchIdHistoryFlow.map {
                it?.toList().orEmpty()
            }

            AppViewMode.NOVEL -> SearchRepository.novelSearchIdHistoryFlow.map {
                it?.toList().orEmpty()
            }

            null -> flowOf(emptyList())
        }
    }.collectAsStateWithLifecycle(emptyList())
    val searchTextState = rememberTextFieldState(
        initialText = if (initialQuery.isBlank()) "" else "${initialQuery.trimEnd()} ",
    )
    var pendingLinks by remember { mutableStateOf<List<PixivLinkTarget>>(emptyList()) }
    val focusManager = LocalFocusManager.current
    val softwareKeyboardController = LocalSoftwareKeyboardController.current
    // 清除输入框焦点并收起软键盘，避免 FocusRequester.freeFocus 无法释放焦点导致退场期间输入会话未结束。
    fun clearSearchFocus() {
        focusManager.clearFocus()
        softwareKeyboardController?.hide()
    }

    fun handlePixivLinks(
        text: String,
        alwaysShowSelection: Boolean = false,
    ): Boolean {
        return when (val action = resolvePixivLinkSearchAction(text, alwaysShowSelection)) {
            PixivLinkSearchAction.NoMatch -> false
            is PixivLinkSearchAction.Open -> {
                navigationManager.navigate(action.link.toDestination())
                true
            }

            is PixivLinkSearchAction.ShowSelection -> {
                pendingLinks = action.links
                true
            }
        }
    }

    val focusRequester = remember { FocusRequester() }
    val coroutineScope = rememberCoroutineScope()
    LifecycleResumeEffect(readClipboardOnSearch) {
        val clipboardJob = coroutineScope.launch {
            val handledClipboardLink = if (readClipboardOnSearch && initialQuery.isBlank()) {
                val changeCount = clipboardChangeCount()
                if (viewModel.shouldReadClipboard(changeCount)) {
                    val clipboardText = readLinkTextFromClipboard().orEmpty()
                    viewModel.markClipboardChecked(changeCount)
                    viewModel.isClipboardTextChanged(clipboardText) && handlePixivLinks(
                        text = clipboardText,
                        alwaysShowSelection = true,
                    )
                } else {
                    false
                }
            } else {
                false
            }
            if (handledClipboardLink) {
                clearSearchFocus()
            } else {
                try {
                    focusRequester.requestFocus()
                } catch (_: Exception) {
                }
                searchTextState.edit { placeCursorAtEnd() }
            }
        }
        onPauseOrDispose { clipboardJob.cancel() }
    }
    LaunchedEffect(searchTextState) {
        // 文本或光标变化时，按光标所在关键词刷新补全。
        snapshotFlow { searchTextState.text.toString() to searchTextState.selection }
            .drop(1)
            .collect { [text, selection] ->
                val token = completionToken(text, selection)
                if (token.text.isNotBlank()) {
                    dispatch(SearchAction.SearchAutoComplete(token.text))
                } else {
                    dispatch(SearchAction.ClearAutoCompleteSearchWords)
                }
            }
    }

    if (pendingLinks.isNotEmpty()) {
        PixivLinkSelectionDialog(
            links = pendingLinks,
            onSelect = { link ->
                clearSearchFocus()
                pendingLinks = emptyList()
                navigationManager.navigate(link.toDestination())
            },
            onDismiss = { pendingLinks = emptyList() },
        )
    }

    fun openSearchResults(query: String) {
        navigationManager.navigateToSearchResultScreen(
            searchWord = query,
            isIdSearch = state.isIdSearch,
            searchType = currentSearchType,
        )
    }

    fun addSearchHistory(query: String) {
        val mode = appViewMode ?: return
        if (state.isIdSearch) {
            viewModel.addSearchIdHistory(query, mode)
        } else {
            dispatch(SearchAction.AddSearchHistory(query, mode))
        }
    }

    SearchScreenContent(
        searchTextState = searchTextState,
        focusRequester = focusRequester,
        searchType = currentSearchType,
        isIdSearch = state.isIdSearch,
        history = if (state.isIdSearch) searchIdHistory else searchHistory,
        suggestions = state.autoCompleteSearchWords,
        onBack = { navigationManager.popBackStack() },
        onSearch = {
            val query = searchTextState.text.toString().trimEnd()
            if (!handlePixivLinks(query)) {
                addSearchHistory(query)
                openSearchResults(query)
            }
        },
        onToggleIdSearch = { dispatch(SearchAction.UpdateIsIdSearch(!state.isIdSearch)) },
        onSearchTypeChange = { type ->
            val mode = type.viewMode
            // 结果页带入的类型只在本页切换；否则插画/小说和原来的切换按钮一样同步全局视图模式。
            if (searchType != null || mode == null) {
                entrySearchType = type
            } else {
                entrySearchType = null
                viewModel.switchViewMode(mode)
            }
        },
        onHistoryClick = { query ->
            addSearchHistory(query)
            openSearchResults(query)
        },
        onDeleteHistory = { query ->
            appViewMode?.let { mode ->
                if (state.isIdSearch) {
                    viewModel.deleteSearchIdHistory(query, mode)
                } else {
                    dispatch(SearchAction.DeleteSearchHistory(query, mode))
                }
            }
        },
        onSuggestionClick = { word ->
            val query = searchTextState.completionToken()
                .replaceIn(searchTextState.text.toString(), word)
                .trimEnd()
            searchTextState.setTextAndPlaceCursorAtEnd(query)
            appViewMode?.let { dispatch(SearchAction.AddSearchHistory(query, it)) }
            openSearchResults(query)
        },
        onSuggestionLongClick = { word ->
            coroutineScope.launch { copyToClipboard(word) }
        },
        modifier = modifier,
    )
}

internal val SearchWideMaxWidth = 700.dp
internal val SearchWideHorizontalPadding = 64.dp
private val SearchWideBackButtonStartPadding = 8.dp
internal const val SEARCH_INPUT_PILL_TAG = "search_input_pill"
internal const val SEARCH_FILTERS_COLUMN_TAG = "search_filters_column"
internal const val SEARCH_HISTORY_ITEM_TAG_PREFIX = "search_history_item_"
internal const val SEARCH_SUGGESTION_ITEM_TAG_PREFIX = "search_suggestion_item_"

@Composable
internal fun SearchScreenContent(
    searchTextState: TextFieldState,
    focusRequester: FocusRequester,
    searchType: SearchType,
    isIdSearch: Boolean,
    history: List<String>,
    suggestions: List<Tag>,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onToggleIdSearch: () -> Unit,
    onSearchTypeChange: (SearchType) -> Unit,
    onHistoryClick: (String) -> Unit,
    onDeleteHistory: (String) -> Unit,
    onSuggestionClick: (String) -> Unit,
    onSuggestionLongClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val paneInfo = currentPaneLayoutInfo()
    val isWide = paneInfo.sizeClass.isWidthAtLeastMedium
    val edgePadding = IllustGridSpacing.edgePadding(paneInfo)
    val horizontalPadding = if (isWide) SearchWideHorizontalPadding else edgePadding
    val focusManager = LocalFocusManager.current
    val softwareKeyboardController = LocalSoftwareKeyboardController.current
    // 离开搜索页前先清除焦点并收起软键盘，避免退场过渡期间键盘与输入连接仍在活跃状态。
    fun clearSearchFocus() {
        focusManager.clearFocus()
        softwareKeyboardController?.hide()
    }

    val bottomInsets = WindowInsets.navigationBars.union(WindowInsets.ime).only(WindowInsetsSides.Bottom)
    // 第一排选择搜索对象，第二排是 ID 搜索。
    val filters: @Composable () -> Unit = {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SearchType.entries.forEach { type ->
                    PillFilterChip(
                        selected = searchType == type,
                        onClick = { onSearchTypeChange(type) },
                        label = stringResource(
                            when (type) {
                                SearchType.ILLUST -> RStrings.illusts
                                SearchType.NOVEL -> RStrings.novels
                                SearchType.USER -> RStrings.users
                            }
                        ),
                    )
                }
            }
            PillFilterChip(
                selected = isIdSearch,
                onClick = onToggleIdSearch,
                label = stringResource(RStrings.id_search),
            )
        }
    }
    Scaffold(
        contentWindowInsets = pageContentWindowInsets().union(bottomInsets),
        modifier = modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
        ) {
            clearSearchFocus()
        },
        topBar = {
            SearchScreenAppBar(
                state = searchTextState,
                focusRequester = focusRequester,
                isWide = isWide,
                horizontalPadding = horizontalPadding,
                onBack = {
                    clearSearchFocus()
                    onBack()
                },
                onSearch = {
                    clearSearchFocus()
                    onSearch()
                },
            )
        },
    ) { innerPadding ->
        // 筛选区固定作为列表首项随列表滚动：键盘弹出/收起只改变底部留白，不改变列表位置。
        SearchInputList(
            filters = filters,
            showHistory = searchTextState.text.isEmpty(),
            history = history,
            suggestions = suggestions,
            isWide = isWide,
            horizontalPadding = horizontalPadding,
            bottomContentPadding = innerPadding.calculateBottomPadding().fabContentBottomPadding(),
            onHistoryClick = { query ->
                clearSearchFocus()
                onHistoryClick(query)
            },
            onDeleteHistory = onDeleteHistory,
            onSuggestionClick = { word ->
                clearSearchFocus()
                onSuggestionClick(word)
            },
            onSuggestionLongClick = onSuggestionLongClick,
            modifier = Modifier.pageViewportPadding(innerPadding),
        )
    }
}

@Composable
private fun SearchInputList(
    filters: @Composable () -> Unit,
    showHistory: Boolean,
    history: List<String>,
    suggestions: List<Tag>,
    isWide: Boolean,
    horizontalPadding: Dp,
    bottomContentPadding: Dp,
    onHistoryClick: (String) -> Unit,
    onDeleteHistory: (String) -> Unit,
    onSuggestionClick: (String) -> Unit,
    onSuggestionLongClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor = MaterialTheme.colorScheme.groupContainer
    // 宽屏与顶栏胶囊共用水平安全内距与 700dp 居中最大宽度，使顶栏与下方列表左右边缘精确对齐。
    val axisModifier = if (isWide) {
        Modifier.centeredColumnWidth(SearchWideMaxWidth)
    } else {
        Modifier.fillMaxWidth()
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = horizontalPadding,
            end = horizontalPadding,
            bottom = bottomContentPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        item(key = "section_header", contentType = "section_header") {
            Box(modifier = axisModifier) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(SEARCH_FILTERS_COLUMN_TAG),
                ) {
                    filters()
                    SectionHeader(
                        text = stringResource(if (showHistory) RStrings.search_history else RStrings.find_for),
                    )
                }
            }
        }
        if (showHistory) {
            itemsIndexed(
                items = history,
                key = { _, query -> "history:$query" },
                contentType = { _, _ -> "history" },
            ) { index, query ->
                Box(
                    modifier = Modifier
                        .animateItem()
                        .then(axisModifier),
                ) {
                    SegmentedListItem(
                        onClick = rememberThrottleClick { onHistoryClick(query) },
                        shapes = ListItemDefaults.segmentedShapes(index, history.size),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("$SEARCH_HISTORY_ITEM_TAG_PREFIX$index"),
                        trailingContent = {
                            IconButton(
                                onClick = rememberThrottleClick { onDeleteHistory(query) },
                                modifier = Modifier.size(48.dp),
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = stringResource(RStrings.delete))
                            }
                        },
                        colors = ListItemDefaults.segmentedColors(containerColor = containerColor),
                    ) {
                        Text(query)
                    }
                }
            }
        } else {
            itemsIndexed(
                items = suggestions,
                key = { _, word -> "suggestion:${word.name}" },
                contentType = { _, _ -> "suggestion" },
            ) { index, word ->
                Box(
                    modifier = Modifier
                        .animateItem()
                        .then(axisModifier),
                ) {
                    SegmentedListItem(
                        onClick = rememberThrottleClick { onSuggestionClick(word.name) },
                        shapes = ListItemDefaults.segmentedShapes(index, suggestions.size),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("$SEARCH_SUGGESTION_ITEM_TAG_PREFIX$index"),
                        supportingContent = if (word.translatedName.isNotBlank()) {
                            { Text(word.translatedName) }
                        } else {
                            null
                        },
                        onLongClick = { onSuggestionLongClick(word.name) },
                        colors = ListItemDefaults.segmentedColors(containerColor = containerColor),
                    ) {
                        Text(word.name)
                    }
                }
            }
        }
    }
}

@Composable
private fun PixivLinkSelectionDialog(
    links: List<PixivLinkTarget>,
    onSelect: (PixivLinkTarget) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(RStrings.select_pixiv_link)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 400.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                links.forEachIndexed { index, link ->
                    val type = when (link) {
                        is PixivLinkTarget.Illust -> stringResource(RStrings.illust)
                        is PixivLinkTarget.Novel -> stringResource(RStrings.novel)
                        is PixivLinkTarget.User -> stringResource(RStrings.users)
                    }
                    SegmentedListItem(
                        onClick = rememberThrottleClick {
                            onSelect(link)
                        },
                        shapes = ListItemDefaults.segmentedShapes(index, links.size),
                        colors = ListItemDefaults.segmentedColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                        supportingContent = { Text(text = link.url) },
                    ) {
                        Text(text = "$type #${link.id}")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) {
                Text(text = stringResource(RStrings.cancel))
            }
        },
    )
}

@Composable
private fun SearchScreenAppBar(
    state: TextFieldState,
    focusRequester: FocusRequester,
    isWide: Boolean,
    horizontalPadding: Dp,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 搜索页始终处于展开状态。
    val searchBarState = rememberSearchBarState(initialValue = SearchBarValue.Expanded)
    if (isWide) {
        // 宽屏保留左上角返回按钮在常规左缘位置，搜索胶囊与下方列表共享左右安全内距与 700dp 居中上限。
        Surface(
            modifier = modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(pageContentWindowInsets())
                    .height(TopAppBarDefaults.TopAppBarExpandedHeight),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = SearchWideBackButtonStartPadding),
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(RStrings.back),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.Center)
                        .padding(horizontal = horizontalPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    SearchInputPill(
                        state = state,
                        searchBarState = searchBarState,
                        focusRequester = focusRequester,
                        onSearch = onSearch,
                        modifier = Modifier
                            .widthIn(max = SearchWideMaxWidth)
                            .fillMaxWidth()
                            .testTag(SEARCH_INPUT_PILL_TAG),
                    )
                }
            }
        }
    } else {
        TopAppBar(
            title = {},
            modifier = modifier,
            actions = {
                // 顶栏操作区自带 4dp 尾部留白。
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = horizontalPadding, end = horizontalPadding - 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(RStrings.back))
                    }
                    SearchInputPill(
                        state = state,
                        searchBarState = searchBarState,
                        focusRequester = focusRequester,
                        onSearch = onSearch,
                        modifier = Modifier
                            .weight(1f)
                            .testTag(SEARCH_INPUT_PILL_TAG),
                    )
                }
            },
            contentPadding = PaddingValues(0.dp),
        )
    }
}

@Composable
private fun SearchInputPill(
    state: TextFieldState,
    searchBarState: SearchBarState,
    focusRequester: FocusRequester,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.height(56.dp),
        shape = SearchBarDefaults.inputFieldShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        // 展开状态下，方向键“下”会把焦点移到下方的补全词与搜索历史。
        SearchBarDefaults.InputField(
            textFieldState = state,
            searchBarState = searchBarState,
            onSearch = { onSearch() },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester),
            textStyle = MaterialTheme.typography.bodyLarge,
            placeholder = { Text(stringResource(RStrings.enter_keywords)) },
            leadingIcon = {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            trailingIcon = if (shouldShowSearchInputClearIcon(state.text.toString())) {
                {
                    IconButton(
                        onClick = { state.clearText() },
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = stringResource(RStrings.clear))
                    }
                }
            } else {
                null
            },
        )
    }
}

internal fun shouldShowSearchInputClearIcon(input: String): Boolean = input.isNotEmpty()

internal fun resolvePixivLinkSearchAction(
    text: String,
    alwaysShowSelection: Boolean,
): PixivLinkSearchAction {
    val links = DestinationsDeepLink.findLinks(text)
    return when {
        links.isEmpty() -> PixivLinkSearchAction.NoMatch
        alwaysShowSelection || links.size > 1 -> PixivLinkSearchAction.ShowSelection(links)
        else -> PixivLinkSearchAction.Open(links.single())
    }
}

internal sealed interface PixivLinkSearchAction {
    data object NoMatch : PixivLinkSearchAction
    data class Open(val link: PixivLinkTarget) : PixivLinkSearchAction
    data class ShowSelection(val links: List<PixivLinkTarget>) : PixivLinkSearchAction
}
