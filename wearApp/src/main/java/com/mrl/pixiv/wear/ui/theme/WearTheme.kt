package com.mrl.pixiv.wear.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.dynamicColorScheme

/**
 * 手表端主题色。
 *
 * Pixiv 品牌蓝作为主色，保证在圆形屏幕上的对比度符合可读性要求。
 */
private val PixivBlue = Color(0xFF0096FA)
private val PixivBlueDim = Color(0xFF00527A)

/**
 * 应用主题。
 *
 * 优先使用 Wear OS 动态取色（跟随表盘/系统主题），
 * 不支持时回退到固定品牌色，保证在旧设备上也有可读的配色。
 *
 * @param dynamicColor 是否启用系统动态取色。
 */
@Composable
fun PiPixivWearTheme(
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme: ColorScheme = if (dynamicColor) {
        val context = androidx.compose.ui.platform.LocalContext.current
        // 动态取色在部分设备上不可用，返回 null 时回退到品牌配色。
        runCatching { dynamicColorScheme(context) }.getOrNull() ?: fallbackColorScheme()
    } else {
        fallbackColorScheme()
    }

    MaterialTheme(colorScheme = colorScheme, content = content)
}

/** 后备配色，用于不支持动态取色的设备。 */
private fun fallbackColorScheme(): ColorScheme = ColorScheme(
    primary = PixivBlue,
    onPrimary = Color.White,
    primaryContainer = PixivBlueDim,
    onPrimaryContainer = Color.White,
    secondary = Color(0xFF7FCFFF),
    onSecondary = Color.Black,
    background = Color.Black,
    onBackground = Color.White,
    surfaceContainer = Color(0xFF1C1C1C),
    onSurface = Color.White,
    onSurfaceVariant = Color(0xFFC4C4C4),
)
