package com.mrl.pixiv.wear.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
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
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextButton
import androidx.wear.compose.material3.TimeText
import coil3.compose.AsyncImage
import com.mrl.pixiv.wear.WearApplication
import com.mrl.pixiv.wear.data.WearIllust
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 详情页 UI 状态。
 */
data class DetailUiState(
    val illust: WearIllust? = null,
    val related: List<WearIllust> = emptyList(),
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
    /** 当前显示第几页（多页作品）。 */
    val pageIndex: Int = 0,
    /** 是否处于放大查看模式。 */
    val isZoomed: Boolean = false,
)

/**
 * 详情页 ViewModel。
 */
class DetailViewModel(
    private val illustId: Long,
    private val repository: com.mrl.pixiv.wear.data.WearIllustRepository =
        WearApplication.instance.illustRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DetailUiState())
    val uiState: StateFlow<DetailUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    fun load() {
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            runCatching { repository.getDetail(illustId) }
                .onSuccess { illust ->
                    _uiState.value = DetailUiState(
                        illust = illust,
                        isLoading = false,
                        pageIndex = 0,
                    )
                    // 相关推荐单独加载，失败不影响主内容。
                    runCatching { repository.getRelated(illustId) }
                        .onSuccess { related ->
                            _uiState.value = _uiState.value.copy(related = related)
                        }
                }
                .onFailure { error ->
                    _uiState.value = DetailUiState(
                        isLoading = false,
                        errorMessage = when (error) {
                            is com.mrl.pixiv.wear.data.TokenExpiredException ->
                                "登录已过期，请重新登录"
                            else -> "加载失败，请重试"
                        },
                    )
                }
        }
    }

    /** 切换多页作品的页码。 */
    fun setPage(index: Int) {
        val max = (_uiState.value.illust?.pageUrls?.size ?: 1) - 1
        _uiState.value = _uiState.value.copy(pageIndex = index.coerceIn(0, max))
    }

    /** 切换放大查看模式。 */
    fun setZoomed(zoomed: Boolean) {
        _uiState.value = _uiState.value.copy(isZoomed = zoomed)
    }

    /** 切换收藏。 */
    fun toggleBookmark() {
        val illust = _uiState.value.illust ?: return
        viewModelScope.launch {
            runCatching { repository.toggleBookmark(illust.id, illust.isBookmarked) }
                .onSuccess { bookmarked ->
                    _uiState.value = _uiState.value.copy(
                        illust = illust.copy(isBookmarked = bookmarked),
                    )
                }
        }
    }
}

/**
 * 作品详情页。
 *
 * 支持多页作品翻页、标签展示、相关推荐，
 * 以及双击缩放与双指缩放/单指拖拽查看局部细节。
 */
@Composable
fun DetailScreen(
    illustId: Long,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onTagClick: (String) -> Unit = {},
    onRelatedClick: (Long) -> Unit = {},
) {
    val viewModel = viewModel<DetailViewModel>(
        key = "detail-$illustId",
        factory = object : androidx.lifecycle.ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                DetailViewModel(illustId) as T
        },
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    DetailContent(
        modifier = modifier,
        uiState = uiState,
        onRetry = viewModel::load,
        onPageChange = viewModel::setPage,
        onZoomChange = viewModel::setZoomed,
        onTagClick = onTagClick,
        onRelatedClick = onRelatedClick,
        onToggleBookmark = viewModel::toggleBookmark,
    )
}

/**
 * 详情页内容组件，与 ViewModel 解耦以便预览。
 */
@Composable
fun DetailContent(
    uiState: DetailUiState,
    onRetry: () -> Unit,
    onPageChange: (Int) -> Unit,
    onZoomChange: (Boolean) -> Unit,
    onTagClick: (String) -> Unit,
    onRelatedClick: (Long) -> Unit,
    onToggleBookmark: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberScalingLazyListState()
    val illust = uiState.illust

    AppScaffold(modifier = modifier) {
        ScreenScaffold(scrollState = listState, timeText = { TimeText() }) { contentPadding ->
            when {
                uiState.isLoading -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }

                uiState.errorMessage != null -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Button(onClick = onRetry) { Text(uiState.errorMessage) }
                }

                illust != null -> {
                    // 翻页后把列表滚回顶部，便于从头看新一页。
                    LaunchedEffect(uiState.pageIndex) {
                        if (uiState.pageIndex != 0) listState.scrollToItem(0)
                    }
                    ScalingLazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        state = listState,
                        contentPadding = contentPadding,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        // 大图区域
                        item {
                            val pageUrls = illust.pageUrls
                            ZoomableImage(
                                imageUrl = pageUrls.getOrElse(uiState.pageIndex) { pageUrls.first() },
                                contentDescription = illust.title,
                                isZoomed = uiState.isZoomed,
                                onZoomChange = onZoomChange,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp),
                            )
                        }

                        // 多页作品翻页控制
                        if (illust.pageUrls.size > 1) {
                            item {
                                Pager(
                                    pageIndex = uiState.pageIndex,
                                    pageCount = illust.pageUrls.size,
                                    onPageChange = onPageChange,
                                )
                            }
                        }

                        // 标题与作者：显式限制行数并居中，避免溢出圆屏
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = illust.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = illust.user.name,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        // 收藏操作：图标 + 文字，放在标题下方，保持轻盈不抢视觉。
                        item {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                // 纯图标按钮：不显示文字，保持画面简洁。
                                IconButton(
                                    onClick = onToggleBookmark,
                                ) {
                                    Icon(
                                        imageVector = if (illust.isBookmarked) {
                                            Icons.Filled.Favorite
                                        } else {
                                            Icons.Outlined.FavoriteBorder
                                        },
                                        contentDescription = if (illust.isBookmarked) {
                                            "已收藏"
                                        } else {
                                            "收藏"
                                        },
                                        tint = if (illust.isBookmarked) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                        }

                        // 标签
                        if (illust.tags.isNotEmpty()) {
                            items(illust.tags.take(20), key = { it.name }) { tag ->
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { onTagClick(tag.name) },
                                ) {
                                    Text(
                                        text = "#${tag.translatedName ?: tag.name}",
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        // 相关推荐
                        if (uiState.related.isNotEmpty()) {
                            item {
                                Text(
                                    text = "相关作品",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(start = 8.dp),
                                )
                            }
                            items(uiState.related.take(10), key = { it.id }) { item ->
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { onRelatedClick(item.id) },
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        AsyncImage(
                                            model = item.thumbnailUrl,
                                            contentDescription = item.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(MaterialTheme.shapes.small)
                                                .background(MaterialTheme.colorScheme.surfaceContainer),
                                        )
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.bodySmall,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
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
}

/**
 * 多页作品的页码切换控件。
 */
@Composable
private fun Pager(
    pageIndex: Int,
    pageCount: Int,
    onPageChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = { onPageChange(pageIndex - 1) },
            enabled = pageIndex > 0,
        ) {
            Text("上一页")
        }
        Text(
            text = "${pageIndex + 1}/$pageCount",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        Button(
            onClick = { onPageChange(pageIndex + 1) },
            enabled = pageIndex < pageCount - 1,
        ) {
            Text("下一页")
        }
    }
}

/**
 * 支持双击缩放与手势变换的图片。
 */
@Composable
private fun ZoomableImage(
    imageUrl: String,
    contentDescription: String?,
    isZoomed: Boolean,
    onZoomChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    // 切换页码时重置缩放状态。
    LaunchedEffect(imageUrl) {
        scale = 1f
        offset = Offset.Zero
        onZoomChange(false)
    }

    Box(
        modifier = modifier
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        val target = if (scale > 1f) 1f else 2.5f
                        scale = target
                        if (target == 1f) offset = Offset.Zero
                        onZoomChange(target > 1f)
                    },
                )
            }
            // 仅在放大状态下接管拖动，未放大时把单指滑动留给列表滚动。
            .pointerInput(scale) {
                if (scale > 1f) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 5f)
                        offset = if (scale > 1f) offset + pan else Offset.Zero
                        if (scale <= 1f) onZoomChange(false)
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = imageUrl,
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
        )
    }
}
