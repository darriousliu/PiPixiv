package com.mrl.pixiv.common.util

import androidx.compose.runtime.Composable

@Composable
actual fun StatusBarVisibilityEffect(hidden: Boolean) = Unit

@Composable
actual fun SystemBarAppearanceEffect(
    lightSystemBars: Boolean?,
    appDarkTheme: Boolean,
) = Unit
