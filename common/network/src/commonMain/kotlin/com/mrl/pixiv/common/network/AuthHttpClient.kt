package com.mrl.pixiv.common.network

import com.mrl.pixiv.common.data.setting.UserPreference.BypassSetting
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.plugin
import org.koin.core.annotation.Single

@Single
@AuthClient
fun authHttpClient() = routedPixivClient(::createAuthClient)

private fun createAuthClient(setting: BypassSetting) = baseHttpClient(setting).applyAuthRequests()

/** OAuth 请求：维护或 5xx 先转成 [com.mrl.pixiv.common.util.PixivServiceException]，不会被当作令牌失效。 */
internal fun HttpClient.applyAuthRequests(): HttpClient = apply {
    plugin(HttpSend).intercept { request ->
        NetworkUtil.addAuthHeader(request)
        request.apply {
            headers.remove("Authorization")
        }
        execute(request).also { it.response.throwIfPixivUnavailable() }
    }
}
