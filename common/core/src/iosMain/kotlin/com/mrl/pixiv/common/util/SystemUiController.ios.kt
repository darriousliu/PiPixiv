package com.mrl.pixiv.common.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf

/** iOS 状态栏图标样式协议：0 跟随系统/宿主，1 深色图标（浅色纸张），2 浅色图标（深色背景）。 */
const val IOS_STATUS_BAR_STYLE_DEFAULT = 0
const val IOS_STATUS_BAR_STYLE_DARK_CONTENT = 1
const val IOS_STATUS_BAR_STYLE_LIGHT_CONTENT = 2

// Each SwiftUI scene supplies its own status bar controller to the Compose tree.
val LocalStatusBarVisibilityController = staticCompositionLocalOf<(Boolean) -> Unit> { {} }

// 由 SwiftUI/UIKit 宿主提供状态栏图标样式控制，避免使用 .preferredColorScheme 影响 Compose 深浅主题。
val LocalStatusBarStyleController = staticCompositionLocalOf<(Int) -> Unit> { {} }

@Composable
actual fun StatusBarVisibilityEffect(hidden: Boolean) {
    val setStatusBarHidden = LocalStatusBarVisibilityController.current
    DisposableEffect(setStatusBarHidden, hidden) {
        setStatusBarHidden(hidden)
        onDispose {
            setStatusBarHidden(false)
        }
    }
}

@Composable
actual fun SystemBarAppearanceEffect(
    lightSystemBars: Boolean?,
    appDarkTheme: Boolean,
) {
    val setStatusBarStyle = LocalStatusBarStyleController.current
    val style = when (lightSystemBars) {
        true -> IOS_STATUS_BAR_STYLE_DARK_CONTENT
        false -> IOS_STATUS_BAR_STYLE_LIGHT_CONTENT
        null -> IOS_STATUS_BAR_STYLE_DEFAULT
    }
    DisposableEffect(setStatusBarStyle, style) {
        setStatusBarStyle(style)
        onDispose {
            setStatusBarStyle(IOS_STATUS_BAR_STYLE_DEFAULT)
        }
    }
}
