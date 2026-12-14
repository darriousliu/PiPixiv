package com.mrl.pixiv.common.util

import androidx.compose.runtime.Composable

@Composable
expect fun StatusBarVisibilityEffect(hidden: Boolean)

/**
 * 在单页作用域内覆盖系统状态栏与导航栏图标亮暗外观，离开页面时还原为当前应用深浅主题。
 *
 * @param lightSystemBars `true` 表示浅色背景需深色图标，`false` 表示深色背景需浅色图标，`null` 表示跟随当前应用深浅主题。
 * @param appDarkTheme 当前应用的实时深色模式状态，用于退出页面时正确还原。
 */
@Composable
expect fun SystemBarAppearanceEffect(
    lightSystemBars: Boolean?,
    appDarkTheme: Boolean,
)
