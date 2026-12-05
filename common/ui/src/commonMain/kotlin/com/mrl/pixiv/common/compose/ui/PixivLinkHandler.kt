package com.mrl.pixiv.common.compose.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalUriHandler
import com.mrl.pixiv.common.compose.ui.novel.hasValidNovelHttpAuthority
import com.mrl.pixiv.common.router.DestinationsDeepLink
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager

/**
 * 简介、正文里的链接点击：站内作品、小说、用户在应用内打开，其余 http(s) 链接交给系统打开。
 * [beforeNavigate] 在应用内跳转前调用，例如先关闭弹窗。
 */
@Composable
fun rememberPixivLinkHandler(
    navigationManager: NavigationManager = currentNavigationManager(),
    beforeNavigate: () -> Unit = {},
): (String) -> Unit {
    val uriHandler = LocalUriHandler.current
    val currentBeforeNavigate by rememberUpdatedState(beforeNavigate)
    return remember(navigationManager, uriHandler) {
        { url ->
            val target = DestinationsDeepLink.resolve(url)
            if (target != null) {
                currentBeforeNavigate()
                navigationManager.navigate(target.toDestination())
            } else if (isHttpUrl(url)) {
                // 没有能打开链接的应用时忽略。
                try {
                    uriHandler.openUri(url)
                } catch (_: Exception) {
                }
            }
        }
    }
}

private fun isHttpUrl(url: String): Boolean {
    if (url.any { it.isWhitespace() || it.code < 0x20 }) return false
    val scheme = url.substringBefore("://", missingDelimiterValue = "").lowercase()
    return (scheme == "http" || scheme == "https") && hasValidNovelHttpAuthority(url.substringAfter("://"))
}
