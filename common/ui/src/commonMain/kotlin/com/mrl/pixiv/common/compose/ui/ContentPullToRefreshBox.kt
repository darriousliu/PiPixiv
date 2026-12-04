package com.mrl.pixiv.common.compose.ui

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * 列表的下拉刷新容器。
 *
 * [isRefreshing] 只传列表请求本身的状态，[hasContent] 传列表里是否已有条目。
 * 顶部指示器只在「刷新开始时列表已有内容」的那一轮出现，请求结束立即收回；
 * 列表为空时由页面的居中加载负责，整轮都不拉出顶部指示器，数据中途到达也一样。
 * 本地数据源自动刷新时可关闭 [showRefreshIndicator]，仍按真实的加载状态防止重复刷新。
 * 空列表也显示下拉手势进度，松手触发刷新后手势指示器直接收回。
 * [scrollableState] 指向正文当前的纵向列表，桌面端用它判断何时开始下拉。
 */
@Composable
fun ContentPullToRefreshBox(
    isRefreshing: Boolean,
    hasContent: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    state: PullToRefreshState = rememberPullToRefreshState(),
    showRefreshIndicator: Boolean = true,
    scrollableState: ScrollableState? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    // 只在刷新开始（isRefreshing 变化）时记下当时有没有内容。
    val startedWithContent = remember(isRefreshing) { hasContent }
    val showIndicator = showRefreshIndicator && showsRefreshIndicator(isRefreshing, hasContent, startedWithContent)
    Box(
        modifier = modifier
            .pullToRefresh(
                isRefreshing = showIndicator,
                state = state,
                enabled = !isRefreshing || showIndicator,
                // 隐藏加载指示器的请求也可能在下拉途中开始，释放手势时仍以真实请求状态为准。
                onRefresh = { if (!isRefreshing) onRefresh() },
            )
            .desktopPullToRefreshScroll(scrollableState, state, isRefreshing),
    ) {
        content()
        if (showIndicator || state.distanceFraction > 0f) {
            PullToRefreshDefaults.LoadingIndicator(
                state = state,
                isRefreshing = showIndicator,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
    }
}

/** 顶部指示器是否处于刷新态：本轮刷新开始时已有内容，且内容仍在。 */
internal fun showsRefreshIndicator(
    isRefreshing: Boolean,
    hasContent: Boolean,
    startedWithContent: Boolean,
): Boolean = isRefreshing && hasContent && startedWithContent
