package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.coroutine.withIOContext
import com.mrl.pixiv.common.data.Constants
import com.mrl.pixiv.common.data.auth.AuthTokenFieldReq
import com.mrl.pixiv.common.data.auth.AuthTokenResp
import com.mrl.pixiv.common.data.auth.GrantType
import com.mrl.pixiv.common.mmkv.AccountSession
import com.mrl.pixiv.common.mmkv.AccountStore
import com.mrl.pixiv.common.mmkv.withAccountStorageLock
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.ToastUtil
import com.mrl.pixiv.common.util.findPixivServiceException
import com.mrl.pixiv.common.util.currentTimeMillis
import com.mrl.pixiv.strings.network_error
import com.mrl.pixiv.strings.pixiv_maintenance_description
import com.mrl.pixiv.strings.pixiv_server_error_description
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jetbrains.compose.resources.StringResource
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

object AuthManager {
    /** 每个账号一把刷新锁，并记录该账号最近一次刷新失败的原因。 */
    private class RefreshGate {
        val lock = Mutex()
        val lastFailure = MutableStateFlow<Exception?>(null)
    }

    private val refreshGates = MutableStateFlow<Map<Long, RefreshGate>>(emptyMap())
    private val refreshErrorToastLock = Mutex()
    private var lastRefreshErrorToast: Pair<StringResource, TimeMark>? = null

    val userRefreshToken: String get() = AccountStore.current?.refreshToken.orEmpty()

    suspend fun applyStartupDebugOverrides() = AccountDebug.expireAccessTokenOnStartup()

    suspend fun requireUserAccessToken(force: Boolean = false): String {
        val userId = AccountStore.activeUserId
        return requireUserAccessToken(userId, force)
    }

    /**
     * Resolves the credentials for the account that initiated the request.
     *
     * 刷新失败时抛出失败原因（如 Pixiv 维护），让请求直接失败，而不是带空令牌继续请求。
     */
    suspend fun requireUserAccessToken(userId: Long, force: Boolean = false): String {
        if (userId <= 0) return ""
        return withIOContext {
            val gate = refreshGates.updateAndGet { gates ->
                if (userId in gates) gates else gates + (userId to RefreshGate())
            }.getValue(userId)
            // 等锁期间如果已有一次刷新失败，直接沿用这次失败，避免弱网下排队的请求逐个再等一轮超时。
            val failureBeforeWait = gate.lastFailure.value
            gate.lock.withLock {
                val session = AccountStore.find(userId)
                    ?.takeIf(AccountSession::hasUsableCredentials)
                    ?: return@withLock ""
                if (!force && !session.hasExpired()) return@withLock session.accessToken
                gate.lastFailure.value?.takeIf { it !== failureBeforeWait }?.let { throw it }
                try {
                    AccountDebug.throwInvalidGrantIfRequested(userId)
                    refresh(session)
                } catch (_: InvalidRefreshGrantException) {
                    AccountStore.storage.markNeedsRelogin(session)
                        ?.takeIf { it.hasUsableCredentials() && !it.hasExpired() }
                        ?.accessToken.orEmpty()
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    gate.lastFailure.value = error
                    showRefreshErrorToast(error)
                    throw error
                }
            }
        }
    }

    private suspend fun showRefreshErrorToast(error: Exception) {
        val service = error.findPixivServiceException()
        val message = when {
            service == null -> RStrings.network_error
            service.isMaintenance -> RStrings.pixiv_maintenance_description
            else -> RStrings.pixiv_server_error_description
        }
        // 同一原因 10 秒内只提示一次；原因变化（如网络错误变成维护）时立即提示。
        val shouldShow = refreshErrorToastLock.withLock {
            val last = lastRefreshErrorToast
            if (last != null && last.first == message && last.second.elapsedNow() < 10.seconds) return@withLock false
            lastRefreshErrorToast = message to TimeSource.Monotonic.markNow()
            true
        }
        if (!shouldShow) return
        if (service != null && !service.isMaintenance) {
            ToastUtil.safeShortToast(message, service.statusCode)
        } else {
            ToastUtil.safeShortToast(message)
        }
    }

    suspend fun login(code: String, codeVerifier: String): AuthTokenResp =
        PixivRepository.login(
            AuthTokenFieldReq(
                grantType = GrantType.AUTHORIZATION_CODE.value,
                code = code,
                codeVerifier = codeVerifier,
                redirectUri = Constants.PIXIV_LOGIN_REDIRECT_URL,
            )
        )

    suspend fun login(refreshToken: String): AuthTokenResp = requestRefresh(refreshToken)

    private suspend fun requestRefresh(refreshToken: String) =
        PixivRepository.refreshToken(
            AuthTokenFieldReq(
                grantType = GrantType.REFRESH_TOKEN.value,
                refreshToken = refreshToken,
            )
        )

    private suspend fun refresh(session: AccountSession): String {
        val updated = requestRefresh(session.refreshToken).toAccountSession()
        return withAccountStorageLock {
            val saved = AccountStore.storage.saveRefreshedTokens(session, updated)
            if (saved != null && saved.hasUsableCredentials() && !saved.hasExpired()) {
                UserManager.updateUserInfo(saved)
                saved.accessToken
            } else {
                ""
            }
        }
    }
}

internal fun AuthTokenResp.toAccountSession(): AccountSession {
    val payload = response ?: this
    val user = requireNotNull(payload.user) { "The login response is missing the account" }
    val userId = user.id.toLongOrNull()
    require(userId != null && userId > 0 && payload.refreshToken.isNotEmpty() && payload.accessToken.isNotEmpty()) {
        "The login response contains incomplete credentials"
    }
    return AccountSession(
        userId = userId,
        name = user.name,
        account = user.account,
        avatarUrl = user.profileImageUrls.px170X170.ifEmpty { user.profileImageUrls.px50X50 },
        isPremium = user.isPremium,
        refreshToken = payload.refreshToken,
        accessToken = payload.accessToken,
        accessTokenExpiresAt = currentTimeMillis() + payload.expiresIn * 1_000,
    )
}
