package com.mrl.pixiv.common.compose.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color

/**
 * 铺在页面底色上的内容容器：整体卡片、信息分组、分段列表、设置分组。
 *
 * 用 `surfaceContainerHigh`，浅色和深色下都和页面底色明显分开；卡片的 1dp 阴影照旧，只做轻微托起。
 */
val ColorScheme.cardContainer: Color get() = surfaceContainerHigh

/**
 * 内容容器里需要再高一级的底色：封面和缩略图的加载占位、头像占位、容器内的中性胶囊、容器内的强调行。
 *
 * 保证容器里的元素始终比容器高一级，不会看起来像在卡片上挖了个坑。
 */
val ColorScheme.cardInset: Color get() = surfaceContainerHighest
