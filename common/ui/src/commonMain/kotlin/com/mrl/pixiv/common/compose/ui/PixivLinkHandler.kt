package com.mrl.pixiv.common.compose.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalUriHandler
import com.mrl.pixiv.common.compose.ui.novel.hasValidNovelHttpAuthority
import com.mrl.pixiv.common.router.DestinationsDeepLink
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.cancel
import com.mrl.pixiv.strings.external_link_confirm_message
import com.mrl.pixiv.strings.external_link_confirm_title
import com.mrl.pixiv.strings.external_link_open
import org.jetbrains.compose.resources.stringResource

/**
 * 简介、正文里的链接点击：站内作品、小说、用户在应用内打开，其余 http(s) 外链全局统一弹域名确认框后再交给系统打开。
 * [beforeNavigate] 在应用内跳转前调用，例如先关闭弹窗。
 */
@Composable
fun rememberPixivLinkHandler(
    navigationManager: NavigationManager = currentNavigationManager(),
    beforeNavigate: () -> Unit = {},
): (String) -> Unit {
    val uriHandler = LocalUriHandler.current
    val currentBeforeNavigate by rememberUpdatedState(beforeNavigate)
    var pendingExternalUrl by remember { mutableStateOf<String?>(null) }

    pendingExternalUrl?.let { url ->
        val host = remember(url) { extractExternalLinkHost(url) }
        AlertDialog(
            onDismissRequest = { pendingExternalUrl = null },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.OpenInNew,
                    contentDescription = null,
                )
            },
            title = { Text(text = stringResource(RStrings.external_link_confirm_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(RStrings.external_link_confirm_message, host),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = url,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingExternalUrl = null },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(text = stringResource(RStrings.cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingExternalUrl = null
                        // 没有能打开链接的应用时忽略。
                        try {
                            uriHandler.openUri(url)
                        } catch (_: Exception) {
                        }
                    },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(text = stringResource(RStrings.external_link_open))
                }
            },
        )
    }

    return remember(navigationManager, uriHandler) {
        { url ->
            val target = DestinationsDeepLink.resolve(url)
            if (target != null) {
                currentBeforeNavigate()
                navigationManager.navigate(target.toDestination())
            } else if (isHttpUrl(url)) {
                pendingExternalUrl = url
            }
        }
    }
}

/** 从 http(s) URL 中提取域名用于外链确认提示。 */
internal fun extractExternalLinkHost(url: String): String {
    val afterScheme = url.substringAfter("://", missingDelimiterValue = url)
    val authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
    val hostPort = authority.substringAfterLast('@')
    return if (hostPort.startsWith('[')) {
        hostPort.substringBefore(']', missingDelimiterValue = hostPort) + "]"
    } else {
        hostPort.substringBefore(':')
    }.ifBlank { url }
}

private fun isHttpUrl(url: String): Boolean {
    if (url.any { it.isWhitespace() || it.code < 0x20 }) return false
    val scheme = url.substringBefore("://", missingDelimiterValue = "").lowercase()
    return (scheme == "http" || scheme == "https") && hasValidNovelHttpAuthority(url.substringAfter("://"))
}
