package com.mrl.pixiv.wear.network

import com.mrl.pixiv.common.data.Constants
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.plugin
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.headers
import io.ktor.client.request.url
import io.ktor.http.HttpHeaders
import io.ktor.http.URLProtocol
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/**
 * Pixiv App API 使用的 JSON 解析配置，容忍未知字段以免字段变更导致崩溃。
 */
private val WearJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    encodeDefaults = true
    explicitNulls = false
}

/**
 * 手表端轻量的 Pixiv 网络客户端。
 *
 * 与手机端复用同一套签名逻辑，但去掉了 ECH、代理路由等手表上用不到的能力，
 * 以控制 APK 体积与运行时开销。
 */
object WearApiClient {

    /**
     * 访问 App API（app-api.pixiv.net）的客户端，自动附加鉴权头。
     *
     * @param accessTokenProvider 访问令牌提供者，令牌过期时由调用方负责刷新。
     */
    fun createAppApi(accessTokenProvider: suspend () -> String?): HttpClient =
        baseClient {
            // 仓库层使用相对路径（如 v1/illust/recommended），
            // 必须设置 baseUrl，否则拼接出的 URL 缺少 host。
            defaultRequest {
                url(Constants.PIXIV_API_BASE_URL)
            }
        }.applyAppApiRequests(accessTokenProvider)

    /**
     * 访问 OAuth 接口（oauth.secure.pixiv.net）的客户端，不携带 `Authorization`。
     */
    fun createAuth(): HttpClient = baseClient().apply {
        plugin(HttpSend).intercept { request ->
            // OAuth 接口只需要签名头，不能带 Bearer 令牌。
            WearAppHeaders.applyTo(request, accessToken = null)
            execute(request)
        }
    }

    /**
     * 访问 i.pximg.net 图片的客户端。
     *
     * 必须携带 `Referer: https://www.pixiv.net/`，否则服务端返回 403。
     */
    fun createImage(): HttpClient = HttpClient(OkHttp) {
        expectSuccess = false

        install(HttpTimeout) {
            requestTimeoutMillis = 30_000
            connectTimeoutMillis = 30_000
            socketTimeoutMillis = 30_000
        }

        defaultRequest {
            headers.append(HttpHeaders.Referrer, "https://www.pixiv.net/")
        }
    }

    private fun baseClient(
        extraConfig: HttpClientConfig<*>.() -> Unit = {},
    ): HttpClient = HttpClient(OkHttp) {
        // 由调用方自行处理非 2xx 响应，便于区分令牌过期等情况。
        expectSuccess = false

        // OkHttp 默认 maxRequestsPerHost = 5，且 keepAlive 会让空闲连接长期占用配额。
        // 手表端会连续打开详情、相关推荐、分类切换等请求，很快就堆满并发上限，
        // 之后的请求会无限期排队（表现为一直转圈）。这里放宽并发上限。
        engine {
            config {
                dispatcher(
                    okhttp3.Dispatcher().apply {
                        maxRequests = 32
                        maxRequestsPerHost = 16
                    },
                )
            }
        }

        install(ContentNegotiation) {
            json(WearJson)
        }

        install(HttpTimeout) {
            // 缩短超时，让卡住的请求快速失败而不是长时间占用并发配额。
            requestTimeoutMillis = 15_000
            connectTimeoutMillis = 10_000
            socketTimeoutMillis = 15_000
        }

        extraConfig()
    }
}

/**
 * 为 App API 请求注入统一签名头与最新访问令牌，并限制请求目标必须是 Pixiv App API。
 */
private fun HttpClient.applyAppApiRequests(
    accessTokenProvider: suspend () -> String?,
): HttpClient = apply {
    plugin(HttpSend).intercept { request ->
        require(
            request.url.protocol == URLProtocol.HTTPS &&
                request.url.host.equals(Constants.API_HOST, ignoreCase = true),
        ) { "Unexpected Pixiv App API request destination: ${request.url}" }
        WearAppHeaders.applyTo(request, accessTokenProvider())
        execute(request)
    }
}

/**
 * 便于在调用点以简洁写法附加签名头，供测试或特殊请求复用。
 */
internal fun HttpRequestBuilder.applyWearAppHeaders(accessToken: String?) {
    WearAppHeaders.applyTo(this, accessToken)
}
