package com.mrl.pixiv.common.data.setting

import com.mrl.pixiv.common.data.AppViewMode
import com.mrl.pixiv.common.data.manga.MangaTranslationSettings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AccountPreferenceSplitTest {
    private val json = Json { encodeDefaults = true }

    @Test
    fun deviceAndAccountSettingsCoverEverySerializedKeyExactlyOnce() {
        val allKeys = json.encodeToJsonElement(UserPreference.serializer(), UserPreference()).jsonObject.keys
        val deviceKeys = json.encodeToJsonElement(DevicePreference.serializer(), DevicePreference()).jsonObject.keys
        val accountKeys = json.encodeToJsonElement(AccountPreference.serializer(), AccountPreference()).jsonObject.keys

        assertEquals(allKeys, deviceKeys + accountKeys)
        assertTrue(deviceKeys.intersect(accountKeys).isEmpty())
    }

    @Test
    fun splittingAndMergingPreservesEveryNonDefaultValue() {
        val preference = UserPreference(
            appLanguage = "ja",
            theme = SettingTheme.DARK.name,
            enableBypassSniffing = true,
            bypassSetting = UserPreference.BypassSetting.Proxy("example.invalid", 1080),
            isR18Enabled = true,
            imageHost = "images.example.invalid",
            hasShowBookmarkTip = true,
            downloadSubFolderByUser = true,
            maxConcurrentDownloads = 4,
            spanCountPortrait = 3,
            spanCountLandscape = 5,
            fileNameFormat = "{title}",
            defaultPrivateBookmark = true,
            readClipboardOnSearch = true,
            appViewMode = AppViewMode.NOVEL,
            collectionViewMode = AppViewMode.NOVEL,
            historyViewMode = AppViewMode.NOVEL,
            readingTab = ReadingTab.MANGA_WATCHLIST,
            aiTranslationConfig = AiTranslationConfig(apiKey = "fixture-key"),
            mangaTranslationSettings = MangaTranslationSettings(
                prefetchEnabled = true,
                detailUseOriginalImage = false,
            ),
            browsingSettings = BrowsingSettings(previewImageQuality = PreviewImageQuality.HIGH),
            searchSettings = SearchSettings(searchResultDisplayMode = SearchResultDisplayMode.PAGED),
            historySettings = HistorySettings(maxEntries = 300),
            novelReaderSettings = NovelReaderSettings(fontSize = 22),
            useLiquidGlassNavigation = false,
            appApiProxyHost = "api.example.invalid",
            desktopUiScale = 1.25f,
            appearance = AppearanceSettings(
                themeColor = ThemeColor.CUSTOM.name,
                customColor = 0xFF207585,
                paletteStyle = AppPaletteStyle.FIDELITY.name,
                amoledDark = true,
            ),
        )
        val defaults = json.encodeToJsonElement(UserPreference.serializer(), UserPreference()).jsonObject
        val populated = json.encodeToJsonElement(UserPreference.serializer(), preference).jsonObject
        assertTrue(defaults.all { (key, value) -> populated[key] != value })

        assertEquals(preference.appearance, preference.toDevicePreference().appearance)
        assertEquals(preference, preference.toDevicePreference().toUserPreference(preference.toAccountPreference()))
    }

    @Test
    fun desktopUiScaleNormalizationAndLegacyDefaultsStayInBounds() {
        assertEquals(DESKTOP_UI_SCALE_DEFAULT, json.decodeFromString<UserPreference>("{}").desktopUiScale)
        assertEquals(DESKTOP_UI_SCALE_DEFAULT, normalizeDesktopUiScale(Float.NaN))
        assertEquals(DESKTOP_UI_SCALE_DEFAULT, normalizeDesktopUiScale(Float.POSITIVE_INFINITY))
        assertEquals(DESKTOP_UI_SCALE_MIN, normalizeDesktopUiScale(0.5f))
        assertEquals(DESKTOP_UI_SCALE_MAX, normalizeDesktopUiScale(2.5f))
        assertEquals(1.25f, normalizeDesktopUiScale(1.254f))
        assertEquals(1.10f, stepUpDesktopUiScale(1.0f))
        assertEquals(1.25f, stepUpDesktopUiScale(1.15f))
        assertEquals(DESKTOP_UI_SCALE_MAX, stepUpDesktopUiScale(DESKTOP_UI_SCALE_MAX))
        assertEquals(0.90f, stepDownDesktopUiScale(1.0f))
        assertEquals(1.10f, stepDownDesktopUiScale(1.15f))
        assertEquals(DESKTOP_UI_SCALE_MIN, stepDownDesktopUiScale(DESKTOP_UI_SCALE_MIN))
        assertTrue(json.decodeFromString<UserPreference>("{}").mangaTranslationSettings.detailUseOriginalImage)
        assertEquals(
            UserPreference.DEFAULT_MAX_CONCURRENT_DOWNLOADS,
            json.decodeFromString<UserPreference>("{}").maxConcurrentDownloads,
        )
        assertEquals(UserPreference.MIN_CONCURRENT_DOWNLOADS, normalizeMaxConcurrentDownloads(0))
        assertEquals(UserPreference.MAX_CONCURRENT_DOWNLOADS, normalizeMaxConcurrentDownloads(9))
        assertEquals(2, normalizeMaxConcurrentDownloads(UserPreference.DEFAULT_MAX_CONCURRENT_DOWNLOADS))
    }
}
