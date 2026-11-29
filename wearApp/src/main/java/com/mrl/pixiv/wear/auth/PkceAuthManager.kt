package com.mrl.pixiv.wear.auth

import com.mrl.pixiv.common.data.Constants
import com.mrl.pixiv.wear.data.WearTokenStore
import com.mrl.pixiv.wear.network.WearApiClient
import io.ktor.client.call.body
import io.ktor.client.request.forms.submitForm
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Parameters
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * OAuth2 令牌响应。
 *
 * Pixiv 会把真实数据包在 `response` 字段里（与非嵌套写法并存），
 * 因此这里保留 `response` 并对外提供统一的取值入口。
 */
@Serializable
internal data class TokenResponse(
    @SerialName("access_token") val accessToken: String = "",
    @SerialName("refresh_token") val refreshToken: String = "",
    @SerialName("expires_in") val expiresIn: Long = 0,
    @SerialName("token_type") val tokenType: String = "",
    val user: TokenUser? = null,
    val response: TokenResponse? = null,
) {
    /** 去掉嵌套后的实际载荷。 */
    val payload: TokenResponse
        get() = response ?: this
}

/** 令牌响应中的账号信息。 */
@Serializable
internal data class TokenUser(
    val id: String = "",
    val name: String = "",
)

/**
 * 登录流程的结果。
 */
sealed interface LoginResult {
    /** 登录成功。 */
    data object Success : LoginResult

    /** 回调缺少必要参数，或 state 不匹配（可能是过期回调）。 */
    data class InvalidCallback(val reason: String) : LoginResult

    /** 用授权码换取令牌失败，携带服务端返回的错误信息。 */
    data class TokenExchangeFailed(val reason: String) : LoginResult

    /** 是否登录成功。 */
    val isSuccess: Boolean
        get() = this is Success
}

/**
 * 管理 Pixiv 的 OAuth2 PKCE 登录流程与令牌刷新。
 *
 * 流程：生成 code_verifier/challenge → 用系统浏览器打开授权页 →
 * 用户登录后浏览器重定向回 `pixiv://account/login?code=...` →
 * 用授权码换取 access_token / refresh_token。
 *
 * 需要注意：手表在跳转浏览器后进程很可能被系统回收，
 * 因此 code_verifier 与 state 必须持久化，不能只放内存。
 */
class PkceAuthManager(private val tokenStore: WearTokenStore) {

    private val authClient by lazy { WearApiClient.createAuth() }

    /**
     * 生成授权页地址，并持久化本次登录所需的 verifier 与 state。
     *
     * 调用方随后应把返回的 URL 交给系统浏览器打开。
     * 这里显式忽略 `state`，因为 Pixiv 不会回传它，
     * 仅用于本地防重放校验（同一 verifier 只能被消费一次）。
     */
    suspend fun buildAuthorizationUrl(): String {
        val codeVerifier = generateCodeVerifier()
        val codeChallenge = codeChallengeOf(codeVerifier)

        // 先落盘，保证跳浏览器后即使进程被杀也能取回。
        tokenStore.savePendingAuth(codeVerifier)

        return "https://app-api.pixiv.net/web/v1/login" +
            "?code_challenge=$codeChallenge" +
            "&code_challenge_method=S256" +
            "&client=pixiv-android"
    }

    /**
     * 用回调中的授权码换取令牌并持久化。
     */
    suspend fun exchangeCode(code: String): LoginResult {
        val codeVerifier = tokenStore.consumePendingCodeVerifier()
            ?: return LoginResult.InvalidCallback("找不到本次登录的 code_verifier，请重新发起登录")

        val response: HttpResponse
        try {
            response = authClient.submitForm(
                url = TOKEN_ENDPOINT,
                formParameters = Parameters.build {
                    append("client_id", Constants.CLIENT_ID)
                    append("client_secret", Constants.CLIENT_SECRET)
                    append("grant_type", "authorization_code")
                    append("code", code)
                    append("code_verifier", codeVerifier)
                    append("redirect_uri", REDIRECT_URI)
                    append("include_policy", "true")
                    append("get_secure_url", "1")
                },
            )
        } catch (e: Throwable) {
            return LoginResult.TokenExchangeFailed("网络错误：${e.message}")
        }

        if (response.status.value !in 200..299) {
            val body = runCatching { response.bodyAsText() }.getOrDefault("")
            return LoginResult.TokenExchangeFailed(
                "HTTP ${response.status.value}：${extractErrorMessage(body)}",
            )
        }

        val token = runCatching { response.body<TokenResponse>().payload }
            .getOrElse { return LoginResult.TokenExchangeFailed("响应解析失败：${it.message?.take(80)}") }

        if (token.accessToken.isEmpty()) {
            return LoginResult.TokenExchangeFailed("服务端未返回 access_token")
        }
        tokenStore.save(accessToken = token.accessToken, refreshToken = token.refreshToken)
        // 记住 userId，供收藏列表等需要账号 ID 的接口使用。
        token.user?.id?.let { tokenStore.saveUserId(it) }
        return LoginResult.Success
    }

    /**
     * 使用 refresh_token 刷新访问令牌。
     *
     * @return 刷新成功返回 true；refresh_token 失效时应提示重新登录。
     */
    suspend fun refreshToken(): Boolean =
        refreshToken(tokenStore.currentRefreshToken() ?: return false).isSuccess

    /**
     * 用指定的 refresh_token 换取新令牌并落盘。
     *
     * 既用于导入外部 refresh_token 首次登录，也用于日常自动续期。
     */
    suspend fun refreshToken(refreshToken: String): LoginResult {
        if (refreshToken.isBlank()) {
            return LoginResult.TokenExchangeFailed("refresh_token 不能为空")
        }

        val response: HttpResponse
        try {
            response = authClient.submitForm(
                url = TOKEN_ENDPOINT,
                formParameters = Parameters.build {
                    append("client_id", Constants.CLIENT_ID)
                    append("client_secret", Constants.CLIENT_SECRET)
                    append("grant_type", "refresh_token")
                    append("refresh_token", refreshToken.trim())
                    append("include_policy", "true")
                    append("get_secure_url", "1")
                },
            )
        } catch (e: Throwable) {
            return LoginResult.TokenExchangeFailed("网络错误：${e.message}")
        }

        if (response.status.value !in 200..299) {
            val body = runCatching { response.bodyAsText() }.getOrDefault("")
            return LoginResult.TokenExchangeFailed(
                "HTTP ${response.status.value}：${extractErrorMessage(body)}",
            )
        }

        val token = runCatching { response.body<TokenResponse>().payload }
            .getOrElse { return LoginResult.TokenExchangeFailed("响应解析失败：${it.message?.take(80)}") }

        if (token.accessToken.isEmpty()) {
            return LoginResult.TokenExchangeFailed("服务端未返回 access_token")
        }
        tokenStore.save(
            accessToken = token.accessToken,
            // 部分响应不回传新的 refresh_token，此时沿用传入的那个。
            refreshToken = token.refreshToken.ifEmpty { refreshToken.trim() },
        )
        token.user?.id?.let { tokenStore.saveUserId(it) }
        return LoginResult.Success
    }

    /** 生成 32 字节随机数的 Base64URL 编码作为 code_verifier。 */
    private fun generateCodeVerifier(): String {
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    /** 计算 code_challenge = BASE64URL(SHA256(code_verifier))。 */
    private fun codeChallengeOf(codeVerifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(codeVerifier.toByteArray(Charsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    /** 从 Pixiv 错误响应中提取可读信息，解析失败时返回原始片段。 */
    private fun extractErrorMessage(body: String): String = runCatching {
        val root = kotlinx.serialization.json.Json.parseToJsonElement(body).jsonObject
        val error = root["error"] as? JsonObject
        error?.get("message")?.jsonPrimitive?.content
            ?: root["error"]?.jsonPrimitive?.content
            ?: root["error_description"]?.jsonPrimitive?.content
    }.getOrNull() ?: body.take(120)

    companion object {
        private const val TOKEN_ENDPOINT = "https://oauth.secure.pixiv.net/auth/token"

        /**
         * OAuth 的 redirect_uri，必须与客户端注册值完全一致。
         *
         * 注意：这是服务端校验的参数，不是浏览器跳转的 `pixiv://` 地址。
         * 两者混用会得到 "The redirect URI is missing or do not match"。
         */
        const val REDIRECT_URI =
            "https://app-api.pixiv.net/web/v1/users/auth/pixiv/callback"

        /** 浏览器授权完成后跳回本应用的地址前缀。 */
        private const val CALLBACK_SCHEME = "pixiv"
        private const val CALLBACK_HOST = "account"

        /** 判断地址是否为本应用的登录回调。 */
        fun isLoginCallback(uri: android.net.Uri): Boolean =
            uri.scheme == CALLBACK_SCHEME &&
                uri.host == CALLBACK_HOST &&
                uri.path?.startsWith("/login") == true

        /** 从回调 URI 中解析授权码。 */
        fun parseCode(uriString: String): String? =
            android.net.Uri.parse(uriString).getQueryParameter("code")
    }
}
