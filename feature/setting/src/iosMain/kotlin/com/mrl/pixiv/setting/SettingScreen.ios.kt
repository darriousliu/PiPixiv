package com.mrl.pixiv.setting

import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.setting.components.SettingGroupScope
import platform.Foundation.NSUserDefaults

actual fun getInitialLanguages(): String? {
    return SettingRepository.userPreferenceFlow.value.appLanguage
}

actual fun triggerLocaleChange(
    currentLanguage: String,
    labelDefault: String
) {
    var finalLang: String? = currentLanguage
    if (currentLanguage == labelDefault) {
        finalLang = null
    }
    if (finalLang == null) {
        NSUserDefaults.standardUserDefaults.removeObjectForKey("AppleLanguages")
    } else {
        NSUserDefaults.standardUserDefaults.setObject(
            arrayListOf(currentLanguage),
            "AppleLanguages"
        )
    }
    SettingRepository.updateSettings {
        copy(appLanguage = finalLang)
    }
}

internal actual fun SettingGroupScope.appLinkItem() {
}
