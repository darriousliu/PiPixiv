package com.mrl.pixiv.splash

import androidx.lifecycle.viewModelScope
import com.mrl.pixiv.common.datasource.local.AccountDatabaseProvider
import com.mrl.pixiv.common.datasource.local.GlobalDatabaseProvider
import com.mrl.pixiv.common.mmkv.AccountSession
import com.mrl.pixiv.common.mmkv.AccountStore
import com.mrl.pixiv.common.repository.AuthManager
import com.mrl.pixiv.common.router.Destination
import com.mrl.pixiv.common.util.AppUtil
import com.mrl.pixiv.common.util.PixivServiceException
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.ToastUtil
import com.mrl.pixiv.strings.pixiv_maintenance_description
import io.ktor.client.engine.mock.MockRequestHandler
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class SplashViewModelTest {
    @Test
    fun recreationDoesNotRedeliverHandledIntentOrReplacePendingIntent() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val accounts = AccountDatabaseProvider()
        val migration = StartupMigration(GlobalDatabaseProvider(), accounts)
        val model = SplashViewModel(migration, accounts)
        val restored = SplashViewModel(migration, accounts)
        try {
            val initial = Intent()
            model.receiveLaunchIntent(initial)
            assertEquals(initial, model.intent.value)
            model.consumeIntent(initial)
            model.receiveLaunchIntent(initial)
            assertNull(model.intent.value)

            val next = Intent()
            model.receiveIntent(next)
            model.receiveLaunchIntent(initial)
            model.consumeIntent(initial)
            assertEquals(next, model.intent.value)

            restored.receiveLaunchIntent(model.intent.value)
            assertEquals(next, restored.intent.value)
            restored.consumeIntent(next)
            assertNull(restored.intent.value)
        } finally {
            model.viewModelScope.cancel()
            restored.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun expiredSessionOpensHomeWithoutWaitingForRefresh() = withMainDispatcher {
        val attempts = AtomicInteger()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val messages = mutableListOf<Any>()
        // Receive each toast on the sender's Swing turn before checking the queue.
        val collector = launch(Dispatchers.Swing.immediate, start = CoroutineStart.UNDISPATCHED) {
            ToastUtil.toastFlow.collect { messages.add(it.message) }
        }
        try {
            withSplash(expiredSession, handler = {
                attempts.incrementAndGet()
                started.complete(Unit)
                release.await()
                throw PixivServiceException(503, isMaintenance = true)
            }) { state, accounts ->
                assertEquals(Destination.Main, state.startDestination)
                assertEquals(expiredSession.userId, accounts.current.value?.userId)
                assertEquals(0, attempts.get())

                coroutineScope {
                    val requests = List(3) {
                        async { runCatching { AuthManager.requireUserAccessToken(expiredSession.userId) } }
                    }
                    started.await()
                    // 让其余请求进入刷新锁的等待队列。
                    delay(300)
                    release.complete(Unit)
                    // 刷新失败的原因直接交给请求，不再带空令牌继续请求。
                    requests.awaitAll().forEach { assertIs<PixivServiceException>(it.exceptionOrNull()) }
                }
                // 排队的请求沿用同一次失败，之后的新请求才会重新尝试。
                assertEquals(1, attempts.get())
                assertFailsWith<PixivServiceException> { AuthManager.requireUserAccessToken(expiredSession.userId) }
                assertEquals(2, attempts.get())
                assertEquals(expiredSession, AccountStore.current)
                withContext(Dispatchers.Swing) {
                    assertEquals<List<Any>>(listOf(AppUtil.getString(RStrings.pixiv_maintenance_description)), messages)
                }
            }
        } finally {
            collector.cancelAndJoin()
        }
    }

    @Test
    fun sessionNeedingReloginOpensLogin() = withMainDispatcher {
        val attempts = AtomicInteger()
        withSplash(expiredSession.copy(needsRelogin = true), handler = {
            attempts.incrementAndGet()
            throw IOException("Offline")
        }) { state, accounts ->
            assertEquals(Destination.LoginOption, state.startDestination)
            assertNull(accounts.current.value)
            assertEquals(0, attempts.get())
        }
    }

    private fun withMainDispatcher(block: suspend CoroutineScope.() -> Unit) = runBlocking {
        Dispatchers.setMain(Dispatchers.Swing)
        try {
            withTimeout(20.seconds, block)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private suspend fun withSplash(
        session: AccountSession,
        handler: MockRequestHandler,
        verify: suspend (SplashState, AccountDatabaseProvider) -> Unit,
    ) = withMockAccountRefresh(handler = handler) {
        initializeMigrationTestStorage()
        val directory = createTempDirectory("pipixiv-splash-test").toFile()
        try {
            MigrationTestRun(directory).useRun { run ->
                assertTrue(run.start())
                AccountStore.saveAndActivate(session)
                run.accounts.publish(session.userId)
                val viewModel = SplashViewModel(run.migration, run.accounts)
                try {
                    verify(viewModel.uiState.first { !it.isLoading }, run.accounts)
                } finally {
                    viewModel.viewModelScope.cancel()
                }
            }
        } finally {
            AccountStore.storage.remove(
                session.userId,
                replacementUserId = null,
                lastUsedAt = 0L,
                discardLocalData = false,
            )
            directory.deleteRecursively()
        }
    }

    private val expiredSession = AccountSession(
        userId = 450001L,
        name = "Reader",
        account = "reader",
        refreshToken = "refresh-token",
        accessToken = "expired-access-token",
        accessTokenExpiresAt = 0L,
    )
}
