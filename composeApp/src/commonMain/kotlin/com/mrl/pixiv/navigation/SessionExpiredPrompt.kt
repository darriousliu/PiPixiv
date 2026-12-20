package com.mrl.pixiv.navigation

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import co.touchlab.kermit.Logger
import com.mrl.pixiv.common.mmkv.AccountSession
import com.mrl.pixiv.common.mmkv.AccountStore
import com.mrl.pixiv.common.repository.AccountSessionManager
import com.mrl.pixiv.common.router.Destination
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.session_expired_message
import com.mrl.pixiv.strings.session_expired_relogin
import com.mrl.pixiv.strings.session_expired_title
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/**
 * 当前账号在使用中被标记为需要重新登录（refresh token 失效）时，提示用户重新登录。
 * 冷启动时已失效的账号由 Splash 直接进入登录页；登录流程中的页面不再重复提示。
 */
@Composable
internal fun SessionExpiredPrompt(navigationManager: NavigationManager) {
    val accountChanges by AccountStore.accountChanges.collectAsStateWithLifecycle()
    val expired = remember(accountChanges) {
        AccountStore.current?.takeUnless(AccountSession::hasUsableCredentials)
    }
    val inApp = navigationManager.backStack.any { it.destination == Destination.Main } &&
            !navigationManager.currentDestination.isLoginFlow()
    if (expired == null || !inApp) return

    val sessions: AccountSessionManager = koinInject()
    val scope = rememberCoroutineScope()
    var leaving by remember(expired.userId) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = {},
        // 消费 Esc，避免桌面端的全局返回处理器在弹窗下方退栈。
        modifier = Modifier.onPreviewKeyEvent { it.key == Key.Escape },
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = { Text(stringResource(RStrings.session_expired_title)) },
        text = {
            Text(stringResource(RStrings.session_expired_message, expired.name.ifEmpty { expired.account }))
        },
        confirmButton = {
            TextButton(
                onClick = {
                    leaving = true
                    scope.launch {
                        try {
                            sessions.leaveExpiredSession()
                        } catch (error: CancellationException) {
                            throw error
                        } catch (error: Exception) {
                            Logger.e(throwable = error, tag = "SessionExpiredPrompt") {
                                "Unable to open the login screen"
                            }
                        } finally {
                            leaving = false
                        }
                    }
                },
                shapes = ButtonDefaults.shapes(),
                enabled = !leaving,
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) {
                Text(stringResource(RStrings.session_expired_relogin))
            }
        },
    )
}

private fun Destination.isLoginFlow() = when (this) {
    Destination.LoginOption,
    Destination.AddAccount,
    is Destination.Login,
    Destination.OAuthLogin,
    Destination.WebCookieLogin -> true

    else -> false
}
