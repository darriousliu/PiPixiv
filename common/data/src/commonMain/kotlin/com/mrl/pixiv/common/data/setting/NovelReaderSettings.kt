package com.mrl.pixiv.common.data.setting

import kotlinx.serialization.Serializable

/** 小说阅读器专用护眼纸张主题。 */
@Serializable
enum class NovelReaderTheme {
    SYSTEM,
    PAPER_WHITE,
    SEPIA,
    SAGE,
    OLED_NIGHT,
}

@Serializable
data class NovelReaderSettings(
    val fontSize: Int = DEFAULT_FONT_SIZE,
    val lineSpacingSp: Int = DEFAULT_LINE_SPACING_SP,
    val stickToBottomDuringTranslation: Boolean = DEFAULT_STICK_TO_BOTTOM_DURING_TRANSLATION,
    val theme: NovelReaderTheme = DEFAULT_THEME,
    val lastLightTheme: NovelReaderTheme = DEFAULT_LAST_LIGHT_THEME,
    val boldText: Boolean = DEFAULT_BOLD_TEXT,
    val firstLineIndent: Boolean = DEFAULT_FIRST_LINE_INDENT,
    val justifiedText: Boolean = DEFAULT_JUSTIFIED_TEXT,
    val keepScreenOn: Boolean = DEFAULT_KEEP_SCREEN_ON,
    val showImmersiveStatusBar: Boolean = DEFAULT_SHOW_IMMERSIVE_STATUS_BAR,
) {
    fun normalized(): NovelReaderSettings = copy(
        fontSize = fontSize.coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE),
        lineSpacingSp = lineSpacingSp.coerceIn(MIN_LINE_SPACING_SP, MAX_LINE_SPACING_SP),
        lastLightTheme = if (lastLightTheme == NovelReaderTheme.OLED_NIGHT) {
            DEFAULT_LAST_LIGHT_THEME
        } else {
            lastLightTheme
        },
    )

    /** 恢复阅读外观与排版参数到默认值，保留翻译相关偏好。 */
    fun resetTypography(): NovelReaderSettings = NovelReaderSettings(
        stickToBottomDuringTranslation = stickToBottomDuringTranslation,
    )

    /** 判断当前设置下阅读器是否处于深色背景。 */
    fun isDarkSurface(appDarkTheme: Boolean): Boolean = when (theme) {
        NovelReaderTheme.SYSTEM -> appDarkTheme
        NovelReaderTheme.OLED_NIGHT -> true
        NovelReaderTheme.PAPER_WHITE,
        NovelReaderTheme.SEPIA,
        NovelReaderTheme.SAGE -> false
    }

    /** 切换日/夜主题，切到纯黑前记住上次使用的日间纸张主题。 */
    fun toggleDayNight(appDarkTheme: Boolean): NovelReaderSettings {
        val current = normalized()
        return if (current.isDarkSurface(appDarkTheme)) {
            val targetLight = current.lastLightTheme.takeUnless {
                it == NovelReaderTheme.OLED_NIGHT || (it == NovelReaderTheme.SYSTEM && appDarkTheme)
            } ?: NovelReaderTheme.PAPER_WHITE
            current.copy(theme = targetLight)
        } else {
            val rememberedLight = when (current.theme) {
                NovelReaderTheme.PAPER_WHITE,
                NovelReaderTheme.SEPIA,
                NovelReaderTheme.SAGE -> current.theme
                NovelReaderTheme.SYSTEM,
                NovelReaderTheme.OLED_NIGHT -> current.lastLightTheme
            }
            current.copy(
                theme = NovelReaderTheme.OLED_NIGHT,
                lastLightTheme = rememberedLight,
            )
        }
    }

    /** 选择指定主题时，若为日间纸张主题则同步更新最近使用的日间主题记录。 */
    fun withTheme(newTheme: NovelReaderTheme): NovelReaderSettings = normalized().let { current ->
        val updatedLastLight = when (newTheme) {
            NovelReaderTheme.PAPER_WHITE,
            NovelReaderTheme.SEPIA,
            NovelReaderTheme.SAGE -> newTheme
            NovelReaderTheme.SYSTEM,
            NovelReaderTheme.OLED_NIGHT -> current.lastLightTheme
        }
        current.copy(
            theme = newTheme,
            lastLightTheme = updatedLastLight,
        )
    }

    companion object {
        const val DEFAULT_FONT_SIZE = 16
        const val MIN_FONT_SIZE = 10
        const val MAX_FONT_SIZE = 32

        const val DEFAULT_LINE_SPACING_SP = 0
        const val MIN_LINE_SPACING_SP = -10
        const val MAX_LINE_SPACING_SP = 10

        const val DEFAULT_STICK_TO_BOTTOM_DURING_TRANSLATION = false
        val DEFAULT_THEME = NovelReaderTheme.SYSTEM
        val DEFAULT_LAST_LIGHT_THEME = NovelReaderTheme.SEPIA
        const val DEFAULT_BOLD_TEXT = false
        const val DEFAULT_FIRST_LINE_INDENT = false
        const val DEFAULT_JUSTIFIED_TEXT = false
        const val DEFAULT_KEEP_SCREEN_ON = false
        const val DEFAULT_SHOW_IMMERSIVE_STATUS_BAR = false
    }
}
