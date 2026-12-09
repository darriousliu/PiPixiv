package com.mrl.pixiv.di

import androidx.compose.foundation.ComposeFoundationFlags
import androidx.compose.foundation.ExperimentalFoundationApi
import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Logger
import co.touchlab.kermit.Severity
import co.touchlab.kermit.platformLogWriter
import com.ctrip.flight.mmkv.MMKVLogLevel
import com.mrl.pixiv.common.analytics.initializeSentry
import com.mrl.pixiv.common.analytics.isUsageAnalyticsAvailable
import com.mrl.pixiv.common.analytics.setUsageAnalyticsEnabled
import com.mrl.pixiv.common.logs.AppLogStore
import com.mrl.pixiv.common.logs.installAppLogCrashHandler
import com.mrl.pixiv.common.datasource.local.migration.DatabaseStartupGate
import com.mrl.pixiv.common.mmkv.MMKVStorageException
import com.mrl.pixiv.common.repository.AppRepository
import com.mrl.pixiv.common.util.AppUtil
import com.mrl.pixiv.common.util.DeviceInfo
import com.mrl.pixiv.common.util.isDebug
import com.mrl.pixiv.splash.StartupMigration
import org.koin.core.context.startKoin
import org.koin.dsl.KoinAppDeclaration

object Initialization {
    /**
     * 在加载 Compose 内容前关闭瀑布流 CacheWindow，规避 Compose Foundation 1.13.x
     * 在多列瀑布流数据集缩容后由 `keepAroundItems` 触发的 `IndexOutOfBoundsException`（PIPIXIV-3S）。
     * 关闭后会回退到带边界检查的 `LazyStaggeredGridState.notifyPrefetch`。
     */
    @OptIn(ExperimentalFoundationApi::class)
    fun configureComposeFlags() {
        ComposeFoundationFlags.isUsingCacheWindowInStaggeredGrids = false
    }

    fun initKoin(platformKoinAppDeclaration: KoinAppDeclaration = {}) {
        configureComposeFlags()
        AppLogStore.start()
        val systemWriter = platformLogWriter()
        Logger.setLogWriters(if (isDebug) systemWriter else ErrorLogWriter(systemWriter), AppLogStore.writer)
        Logger.setMinSeverity(if (isDebug) Severity.Debug else Severity.Info)
        try {
            initializeSentry(
                isDebug = isDebug,
                dsn = AppUtil.sentryDsn,
                appVersion = AppUtil.versionName,
                appBuild = AppUtil.versionCode,
                deviceName = { DeviceInfo.DISPLAY_NAME },
            )
        } catch (error: Throwable) {
            AppLogStore.recordCrash(error, "Sentry", "Crash reporter initialization failed")
            throw error
        }
        installAppLogCrashHandler()
        initializeMMKV(logLevel = MMKVLogLevel.LevelInfo)
        if (isUsageAnalyticsAvailable) {
            val enabled = try {
                AppRepository.usageAnalyticsEnabled.value
            } catch (_: MMKVStorageException) {
                false
            }
            setUsageAnalyticsEnabled(enabled)
        }
        val koin = startKoin {
            platformKoinAppDeclaration()
            modules(allModule)
        }.koin
        DatabaseStartupGate.install { koin.get<StartupMigration>().run() }
    }
}

private class ErrorLogWriter(private val delegate: LogWriter) : LogWriter() {
    override fun isLoggable(tag: String, severity: Severity): Boolean =
        severity >= Severity.Error && delegate.isLoggable(tag, severity)

    override fun log(severity: Severity, message: String, tag: String, throwable: Throwable?) =
        delegate.log(severity, message, tag, throwable)
}

expect fun initializeMMKV(logLevel: MMKVLogLevel)
