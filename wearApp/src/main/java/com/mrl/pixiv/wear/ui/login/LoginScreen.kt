package com.mrl.pixiv.wear.ui.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import androidx.wear.compose.material3.ButtonDefaults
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
        // 仅生成链接，不打开浏览器。
        onGenerateLink = {
            scope.launch { viewModel.buildAuthorizationUrl() }
        },
        // 生成（若尚未生成）并在手表浏览器中打开。
        onOpenBrowser = {
            scope.launch {
                val url = uiState.authUrl.ifEmpty { viewModel.buildAuthorizationUrl() }
                onOpenUrl(url)
            }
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
    onGenerateLink: () -> Unit,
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
                            text = "第一步：获取授权链接并复制，在手机或电脑上打开完成授权。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    item {
                        Button(
                            onClick = onGenerateLink,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (uiState.authUrl.isEmpty()) "获取授权链接" else "重新获取链接")
                        }
                    }

                    // 生成后展示复制入口，手表上逐字输入链接不可行。
                    if (uiState.authUrl.isNotEmpty()) {
                        item {
                            CopyLinkBlock(url = uiState.authUrl)
                        }
                    }

                    item {
                        Text(
                            text = "第二步：授权后页面会停在 post-redirect，不会自动跳回。" +
                                "请在浏览器控制台（F12）里找到 pixiv://account/login?code=... 的地址，" +
                                "复制后粘贴到下面。",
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

                    // 设备能正确处理 pixiv:// 回跳时，可直接在手表浏览器完成。
                    item {
                        Button(
                            onClick = onOpenBrowser,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.filledTonalButtonColors(),
                        ) {
                            Text(
                                text = "浏览器授权（如果您的设备支持回调，可以选择这一项）",
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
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
 * 复制授权链接的区块。
 *
 * 手表上逐字输入过长链接不可行，统一走系统剪贴板。
 */
@Composable
private fun CopyLinkBlock(
    url: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Button(
            onClick = {
                val clip = context.getSystemService(android.content.ClipboardManager::class.java)
                clip?.setPrimaryClip(
                    android.content.ClipData.newPlainText("授权链接", url),
                )
                copied = true
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.filledTonalButtonColors(),
        ) {
            Text(if (copied) "已复制，发送到其他设备打开" else "复制授权链接")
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
