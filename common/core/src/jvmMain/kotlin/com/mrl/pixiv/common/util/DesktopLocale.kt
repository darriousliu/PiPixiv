package com.mrl.pixiv.common.util

import java.util.Locale

private val initialSystemLocale: Locale = Locale.getDefault()

/**
 * 桌面端同步 JVM 默认 [Locale]；当 [appLanguage] 为空（跟随系统）时恢复进程启动时的系统默认 [Locale]。
 */
fun applyDesktopAppLocale(appLanguage: String?): Locale {
    val normalized = appLanguage?.trim()?.takeIf { it.isNotEmpty() }
    val targetLocale = if (normalized == null) {
        initialSystemLocale
    } else {
        Locale.forLanguageTag(normalized)
    }
    if (Locale.getDefault() != targetLocale) {
        Locale.setDefault(targetLocale)
    }
    return targetLocale
}
