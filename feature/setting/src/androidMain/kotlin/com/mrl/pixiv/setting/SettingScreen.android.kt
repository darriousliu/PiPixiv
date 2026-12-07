package com.mrl.pixiv.setting

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.core.os.LocaleListCompat
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.setting.components.SettingGroupScope

actual fun getInitialLanguages(): String? {
    return AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag()
}

actual fun triggerLocaleChange(currentLanguage: String, labelDefault: String) {
    val finalLang = currentLanguage.takeUnless { it == labelDefault }
    val locale = if (finalLang == null) {
        LocaleListCompat.getEmptyLocaleList()
    } else {
        LocaleListCompat.forLanguageTags(finalLang)
    }
    AppCompatDelegate.setApplicationLocales(locale)
    // 同步持久化偏好中的 appLanguage，避免跨平台备份或历史数据长期滞留旧值。
    if (SettingRepository.userPreferenceFlow.value.appLanguage != finalLang) {
        SettingRepository.updateSettings {
            copy(appLanguage = finalLang)
        }
    }
}

internal actual fun SettingGroupScope.appLinkItem() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        item {
            val context = LocalContext.current
            AppLinkSettingItem(
                onClick = {
                    try {
                        val intent = Intent().apply {
                            action = Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS
                            addCategory(Intent.CATEGORY_DEFAULT)
                            data = "package:${context.packageName}".toUri()
                            addFlags(Intent.FLAG_ACTIVITY_NO_HISTORY)
                            addFlags(Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
                        }
                        context.startActivity(intent)
                    } catch (_: Throwable) {
                    }
                },
            )
        }
    }
}
