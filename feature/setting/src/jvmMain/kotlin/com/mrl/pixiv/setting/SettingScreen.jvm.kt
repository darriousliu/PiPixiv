package com.mrl.pixiv.setting

import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.util.applyDesktopAppLocale
import com.mrl.pixiv.setting.components.SettingGroupScope

actual fun getInitialLanguages(): String? {
    return SettingRepository.userPreferenceFlow.value.appLanguage
}

actual fun triggerLocaleChange(
    currentLanguage: String,
    labelDefault: String
) {
    val finalLang = currentLanguage.takeUnless { it == labelDefault }
    applyDesktopAppLocale(finalLang)
    if (SettingRepository.userPreferenceFlow.value.appLanguage != finalLang) {
        SettingRepository.updateSettings {
            copy(appLanguage = finalLang)
        }
    }
}

internal actual fun SettingGroupScope.appLinkItem() {
}