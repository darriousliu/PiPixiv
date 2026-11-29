package com.mrl.pixiv.wear.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextButton
import androidx.wear.compose.material3.TimeText
import coil3.compose.AsyncImage
import com.mrl.pixiv.wear.WearApplication
import com.mrl.pixiv.wear.data.WearIllust
import com.mrl.pixiv.wear.data.WearTag
import com.mrl.pixiv.wear.ui.home.toUserMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 搜索排序方式。 */
enum class SearchSort(val apiValue: String, val displayName: String) {
    Newest("date_desc", "最新"),
    Oldest("date_asc", "最旧"),
    Popular("popular_desc", "热门"),
}

/**
 * 搜索页 UI 状态。
 */
data class SearchUiState(
    val keyword: String = "",
    val sort: SearchSort = SearchSort.Newest,
    val results: List<WearIllust> = emptyList(),
    val trendingTags: List<WearTag> = emptyList(),
    val isSearching: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = true,
    val hasSearched: Boolean = false,
    val errorMessage: String? = null,
    /** 是否展开排序选项。 */
    val isSortExpanded: Boolean = false,
)

/**
 * 搜索 ViewModel。
 */
class SearchViewModel(
    private val repository: com.mrl.pixiv.wear.data.WearIllustRepository =
        WearApplication.instance.illustRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null

    /** 当前已加载到的偏移量。 */
    private var currentOffset = 0

    init {
        viewModelScope.launch {
            runCatching { repository.getTrendingTags() }
                .onSuccess { tags ->
                    _uiState.value = _uiState.value.copy(trendingTags = tags)
                }
        }
    }

    fun onKeywordChange(value: String) {
        _uiState.value = _uiState.value.copy(keyword = value, errorMessage = null)
    }

    fun selectSort(sort: SearchSort) {
        _uiState.value = _uiState.value.copy(sort = sort, isSortExpanded = false)
        if (_uiState.value.hasSearched) search()
    }

    fun toggleSortExpanded() {
        _uiState.value = _uiState.value.copy(isSortExpanded = !_uiState.value.isSortExpanded)
    }

    /**
     * 用指定关键词搜索（供热门标签点选、路由传入使用）。
     *
     * 若关键词与当前已搜过的相同则不重复请求，
     * 避免路由 LaunchedEffect 与用户操作重复触发。
     */
    fun searchWith(keyword: String) {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return
        if (trimmed == _uiState.value.keyword && _uiState.value.hasSearched) return
        _uiState.value = _uiState.value.copy(keyword = trimmed)
        search()
    }

    /** 执行搜索（重新开始）。 */
    fun search() {
        val keyword = _uiState.value.keyword.trim()
        if (keyword.isEmpty()) return

        searchJob?.cancel()
        currentOffset = 0
        val sort = _uiState.value.sort
        _uiState.value = _uiState.value.copy(
            isSearching = true,
            hasSearched = true,
            hasMore = true,
            results = emptyList(),
            errorMessage = null,
        )
        searchJob = viewModelScope.launch {
            runCatching { repository.searchIllust(keyword, sort = sort.apiValue, offset = 0) }
                .onSuccess { list ->
                    currentOffset = list.size
                    _uiState.value = _uiState.value.copy(
                        results = list,
                        isSearching = false,
                        hasMore = list.isNotEmpty(),
                    )
                }
                .onFailure { error ->
                    _uiState.value = _uiState.value.copy(
                        isSearching = false,
                        errorMessage = error.toUserMessage(),
                    )
                }
        }
    }

    /**
     * 加载更多搜索结果。
     */
    fun loadMore() {
        val state = _uiState.value
        if (state.isSearching || state.isLoadingMore || !state.hasMore) return
        val keyword = state.keyword.trim()
        if (keyword.isEmpty()) return

        val sort = state.sort
        _uiState.value = state.copy(isLoadingMore = true)
        viewModelScope.launch {
            runCatching {
                repository.searchIllust(keyword, sort = sort.apiValue, offset = currentOffset)
            }
                .onSuccess { list ->
                    currentOffset += list.size
                    _uiState.value = _uiState.value.copy(
                        results = (_uiState.value.results + list).distinctBy { it.id },
                        isLoadingMore = false,
                        hasMore = list.isNotEmpty(),
                    )
                }
                .onFailure { error ->
                    _uiState.value = _uiState.value.copy(
                        isLoadingMore = false,
                        errorMessage = error.toUserMessage(),
                    )
                }
        }
    }
}

/**
 * 搜索页。
 *
 * 遵循 Wear M3 惯例：顶部是输入胶囊，其下是操作按钮与结果列表。
 * 手表上完整键盘输入较慢，因此未搜索时展示热门标签供直接点选。
 */
@Composable
fun SearchScreen(
    modifier: Modifier = Modifier,
    viewModel: SearchViewModel,
    onIllustClick: (Long) -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    SearchContent(
        modifier = modifier,
        uiState = uiState,
        onKeywordChange = viewModel::onKeywordChange,
        onSearch = viewModel::search,
        onSelectSort = viewModel::selectSort,
        onToggleSort = viewModel::toggleSortExpanded,
        onTagClick = viewModel::searchWith,
        onIllustClick = onIllustClick,
        onLoadMore = viewModel::loadMore,
    )
}

/**
 * 搜索页内容组件，与 ViewModel 解耦以便预览。
 */
@Composable
fun SearchContent(
    uiState: SearchUiState,
    onKeywordChange: (String) -> Unit,
    onSearch: () -> Unit,
    onSelectSort: (SearchSort) -> Unit,
    onToggleSort: () -> Unit,
    onTagClick: (String) -> Unit,
    onIllustClick: (Long) -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberScalingLazyListState()

    // 展开/收起排序选项时，保持滚动位置不变，避免搜索栏被顶走。
    val anchorIndex = listState.centerItemIndex
    val anchorOffset = listState.centerItemScrollOffset
    androidx.compose.runtime.LaunchedEffect(uiState.isSortExpanded) {
        listState.scrollToItem(
            index = anchorIndex.coerceAtLeast(0),
            scrollOffset = anchorOffset,
        )
    }

    AppScaffold(modifier = modifier) {
        ScreenScaffold(scrollState = listState, timeText = { TimeText() }) { contentPadding ->
            ScalingLazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                // 顶部合并为一栏：[输入框 …… ⌄] [搜索按钮]
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SearchInputRow(
                            keyword = uiState.keyword,
                            sortExpanded = uiState.isSortExpanded,
                            onKeywordChange = onKeywordChange,
                            onSubmit = onSearch,
                            onToggleSort = onToggleSort,
                            modifier = Modifier.weight(1f),
                        )
                        // 搜索中保持图标不变，仅禁用按钮；加载状态由下方列表统一表达。
                        Button(
                            onClick = onSearch,
                            enabled = uiState.keyword.isNotBlank() && !uiState.isSearching,
                            modifier = Modifier.size(SEARCH_BUTTON_SIZE),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Search,
                                contentDescription = "搜索",
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                // 排序选项：动画展开，三个紧凑小按钮横排。
                item {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = uiState.isSortExpanded,
                        enter = androidx.compose.animation.expandVertically(
                            animationSpec = androidx.compose.animation.core.tween(200),
                        ) + androidx.compose.animation.fadeIn(
                            animationSpec = androidx.compose.animation.core.tween(200),
                        ),
                        exit = androidx.compose.animation.shrinkVertically(
                            animationSpec = androidx.compose.animation.core.tween(160),
                        ) + androidx.compose.animation.fadeOut(
                            animationSpec = androidx.compose.animation.core.tween(160),
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            SearchSort.entries.forEach { sort ->
                                val selected = sort == uiState.sort
                                Button(
                                    onClick = { onSelectSort(sort) },
                                    modifier = Modifier.weight(1f).height(32.dp),
                                    colors = if (selected) {
                                        ButtonDefaults.buttonColors()
                                    } else {
                                        ButtonDefaults.filledTonalButtonColors()
                                    },
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                        horizontal = 0.dp,
                                        vertical = 0.dp,
                                    ),
                                ) {
                                    Text(
                                        text = sort.displayName,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                }

                if (uiState.isSearching) {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }

                uiState.errorMessage?.let { message ->
                    item {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                // 未搜索时展示热门标签
                if (!uiState.hasSearched && uiState.trendingTags.isNotEmpty()) {
                    item {
                        Text(
                            text = "热门标签",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                    items(uiState.trendingTags.take(15), key = { it.name }) { tag ->
                        Button(
                            onClick = { onTagClick(tag.name) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.filledTonalButtonColors(),
                            label = {
                                Text(
                                    text = "#${tag.translatedName ?: tag.name}",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }

                items(uiState.results, key = { it.id }) { illust ->
                    ResultCard(illust = illust, onClick = { onIllustClick(illust.id) })
                }

                if (uiState.isLoadingMore) {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        }
                    }
                }

                // 无限滚动：滑到底部时自动加载下一页。
                if (uiState.hasSearched && uiState.hasMore && !uiState.isLoadingMore) {
                    item { LoadMoreFooter(onLoadMore) }
                }
            }
        }
    }
}

/** 搜索按钮尺寸：与输入框等高，形成一行。 */
private val SEARCH_BUTTON_SIZE = 44.dp

/**
 * 搜索输入框。
 *
 * 视觉上是一个与右侧搜索按钮同高的 [Button]，
 * 内部用透明 [BasicTextField] 承载真实输入，
 * 点击后落焦唤起系统输入法。
 */
@Composable
private fun SearchInputRow(
    keyword: String,
    sortExpanded: Boolean,
    onKeywordChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onToggleSort: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = androidx.compose.runtime.remember { FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current

    Box(
        modifier = modifier.height(SEARCH_BUTTON_SIZE),
        contentAlignment = Alignment.Center,
    ) {
        // 表层：与右侧按钮同高的输入框外观
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(SEARCH_BUTTON_SIZE)
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 关键词显示，超出省略
                Text(
                    text = keyword.ifEmpty { "关键词" },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (keyword.isEmpty()) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.weight(1f),
                )

                // 排序展开/收起箭头
                Icon(
                    imageVector = if (sortExpanded) {
                        Icons.Filled.ExpandLess
                    } else {
                        Icons.Filled.ExpandMore
                    },
                    contentDescription = if (sortExpanded) "收起排序" else "展开排序",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable(onClick = onToggleSort),
                )
            }
        }

        // 透明输入层：只覆盖左侧文本区，不遮住右侧箭头
        BasicTextField(
            value = keyword,
            onValueChange = onKeywordChange,
            singleLine = true,
            cursorBrush = androidx.compose.ui.graphics.SolidColor(
                MaterialTheme.colorScheme.primary,
            ),
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                color = androidx.compose.ui.graphics.Color.Transparent,
            ),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                imeAction = androidx.compose.ui.text.input.ImeAction.Search,
            ),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                onSearch = {
                    keyboard?.hide()
                    onSubmit()
                },
            ),
            modifier = Modifier
                .fillMaxWidth()
                // 右侧留出箭头宽度，避免光标与箭头重叠
                .padding(start = 14.dp, end = 40.dp)
                .focusRequester(focusRequester),
        )

        // 点击左侧区域唤起键盘（箭头区域另有点击事件）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(SEARCH_BUTTON_SIZE)
                .clip(MaterialTheme.shapes.large)
                .padding(end = 40.dp)
                .clickable(
                    interactionSource = androidx.compose.runtime.remember {
                        androidx.compose.foundation.interaction.MutableInteractionSource()
                    },
                    indication = null,
                ) {
                    focusRequester.requestFocus()
                    keyboard?.show()
                },
        )
    }
}

/** 搜索结果卡片。 */
@Composable
private fun LoadMoreFooter(
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    androidx.compose.runtime.LaunchedEffect(Unit) {
        onLoadMore()
    }
    Box(modifier = modifier.fillMaxWidth().size(1.dp))
}

@Composable
private fun ResultCard(
    illust: WearIllust,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    androidx.wear.compose.material3.Card(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AsyncImage(
                model = illust.thumbnailUrl,
                contentDescription = illust.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(48.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.surfaceContainer),
            )
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = illust.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = illust.user.name,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
