package com.mrl.pixiv.common.repository

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.data.AppViewMode
import com.mrl.pixiv.common.data.manga.MangaTranslationSettings
import com.mrl.pixiv.common.data.setting.AccountPreference
import com.mrl.pixiv.common.data.setting.AiTranslationConfig
import com.mrl.pixiv.common.data.setting.AppearanceSettings
import com.mrl.pixiv.common.data.setting.BrowsingSettings
import com.mrl.pixiv.common.data.setting.DevicePreference
import com.mrl.pixiv.common.data.setting.HistorySettings
import com.mrl.pixiv.common.data.setting.NovelReaderSettings
import com.mrl.pixiv.common.data.setting.SearchFilterPreferences
import com.mrl.pixiv.common.data.setting.SearchSettings
import com.mrl.pixiv.common.data.setting.SettingTheme
import com.mrl.pixiv.common.data.setting.UserPreference
import com.mrl.pixiv.common.data.setting.normalizeDesktopUiScale
import com.mrl.pixiv.common.data.setting.normalizeMaxConcurrentDownloads
import com.mrl.pixiv.common.data.setting.toAccountPreference
import com.mrl.pixiv.common.data.setting.toDevicePreference
import com.mrl.pixiv.common.data.setting.toUserPreference
import com.mrl.pixiv.common.mmkv.AccountMMKVProperty
import com.mrl.pixiv.common.mmkv.AccountScoped
import com.mrl.pixiv.common.mmkv.AccountStore
import com.mrl.pixiv.common.mmkv.MMKVApp
import com.mrl.pixiv.common.mmkv.MMKVOwner
import com.mrl.pixiv.common.mmkv.MMKVStorageException
import com.mrl.pixiv.common.mmkv.mmkvBool
import com.mrl.pixiv.common.mmkv.mmkvOwner
import com.mrl.pixiv.common.mmkv.mmkvSerializable
import com.mrl.pixiv.common.mmkv.withAccountStorageLock
import com.mrl.pixiv.common.util.LocaleHelper
import com.mrl.pixiv.common.util.isMainlandChinaRegion
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

val requireUserPreferenceValue: UserPreference
    get() = SettingRepository.userPreferenceFlow.value

val requireUserPreferenceFlow
    get() = SettingRepository.userPreferenceFlow

internal const val DEVICE_PREFERENCE_KEY = "devicePreference"
internal const val ACCOUNT_PREFERENCE_KEY = "accountPreference"
internal const val FRESH_INSTALL_DEFAULT_ECH_KEY = "freshInstallDefaultEch"

private fun defaultDevicePreference(app: MMKVOwner): DevicePreference =
    if (app.mmkvBool(false).read(app, FRESH_INSTALL_DEFAULT_ECH_KEY)) {
        DevicePreference(bypassSetting = UserPreference.BypassSetting.ECH())
    } else {
        DevicePreference()
    }

fun readDevicePreference(app: MMKVOwner, legacy: MMKVOwner): DevicePreference =
    when {
        app.contains(DEVICE_PREFERENCE_KEY) ->
            app.mmkvSerializable(DevicePreference()).read(app, DEVICE_PREFERENCE_KEY)
        legacy.contains("userPreference") ->
            legacy.mmkvSerializable(UserPreference()).read(legacy, "userPreference").toDevicePreference()
        else -> defaultDevicePreference(app)
    }

/**
 * 读取设备级设置；仅在全新安装（应用与旧版存储均为空）时记录地区默认网络方案标记并落盘，
 * 不提前写入 `devicePreference`，以便老用户升级不被静默切换、后续切换系统地区不覆盖默认值，
 * 同时允许全新安装后尚未主动修改设备偏好的用户继续通过旧数据包恢复原有设备设置。
 */
fun initializeOrReadDevicePreference(
    app: MMKVOwner,
    legacy: MMKVOwner,
    regionCode: () -> String? = LocaleHelper::currentRegionCode,
): DevicePreference {
    if (app.contains(DEVICE_PREFERENCE_KEY) || legacy.contains("userPreference")) {
        return readDevicePreference(app, legacy)
    }
    if (app.isEmpty() && legacy.isEmpty()) {
        app.mmkvBool(false).write(app, FRESH_INSTALL_DEFAULT_ECH_KEY, isMainlandChinaRegion(regionCode()))
        app.sync()
        return defaultDevicePreference(app)
    }
    return readDevicePreference(app, legacy)
}

private val accountPreferenceField = AccountStore.mmkvSerializable(AccountPreference())

fun readAccountPreference(owner: MMKVOwner): AccountPreference =
    accountPreferenceField.read(owner, ACCOUNT_PREFERENCE_KEY)

object SettingRepository : MMKVApp, AccountScoped {
    private val deviceField = mmkvSerializable(DevicePreference())
    private val legacy = mmkvOwner("pixiv.user")
    private val accountPreference = AccountMMKVProperty(
        accountPreferenceField, ACCOUNT_PREFERENCE_KEY, AccountPreference(),
    )
    private var devicePreference = try {
        withAccountStorageLock { initializeOrReadDevicePreference(this, legacy) }
    } catch (_: MMKVStorageException) {
        // Splash can still render the storage failure and retry actions.
        DevicePreference()
    }
    private val userPreference = MutableStateFlow(devicePreference.toUserPreference(AccountPreference()))
    val userPreferenceFlow = userPreference.asStateFlow()

    init {
        syncDownloadConcurrency()
    }

    override fun reload() = withAccountStorageLock {
        devicePreference = readDevicePreference(this, legacy)
        accountPreference.reload(AccountStore.activeUserId)
        publish()
    }

    fun preferenceForAccount(userId: Long): UserPreference = withAccountStorageLock {
        devicePreference.toUserPreference(accountPreference.read(userId))
    }

    private fun publish() {
        userPreference.value = devicePreference.toUserPreference(accountPreference.flow.value)
        syncDownloadConcurrency()
    }

    private fun syncDownloadConcurrency() {
        DownloadConcurrencyControl.syncMaxConcurrentDownloads(devicePreference.maxConcurrentDownloads)
    }

    private fun update(userId: Long = AccountStore.activeUserId, transform: (UserPreference) -> UserPreference) {
        withAccountStorageLock {
            val updated = transform(preferenceForAccount(userId))
            val nextDevicePreference = updated.toDevicePreference()
            if (nextDevicePreference != devicePreference) {
                deviceField.write(this, DEVICE_PREFERENCE_KEY, nextDevicePreference)
                devicePreference = nextDevicePreference
            }
            accountPreference.write(userId, updated.toAccountPreference())
            publish()
        }
    }

    val settingTheme
        get() = enumValueOf<SettingTheme>(
            userPreferenceFlow.value.theme.ifEmpty {
                SettingTheme.SYSTEM.toString()
            }
        )

    @Composable
    fun <T> StateFlow<UserPreference>.collectAsStateWithLifecycle(
        lifecycleOwner: LifecycleOwner = LocalLifecycleOwner.current,
        minActiveState: Lifecycle.State = Lifecycle.State.STARTED,
        context: CoroutineContext = EmptyCoroutineContext,
        block: UserPreference.() -> T
    ): State<T> {
        return map { it.block() }.collectAsStateWithLifecycle(
            userPreferenceFlow.value.block(),
            lifecycleOwner,
            minActiveState,
            context
        )
    }

    fun setSettingTheme(theme: SettingTheme) = update {
        it.copy(theme = theme.toString())
    }

    fun setAppearanceSettings(settings: AppearanceSettings) = update {
        it.copy(appearance = settings)
    }

    fun setDesktopUiScale(scale: Float) = update {
        it.copy(desktopUiScale = normalizeDesktopUiScale(scale))
    }

    fun setPictureSourceHost(host: String) = update {
        it.copy(imageHost = host)
    }

    fun setHasShowBookmarkTip(hasShow: Boolean) = update {
        it.copy(hasShowBookmarkTip = hasShow)
    }

    fun setDownloadSubFolderByUser(enable: Boolean) = update {
        it.copy(downloadSubFolderByUser = enable)
    }

    fun setMaxConcurrentDownloads(count: Int) = update {
        it.copy(maxConcurrentDownloads = normalizeMaxConcurrentDownloads(count))
    }

    fun setSpanCountPortrait(count: Int) = update {
        it.copy(spanCountPortrait = count)
    }

    fun setSpanCountLandscape(count: Int) = update {
        it.copy(spanCountLandscape = count)
    }

    fun setIsR18Enabled(enable: Boolean) = update {
        it.copy(isR18Enabled = enable)
    }

    fun setFileNameFormat(format: String) = update {
        it.copy(fileNameFormat = format)
    }

    fun setDefaultPrivateBookmark(enable: Boolean) = update {
        it.copy(defaultPrivateBookmark = enable)
    }

    fun setReadClipboardOnSearch(enable: Boolean) = update {
        it.copy(readClipboardOnSearch = enable)
    }

    fun setAppViewMode(mode: AppViewMode) = update {
        it.copy(appViewMode = mode)
    }

    fun setAiTranslationConfig(config: AiTranslationConfig) = update {
        it.copy(aiTranslationConfig = config)
    }

    fun setMangaTranslationSettings(settings: MangaTranslationSettings) = update {
        it.copy(
            mangaTranslationSettings = settings.copy(
                // 改变输入方式后，用户需重新开启预译，避免把文字授权延伸到图片。
                prefetchEnabled = settings.prefetchEnabled &&
                        settings.preferredMode == it.mangaTranslationSettings.preferredMode,
                prefetchPageCount = settings.safePrefetchPageCount,
            )
        )
    }

    fun setBrowsingSettings(settings: BrowsingSettings) {
        val normalized = settings.normalized()
        val previous = userPreference.value.browsingSettings
        update {
            it.copy(browsingSettings = normalized)
        }
        NovelFilterSettingsChanges.notifyIfChanged(
            previous = previous,
            current = normalized,
        )
    }

    /** 原子更新作品详情三栏的左右分栏比例；数值未变化时跳过写入。 */
    fun setPictureThreePaneSplit(leftFraction: Float, rightFraction: Float) {
        val (normalizedLeft, normalizedRight) = BrowsingSettings.normalizePictureThreePaneSplit(
            leftFraction = leftFraction,
            rightFraction = rightFraction,
        )
        val current = userPreference.value.browsingSettings
        if (
            current.pictureThreePaneLeftFraction == normalizedLeft &&
            current.pictureThreePaneRightFraction == normalizedRight
        ) {
            return
        }
        update {
            it.copy(
                browsingSettings = it.browsingSettings.copy(
                    pictureThreePaneLeftFraction = normalizedLeft,
                    pictureThreePaneRightFraction = normalizedRight,
                ),
            )
        }
    }

    fun setSearchSettings(settings: SearchSettings) = update {
        it.copy(searchSettings = settings)
    }

    fun updateSearchFilterDefaults(
        transform: SearchFilterPreferences.() -> SearchFilterPreferences,
    ) = update {
        it.copy(searchSettings = it.searchSettings.updateFilterDefaults(transform))
    }

    fun rememberSearchFilter(mode: AppViewMode, filter: SearchFilterPreferences) =
        update {
            it.copy(searchSettings = it.searchSettings.rememberFilter(mode, filter))
        }

    fun setHistorySettings(settings: HistorySettings) = update {
        it.copy(historySettings = settings.normalized())
    }

    fun setNovelReaderSettings(settings: NovelReaderSettings) = update {
        it.copy(novelReaderSettings = settings.normalized())
    }

    fun updateSettings(block: UserPreference.() -> UserPreference) {
        update(transform = block)
    }

    fun restore(preference: UserPreference, userId: Long = AccountStore.activeUserId) {
        update(userId) { current ->
            preference.copy(
                appApiProxyHost = current.appApiProxyHost,
                desktopUiScale = current.desktopUiScale,
                maxConcurrentDownloads = normalizeMaxConcurrentDownloads(preference.maxConcurrentDownloads),
            )
        }
    }
}
