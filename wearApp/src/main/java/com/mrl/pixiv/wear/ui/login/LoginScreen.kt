package com.mrl.pixiv.wear.ui.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TimeText
import kotlinx.coroutines.launch

/**
 * 登录页。
 *
 * 手表浏览器普遍会拦截 `pixiv://` 回跳，所以流程是：
 * 生成授权链接（同时写入 logcat）→ 在任意设备打开并授权 →
 * 复制浏览器地址栏里的回调地址，粘贴回这里完成登录。
 */
@Composable
fun LoginScreen(
    modifier: Modifier = Modifier,
    viewModel: LoginViewModel,
    onOpenUrl: (String) -> Unit,
    onLoggedIn: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    // 浏览器回跳时会把 code 暂存起来，进入登录页时自动完成登录。
    LaunchedEffect(Unit) {
        viewModel.consumeBrowserCallback()
    }

    LoginContent(
        modifier = modifier,
        uiState = uiState,
        onOpenBrowser = {
            scope.launch { onOpenUrl(viewModel.buildAuthorizationUrl()) }
        },
        onPaste = viewModel::onInputChange,
        onSubmit = viewModel::submit,
        onLoggedIn = onLoggedIn,
    )
}

/**
 * 登录页内容组件，与 ViewModel 解耦以便预览。
 */
@Composable
fun LoginContent(
    uiState: LoginUiState,
    onOpenBrowser: () -> Unit,
    onPaste: (String) -> Unit,
    onSubmit: () -> Unit,
    onLoggedIn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberScalingLazyListState()

    if (uiState.stage == LoginStage.Success) {
        LaunchedEffect(Unit) { onLoggedIn() }
    }

    AppScaffold(modifier = modifier) {
        ScreenScaffold(scrollState = listState, timeText = { TimeText() }) { contentPadding ->
            ScalingLazyColumn(
                modifier = Modifier.fillMaxWidth(),
                state = listState,
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item {
                    Text(
                        text = "登录 Pixiv",
                        style = MaterialTheme.typography.titleSmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (uiState.stage == LoginStage.Exchanging) {
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator()
                            Text(
                                text = "正在登录…",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                } else {
                    item {
                        Text(
                            text = "点下面的按钮获取授权链接。" +
                                "链接会同时打印到 logcat（tag: WearLogin），" +
                                "你可以在电脑上执行 adb logcat -s WearLogin 取到它，" +
                                "并用任意浏览器打开授权。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    item {
                        Button(
                            onClick = onOpenBrowser,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("获取授权链接")
                        }
                    }

                    item {
                        Text(
                            text = "授权完成后浏览器会跳到 pixiv:// 开头的地址（可能白屏）。" +
                                "复制地址栏完整内容，粘贴到下面。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    item { PasteButton(value = uiState.input, onPaste = onPaste) }

                    item {
                        Button(
                            onClick = onSubmit,
                            enabled = uiState.canSubmit,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("完成登录")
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
            }
        }
    }
}

/**
 * 粘贴按钮：手表逐字输入不可行，统一走系统剪贴板。
 */
@Composable
private fun PasteButton(
    value: String,
    onPaste: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Button(
            onClick = {
                val clip = context.getSystemService(android.content.ClipboardManager::class.java)
                val text = clip?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                if (!text.isNullOrEmpty()) {
                    onPaste(text.trim())
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (value.isEmpty()) "从剪贴板粘贴" else "重新粘贴")
        }

        if (value.isNotEmpty()) {
            // 只展示首尾片段，便于用户确认粘对了。
            Text(
                text = if (value.length <= 24) {
                    value
                } else {
                    "${value.take(12)}…${value.takeLast(8)}"
                },
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
