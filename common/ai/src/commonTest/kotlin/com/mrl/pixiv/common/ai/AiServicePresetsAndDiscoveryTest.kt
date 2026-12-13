package com.mrl.pixiv.common.ai

import com.mrl.pixiv.common.ai.discovery.AiGatewayDiscoveryService
import com.mrl.pixiv.common.ai.discovery.AiGatewayScope
import com.mrl.pixiv.common.ai.discovery.AiLanScanState
import com.mrl.pixiv.common.ai.discovery.LocalIpv4Subnet
import com.mrl.pixiv.common.ai.discovery.MAX_PROBE_BODY_BYTES
import com.mrl.pixiv.common.ai.discovery.TcpProbeTarget
import com.mrl.pixiv.common.ai.discovery.expandLanHosts
import com.mrl.pixiv.common.ai.discovery.fingerprintGateway
import com.mrl.pixiv.common.ai.discovery.fingerprintPort
import com.mrl.pixiv.common.ai.discovery.ipv4FromBytes
import com.mrl.pixiv.common.ai.discovery.isExcludedInterfaceName
import com.mrl.pixiv.common.ai.discovery.readBoundedText
import com.mrl.pixiv.common.ai.internal.AiHttpClientHolder
import com.mrl.pixiv.common.ai.model.OpenAiApiType
import com.mrl.pixiv.common.ai.provider.ClaudeTextClient
import com.mrl.pixiv.common.ai.provider.GeminiTextClient
import com.mrl.pixiv.common.ai.provider.OpenAiTextClient
import com.mrl.pixiv.common.data.setting.AiProvider
import com.mrl.pixiv.common.data.setting.AiTranslationConfig
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.InternalAPI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.io.Buffer
import kotlinx.io.Source
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AiServicePresetsAndDiscoveryTest {
    private val openAiClient = OpenAiTextClient(AiHttpClientHolder(TestNetworkFeature))
    private val claudeClient = ClaudeTextClient(AiHttpClientHolder(TestNetworkFeature))
    private val geminiClient = GeminiTextClient(AiHttpClientHolder(TestNetworkFeature))

    @Test
    fun urlResolutionHandlesVersionedAndPrefixedEndpoints() {
        assertEquals(
            "https://ark.cn-beijing.volces.com/api/v3/chat/completions",
            openAiClient.openAiUrl("https://ark.cn-beijing.volces.com/api/v3", OpenAiApiType.CHAT_COMPLETIONS),
        )
        assertEquals(
            "https://ark.cn-beijing.volces.com/api/v3/responses",
            openAiClient.openAiUrl("https://ark.cn-beijing.volces.com/api/v3", OpenAiApiType.RESPONSES),
        )
        assertEquals(
            "https://open.bigmodel.cn/api/paas/v4/chat/completions",
            openAiClient.openAiUrl("https://open.bigmodel.cn/api/paas/v4", OpenAiApiType.CHAT_COMPLETIONS),
        )
        assertEquals(
            "https://qianfan.baidubce.com/v2/responses",
            openAiClient.openAiUrl("https://qianfan.baidubce.com/v2", OpenAiApiType.RESPONSES),
        )
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
            openAiClient.openAiUrl(
                "https://generativelanguage.googleapis.com/v1beta/openai",
                OpenAiApiType.CHAT_COMPLETIONS,
            ),
        )
        assertEquals(
            "https://api.deepseek.com/v1/responses",
            openAiClient.openAiUrl("https://api.deepseek.com", OpenAiApiType.RESPONSES),
        )
        assertEquals(
            "https://open.bigmodel.cn/api/paas/v4/models",
            modelCatalogUrl(AiProvider.OPENAI, "https://open.bigmodel.cn/api/paas/v4"),
        )
        assertEquals(
            "https://dashscope.aliyuncs.com/apps/anthropic/v1/messages",
            claudeClient.claudeUrl("https://dashscope.aliyuncs.com/apps/anthropic"),
        )
        assertEquals(
            "http://127.0.0.1:4000/gemini/v1beta/models/gemini-4-hydrogen:generateContent",
            geminiClient.geminiUrl("http://127.0.0.1:4000/gemini", "gemini-4-hydrogen", streaming = false),
        )
        assertEquals(
            "http://127.0.0.1:4000/gemini/v1beta/models",
            modelCatalogUrl(AiProvider.GEMINI, "http://127.0.0.1:4000/gemini"),
        )
        assertEquals(
            "http://127.0.0.1:12434/engines/v1/chat/completions",
            openAiClient.openAiUrl("http://127.0.0.1:12434/engines/v1", OpenAiApiType.CHAT_COMPLETIONS),
        )
        assertEquals(
            "http://127.0.0.1:12434/engines/v1/models",
            modelCatalogUrl(AiProvider.OPENAI, "http://127.0.0.1:12434/engines/v1"),
        )
        // 自定义反向代理中间路径含版本前缀时，不能跳过 /v1 拼接。
        assertEquals(
            "https://relay.example.com/v2/tenant-a/openai/v1/chat/completions",
            openAiClient.openAiUrl("https://relay.example.com/v2/tenant-a/openai", OpenAiApiType.CHAT_COMPLETIONS),
        )
        assertEquals(
            "https://relay.example.com/v2/tenant-a/openai/v1/models",
            modelCatalogUrl(AiProvider.OPENAI, "https://relay.example.com/v2/tenant-a/openai"),
        )
    }

    @Test
    fun providerPresetFilteringExcludesUnsupportedServices() {
        val claudeOnlineIds = AiServicePresets.onlinePresetsFor(AiProvider.CLAUDE).map { it.id }
        assertTrue(AiOnlineServicePresetId.ANTHROPIC in claudeOnlineIds)
        assertTrue(AiOnlineServicePresetId.DEEPSEEK in claudeOnlineIds)
        assertTrue(AiOnlineServicePresetId.ALIYUN_BAILIAN in claudeOnlineIds)
        assertFalse(AiOnlineServicePresetId.OPENAI in claudeOnlineIds)
        assertFalse(AiOnlineServicePresetId.GOOGLE_GEMINI in claudeOnlineIds)
        assertFalse(AiOnlineServicePresetId.VOLCENGINE_ARK in claudeOnlineIds)
        assertFalse(AiOnlineServicePresetId.TENCENT_HUNYUAN in claudeOnlineIds)

        val geminiOnlineIds = AiServicePresets.onlinePresetsFor(AiProvider.GEMINI).map { it.id }
        assertEquals(listOf(AiOnlineServicePresetId.GOOGLE_GEMINI), geminiOnlineIds)

        val openAiGatewayIds = AiServicePresets.gatewayPresetsFor(AiProvider.OPENAI).map { it.id }
        assertTrue(AiGatewayPresetId.MAGPIE in openAiGatewayIds)
        assertTrue(AiGatewayPresetId.CLI_PROXY_API in openAiGatewayIds)
        assertTrue(AiGatewayPresetId.DOCKER_MODEL_RUNNER in openAiGatewayIds)
        assertFalse(AiGatewayPresetId.CLAUDE_CODE_ROUTER in openAiGatewayIds)

        val claudeGatewayIds = AiServicePresets.gatewayPresetsFor(AiProvider.CLAUDE).map { it.id }
        assertTrue(AiGatewayPresetId.OLLAMA in claudeGatewayIds)
        assertTrue(AiGatewayPresetId.LM_STUDIO in claudeGatewayIds)
        assertTrue(AiGatewayPresetId.MAGPIE in claudeGatewayIds)
        assertTrue(AiGatewayPresetId.CLAUDE_CODE_ROUTER in claudeGatewayIds)
        assertTrue(AiGatewayPresetId.EXO in claudeGatewayIds)
        assertFalse(AiGatewayPresetId.XINFERENCE in claudeGatewayIds)
        assertFalse(AiGatewayPresetId.TABBY_API in claudeGatewayIds)
        assertFalse(AiGatewayPresetId.KOBOLDCPP in claudeGatewayIds)

        val geminiGatewayIds = AiServicePresets.gatewayPresetsFor(AiProvider.GEMINI).map { it.id }
        assertEquals(
            listOf(
                AiGatewayPresetId.MAGPIE,
                AiGatewayPresetId.CLI_PROXY_API,
                AiGatewayPresetId.SUB2API,
                AiGatewayPresetId.NEW_API,
                AiGatewayPresetId.LITELLM,
                AiGatewayPresetId.NINE_ROUTER,
            ),
            geminiGatewayIds,
        )
    }

    @Test
    fun responseApiSupportDisablesChatOnlyPresetsAndLeavesCustomUnrestricted() {
        val zhipuPreset = AiServicePresets.onlinePresets.first { it.id == AiOnlineServicePresetId.ZHIPU_BIGMODEL }
        val deepSeekPreset = AiServicePresets.onlinePresets.first { it.id == AiOnlineServicePresetId.DEEPSEEK }
        val xinferenceGateway = AiServicePresets.gatewayPresetById(AiGatewayPresetId.XINFERENCE)
        val ollamaGateway = AiServicePresets.gatewayPresetById(AiGatewayPresetId.OLLAMA)

        val base = AiTranslationConfig(
            provider = AiProvider.OPENAI,
            endpoint = "https://api.openai.com/v1",
            apiKey = "sk-openai-secret",
            responseApi = true,
        )

        val withZhipu = AiServicePresets.applyOnlinePreset(base, zhipuPreset)
        assertFalse(withZhipu.responseApi)
        assertFalse(AiServicePresets.isOpenAiResponsesApiSupported(withZhipu))
        assertEquals("", withZhipu.apiKey)

        val withDeepSeek = AiServicePresets.applyOnlinePreset(base, deepSeekPreset)
        assertTrue(withDeepSeek.responseApi)
        assertTrue(AiServicePresets.isOpenAiResponsesApiSupported(withDeepSeek))

        val withXinference = AiServicePresets.applyGatewayPreset(base, xinferenceGateway, host = "192.168.1.20")
        assertFalse(withXinference.responseApi)
        assertFalse(AiServicePresets.isOpenAiResponsesApiSupported(withXinference))
        assertEquals("", withXinference.apiKey)

        val withOllama = AiServicePresets.applyGatewayPreset(base, ollamaGateway, host = "127.0.0.1")
        assertTrue(withOllama.responseApi)
        assertTrue(AiServicePresets.isOpenAiResponsesApiSupported(withOllama))

        val withMagpie = AiServicePresets.applyGatewayPreset(
            base,
            AiServicePresets.gatewayPresetById(AiGatewayPresetId.MAGPIE),
            host = "127.0.0.1",
        )
        assertTrue(withMagpie.responseApi)
        assertTrue(AiServicePresets.isOpenAiResponsesApiSupported(withMagpie))

        val withDockerModelRunner = AiServicePresets.applyGatewayPreset(
            base,
            AiServicePresets.gatewayPresetById(AiGatewayPresetId.DOCKER_MODEL_RUNNER),
            host = "127.0.0.1",
        )
        assertEquals("http://127.0.0.1:12434/engines/v1", withDockerModelRunner.endpoint)
        assertFalse(withDockerModelRunner.responseApi)
        assertFalse(AiServicePresets.isOpenAiResponsesApiSupported(withDockerModelRunner))

        // 手动输入的自定义公网或局域网地址不受预设限制。
        val customPublic = base.copy(
            endpoint = "https://my-relay.example.com/v1",
            endpointPresetId = null,
            responseApi = true,
        )
        assertTrue(AiServicePresets.isOpenAiResponsesApiSupported(customPublic))

        val customLanSamePort = base.copy(
            endpoint = "http://192.168.1.50:9997/v1",
            endpointPresetId = null,
            responseApi = true,
        )
        assertTrue(AiServicePresets.isOpenAiResponsesApiSupported(customLanSamePort))

        // 升级前已手动配置硅基流动并开启 responseApi 的旧配置，实际请求应统一降级为 Chat Completions。
        val legacySiliconFlow = AiTranslationConfig(
            provider = AiProvider.OPENAI,
            endpoint = "https://api.siliconflow.cn/v1",
            apiKey = "sk-sf",
            responseApi = true,
            endpointPresetId = null,
        )
        assertFalse(AiServicePresets.effectiveOpenAiResponsesApi(legacySiliconFlow))
        assertEquals(
            OpenAiApiType.CHAT_COMPLETIONS,
            openAiClient.resolveApiType(
                AiTextRequest(
                    provider = AiProvider.OPENAI,
                    endpoint = legacySiliconFlow.endpoint,
                    apiKey = legacySiliconFlow.apiKey,
                    model = "Qwen/Qwen3-32B",
                    messages = listOf(AiTextMessage(AiMessageRole.USER, "hi")),
                    responseApi = legacySiliconFlow.responseApi,
                )
            ),
        )
    }

    @Test
    fun switchingSchemePortOrPresetOnSameHostClearsApiKey() {
        val litellm = AiServicePresets.gatewayPresetById(AiGatewayPresetId.LITELLM)
        val llamaServer = AiServicePresets.gatewayPresetById(AiGatewayPresetId.LLAMA_SERVER)
        val sub2Api = AiServicePresets.gatewayPresetById(AiGatewayPresetId.SUB2API)

        val httpsOtherPort = AiTranslationConfig(
            provider = AiProvider.OPENAI,
            endpoint = "https://192.168.1.20:8443/v1",
            apiKey = "sk-private-https",
        )
        assertEquals("", AiServicePresets.applyGatewayPreset(httpsOtherPort, litellm, host = "192.168.1.20").apiKey)

        val httpsSamePort = httpsOtherPort.copy(endpoint = "https://192.168.1.20:4000/v1")
        assertEquals("", AiServicePresets.applyGatewayPreset(httpsSamePort, litellm, host = "192.168.1.20").apiKey)

        val onSub2Api = AiTranslationConfig(
            provider = AiProvider.OPENAI,
            endpoint = "http://192.168.1.20:8080/v1",
            apiKey = "sk-sub2api",
            endpointPresetId = sub2Api.id.storageId,
        )
        assertEquals("", AiServicePresets.applyGatewayPreset(onSub2Api, llamaServer, host = "192.168.1.20").apiKey)
        assertEquals("sk-sub2api", AiServicePresets.applyGatewayPreset(onSub2Api, sub2Api, host = "192.168.1.20").apiKey)
    }

    @Test
    fun gatewayPresetDoesNotGuessEmptyApiKeyAndRespectsExplicitOptIn() = runTest {
        val magpie = AiServicePresets.gatewayPresetById(AiGatewayPresetId.MAGPIE)
        val googleOnline = AiServicePresets.onlinePresets.first { it.id == AiOnlineServicePresetId.GOOGLE_GEMINI }
        val initial = AiTranslationConfig(
            provider = AiProvider.GEMINI,
            endpoint = "https://generativelanguage.googleapis.com",
            apiKey = "old-google-key",
            model = "gemini-4-hydrogen",
        )
        val appliedLocal = AiServicePresets.applyGatewayPreset(initial, magpie, host = LOCALHOST_LOOPBACK)
        assertEquals("http://127.0.0.1:3425", appliedLocal.endpoint)
        assertEquals("", appliedLocal.apiKey)
        assertFalse(appliedLocal.allowEmptyApiKey)
        assertFalse(appliedLocal.isReadyForAiRequest())

        // 用户显式勾选允许空 API Key 后才免密就绪，且重复选中同一预设会保留该状态。
        val optedInLocal = appliedLocal.copy(allowEmptyApiKey = true)
        assertTrue(optedInLocal.isReadyForAiRequest())
        assertTrue(AiServicePresets.applyGatewayPreset(optedInLocal, magpie, host = LOCALHOST_LOOPBACK).allowEmptyApiKey)

        // 切换到局域网不同主机或在线预设时重置 allowEmptyApiKey，不跨服务沿用。
        val appliedLan = AiServicePresets.applyGatewayPreset(optedInLocal, magpie, host = "192.168.1.10")
        assertEquals("", appliedLan.apiKey)
        assertFalse(appliedLan.allowEmptyApiKey)
        assertFalse(appliedLan.isReadyForAiRequest())
        assertTrue(appliedLan.copy(apiKey = "lan-key").isReadyForAiRequest())
        assertTrue(appliedLan.copy(allowEmptyApiKey = true).isReadyForAiRequest())
        assertFalse(AiServicePresets.applyOnlinePreset(optedInLocal, googleOnline).allowEmptyApiKey)

        var sentApiKeyHeader: String? = "unset"
        val mockClient = HttpClient(
            MockEngine { request ->
                sentApiKeyHeader = request.headers["x-goog-api-key"]
                respond(
                    content = """{"candidates":[{"content":{"parts":[{"text":"译文"}]}}]}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            }
        )
        try {
            val response = geminiClient.generateText(
                request = AiTextRequest(
                    provider = AiProvider.GEMINI,
                    endpoint = optedInLocal.endpoint,
                    apiKey = optedInLocal.apiKey,
                    model = optedInLocal.model,
                    messages = listOf(AiTextMessage(AiMessageRole.USER, "hello")),
                ),
                client = mockClient,
            )
            assertEquals("译文", response.text)
            assertNull(sentApiKeyHeader)
        } finally {
            mockClient.close()
        }
    }

    @Test
    fun expandLanHostsClampsWideMaskAndSkipsLocalAndExcludedInterfaces() {
        assertTrue(isExcludedInterfaceName("utun3"))
        assertTrue(isExcludedInterfaceName("rmnet_data0"))
        assertTrue(isExcludedInterfaceName("v4-rmnet_data0"))
        assertTrue(isExcludedInterfaceName("clat4"))
        assertTrue(isExcludedInterfaceName("p2p0"))
        assertTrue(isExcludedInterfaceName("docker0"))
        assertFalse(isExcludedInterfaceName("en0"))
        assertFalse(isExcludedInterfaceName("wlan0"))

        val hosts = expandLanHosts(
            listOf(
                LocalIpv4Subnet(
                    interfaceName = "en0",
                    localAddress = ipv4FromBytes(10, 0, 5, 10),
                    prefixLength = 16,
                ),
            )
        )
        assertEquals(253, hosts.size)
        assertFalse("10.0.5.0" in hosts)
        assertFalse("10.0.5.10" in hosts)
        assertFalse("10.0.5.255" in hosts)
        assertTrue("10.0.5.11" in hosts)
        assertTrue("10.0.5.1" in hosts)
    }

    @Test
    fun fingerprinterDetectsRealGatewaysAndRejectsAirPlayAndHtml() = runTest {
        val ollama = AiServicePresets.gatewayPresetById(AiGatewayPresetId.OLLAMA)
        val magpie = AiServicePresets.gatewayPresetById(AiGatewayPresetId.MAGPIE)
        val dockerModelRunner = AiServicePresets.gatewayPresetById(AiGatewayPresetId.DOCKER_MODEL_RUNNER)
        val tabby = AiServicePresets.gatewayPresetById(AiGatewayPresetId.TABBY_API)
        val newApi = AiServicePresets.gatewayPresetById(AiGatewayPresetId.NEW_API)
        val llamaServer = AiServicePresets.gatewayPresetById(AiGatewayPresetId.LLAMA_SERVER)
        val sub2Api = AiServicePresets.gatewayPresetById(AiGatewayPresetId.SUB2API)
        var transportErrorFallbackCalls = 0

        val client = HttpClient(
            MockEngine { request ->
                val hostPort = "${request.url.host}:${request.url.port}"
                val path = request.url.encodedPath
                when {
                    hostPort == "192.168.1.10:11434" && path == "/api/tags" -> respond(
                        content = """{"models":[{"name":"qwen3:8b"},{"name":"gemma3:12b"}]}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )

                    hostPort == "192.168.1.10:3425" && path == "/api/hello" -> respond(
                        content = """{"name":"magpie","version":"0.2.0"}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )

                    hostPort == "192.168.1.10:12434" && path == "/engines/v1/models" -> respond(
                        content = """{"object":"list","data":[{"id":"ai/qwen3"}]}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )

                    hostPort == "192.168.1.10:5000" -> respond(
                        content = "",
                        status = HttpStatusCode.Forbidden,
                        headers = headersOf(HttpHeaders.Server, "AirTunes/750.3"),
                    )

                    hostPort == "192.168.1.10:3000" && path == "/api/status" -> respond(
                        content = """{"success":true,"data":{"system_name":"Home New API","version":"v0.9"}}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )

                    hostPort == "192.168.1.11:8080" -> respond(
                        content = "<html><body>Nginx welcome</body></html>",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Text.Html.toString()),
                    )

                    hostPort == "192.168.1.12:8080" && path == "/props" -> respond(
                        content = """{"default_generation_settings":{"n_ctx":8192}}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )

                    hostPort == "192.168.1.13:8080" && path == "/v1/models" -> respond(
                        content = """{"error":{"message":"invalid api key"}}""",
                        status = HttpStatusCode.Unauthorized,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )

                    hostPort == "192.168.1.99:11434" -> {
                        transportErrorFallbackCalls += 1
                        throw IllegalStateException("connect timeout")
                    }

                    else -> respond(content = "not found", status = HttpStatusCode.NotFound)
                }
            }
        )

        try {
            val ollamaResult = fingerprintGateway("192.168.1.10", 11434, ollama, client)
            assertNotNull(ollamaResult)
            assertEquals(2, ollamaResult.modelCount)

            val magpieLocal = fingerprintGateway("192.168.1.10", 3425, magpie, client, AiGatewayScope.LOCAL)
            assertNotNull(magpieLocal)
            assertFalse(magpieLocal.requiresAuth)
            val magpieLan = fingerprintGateway("192.168.1.10", 3425, magpie, client, AiGatewayScope.LAN)
            assertNotNull(magpieLan)
            assertTrue(magpieLan.requiresAuth)

            val dmrResult = fingerprintGateway("192.168.1.10", 12434, dockerModelRunner, client)
            assertNotNull(dmrResult)
            assertEquals(1, dmrResult.modelCount)

            val airplayResult = fingerprintGateway("192.168.1.10", 5000, tabby, client)
            assertNull(airplayResult)

            val newApiResult = fingerprintGateway("192.168.1.10", 3000, newApi, client)
            assertNotNull(newApiResult)
            assertEquals("Home New API", newApiResult.detectedName)
            assertTrue(newApiResult.requiresAuth)

            val htmlResult = fingerprintGateway("192.168.1.11", 8080, llamaServer, client)
            assertNull(htmlResult)

            // 8080 共享端口区分：llama-server 在 Gemini 模式下应被排除，带鉴权的 Sub2API 应被识别。
            val llamaInGemini = fingerprintPort("192.168.1.12", 8080, listOf(sub2Api), AiGatewayScope.LAN, client)
            assertNull(llamaInGemini)
            val llamaInOpenAi = fingerprintPort("192.168.1.12", 8080, listOf(llamaServer, sub2Api), AiGatewayScope.LAN, client)
            assertNotNull(llamaInOpenAi)
            assertEquals(AiGatewayPresetId.LLAMA_SERVER, llamaInOpenAi.gateway.id)
            val sub2ApiResult = fingerprintPort("192.168.1.13", 8080, listOf(llamaServer, sub2Api), AiGatewayScope.LAN, client)
            assertNotNull(sub2ApiResult)
            assertEquals(AiGatewayPresetId.SUB2API, sub2ApiResult.gateway.id)
            assertTrue(sub2ApiResult.requiresAuth)

            // 传输层异常应立即短路，不继续尝试同一网关的后续探针路径。
            val timeoutResult = fingerprintGateway("192.168.1.99", 11434, ollama, client)
            assertNull(timeoutResult)
            assertEquals(1, transportErrorFallbackCalls)
        } finally {
            client.close()
        }
    }

    @Test
    fun lanScanFiltersCandidatesByProviderAndReportsDiscoveredServices() = runTest {
        val service = AiGatewayDiscoveryService()
        val probedPorts = mutableSetOf<Int>()
        val client = HttpClient(
            MockEngine(
                MockEngineConfig().apply {
                    dispatcher = Dispatchers.Unconfined
                    addHandler { request ->
                        when (request.url.encodedPath) {
                            "/api/status" -> respond(
                                content = """{"success":true,"data":{"system_name":"New API"}}""",
                                status = HttpStatusCode.OK,
                                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                            )

                            else -> respond(content = "", status = HttpStatusCode.NotFound)
                        }
                    }
                }
            )
        )

        try {
            val events = service.scanLanWith(
                provider = AiProvider.GEMINI,
                discoverSubnets = {
                    listOf(LocalIpv4Subnet("en0", ipv4FromBytes(192, 168, 1, 2), 29))
                },
                probePorts = { targets, _ ->
                    targets.forEach { probedPorts += it.port }
                    targets.filter { it == TcpProbeTarget("192.168.1.5", 3000) }
                },
                httpClient = client,
            ).toList()

            assertEquals(setOf(3425, 8317, 8080, 3000, 4000, 20128), probedPorts)
            val finalState = events.last()
            assertEquals(AiLanScanState.COMPLETED, finalState.state)
            assertEquals(1, finalState.services.size)
            assertEquals("http://192.168.1.5:3000", finalState.services.single().endpoint)
        } finally {
            client.close()
        }
    }

    @Test
    fun lanScanRunsPortsConcurrentlyDeduplicatesSharedPortsAndCapsFakeOpenHostStorm() = runTest {
        val service = AiGatewayDiscoveryService()
        val probedPorts = mutableListOf<Int>()
        val httpHostsProbedOnFirstPort = mutableSetOf<String>()
        var inFlightPorts = 0
        var maxInFlightPorts = 0
        val client = HttpClient(
            MockEngine(
                MockEngineConfig().apply {
                    dispatcher = Dispatchers.Unconfined
                    addHandler { request ->
                        if (request.url.port == 11434) {
                            httpHostsProbedOnFirstPort += request.url.host
                        }
                        throw IllegalStateException("tun blackhole")
                    }
                }
            )
        )

        try {
            val events = service.scanLanWith(
                provider = AiProvider.OPENAI,
                discoverSubnets = {
                    listOf(LocalIpv4Subnet("wlan0", ipv4FromBytes(192, 168, 1, 2), 24))
                },
                portScanConcurrency = 3,
                probePorts = { targets, _ ->
                    val port = targets.first().port
                    probedPorts += port
                    inFlightPorts += 1
                    if (inFlightPorts > maxInFlightPorts) {
                        maxInFlightPorts = inFlightPorts
                    }
                    delay(10)
                    inFlightPorts -= 1
                    // 模拟未绕过的 VPN TUN 对 11434 端口全部 253 个主机返回假握手成功。
                    if (port == 11434) targets else emptyList()
                },
                httpClient = client,
            ).toList()

            // 验证确有多端口并发执行且遵循并发上限。
            assertEquals(3, maxInFlightPorts)
            // 8080（llama-server + Sub2API）只扫描一次，无重复端口。
            assertEquals(probedPorts.distinct(), probedPorts)
            assertEquals(1, probedPorts.count { it == 8080 })
            assertEquals(AiLanScanState.COMPLETED, events.last().state)
            assertEquals(probedPorts.size, events.last().scannedSteps)
            // 扫描进度单调递增直至完成。
            assertEquals((0..probedPorts.size).toList(), events.dropLast(1).map { it.scannedSteps })
            // 假开放风暴被截断抽检，不会对全部 253 个主机发起 HTTP 探针。
            assertTrue(httpHostsProbedOnFirstPort.size <= 12)
        } finally {
            client.close()
        }
    }

    @Test
    fun boundedProbeReadStopsAtLimitAndSkipsTruncatedJson() = runTest {
        val oversizedPayload = buildString {
            append("""{"object":"list","data":[""")
            repeat(800) { index ->
                if (index > 0) append(',')
                append("""{"id":"model-$index","desc":"${"x".repeat(48)}"}""")
            }
            append("]}")
        }
        assertTrue(oversizedPayload.length > MAX_PROBE_BODY_BYTES)

        var pulledBytes = 0
        var cancelled = false
        val channel = ChunkedTrackingByteReadChannel(
            source = oversizedPayload.encodeToByteArray(),
            chunkSize = 4096,
            onChunkPulled = { pulledBytes += it },
            onCancelled = { cancelled = true },
        )
        val (prefix, truncated) = readBoundedText(channel, MAX_PROBE_BODY_BYTES)
        assertTrue(truncated)
        assertEquals(MAX_PROBE_BODY_BYTES, prefix.length)
        assertTrue(cancelled)
        assertTrue(pulledBytes <= MAX_PROBE_BODY_BYTES + 4096)

        val dmr = AiServicePresets.gatewayPresetById(AiGatewayPresetId.DOCKER_MODEL_RUNNER)
        val client = HttpClient(
            MockEngine {
                respond(
                    content = ByteReadChannel(oversizedPayload.encodeToByteArray()),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            }
        )
        try {
            assertNull(fingerprintGateway("192.168.1.30", 12434, dmr, client))
        } finally {
            client.close()
        }
    }
}

/** 按固定分片按需喂数的测试通道，用于验证探针达字节上限后立即停止读取并取消流。 */
@OptIn(InternalAPI::class)
private class ChunkedTrackingByteReadChannel(
    private val source: ByteArray,
    private val chunkSize: Int,
    private val onChunkPulled: (Int) -> Unit,
    private val onCancelled: () -> Unit,
) : ByteReadChannel {
    private val buffer = Buffer()
    private var offset = 0
    private var cancelled = false

    override val closedCause: Throwable? = null

    override val isClosedForRead: Boolean
        get() = (cancelled || offset >= source.size) && buffer.exhausted()

    override val readBuffer: Source
        get() = buffer

    override suspend fun awaitContent(min: Int): Boolean {
        if (cancelled) return false
        while (buffer.size < min && offset < source.size) {
            val count = minOf(chunkSize, source.size - offset)
            buffer.write(source, offset, offset + count)
            offset += count
            onChunkPulled(count)
        }
        return buffer.size >= min
    }

    override fun cancel(cause: Throwable?) {
        cancelled = true
        buffer.clear()
        onCancelled()
    }
}
