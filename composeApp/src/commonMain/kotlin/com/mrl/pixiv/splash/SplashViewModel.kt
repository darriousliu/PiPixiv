package com.mrl.pixiv.splash

import androidx.compose.runtime.Stable
import com.mrl.pixiv.common.datasource.local.AccountDatabaseProvider
import com.mrl.pixiv.common.mmkv.AccountStore
import com.mrl.pixiv.common.repository.AuthManager
import com.mrl.pixiv.common.router.Destination
import com.mrl.pixiv.common.viewmodel.BaseMviViewModel
import com.mrl.pixiv.common.viewmodel.ViewIntent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.koin.android.annotation.KoinViewModel

expect class Intent

@Stable
data class SplashState(
    val isLoading: Boolean = true,
    val startDestination: Destination? = null,
)

sealed class SplashAction : ViewIntent {
    data object IsLoginIntent : SplashAction()
    data object RetryMigration : SplashAction()
}

@KoinViewModel
class SplashViewModel(
    private val migration: StartupMigration,
    private val accounts: AccountDatabaseProvider,
) : BaseMviViewModel<SplashState, SplashAction>(
    initialState = SplashState(),
) {
    val migrationState = migration.state

    val keepNativeSplash: Boolean
        get() = uiState.value.isLoading && when (migrationState.value) {
            MigrationState.Slow, is MigrationState.Blocked -> false
            else -> true
        }

    fun markSlowUiShown() = migration.markSlowUiShown()

    private val pendingIntent = MutableStateFlow<Intent?>(null)
    val intent = pendingIntent.asStateFlow()
    private var receivedLaunchIntent = false

    fun receiveLaunchIntent(intent: Intent?) {
        // 配置变更沿用内存里的最新状态，只有新进程才接收保存的待处理深链。
        if (receivedLaunchIntent) return
        receivedLaunchIntent = true
        pendingIntent.value = intent
    }

    fun receiveIntent(intent: Intent) {
        pendingIntent.value = intent
    }

    fun consumeIntent(handled: Intent) {
        pendingIntent.compareAndSet(handled, null)
    }

    init {
        dispatch(SplashAction.IsLoginIntent)
    }

    override suspend fun handleIntent(intent: SplashAction) {
        when (intent) {
            SplashAction.IsLoginIntent -> if (migration.run()) routeFromSession()
            SplashAction.RetryMigration -> if (migration.run(retry = true)) routeFromSession()
        }
    }

    private suspend fun routeFromSession() {
        AuthManager.applyStartupDebugOverrides()
        val session = AccountStore.current
        // access token 过期时也直接进首页，由各请求按需刷新，避免弱网时卡在 Splash 等待超时。
        if (session == null || !session.hasUsableCredentials()) routeToLogin() else routeToHome()
    }

    private fun routeToLogin() {
        accounts.clearCurrent()
        updateState {
            copy(
                isLoading = false,
                startDestination = Destination.LoginOption
            )
        }
    }

    private fun routeToHome() =
        updateState {
            copy(
                isLoading = false,
                startDestination = Destination.Main
            )
        }
}
