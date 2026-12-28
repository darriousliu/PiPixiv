package com.mrl.pixiv.login.oauth

import androidx.compose.runtime.Stable
import com.mrl.pixiv.common.data.auth.AuthTokenResp
import com.mrl.pixiv.common.network.configurePixivNetworkProxy
import com.mrl.pixiv.common.network.networkSettings
import com.mrl.pixiv.common.network.withNetworkPreference
import com.mrl.pixiv.common.repository.AccountSessionManager
import com.mrl.pixiv.common.repository.AuthManager
import com.mrl.pixiv.common.repository.requireUserPreferenceValue
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.ToastUtil
import com.mrl.pixiv.common.viewmodel.BaseMviViewModel
import com.mrl.pixiv.common.viewmodel.ViewIntent
import com.mrl.pixiv.common.viewmodel.state
import com.mrl.pixiv.login.PixivCookieAuthHelper
import com.mrl.pixiv.login.recordLoginAttempt
import com.mrl.pixiv.strings.cookies_parse_error
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import org.koin.android.annotation.KoinViewModel

@Stable
data class OAuthLoginState(
    val loading: Boolean = false,
)

sealed class OAuthLoginAction : ViewIntent {
    data class Login(val refreshToken: String, val canActivate: () -> Boolean) : OAuthLoginAction()
    data class LoginWithCookies(val cookieString: String, val canActivate: () -> Boolean) : OAuthLoginAction()
}

@KoinViewModel
class OAuthLoginViewModel(
    private val sessions: AccountSessionManager,
) : BaseMviViewModel<OAuthLoginState, OAuthLoginAction>(
    initialState = OAuthLoginState(),
) {
    override suspend fun handleIntent(intent: OAuthLoginAction) {
        when (intent) {
            is OAuthLoginAction.Login -> login(intent.canActivate) {
                AuthManager.login(intent.refreshToken)
            }
            is OAuthLoginAction.LoginWithCookies -> login(
                intent.canActivate,
                onFailure = { ToastUtil.safeShortToast(RStrings.cookies_parse_error) },
            ) {
                exchangeCookies(intent.cookieString)
            }
        }
    }

    private suspend fun exchangeCookies(cookieString: String): AuthTokenResp {
        val cookies = parseCookieJson(cookieString)
        return withNetworkPreference({ requireUserPreferenceValue.networkSettings() }) { preference ->
            PixivCookieAuthHelper {
                configurePixivNetworkProxy(preference.bypassSetting)
            }.use { helper -> helper.login(cookies) }
        }
    }

    private suspend fun login(
        canActivate: () -> Boolean,
        onFailure: () -> Unit = {},
        exchange: suspend () -> AuthTokenResp,
    ) {
        if (state.loading || !canActivate()) return
        updateState { copy(loading = true) }
        try {
            val loggedIn = recordLoginAttempt {
                val response = withContext(Dispatchers.IO) { exchange() }
                sessions.addOrUpdate(response, canActivate)
            }
            if (!loggedIn && canActivate()) onFailure()
        } finally {
            updateState { copy(loading = false) }
        }
    }
}
