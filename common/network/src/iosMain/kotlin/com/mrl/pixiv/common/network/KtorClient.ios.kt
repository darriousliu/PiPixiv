package com.mrl.pixiv.common.network

import com.mrl.pixiv.common.data.setting.UserPreference.BypassSetting
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.darwin.DarwinClientEngineConfig

internal actual fun baseHttpClient(
    setting: BypassSetting,
    allowRedirects: Boolean,
): HttpClient = httpClient(PixivEchEngine) {
    bypassSetting = setting
    usePixivEch = true
}

internal actual fun baseImageHttpClient(setting: BypassSetting): HttpClient = imageHttpClient(PixivEchEngine) {
    bypassSetting = setting
    usePixivEch = true
}

internal fun DarwinClientEngineConfig.configureProxy(setting: BypassSetting) {
    configureSession { configureNetworkProxy(setting) }
}

actual fun HttpClientConfig<*>.configureNetworkProxy(setting: BypassSetting) {
    engine {
        when (this) {
            is PixivEchEngineConfig -> {
                bypassSetting = setting
                usePixivEch = false
            }
            is DarwinClientEngineConfig -> configureProxy(setting)
            else -> error("Unsupported iOS HTTP engine")
        }
    }
}

actual fun HttpClientConfig<*>.configurePixivNetworkProxy(setting: BypassSetting) {
    engine {
        (this as PixivEchEngineConfig).apply {
            bypassSetting = setting
            usePixivEch = true
        }
    }
}

actual val httpEngineFactory: HttpClientEngineFactory<*> = PixivEchEngine
