package com.mrl.pixiv.common.compose.theme

import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** 独立内容卡片（ElevatedCard）的底色，比页面背景高两级，深色模式下也能和背景分开。 */
val ColorScheme.workCard: Color get() = surfaceContainerHigh

/** 作品卡内高一级的底色（卡片为 [workCard]），用于页数或 AI 徽标以及封面加载占位。 */
val ColorScheme.workCardInset: Color get() = surfaceContainerHighest

/** 页面上的分段卡与设置行使用同一底色，无阴影。 */
val ColorScheme.groupContainer: Color get() = surfaceContainer

/** 组内强调比页面分段卡高一级，用于缩略图、头像占位及强调行。 */
val ColorScheme.groupInset: Color get() = surfaceContainerHigh

/** 所有 ElevatedCard 统一使用的配色：底色取 [workCard]，阴影仍用默认 1dp。 */
@Composable
fun workCardColors(): CardColors =
    CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.workCard)

/**
 * 嵌在底部面板里的菜单组底色。面板默认底色和菜单组默认底色都是 surfaceContainerLow，
 * 深色模式下菜单会融进面板，所以面板内的 DropdownMenuGroup 升到与对话框同级的 surfaceContainerHigh。
 * 不在面板里的菜单仍用组件默认配色。
 */
val ColorScheme.sheetMenu: Color get() = surfaceContainerHigh
