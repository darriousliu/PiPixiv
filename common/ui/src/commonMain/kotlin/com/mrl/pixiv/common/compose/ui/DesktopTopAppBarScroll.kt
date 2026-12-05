package com.mrl.pixiv.common.compose.ui

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.ui.Modifier

/** 将桌面列表到顶后的滚轮和触控板位移交给顶栏，配合顶栏原有的嵌套滚动连接使用。 */
expect fun Modifier.desktopTopAppBarScroll(
    scrollBehavior: TopAppBarScrollBehavior,
    scrollableState: ScrollableState,
): Modifier
