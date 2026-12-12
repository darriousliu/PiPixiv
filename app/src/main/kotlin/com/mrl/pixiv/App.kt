package com.mrl.pixiv

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import androidx.compose.runtime.Composer
import androidx.compose.runtime.tooling.ComposeStackTraceMode
import com.mrl.pixiv.common.analytics.FLAVOR
import com.mrl.pixiv.common.analytics.initializeFirebase
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.model.LocalModelManager
import com.mrl.pixiv.common.util.AppUtil
import com.mrl.pixiv.common.util.isDebug
import com.mrl.pixiv.common.util.setAppCompatDelegateThemeMode
import com.mrl.pixiv.di.Initialization
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.mp.KoinPlatform

class App : Application() {
    companion object {
        lateinit var instance: App
    }

    override fun attachBaseContext(base: Context?) {
        super.attachBaseContext(base)
    }

    override fun onCreate() {
        Initialization.configureComposeFlags()
        super.onCreate()
        Composer.setDiagnosticStackTraceMode(ComposeStackTraceMode.Auto)
        instance = this
        initializeFirebase(isDebug)
        AppUtil.init(this, FLAVOR)
        Initialization.initKoin {
            androidLogger()
            androidContext(this@App)
        }
        setAppCompatDelegateThemeMode(SettingRepository.settingTheme)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            try {
                KoinPlatform.getKoin().getOrNull<LocalModelManager>()?.onMemoryPressure()
            } catch (_: Throwable) {
                // Koin 未初始化或已关闭时忽略内存回收回调。
            }
        }
    }
}
