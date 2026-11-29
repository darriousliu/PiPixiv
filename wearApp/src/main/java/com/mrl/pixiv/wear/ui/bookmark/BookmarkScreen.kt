package com.mrl.pixiv.wear.ui.bookmark

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import coil3.compose.AsyncImage
import com.mrl.pixiv.wear.WearApplication
import com.mrl.pixiv.wear.data.WearIllust
import com.mrl.pixiv.wear.ui.home.toUserMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 收藏页 UI 状态。
 */
data class BookmarkUiState(
    val illusts: List<WearIllust> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
)

/**
 * 收藏页 ViewModel。
 */
class BookmarkViewModel(
    private val tokenStore: com.mrl.pixiv.wear.data.WearTokenStore =
        WearApplication.instance.tokenStore,
    private val repository: com.mrl.pixiv.wear.data.WearIllustRepository =
        WearApplication.instance.illustRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(BookmarkUiState())
    val uiState: StateFlow<BookmarkUiState> = _uiState.asStateFlow()

    init {
        // 监听登录态：登录后（或切换账号后）自动重新加载收藏，
        // 避免新账号看到上一个账号的收藏。
        viewModelScope.launch {
            tokenStore.isLoggedIn.collect { loggedIn ->
                if (loggedIn) {
                    load(force = true)
                } else {
                    _uiState.value = BookmarkUiState()
                }
            }
        }
    }

    fun load(force: Boolean = false) {
        if (_uiState.value.isLoading && !force) return
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            runCatching { repository.getBookmarks() }
                .onSuccess { list ->
                    _uiState.value = BookmarkUiState(illusts = list, isLoading = false)
                }
                .onFailure { error ->
                    _uiState.value = BookmarkUiState(
                        isLoading = false,
                        errorMessage = error.toUserMessage(),
                    )
                }
        }
    }
}

/**
 * 收藏页：当前账号的公开收藏作品列表。
 */
@Composable
fun BookmarkScreen(
    modifier: Modifier = Modifier,
    onIllustClick: (Long) -> Unit,
) {
    val viewModel: BookmarkViewModel = viewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    BookmarkContent(
        modifier = modifier,
        uiState = uiState,
        onIllustClick = onIllustClick,
        onRetry = viewModel::load,
    )
}

/**
 * 收藏页内容组件。
 */
@Composable
fun BookmarkContent(
    uiState: BookmarkUiState,
    onIllustClick: (Long) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberScalingLazyListState()

    AppScaffold(modifier = modifier) {
        ScreenScaffold(scrollState = listState, timeText = { TimeText() }) { contentPadding ->
            when {
                uiState.isLoading && uiState.illusts.isEmpty() -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }

                uiState.errorMessage != null && uiState.illusts.isEmpty() -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Button(onClick = onRetry) { Text(uiState.errorMessage) }
                }

                uiState.illusts.isEmpty() -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "还没有收藏",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }

                else -> {
                    ScalingLazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        state = listState,
                        contentPadding = contentPadding,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        item {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "收藏",
                                    style = MaterialTheme.typography.titleSmall,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }

                        items(uiState.illusts, key = { it.id }) { illust ->
                            BookmarkCard(
                                illust = illust,
                                onClick = { onIllustClick(illust.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 收藏项卡片。 */
@Composable
private fun BookmarkCard(
    illust: WearIllust,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(modifier = modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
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
