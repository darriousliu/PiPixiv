package com.mrl.pixiv.common.util

import platform.Foundation.NSLocale
import platform.Foundation.NSLocaleIdentifier
import platform.Foundation.NSNumber
import platform.Foundation.NSNumberFormatter
import platform.Foundation.NSNumberFormatterDecimalStyle
import platform.Foundation.countryCode
import platform.Foundation.currentLocale
import platform.Foundation.languageIdentifier
import platform.Foundation.localeIdentifier
import platform.Foundation.localeWithLocaleIdentifier
import platform.Foundation.numberWithLongLong
import platform.Foundation.preferredLanguages

actual object LocaleHelper {
    actual fun currentLanguageTag(): String =
        NSLocale.preferredLanguages.firstOrNull() as? String
            ?: NSLocale.currentLocale.localeIdentifier

    actual fun currentRegionCode(): String? {
        val current = NSLocale.currentLocale
        return current.countryCode?.takeIf { it.isNotBlank() }?.uppercase()
            ?: extractRegionCode(current.localeIdentifier)
    }

    actual fun formatCount(count: Long, languageTag: String): String = NSNumberFormatter().apply {
        locale = NSLocale.localeWithLocaleIdentifier(languageTag)
        numberStyle = NSNumberFormatterDecimalStyle
        usesGroupingSeparator = true
    }.stringFromNumber(NSNumber.numberWithLongLong(count)) ?: count.toString()

    actual fun getDisplayName(lang: String): String {
        val normalizedLang = when (lang) {
            "zh-CN" -> "zh-Hans"
            "zh-TW" -> "zh-Hant"
            else -> lang
        }

        return NSLocale.currentLocale.displayNameForKey(NSLocaleIdentifier, normalizedLang)
            ?: normalizedLang
    }

    actual fun getLocalizedDisplayName(lang: String?): String {
        if (lang == null) {
            return ""
        }

        val targetLangIdentifier = when (lang) {
            "" -> NSLocale.currentLocale.languageIdentifier
            "zh-CN" -> "zh-Hans"
            "zh-TW" -> "zh-Hant"
            else -> lang
        }

        val targetLocale = NSLocale.localeWithLocaleIdentifier(targetLangIdentifier)
        val displayName = targetLocale.displayNameForKey(NSLocaleIdentifier, targetLangIdentifier)
            ?: targetLangIdentifier

        return displayName.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
    }
}
