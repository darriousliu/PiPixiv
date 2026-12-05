package com.mrl.pixiv.common.compose.ui

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.ui.Modifier

actual fun Modifier.desktopTopAppBarScroll(
    scrollBehavior: TopAppBarScrollBehavior,
    scrollableState: ScrollableState,
): Modifier = this
