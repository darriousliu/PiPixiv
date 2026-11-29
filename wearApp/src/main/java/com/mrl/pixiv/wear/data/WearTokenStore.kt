package com.mrl.pixiv.wear.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** 应用级 DataStore 实例，进程内只创建一次。 */
private val Context.authDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "wear_auth",
)

/**
 * Pixiv 登录凭证的持久化存储。
 *
 * 使用 DataStore Preferences 保存 access_token / refresh_token，
 * 令牌在每次请求前读取，保证刷新后立即生效。
 */
class WearTokenStore(private val context: Context) {

    private val accessTokenKey = stringPreferencesKey("access_token")
    private val refreshTokenKey = stringPreferencesKey("refresh_token")

    /** 当前账号的 userId，收藏列表等接口需要。 */
    private val userIdKey = stringPreferencesKey("user_id")

    /** 待使用的 PKCE code_verifier。
     *
     * 必须持久化：跳转浏览器后手表进程很可能被系统回收，
     * 仅存内存会导回跳时取不到 verifier 而登录失败。
     */
    private val pendingVerifierKey = stringPreferencesKey("pending_code_verifier")

    /** 浏览器回跳时暂存的授权码，由登录页消费。 */
    private val pendingCodeKey = stringPreferencesKey("pending_callback_code")

    /** 当前访问令牌，未登录时为 null。 */
    val accessToken: Flow<String?> = context.authDataStore.data.map { prefs ->
        prefs[accessTokenKey]?.takeIf { it.isNotEmpty() }
    }

    /** 当前刷新令牌，未登录时为 null。 */
    val refreshToken: Flow<String?> = context.authDataStore.data.map { prefs ->
        prefs[refreshTokenKey]?.takeIf { it.isNotEmpty() }
    }

    /** 是否已登录。 */
    val isLoggedIn: Flow<Boolean> = accessToken.map { it != null }

    /** 同步读取访问令牌，供网络拦截器使用。 */
    suspend fun currentAccessToken(): String? = context.authDataStore.data.first()[accessTokenKey]

    /** 同步读取刷新令牌。 */
    suspend fun currentRefreshToken(): String? =
        context.authDataStore.data.first()[refreshTokenKey]

    /** 读取当前账号 userId，未登录时为 null。 */
    suspend fun currentUserId(): String? =
        context.authDataStore.data.first()[userIdKey]?.takeIf { it.isNotEmpty() }

    /** 保存账号 userId。 */
    suspend fun saveUserId(userId: String) {
        if (userId.isEmpty()) return
        context.authDataStore.edit { prefs -> prefs[userIdKey] = userId }
    }

    /** 保存新的令牌对。 */
    suspend fun save(accessToken: String, refreshToken: String) {
        context.authDataStore.edit { prefs ->
            prefs[accessTokenKey] = accessToken
            if (refreshToken.isNotEmpty()) {
                prefs[refreshTokenKey] = refreshToken
            }
        }
    }

    /** 清除登录状态。 */
    suspend fun clear() {
        context.authDataStore.edit { prefs ->
            prefs.remove(accessTokenKey)
            prefs.remove(refreshTokenKey)
        }
    }

    /** 写入本次登录的 code_verifier，供后续换取令牌使用。 */
    suspend fun savePendingAuth(codeVerifier: String) {
        context.authDataStore.edit { prefs ->
            prefs[pendingVerifierKey] = codeVerifier
        }
    }

    /** 取出并清除 code_verifier，保证一个 verifier 只能使用一次。 */
    suspend fun consumePendingCodeVerifier(): String? {
        var verifier: String? = null
        context.authDataStore.edit { prefs ->
            verifier = prefs[pendingVerifierKey]?.takeIf { it.isNotEmpty() }
            prefs.remove(pendingVerifierKey)
        }
        return verifier
    }

    /** 是否存在待完成的登录（用于界面提示用户去粘贴回调地址）。 */
    suspend fun hasPendingAuth(): Boolean =
        !context.authDataStore.data.first()[pendingVerifierKey].isNullOrEmpty()

    /**
     * 保存浏览器回跳的授权码，交给登录页消费。
     *
     * 把 code 暂存而不是直接换令牌，可避免 MainActivity 与登录页重复消费。
     */
    suspend fun savePendingCallbackCode(code: String) {
        if (code.isEmpty()) return
        context.authDataStore.edit { prefs -> prefs[pendingCodeKey] = code }
    }

    /** 取出并清除待处理的授权码。 */
    suspend fun consumePendingCallbackCode(): String? {
        var code: String? = null
        context.authDataStore.edit { prefs ->
            code = prefs[pendingCodeKey]?.takeIf { it.isNotEmpty() }
            prefs.remove(pendingCodeKey)
        }
        return code
    }
}
