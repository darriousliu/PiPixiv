package com.mrl.pixiv.common.network

import com.mrl.pixiv.common.data.Constants.API_HOST
import com.mrl.pixiv.common.util.PixivServiceException
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PixivServiceResponseTest {
    @Test
    fun maintenanceAndServerErrorsFailInsteadOfDecodingAsEmptyData() = runBlocking {
        val engine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/maintenance-json" -> respond(maintenanceJson, HttpStatusCode.ServiceUnavailable, json)
                "/maintenance-unlabeled" -> respond("{}", HttpStatusCode.ServiceUnavailable, json)
                "/maintenance-gateway" -> respond(
                    "<html><body>pixiv is currently under maintenance.</body></html>",
                    HttpStatusCode.BadGateway,
                    html,
                )
                "/bad-gateway" -> respond("<html><body>502 Bad Gateway</body></html>", HttpStatusCode.BadGateway, html)
                "/server-error" -> respond("""{"error":{"message":""}}""", HttpStatusCode.InternalServerError, json)
                else -> respond("""{"error":{"message":"Not found"}}""", HttpStatusCode.NotFound, json)
            }
        }
        HttpClient(engine) { install(ContentNegotiation) { json() } }
            .applyAppApiRequests(readProxyHost = { "" }, readAccessToken = { "token" })
            .use { client ->
                val maintenance = assertFailsWith<PixivServiceException> { client.get("https://$API_HOST/maintenance-json") }
                assertTrue(maintenance.isMaintenance)
                assertEquals(503, maintenance.statusCode)
                assertEquals("System maintenance / 現在メンテナンス中です。", maintenance.serverMessage)

                // 503 本身就代表维护，即使响应体没有说明。
                assertTrue(assertFailsWith<PixivServiceException> { client.get("https://$API_HOST/maintenance-unlabeled") }.isMaintenance)

                val gateway = assertFailsWith<PixivServiceException> { client.get("https://$API_HOST/maintenance-gateway") }
                assertTrue(gateway.isMaintenance)
                assertEquals(502, gateway.statusCode)

                val badGateway = assertFailsWith<PixivServiceException> { client.get("https://$API_HOST/bad-gateway") }
                assertFalse(badGateway.isMaintenance)
                assertEquals(502, badGateway.statusCode)

                val server = assertFailsWith<PixivServiceException> { client.get("https://$API_HOST/server-error") }
                assertFalse(server.isMaintenance)
                assertEquals(500, server.statusCode)

                // 普通 4xx 不拦截，检查过的响应体仍能被调用方解码。
                assertTrue("error" in client.get("https://$API_HOST/missing").body<JsonObject>())
            }
    }

    @Test
    fun tokenRefreshMaintenanceIsNotReportedAsInvalidGrant() = runBlocking {
        val engine = MockEngine { request ->
            when (request.url.parameters["case"]) {
                "maintenance" -> respond(maintenanceJson, HttpStatusCode.ServiceUnavailable, json)
                else -> respond("""{"error":"invalid_grant"}""", HttpStatusCode.BadRequest, json)
            }
        }
        HttpClient(engine) { install(ContentNegotiation) { json() } }
            .applyAuthRequests()
            .use { client ->
                val maintenance = assertFailsWith<PixivServiceException> { client.post("$tokenUrl?case=maintenance") }
                assertTrue(maintenance.isMaintenance)
                assertEquals(503, maintenance.statusCode)

                // invalid_grant 仍原样交给刷新逻辑判断是否需要重新登录。
                val invalidGrant = client.post("$tokenUrl?case=invalid")
                assertEquals(HttpStatusCode.BadRequest, invalidGrant.status)
                assertTrue("error" in invalidGrant.body<JsonObject>())
            }
    }

    private val json = headersOf(HttpHeaders.ContentType, "application/json")
    private val html = headersOf(HttpHeaders.ContentType, "text/html; charset=utf-8")
    private val tokenUrl = "https://oauth.secure.pixiv.net/auth/token"
    private val maintenanceJson = """
        {"error":{"user_message":"現在メンテナンス中です。","message":"System maintenance","reason":"","user_message_details":{}}}
    """.trimIndent()
}
