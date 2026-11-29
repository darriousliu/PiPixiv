package com.mrl.pixiv.common.compose.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color

/** 插画、漫画、小说和外观样机等展示卡片的底色，搭配 1dp 阴影。 */
val ColorScheme.workCardContainer: Color get() = surfaceContainerHigh

/** 作品卡内高一级的底色，用于页数或 AI 徽标以及封面加载占位。 */
val ColorScheme.workCardInset: Color get() = surfaceContainerHighest

/** 设置行、信息分组、我的页身份卡及菜单的底色，无阴影。 */
val ColorScheme.groupContainer: Color get() = surfaceContainerLow

/** 分组内高一级的底色，用于缩略图、头像占位及组内强调行。 */
val ColorScheme.groupInset: Color get() = surfaceContainer
