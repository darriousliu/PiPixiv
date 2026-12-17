package com.mrl.pixiv.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.dokar.sonner.ToasterState
import com.mrl.pixiv.common.router.NavigationManager

@Composable
internal actual fun HandleDeeplink(
    navigationManager: NavigationManager
) {
    // todo
}

@Composable
internal actual fun PlatformToastHost(
    toastState: ToasterState,
    modifier: Modifier,
) {
    SonnerToastMessage(toastState = toastState)
}