package com.mrl.pixiv.wear.ui.profile

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import coil3.compose.AsyncImage
import com.mrl.pixiv.wear.WearApplication
import com.mrl.pixiv.wear.data.WearUser
import com.mrl.pixiv.wear.ui.home.toUserMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.Path.Companion.toOkioPath

/**
 * 「我的」页 UI 状态。
 */
data class ProfileUiState(
    val user: WearUser? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    /** 清除缓存结果提示，非空时短暂展示。 */
    val cacheMessage: String? = null,
)

/**
 * 「我的」页 ViewModel，负责账号资料与缓存管理。
 */
class ProfileViewModel(
    private val repository: com.mrl.pixiv.wear.data.WearIllustRepository =
        WearApplication.instance.illustRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProfileUiState())
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    /** 加载当前账号资料。 */
    fun load() {
        if (_uiState.value.isLoading) return
        _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
        viewModelScope.launch {
            runCatching { repository.getMyUserDetail() }
                .onSuccess { detail ->
                    _uiState.value = ProfileUiState(user = detail.user, isLoading = false)
                }
                .onFailure { error ->
                    _uiState.value = ProfileUiState(
                        isLoading = false,
                        errorMessage = error.toUserMessage(),
                    )
                }
        }
    }

    /**
     * 清除图片磁盘缓存。
     *
     * 在 IO 线程删除缓存目录，完成后停留在当前页并给出提示。
     */
    fun clearCache() {
        viewModelScope.launch {
            val freed = withContext(Dispatchers.IO) {
                runCatching {
                    // 不持有 Context 字段，避免 ViewModel 泄漏；用时再取 application。
                    val dir = WearApplication.instance.cacheDir.resolve("image_cache")
                    val size = dir.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
                    dir.deleteRecursively()
                    size
                }.getOrDefault(0L)
            }
            val mb = freed / 1024.0 / 1024.0
            _uiState.value = _uiState.value.copy(
                cacheMessage = if (freed > 0) {
                    "已清除 %.1f MB".format(mb)
                } else {
                    "缓存已是空的"
                },
            )
            // 提示在 3 秒后自动消失，不长期占用圆屏空间。
            delay(3000)
            _uiState.value = _uiState.value.copy(cacheMessage = null)
        }
    }

    /** 清除一次性提示。 */
    fun dismissCacheMessage() {
        _uiState.value = _uiState.value.copy(cacheMessage = null)
    }
}

/**
 * 「我的」页：账号信息 + 清理缓存。
 */
@Composable
fun ProfileScreen(
    modifier: Modifier = Modifier,
) {
    val viewModel: ProfileViewModel = viewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    ProfileContent(
        modifier = modifier,
        uiState = uiState,
        onClearCache = viewModel::clearCache,
        onRetry = viewModel::load,
    )
}

/**
 * 「我的」页内容组件，与 ViewModel 解耦以便预览。
 */
@Composable
fun ProfileContent(
    uiState: ProfileUiState,
    onClearCache: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberScalingLazyListState()

    AppScaffold(modifier = modifier) {
        ScreenScaffold(scrollState = listState, timeText = { TimeText() }) { contentPadding ->
            ScalingLazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item {
                    Text(
                        text = "我的",
                        style = MaterialTheme.typography.titleSmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                when {
                    uiState.isLoading && uiState.user == null -> item {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    }

                    uiState.errorMessage != null && uiState.user == null -> item {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Button(onClick = onRetry) { Text(uiState.errorMessage) }
                        }
                    }

                    uiState.user != null -> item {
                        AvatarBlock(user = uiState.user)
                    }
                }

                // 清除结果提示放在按钮上方，避免被圆屏底部裁切。
                uiState.cacheMessage?.let { message ->
                    item {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                // 清除缓存
                item {
                    Button(
                        onClick = onClearCache,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.filledTonalButtonColors(),
                        icon = {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                        },
                        label = { Text("清除图片缓存") },
                    )
                }
            }
        }
    }
}

/**
 * 头像 + 昵称。
 */
@Composable
private fun AvatarBlock(
    user: WearUser,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AsyncImage(
            model = user.profileImageUrls.px170x170.ifEmpty { user.profileImageUrls.px50x50 },
            contentDescription = user.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        )
        Text(
            text = user.name,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        if (user.account.isNotEmpty()) {
            Text(
                text = "@${user.account}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}
