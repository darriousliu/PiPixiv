package com.mrl.pixiv.common.compose.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.mrl.pixiv.common.data.setting.NovelReaderTheme

/** 当前应用全局实际的深浅色状态，供单页主题退出时还原系统栏外观。 */
val LocalAppDarkTheme = staticCompositionLocalOf { false }

// 纸张阅读主题色板（design.md 第 5 节阅读器纸张主题例外，所有正文对比度均 >= 4.5:1）。
private val PaperWhiteSurface = Color(0xFFFAFAFA)
private val PaperWhiteOnSurface = Color(0xFF1C1B1F)
private val PaperWhiteOnSurfaceVariant = Color(0xFF49454F)
private val PaperWhitePrimaryFallback = Color(0xFF2E5B9A)
private val PaperWhiteOutline = Color(0xFF79747E)
private val PaperWhiteOutlineVariant = Color(0xFFD5D4DA)
private val PaperWhiteContainerLowest = Color(0xFFFFFFFF)
private val PaperWhiteContainerLow = Color(0xFFF4F4F6)
private val PaperWhiteContainer = Color(0xFFEEEDF1)
private val PaperWhiteContainerHigh = Color(0xFFE6E5EA)
private val PaperWhiteContainerHighest = Color(0xFFDFDEE4)

private val SepiaSurface = Color(0xFFF5ECD7)
private val SepiaOnSurface = Color(0xFF3A2E21)
private val SepiaOnSurfaceVariant = Color(0xFF615240)
private val SepiaPrimary = Color(0xFF7C4D1E)
private val SepiaPrimaryContainer = Color(0xFFEBD8B7)
private val SepiaOnPrimaryContainer = Color(0xFF2C1906)
private val SepiaSecondary = Color(0xFF6B5943)
private val SepiaSecondaryContainer = Color(0xFFE4D4B5)
private val SepiaOnSecondaryContainer = Color(0xFF36281A)
private val SepiaOutline = Color(0xFF8C7B65)
private val SepiaOutlineVariant = Color(0xFFD6C5A7)
private val SepiaContainerLowest = Color(0xFFFAF4E6)
private val SepiaContainerLow = Color(0xFFEFE4CA)
private val SepiaContainer = Color(0xFFE8DBBD)
private val SepiaContainerHigh = Color(0xFFDFCFAF)
private val SepiaContainerHighest = Color(0xFFD6C3A0)

private val SageSurface = Color(0xFFE3F0E1)
private val SageOnSurface = Color(0xFF1F3323)
private val SageOnSurfaceVariant = Color(0xFF445B48)
private val SagePrimary = Color(0xFF276340)
private val SagePrimaryContainer = Color(0xFFC5E0C7)
private val SageOnPrimaryContainer = Color(0xFF0C2918)
private val SageSecondary = Color(0xFF4B6350)
private val SageSecondaryContainer = Color(0xFFCBE0CA)
private val SageOnSecondaryContainer = Color(0xFF1A2E1E)
private val SageOutline = Color(0xFF6F8472)
private val SageOutlineVariant = Color(0xFFB9CEB8)
private val SageContainerLowest = Color(0xFFEEF6ED)
private val SageContainerLow = Color(0xFFD9E8D7)
private val SageContainer = Color(0xFFCFE1CD)
private val SageContainerHigh = Color(0xFFC3D8C1)
private val SageContainerHighest = Color(0xFFB7CEB5)

private val OledOnSurface = Color(0xFFD8D8DC)
private val OledOnSurfaceVariant = Color(0xFF9A9AA2)
private val OledPrimaryFallback = Color(0xFFA8C7FA)
private val OledOnPrimary = Color(0xFF062E6F)
private val OledPrimaryContainer = Color(0xFF1B3A63)
private val OledOnPrimaryContainer = Color(0xFFD3E3FD)
private val OledSecondary = Color(0xFFBDC2D1)
private val OledSecondaryContainer = Color(0xFF25262C)
private val OledOnSecondaryContainer = Color(0xFFDCE0EC)
private val OledOutline = Color(0xFF6E6E78)
private val OledOutlineVariant = Color(0xFF2F2F37)
private val OledContainerLow = Color(0xFF101013)
private val OledContainer = Color(0xFF16161A)
private val OledContainerHigh = Color(0xFF202026)
private val OledContainerHighest = Color(0xFF2A2A32)

/** 生成指定小说阅读主题的完整 M3 配色方案，保证容器色阶与对比度协调。 */
fun buildNovelReaderColorScheme(
    theme: NovelReaderTheme,
    appColorScheme: ColorScheme,
): ColorScheme = when (theme) {
    NovelReaderTheme.SYSTEM -> appColorScheme

    NovelReaderTheme.PAPER_WHITE -> {
        val base = expressiveLightColorScheme()
        val usablePrimary = appColorScheme.primary.takeIf { it.luminance() < 0.32f }
            ?: PaperWhitePrimaryFallback
        base.copy(
            primary = usablePrimary,
            onPrimary = Color.White,
            background = PaperWhiteSurface,
            onBackground = PaperWhiteOnSurface,
            surface = PaperWhiteSurface,
            onSurface = PaperWhiteOnSurface,
            surfaceVariant = PaperWhiteContainerHigh,
            onSurfaceVariant = PaperWhiteOnSurfaceVariant,
            surfaceDim = PaperWhiteContainerHigh,
            surfaceBright = PaperWhiteContainerLowest,
            surfaceContainerLowest = PaperWhiteContainerLowest,
            surfaceContainerLow = PaperWhiteContainerLow,
            surfaceContainer = PaperWhiteContainer,
            surfaceContainerHigh = PaperWhiteContainerHigh,
            surfaceContainerHighest = PaperWhiteContainerHighest,
            outline = PaperWhiteOutline,
            outlineVariant = PaperWhiteOutlineVariant,
        )
    }

    NovelReaderTheme.SEPIA -> {
        expressiveLightColorScheme().copy(
            primary = SepiaPrimary,
            onPrimary = Color.White,
            primaryContainer = SepiaPrimaryContainer,
            onPrimaryContainer = SepiaOnPrimaryContainer,
            secondary = SepiaSecondary,
            onSecondary = Color.White,
            secondaryContainer = SepiaSecondaryContainer,
            onSecondaryContainer = SepiaOnSecondaryContainer,
            background = SepiaSurface,
            onBackground = SepiaOnSurface,
            surface = SepiaSurface,
            onSurface = SepiaOnSurface,
            surfaceVariant = SepiaContainerHigh,
            onSurfaceVariant = SepiaOnSurfaceVariant,
            surfaceDim = SepiaContainerHighest,
            surfaceBright = SepiaContainerLowest,
            surfaceContainerLowest = SepiaContainerLowest,
            surfaceContainerLow = SepiaContainerLow,
            surfaceContainer = SepiaContainer,
            surfaceContainerHigh = SepiaContainerHigh,
            surfaceContainerHighest = SepiaContainerHighest,
            outline = SepiaOutline,
            outlineVariant = SepiaOutlineVariant,
        )
    }

    NovelReaderTheme.SAGE -> {
        expressiveLightColorScheme().copy(
            primary = SagePrimary,
            onPrimary = Color.White,
            primaryContainer = SagePrimaryContainer,
            onPrimaryContainer = SageOnPrimaryContainer,
            secondary = SageSecondary,
            onSecondary = Color.White,
            secondaryContainer = SageSecondaryContainer,
            onSecondaryContainer = SageOnSecondaryContainer,
            background = SageSurface,
            onBackground = SageOnSurface,
            surface = SageSurface,
            onSurface = SageOnSurface,
            surfaceVariant = SageContainerHigh,
            onSurfaceVariant = SageOnSurfaceVariant,
            surfaceDim = SageContainerHighest,
            surfaceBright = SageContainerLowest,
            surfaceContainerLowest = SageContainerLowest,
            surfaceContainerLow = SageContainerLow,
            surfaceContainer = SageContainer,
            surfaceContainerHigh = SageContainerHigh,
            surfaceContainerHighest = SageContainerHighest,
            outline = SageOutline,
            outlineVariant = SageOutlineVariant,
        )
    }

    NovelReaderTheme.OLED_NIGHT -> {
        val usablePrimary = appColorScheme.primary.takeIf { it.luminance() > 0.30f }
            ?: OledPrimaryFallback
        darkColorScheme().copy(
            primary = usablePrimary,
            onPrimary = OledOnPrimary,
            primaryContainer = OledPrimaryContainer,
            onPrimaryContainer = OledOnPrimaryContainer,
            secondary = OledSecondary,
            onSecondary = Color.Black,
            secondaryContainer = OledSecondaryContainer,
            onSecondaryContainer = OledOnSecondaryContainer,
            background = Color.Black,
            onBackground = OledOnSurface,
            surface = Color.Black,
            onSurface = OledOnSurface,
            surfaceVariant = OledContainerHigh,
            onSurfaceVariant = OledOnSurfaceVariant,
            surfaceDim = Color.Black,
            surfaceBright = OledContainerHighest,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = OledContainerLow,
            surfaceContainer = OledContainer,
            surfaceContainerHigh = OledContainerHigh,
            surfaceContainerHighest = OledContainerHighest,
            outline = OledOutline,
            outlineVariant = OledOutlineVariant,
        )
    }
}

/** 阅读器纸张主题色板预览圆点用背景/文字配色对。 */
fun novelReaderThemeSwatchColors(
    theme: NovelReaderTheme,
    appColorScheme: ColorScheme,
): Pair<Color, Color> {
    val scheme = buildNovelReaderColorScheme(theme, appColorScheme)
    return scheme.surface to scheme.onSurface
}

/** 阅读器专用作用域主题包装器，使阅读页正文、工具栏和弹层共享同一纸张配色。 */
@Composable
fun NovelReaderThemeScope(
    theme: NovelReaderTheme,
    content: @Composable () -> Unit,
) {
    val appColorScheme = MaterialTheme.colorScheme
    val readerColorScheme = remember(theme, appColorScheme) {
        buildNovelReaderColorScheme(theme, appColorScheme)
    }
    MaterialExpressiveTheme(
        colorScheme = readerColorScheme,
        content = content,
    )
}
