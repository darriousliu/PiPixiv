package com.mrl.pixiv.navigation

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dokar.sonner.ToasterState
import com.mrl.pixiv.common.router.DestinationsDeepLink
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.util.ToastUtil
import com.mrl.pixiv.splash.SplashViewModel
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal actual fun HandleDeeplink(
    navigationManager: NavigationManager
) {
    val splashViewModel: SplashViewModel =
        koinViewModel(viewModelStoreOwner = LocalActivity.current as ComponentActivity)
    val intent = splashViewModel.intent.collectAsStateWithLifecycle().value
    LaunchedEffect(intent) {
        if (intent != null) {
            intent.dataString
                ?.let { DestinationsDeepLink.resolve(it) ?: DestinationsDeepLink.findLinks(it).singleOrNull() }
                ?.toDestination()
                ?.let(navigationManager::navigateDeepLink)
            splashViewModel.consumeIntent(intent)
        }
    }
}

@Composable
internal actual fun PlatformToastHost(
    toastState: ToasterState,
    modifier: Modifier,
) {
    // Android 端不使用 compose-sonner 的全屏 Popup，避免 Popup 销毁时 PointerInteropFilter.onCancel
    // 在 Recomposer.applyChanges 期间同步回调宿主 AndroidComposeView.dispatchTouchEvent 触发崩溃。
    val controller = rememberInWindowToastController()
    LaunchedEffect(controller) {
        ToastUtil.toastFlow.collect { toast ->
            controller.show(toast)
        }
    }
    InWindowToastHost(
        controller = controller,
        modifier = modifier,
        darkTheme = isSystemInDarkTheme(),
        richColors = true,
        showCloseButton = true,
        messageSlot = { ToastMessageContent(it) },
    )
}
