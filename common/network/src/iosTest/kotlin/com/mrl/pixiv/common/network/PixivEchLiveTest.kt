@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.mrl.pixiv.common.network

import com.mrl.pixiv.common.data.Constants.API_HOST
import com.mrl.pixiv.common.data.Constants.IMAGE_HOST
import com.mrl.pixiv.common.data.Constants.WEB_HOST
import com.mrl.pixiv.common.data.setting.UserPreference.BypassSetting
import com.mrl.pixiv.common.network.ech.PIXIV_ECH_CERTIFICATE
import com.mrl.pixiv.common.network.ech.PIXIV_ECH_REJECTED
import com.mrl.pixiv.common.network.ech.PIXIV_ECH_TLS_HANDSHAKE
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import platform.Foundation.NSProcessInfo
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PixivEchLiveTest {
    @Test
    fun pixivHostsUseEchAndImageOmitsSni() = runBlocking {
        if (!liveEnabled()) return@runBlocking

        val trace = NetworkDiagnosticTrace()
        client(trace).use { client ->
            for (host in PIXIV_ECH_HOSTS) {
                val response = client.get("https://$host/cdn-cgi/trace")
                assertEquals(HttpStatusCode.OK, response.status, host)
                val lines = response.bodyAsText().lineSequence().toSet()
                assertTrue("sni=encrypted" in lines, host)
                assertTrue("tls=TLSv1.3" in lines, host)
                val dns = trace.events.last { it.host == host && it.stage == NetworkDiagnosticStage.DNS }
                assertTrue(NetworkDiagnosticResolver.DOH in dns.resolvers, "$host 未取得 DoH 地址")
                val peer = trace.events.last { it.host == host && it.stage == NetworkDiagnosticStage.CONNECT }
                val tls = trace.events.last { it.host == host && it.stage == NetworkDiagnosticStage.TLS }
                assertEquals(NetworkDiagnosticRouteMode.ECH, peer.route?.mode)
                val ip = assertNotNull(peer.route?.peer, host)
                assertEquals("TLSv1.3", tls.tlsVersion)
                assertEquals(NetworkDiagnosticSni.ENCRYPTED, tls.sni)
                println("ECH LIVE $host HTTP 200 ${response.version} peer=$ip sni=encrypted tls=TLSv1.3")
            }

            val user = client.get("https://$WEB_HOST/ajax/user/11?full=1").bodyAsText()
            val webConnection = trace.events.last { it.host == WEB_HOST && it.stage == NetworkDiagnosticStage.CONNECT }
            assertEquals(true, webConnection.reusedConnection)
            println("ECH LIVE $WEB_HOST reused the pooled connection")
            val profile = Json.parseToJsonElement(user).jsonObject.getValue("body").jsonObject
            val imageUrl = sequenceOf("imageBig", "image")
                .mapNotNull { profile[it]?.jsonPrimitive?.content }
                .map(::Url)
                .first { it.protocol == URLProtocol.HTTPS && it.host == IMAGE_HOST }
            val image = client.get(imageUrl) {
                header(HttpHeaders.Referrer, "https://$API_HOST/")
            }
            assertEquals(HttpStatusCode.OK, image.status)
            val size = image.bodyAsBytes().size
            assertTrue(size > 0)
            val dns = trace.events.last { it.host == IMAGE_HOST && it.stage == NetworkDiagnosticStage.DNS }
            assertTrue(NetworkDiagnosticResolver.DOH in dns.resolvers, "$IMAGE_HOST 未取得 DoH 地址")
            val tls = trace.events.last { it.host == IMAGE_HOST && it.stage == NetworkDiagnosticStage.TLS }
            assertEquals(NetworkDiagnosticSni.OMITTED, tls.sni)
            println("ECH LIVE $IMAGE_HOST HTTP 200 ${image.version} sni=none bytes=$size")
        }
    }

    @Test
    fun forgedEchFailsBeforeHttp() = runBlocking {
        if (!liveEnabled()) return@runBlocking

        // 使用格式有效的 X25519 配置和保留的 .test 外层域名，确保请求进入 TLS 握手。
        val config = Base64.decode("AEX+DQBB/wAgACAJAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAEAAEAAQASdW50cnVzdGVkLWVjaC50ZXN0AAA=")
        val trace = NetworkDiagnosticTrace()
        client(trace, config).use { client ->
            val failure = assertFailsWith<PixivEchFailure> {
                client.get("https://$API_HOST/cdn-cgi/trace")
            }
            assertTrue(
                failure.code in setOf(PIXIV_ECH_TLS_HANDSHAKE, PIXIV_ECH_REJECTED, PIXIV_ECH_CERTIFICATE),
                "Unexpected transport error code ${failure.code}",
            )
            assertTrue(trace.events.none { it.stage == NetworkDiagnosticStage.HTTP })
            println("ECH LIVE forged configuration rejected before HTTP (code=${failure.code})")
        }
    }

    private fun liveEnabled(): Boolean = NSProcessInfo.processInfo.environment["PIXIV_ECH_LIVE"] == "1"

    private fun client(diagnosticTrace: NetworkDiagnosticTrace, configOverride: ByteArray? = null): HttpClient =
        HttpClient(httpEngineFactory) {
            configurePixivNetworkProxy(BypassSetting.ECH())
            engine {
                (this as PixivEchEngineConfig).trace = diagnosticTrace
                echConfigOverride = configOverride
            }
            followRedirects = false
            install(HttpTimeout) {
                requestTimeoutMillis = 30_000
                connectTimeoutMillis = 5_000
                socketTimeoutMillis = 10_000
            }
        }
}
