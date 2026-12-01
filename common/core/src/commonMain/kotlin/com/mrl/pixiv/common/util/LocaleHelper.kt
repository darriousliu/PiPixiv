package com.mrl.pixiv.common.util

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
}
