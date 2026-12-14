package com.mrl.pixiv.common.util

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

@Composable
actual fun StatusBarVisibilityEffect(hidden: Boolean) {
    val view = LocalView.current
    val activity = LocalActivity.current
    DisposableEffect(view, activity, hidden) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        if (hidden) {
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }

        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

@Composable
actual fun SystemBarAppearanceEffect(
    lightSystemBars: Boolean?,
    appDarkTheme: Boolean,
) {
    val view = LocalView.current
    val activity = LocalActivity.current
    val currentAppDarkTheme by rememberUpdatedState(appDarkTheme)
    val effectiveLightBars = lightSystemBars ?: !appDarkTheme
    DisposableEffect(view, activity, effectiveLightBars) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.isAppearanceLightStatusBars = effectiveLightBars
        controller?.isAppearanceLightNavigationBars = effectiveLightBars

        onDispose {
            // 退出页面时按当前应用实时深浅色还原，避免停留期间系统主题切换后误还原成进页旧值。
            val restoreLightBars = !currentAppDarkTheme
            controller?.isAppearanceLightStatusBars = restoreLightBars
            controller?.isAppearanceLightNavigationBars = restoreLightBars
        }
    }
}
