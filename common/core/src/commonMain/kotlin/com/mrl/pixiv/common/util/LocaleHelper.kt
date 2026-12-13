package com.mrl.pixiv.common.util

import androidx.compose.ui.unit.LayoutDirection

private val RTL_LANGUAGE_CODES = setOf(
    "ar",
    "arc",
    "ckb",
    "dv",
    "fa",
    "he",
    "iw",
    "ji",
    "nqo",
    "ps",
    "sd",
    "syr",
    "ug",
    "ur",
    "yi",
)

private val RTL_SCRIPT_CODES = setOf(
    "adlm",
    "arab",
    "hebr",
    "mand",
    "mend",
    "nkoo",
    "rohg",
    "samr",
    "syrc",
    "thaa",
    "yezi",
)

/**
 * Utility class to change the application's language in runtime.
 */
expect object LocaleHelper {
    fun getDisplayName(lang: String): String

    /** 使用界面语言对应的数字与分组符显示计数。 */
    fun formatCount(count: Long, languageTag: String): String

    /**
     * Returns display name of a string language code.
     *
     * @param lang empty for system language
     */
    fun getLocalizedDisplayName(lang: String?): String

    /** 读取当前首选语言的 BCP 47 标签，供非 Composable 代码使用；不会随语言切换自动通知。 */
    fun currentLanguageTag(): String

    /** 读取系统当前地区码（ISO 3166-1 alpha-2，如 `CN`、`US`），未知时返回 null。 */
    fun currentRegionCode(): String?
}

/**
 * 从 BCP 47 或平台 Locale 标识（如 `zh-Hans-CN`、`en_CN`、`zh_CN@calendar=gregorian`）中提取 2 位地区码。
 */
fun extractRegionCode(localeTag: String?): String? {
    val normalized = localeTag
        ?.substringBefore('@')
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: return null
    val subtags = normalized.split('-', '_').filter { it.isNotEmpty() }
    for (index in 1 until subtags.size) {
        val subtag = subtags[index]
        // 单字符扩展前缀（如 u / t / x）之后不再是语言/文字/地区子标签。
        if (subtag.length == 1) break
        if (subtag.length == 2 && subtag.all { it in 'A'..'Z' || it in 'a'..'z' }) {
            return subtag.uppercase()
        }
    }
    return null
}

/** 判断地区码是否属于中国大陆（ISO 3166-1 alpha-2：`CN`）。 */
fun isMainlandChinaRegion(regionCode: String?): Boolean =
    regionCode?.trim()?.equals("CN", ignoreCase = true) == true

/**
 * 判断 BCP 47 或平台语言标签是否对应从右到左（RTL）文字方向。
 * 若标签显式包含 4 字母文字子标签（如 `ku-Arab`、`ku-Latn`），优先以文字子标签为准。
 */
fun isRtlLanguageTag(languageTag: String?): Boolean {
    val normalized = languageTag
        ?.substringBefore('@')
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: return false
    val subtags = normalized.split('-', '_').filter { it.isNotEmpty() }
    if (subtags.isEmpty()) return false

    val primaryLanguage = subtags.first().lowercase()
    for (index in 1 until subtags.size) {
        val subtag = subtags[index]
        // 单字符子标签（如 u / t / x）之后为扩展段，不再包含文字子标签。
        if (subtag.length == 1) break
        if (subtag.length == 4 && subtag.all { it in 'A'..'Z' || it in 'a'..'z' }) {
            return subtag.lowercase() in RTL_SCRIPT_CODES
        }
    }
    return primaryLanguage in RTL_LANGUAGE_CODES
}

/**
 * 根据应用内语言设置解析布局方向；未指定应用语言（跟随系统）时回退到 [fallbackLanguageTag]。
 */
fun resolveAppLayoutDirection(
    appLanguage: String?,
    fallbackLanguageTag: String = LocaleHelper.currentLanguageTag(),
): LayoutDirection {
    val effectiveLanguageTag = appLanguage?.trim()?.takeIf { it.isNotEmpty() } ?: fallbackLanguageTag
    return if (isRtlLanguageTag(effectiveLanguageTag)) LayoutDirection.Rtl else LayoutDirection.Ltr
}
