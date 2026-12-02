package com.mrl.pixiv.splash

import com.mrl.pixiv.common.data.setting.UserPreference.BypassSetting
import com.mrl.pixiv.common.mmkv.AccountSession
import com.mrl.pixiv.common.mmkv.AccountStore
import com.mrl.pixiv.common.network.AuthClient
import com.mrl.pixiv.common.network.RoutedHttpClient
import com.mrl.pixiv.common.repository.AuthManager
import com.mrl.pixiv.common.serialize.JSON
import com.mrl.pixiv.common.util.ToastUtil
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.forms.FormDataContent
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.qualifier.named
import org.koin.dsl.module
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class AccountTokenRefreshTest {
    @Test
    fun refreshResponsesAffectOnlyTheAccountThatStartedTheRequest() = runBlocking {
        initializeMigrationTestStorage()
        val requests = Channel<Pair<String, CompletableDeferred<RefreshReply>>>()
        try {
            withMockAccountRefresh(handler = { request ->
                val token = assertNotNull(assertIs<FormDataContent>(request.body).formData["refresh_token"])
                val pending = CompletableDeferred<RefreshReply>()
                requests.send(token to pending)
                val reply = pending.await()
                respond(reply.body, reply.status, headersOf(HttpHeaders.ContentType, "application/json"))
            }) {
                withTimeout(10.seconds) {
                    val first = AccountSession(
                        userId = 430001L,
                        name = "Reader One",
                        account = "reader-one",
                        refreshToken = "old-refresh-one",
                        accessToken = "old-access-one",
                        accessTokenExpiresAt = 0L,
                    )
                    val second = first.copy(
                        userId = 430002L,
                        name = "Reader Two",
                        account = "reader-two",
                        refreshToken = "refresh-two",
                        accessToken = "access-two",
                        accessTokenExpiresAt = Long.MAX_VALUE,
                    )
                    AccountStore.saveAndActivate(second)
                    AccountStore.saveAndActivate(first)

                    val refresh = async { AuthManager.requireUserAccessToken() }
                    val (oldToken, success) = requests.receive()
                    assertEquals(first.refreshToken, oldToken)
                    AccountStore.saveAndActivate(second)
                    success.complete(RefreshReply(HttpStatusCode.OK, """
                        {"access_token":"new-access-one","refresh_token":"new-refresh-one",
                         "expires_in":3600,"user":{"id":"${first.userId}"}}
                    """.trimIndent()))

                    assertEquals("new-access-one", refresh.await())
                    val refreshed = assertNotNull(AccountStore.find(first.userId))
                    assertEquals("new-refresh-one", refreshed.refreshToken)
                    assertEquals(second, AccountStore.current)

                    AccountStore.saveAndActivate(refreshed)
                    val invalidation = async { AuthManager.requireUserAccessToken(force = true) }
                    val (rotatedToken, invalidGrant) = requests.receive()
                    assertEquals(refreshed.refreshToken, rotatedToken)
                    AccountStore.saveAndActivate(second)
                    invalidGrant.complete(RefreshReply(HttpStatusCode.BadRequest, """{"error":"invalid_grant"}"""))

                    assertEquals("", invalidation.await())
                    assertTrue(assertNotNull(AccountStore.find(first.userId)).needsRelogin)
                    assertEquals(second, AccountStore.current)
                }
            }
        } finally {
            for (userId in listOf(430001L, 430002L)) {
                AccountStore.storage.remove(userId, replacementUserId = null, lastUsedAt = 0L, discardLocalData = false)
            }
            requests.cancel()
        }
    }

    @Test
    fun maintenanceDuringRefreshKeepsTheAccountSignedIn() = runBlocking {
        initializeMigrationTestStorage()
        val session = AccountSession(
            userId = 430003L,
            name = "Reader Three",
            account = "reader-three",
            refreshToken = "refresh-three",
            accessToken = "access-three",
            accessTokenExpiresAt = 0L,
        )
        try {
            withMockAccountRefresh(handler = {
                respond(
                    """{"error":{"user_message":"","message":"System maintenance","reason":"","user_message_details":{}}}""",
                    HttpStatusCode.ServiceUnavailable,
                    headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }) {
                AccountStore.saveAndActivate(session)
                assertFails { AuthManager.requireUserAccessToken() }
                // 收下这次刷新失败的提示，避免它留在通道里被后续测试收到。
                withTimeoutOrNull(2.seconds) { ToastUtil.toastFlow.first() }

                // 维护时的 503 不是 refresh_token 失效：保留凭据，维护结束后可直接恢复。
                val stored = assertNotNull(AccountStore.find(session.userId))
                assertFalse(stored.needsRelogin)
                assertEquals(session.refreshToken, stored.refreshToken)
            }
        } finally {
            AccountStore.storage.remove(session.userId, replacementUserId = null, lastUsedAt = 0L, discardLocalData = false)
        }
    }

    private data class RefreshReply(val status: HttpStatusCode, val body: String)
}

private val activeRefreshHandler = AtomicReference<MockRequestHandler?>(null)

// PixivRepository caches the injected route, so the JVM tests reuse it with a scoped handler.
private val mockRefreshRoute = RoutedHttpClient(
    readSetting = { BypassSetting.Direct },
    create = {
        HttpClient(MockEngine) {
            engine {
                addHandler { request -> checkNotNull(activeRefreshHandler.get()).invoke(this, request) }
            }
            install(ContentNegotiation) { json(JSON) }
        }
    },
    close = HttpClient::close,
)

internal suspend fun <T> withMockAccountRefresh(
    handler: MockRequestHandler,
    block: suspend () -> T,
): T {
    check(activeRefreshHandler.compareAndSet(null, handler))
    val authModule = module { single(named<AuthClient>()) { mockRefreshRoute } }
    try {
        startKoin { modules(authModule) }
        try {
            return block()
        } finally {
            stopKoin()
        }
    } finally {
        activeRefreshHandler.set(null)
    }
}
