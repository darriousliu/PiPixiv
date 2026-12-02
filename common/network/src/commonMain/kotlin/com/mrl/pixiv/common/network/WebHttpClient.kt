package com.mrl.pixiv.common.network

import com.mrl.pixiv.common.data.Constants.WEB_HOST
import com.mrl.pixiv.common.data.setting.UserPreference.BypassSetting
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.plugin
import io.ktor.http.HttpHeaders
import io.ktor.http.URLProtocol
import org.koin.core.annotation.Single

/** 匿名读取 Pixiv 网页公开接口，不携带 App 令牌或 Cookie。 */
@Single
@WebClient
fun webHttpClient() = routedPixivClient(::createWebClient)

private fun createWebClient(setting: BypassSetting): HttpClient =
    baseHttpClient(setting, allowRedirects = false).applyPixivWebRequests()

internal fun HttpClient.applyPixivWebRequests(): HttpClient = apply {
    plugin(HttpSend).intercept { request ->
        require(
            request.url.protocol == URLProtocol.HTTPS &&
                request.url.host.equals(WEB_HOST, ignoreCase = true) &&
                request.url.user == null && request.url.password == null,
        ) { "Unexpected Pixiv web request destination" }
        request.headers[HttpHeaders.Referrer] = "https://$WEB_HOST/"
        execute(request)
    }
}
