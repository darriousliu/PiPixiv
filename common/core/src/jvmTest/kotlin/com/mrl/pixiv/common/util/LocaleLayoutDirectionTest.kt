package com.mrl.pixiv.common.util

import androidx.compose.ui.unit.LayoutDirection
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocaleLayoutDirectionTest {
    @Test
    fun detectsRtlAndLtrLanguageTags() {
        assertTrue(isRtlLanguageTag("ar"))
        assertTrue(isRtlLanguageTag("ar-SA"))
        assertTrue(isRtlLanguageTag("ar_EG@calendar=gregorian"))
        assertTrue(isRtlLanguageTag("he"))
        assertTrue(isRtlLanguageTag("ku-Arab"))

        assertFalse(isRtlLanguageTag("ku-Latn"))
        assertFalse(isRtlLanguageTag("zh-Hans-CN"))
        assertFalse(isRtlLanguageTag("en"))
        assertFalse(isRtlLanguageTag("ja"))
        assertFalse(isRtlLanguageTag(null))
        assertFalse(isRtlLanguageTag(""))
    }

    @Test
    fun resolvesAppLayoutDirectionWithFallback() {
        // 显式选择阿拉伯语覆盖 LTR 系统语言
        assertEquals(
            LayoutDirection.Rtl,
            resolveAppLayoutDirection(appLanguage = "ar", fallbackLanguageTag = "zh-CN"),
        )
        // 显式选择英语覆盖 RTL 系统语言
        assertEquals(
            LayoutDirection.Ltr,
            resolveAppLayoutDirection(appLanguage = "en", fallbackLanguageTag = "ar-SA"),
        )
        // 跟随系统（null）时回退到系统语言方向
        assertEquals(
            LayoutDirection.Rtl,
            resolveAppLayoutDirection(appLanguage = null, fallbackLanguageTag = "ar-SA"),
        )
        assertEquals(
            LayoutDirection.Ltr,
            resolveAppLayoutDirection(appLanguage = null, fallbackLanguageTag = "zh-CN"),
        )
    }

    @Test
    fun desktopLocaleSwitchesAndRestoresSystemDefault() {
        val original = Locale.getDefault()
        try {
            // 先通过 null 锚定初始系统默认 Locale，避免受其他测试状态影响
            val baseline = applyDesktopAppLocale(null)
            assertEquals(baseline, Locale.getDefault())

            val arabic = applyDesktopAppLocale("ar")
            assertEquals("ar", arabic.language)
            assertEquals(arabic, Locale.getDefault())

            val restored = applyDesktopAppLocale(null)
            assertEquals(baseline, restored)
            assertEquals(baseline, Locale.getDefault())
        } finally {
            Locale.setDefault(original)
        }
    }

    @Test
    fun extractsRegionCodeAndMatchesMainlandChinaOnly() {
        assertEquals("CN", extractRegionCode("zh-CN"))
        assertEquals("CN", extractRegionCode("zh-Hans-CN"))
        assertEquals("CN", extractRegionCode("en_CN"))
        assertEquals("CN", extractRegionCode("zh_CN@calendar=chinese"))
        assertEquals("CN", extractRegionCode("zh-Hans-CN-u-ca-gregory"))
        assertEquals("TW", extractRegionCode("zh-Hant-TW"))
        assertEquals("HK", extractRegionCode("zh-HK"))
        assertEquals("SG", extractRegionCode("zh-Hans-SG"))
        assertNull(extractRegionCode("zh-Hans"))
        assertNull(extractRegionCode("en-u-rg-cnzzzz"))
        assertNull(extractRegionCode(null))

        assertTrue(isMainlandChinaRegion("CN"))
        assertTrue(isMainlandChinaRegion("cn"))
        assertFalse(isMainlandChinaRegion("TW"))
        assertFalse(isMainlandChinaRegion("HK"))
        assertFalse(isMainlandChinaRegion("MO"))
        assertFalse(isMainlandChinaRegion("SG"))
        assertFalse(isMainlandChinaRegion("US"))
        assertFalse(isMainlandChinaRegion(null))
    }
}
