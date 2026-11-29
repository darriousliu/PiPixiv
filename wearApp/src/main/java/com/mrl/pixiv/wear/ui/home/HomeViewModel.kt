package com.mrl.pixiv.wear.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mrl.pixiv.wear.WearApplication
import com.mrl.pixiv.wear.data.HomeCategory
import com.mrl.pixiv.wear.data.WearIllust
import com.mrl.pixiv.wear.data.WearTokenStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 首页 UI 状态。
 */
data class HomeUiState(
    val category: HomeCategory = HomeCategory.Recommend,
    val illusts: List<WearIllust> = emptyList(),
    /** 首载或零数据重试，界面展示居中加载。 */
    val isLoading: Boolean = false,
    /** 下拉刷新，界面展示顶部刷新指示器。 */
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val errorMessage: String? = null,
    val hasMore: Boolean = true,
    /** 分类面板是否展开。 */
    val isCategoryExpanded: Boolean = false,
)

/**
 * 首页 ViewModel，负责分类切换与分页加载。
 */
class HomeViewModel(
    private val tokenStore: WearTokenStore = WearApplication.instance.tokenStore,
    private val repository: com.mrl.pixiv.wear.data.WearIllustRepository =
        WearApplication.instance.illustRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    /** 当前已加载到的分页偏移量。 */
    private var currentOffset = 0

    /** 当前加载任务的引用，切换分类时取消旧请求。 */
    private var loadJob: Job? = null

    /** 是否已登录，未登录时界面展示登录入口。 */
    val isLoggedIn = tokenStore.isLoggedIn

    init {
        viewModelScope.launch {
            if (tokenStore.currentAccessToken() != null) {
                refresh()
            }
            tokenStore.isLoggedIn.collect { loggedIn ->
                if (loggedIn && _uiState.value.illusts.isEmpty() && !_uiState.value.isLoading) {
                    refresh()
                }
            }
        }
    }

    /** 展开或收起分类面板。 */
    fun setCategoryExpanded(expanded: Boolean) {
        _uiState.value = _uiState.value.copy(isCategoryExpanded = expanded)
    }

    /**
     * 切换分类：取消进行中的请求，清空列表并重新加载。
     */
    fun selectCategory(category: HomeCategory) {
        if (_uiState.value.category == category) {
            setCategoryExpanded(false)
            return
        }
        loadJob?.cancel()
        _uiState.value = _uiState.value.copy(
            category = category,
            illusts = emptyList(),
            errorMessage = null,
            hasMore = true,
            isCategoryExpanded = false,
        )
        currentOffset = 0
        refresh()
    }

    /**
     * 重新加载列表，重置分页。
     *
     * @param fromPull 为 true 时走下拉刷新（顶部指示器），否则走首载态（居中转圈）。
     */
    fun refresh(fromPull: Boolean = false) {
        loadJob?.cancel()
        currentOffset = 0
        _uiState.value = _uiState.value.copy(
            // 已有内容时下拉刷新不显示居中转圈，避免与顶部指示器重复。
            isLoading = !fromPull || _uiState.value.illusts.isEmpty(),
            isRefreshing = fromPull,
            errorMessage = null,
            hasMore = true,
        )
        val category = _uiState.value.category
        loadJob = viewModelScope.launch {
            runCatching { repository.loadCategory(category, offset = 0) }
                .onSuccess { list ->
                    // 切换分类后旧请求的结果要丢弃。
                    if (_uiState.value.category != category) return@onSuccess
                    currentOffset = list.size
                    _uiState.value = _uiState.value.copy(
                        illusts = list,
                        isLoading = false,
                        isRefreshing = false,
                        hasMore = list.isNotEmpty(),
                        errorMessage = null,
                    )
                }
                .onFailure { error ->
                    if (_uiState.value.category != category) return@onFailure
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        isRefreshing = false,
                        errorMessage = error.toUserMessage(),
                    )
                }
        }
    }

    /**
     * 加载下一页，由列表滚动到底部时触发。
     */
    fun loadMore() {
        val state = _uiState.value
        if (state.isLoading || state.isLoadingMore || !state.hasMore) return

        val category = state.category
        _uiState.value = state.copy(isLoadingMore = true)
        viewModelScope.launch {
            runCatching { repository.loadCategory(category, offset = currentOffset) }
                .onSuccess { list ->
                    if (_uiState.value.category != category) return@onSuccess
                    currentOffset += list.size
                    _uiState.value = _uiState.value.copy(
                        illusts = (_uiState.value.illusts + list).distinctBy { it.id },
                        isLoadingMore = false,
                        hasMore = list.isNotEmpty(),
                    )
                }
                .onFailure { error ->
                    if (_uiState.value.category != category) return@onFailure
                    _uiState.value = _uiState.value.copy(
                        isLoadingMore = false,
                        errorMessage = error.toUserMessage(),
                    )
                }
        }
    }

    /** 切换收藏状态并就地更新列表。 */
    fun toggleBookmark(illust: WearIllust) {
        viewModelScope.launch {
            runCatching {
                repository.toggleBookmark(illust.id, illust.isBookmarked)
            }.onSuccess { bookmarked ->
                _uiState.value = _uiState.value.copy(
                    illusts = _uiState.value.illusts.map {
                        if (it.id == illust.id) {
                            it.copy(
                                isBookmarked = bookmarked,
                                bookmarkCount = (it.bookmarkCount + if (bookmarked) 1 else -1)
                                    .coerceAtLeast(0),
                            )
                        } else {
                            it
                        }
                    },
                )
            }.onFailure { error ->
                _uiState.value = _uiState.value.copy(errorMessage = error.toUserMessage())
            }
        }
    }

    /** 清除一次性错误提示。 */
    fun dismissError() {
        _uiState.value = _uiState.value.copy(errorMessage = null)
    }
}

/**
 * 把异常转换为适合在手表小屏上展示的简短中文提示。
 */
internal fun Throwable.toUserMessage(): String = when (this) {
    is com.mrl.pixiv.wear.data.TokenExpiredException -> "登录已过期，请重新登录"
    else -> message?.take(40) ?: "网络异常，请稍后重试"
}
