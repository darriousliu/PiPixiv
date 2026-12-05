package com.mrl.pixiv.common.compose.ui

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
internal actual fun Modifier.desktopPullToRefreshScroll(
    scrollableState: ScrollableState?,
    refreshState: PullToRefreshState,
    isRefreshing: Boolean,
): Modifier = this
