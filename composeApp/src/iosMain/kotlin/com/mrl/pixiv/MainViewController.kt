package com.mrl.pixiv

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.uikit.LocalUIViewController
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.ComposeUIViewController
import coil3.PlatformContext
import com.mrl.pixiv.common.analytics.FLAVOR
import com.mrl.pixiv.common.compose.LocalKeyEventFlow
import com.mrl.pixiv.common.data.setting.SettingTheme
import com.mrl.pixiv.common.network.ImageClient
import com.mrl.pixiv.common.network.RoutedHttpClient
import com.mrl.pixiv.common.network.imageNetworkFetcher
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.SettingRepository.collectAsStateWithLifecycle
import com.mrl.pixiv.common.util.AppUtil
import com.mrl.pixiv.common.util.LocalStatusBarStyleController
import com.mrl.pixiv.common.util.LocalStatusBarVisibilityController
import com.mrl.pixiv.common.util.LocaleHelper
import com.mrl.pixiv.common.util.resolveAppLayoutDirection
import io.ktor.client.HttpClient
import kotlinx.coroutines.flow.MutableSharedFlow
import org.koin.compose.koinInject
import org.koin.core.qualifier.named
import platform.UIKit.UISemanticContentAttributeForceLeftToRight
import platform.UIKit.UISemanticContentAttributeForceRightToLeft

fun MainViewController(
    onStatusBarVisibilityChange: (Boolean) -> Unit,
    onStatusBarStyleChange: (Int) -> Unit = {},
) = run {
    // 外接键盘的 Esc 已由 Compose 内置的返回输入交给返回处理器，不经过这里。
    // 以后若向这里写入按键，须跳过 Esc，否则 EscBackHandler 会再返回一次。
    val keyStateFlow = MutableSharedFlow<KeyEvent>()
    AppUtil.init(PlatformContext.INSTANCE, FLAVOR)
    ComposeUIViewController {
        LaunchedEffect(Unit) {
            IosBackgroundDownloads.reconnectPending()
        }
        val appLanguage by SettingRepository.userPreferenceFlow.collectAsStateWithLifecycle { appLanguage }
        val layoutDirection = resolveAppLayoutDirection(
            appLanguage = appLanguage,
            fallbackLanguageTag = LocaleHelper.currentLanguageTag(),
        )
        val uiViewController = LocalUIViewController.current
        // 同步原生容器视图方向，使 iOS 侧滑返回手势与宿主视图方向在切换语言后立即生效。
        LaunchedEffect(uiViewController, layoutDirection) {
            val targetAttribute = when (layoutDirection) {
                LayoutDirection.Rtl -> UISemanticContentAttributeForceRightToLeft
                LayoutDirection.Ltr -> UISemanticContentAttributeForceLeftToRight
            }
            if (uiViewController.view.semanticContentAttribute != targetAttribute) {
                uiViewController.view.semanticContentAttribute = targetAttribute
            }
        }
        CompositionLocalProvider(
            LocalKeyEventFlow provides keyStateFlow,
            LocalStatusBarVisibilityController provides onStatusBarVisibilityChange,
            LocalStatusBarStyleController provides onStatusBarStyleChange,
        ) {
            val imageHttpClient = koinInject<RoutedHttpClient<HttpClient>>(named<ImageClient>())
            val theme by SettingRepository.userPreferenceFlow.collectAsStateWithLifecycle { theme }
            App(
                darkTheme = when (theme) {
                    SettingTheme.LIGHT.name -> false
                    SettingTheme.DARK.name -> true
                    SettingTheme.SYSTEM.name -> isSystemInDarkTheme()
                    else -> isSystemInDarkTheme()
                },
                imageLoaderBuilder = {
                    this.components {
                        add(imageNetworkFetcher(imageHttpClient))
                    }
                }
            )
        }
    }
}
