package com.mrl.pixiv.common.ai.discovery

import com.mrl.pixiv.common.ai.AiGatewayPreset
import com.mrl.pixiv.common.ai.AiGatewayPresetId
import com.mrl.pixiv.common.ai.internal.aiJson
import com.mrl.pixiv.common.ai.internal.jsonArrayOrNull
import com.mrl.pixiv.common.ai.internal.jsonObjectOrNull
import com.mrl.pixiv.common.ai.internal.stringOrNull
import io.ktor.client.HttpClient
import io.ktor.client.request.prepareGet
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.cancel
import io.ktor.utils.io.readBuffer
import kotlinx.coroutines.CancellationException
import kotlinx.io.readByteArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** 单个开放端口经 HTTP 指纹校验后的识别结果。 */
internal data class GatewayFingerprintResult(
    val gateway: AiGatewayPreset,
    val modelCount: Int? = null,
    val requiresAuth: Boolean = false,
    val detectedName: String? = null,
)

private data class ProbeHttpResponse(
    val statusCode: Int,
    val contentType: String?,
    val serverHeader: String?,
    val body: String,
    val truncated: Boolean,
) {
    val isJsonContent: Boolean
        get() = contentType?.contains("json", ignoreCase = true) == true ||
            body.trimStart().startsWith("{")

    fun parseJsonObjectOrNull(): JsonObject? {
        if (!isJsonContent || truncated) return null
        return runCatching { aiJson.parseToJsonElement(body).jsonObjectOrNull() }.getOrNull()
    }
}

private sealed interface ProbeOutcome {
    data class Responded(val response: ProbeHttpResponse) : ProbeOutcome
    data object TransportError : ProbeOutcome
}

/**
 * 针对同一端口上的候选网关列表做 HTTP 指纹识别。
 *
 * 任一探针发生传输层超时或断连时立即短路终止，避免在假开放或丢包主机上叠加等待多个请求超时。
 */
internal suspend fun fingerprintPort(
    host: String,
    port: Int,
    candidates: List<AiGatewayPreset>,
    scope: AiGatewayScope,
    httpClient: HttpClient,
): GatewayFingerprintResult? {
    if (candidates.isEmpty()) return null
    val base = "http://${formatHostForUrl(host)}:$port"
    if (port == PORT_SHARED_8080 && candidates.any { it.id == AiGatewayPresetId.LLAMA_SERVER || it.id == AiGatewayPresetId.SUB2API }) {
        return probeSharedPort8080(base, candidates, httpClient)
    }
    return fingerprintGateway(host, port, candidates.first(), httpClient, scope)
}

/**
 * 通过轻量级 HTTP 探针对单个候选网关做指纹校验，过滤普通 Web 服务与非 LLM 端口。
 */
internal suspend fun fingerprintGateway(
    host: String,
    port: Int,
    candidate: AiGatewayPreset,
    httpClient: HttpClient,
    scope: AiGatewayScope = AiGatewayScope.LAN,
): GatewayFingerprintResult? {
    val base = "http://${formatHostForUrl(host)}:$port"

    return when (candidate.id) {
        AiGatewayPresetId.OLLAMA -> probeOllama(base, candidate, httpClient)
        AiGatewayPresetId.LM_STUDIO -> probeLmStudio(base, candidate, httpClient)
        AiGatewayPresetId.MAGPIE -> probeMagpie(base, candidate, scope, httpClient)
        AiGatewayPresetId.CLI_PROXY_API -> probeCliProxyApi(base, candidate, httpClient)
        AiGatewayPresetId.LLAMA_SERVER -> probeSharedPort8080(base, listOf(candidate), httpClient)
        AiGatewayPresetId.SUB2API -> probeSharedPort8080(base, listOf(candidate), httpClient)
        AiGatewayPresetId.VLLM -> probeVllm(base, candidate, httpClient)
        AiGatewayPresetId.SGLANG -> probeSglang(base, candidate, httpClient)
        AiGatewayPresetId.LITELLM -> probeLiteLlm(base, candidate, httpClient)
        AiGatewayPresetId.NEW_API -> probeNewApi(base, candidate, httpClient)
        AiGatewayPresetId.NINE_ROUTER -> probeOpenAiModels(base, candidate, httpClient, allowUnauthorizedJson = true)
        AiGatewayPresetId.CLAUDE_CODE_ROUTER -> probeClaudeCodeRouter(base, candidate, httpClient)
        AiGatewayPresetId.DOCKER_MODEL_RUNNER -> probeDockerModelRunner(base, candidate, httpClient)
        AiGatewayPresetId.EXO -> probeOpenAiModels(base, candidate, httpClient, allowUnauthorizedJson = false)
        AiGatewayPresetId.JAN -> probeOpenAiModels(base, candidate, httpClient, allowUnauthorizedJson = true)
        AiGatewayPresetId.XINFERENCE -> probeOpenAiModels(base, candidate, httpClient, allowUnauthorizedJson = false)
        AiGatewayPresetId.TABBY_API -> probeTabbyApi(base, candidate, httpClient)
        AiGatewayPresetId.KOBOLDCPP -> probeKoboldCpp(base, candidate, httpClient)
    }
}

private suspend fun probeOllama(
    base: String,
    candidate: AiGatewayPreset,
    client: HttpClient,
): GatewayFingerprintResult? {
    val tags = safeGet(client, "$base/api/tags").responseOrNull() ?: return null
    val tagsJson = tags.takeIf { it.statusCode == 200 }?.parseJsonObjectOrNull()
    val models = tagsJson?.get("models")?.jsonArrayOrNull()
    if (models != null) {
        return GatewayFingerprintResult(
            gateway = candidate,
            modelCount = models.size,
            requiresAuth = false,
        )
    }
    val version = safeGet(client, "$base/api/version").responseOrNull() ?: return null
    val versionJson = version.takeIf { it.statusCode == 200 }?.parseJsonObjectOrNull()
    if (!versionJson?.get("version").stringOrNull().isNullOrBlank()) {
        return GatewayFingerprintResult(gateway = candidate, requiresAuth = false)
    }
    val root = safeGet(client, "$base/").responseOrNull() ?: return null
    if (root.statusCode == 200 && root.body.contains("Ollama is running", ignoreCase = true)) {
        return GatewayFingerprintResult(gateway = candidate, requiresAuth = false)
    }
    return null
}

private suspend fun probeLmStudio(
    base: String,
    candidate: AiGatewayPreset,
    client: HttpClient,
): GatewayFingerprintResult? {
    val v0 = safeGet(client, "$base/api/v0/models").responseOrNull() ?: return null
    val v0Json = v0.takeIf { it.statusCode == 200 }?.parseJsonObjectOrNull()
    val v0Data = v0Json?.get("data")?.jsonArrayOrNull()
    if (v0Data != null) {
        return GatewayFingerprintResult(
            gateway = candidate,
            modelCount = v0Data.size,
            requiresAuth = false,
        )
    }
    return probeOpenAiModels(base, candidate, client, allowUnauthorizedJson = true)
}

private suspend fun probeMagpie(
    base: String,
    candidate: AiGatewayPreset,
    scope: AiGatewayScope,
    client: HttpClient,
): GatewayFingerprintResult? {
    val hello = safeGet(client, "$base/api/hello").responseOrNull() ?: return null
    val helloJson = hello.takeIf { it.statusCode == 200 }?.parseJsonObjectOrNull()
    val name = helloJson?.get("name").stringOrNull()
    if (name.equals("magpie", ignoreCase = true)) {
        // Magpie 本机回环免密，局域网共享开启时要求携带网关密钥。
        return GatewayFingerprintResult(
            gateway = candidate,
            requiresAuth = scope == AiGatewayScope.LAN,
        )
    }
    return probeOpenAiModels(base, candidate, client, allowUnauthorizedJson = true)
}

private suspend fun probeCliProxyApi(
    base: String,
    candidate: AiGatewayPreset,
    client: HttpClient,
): GatewayFingerprintResult? {
    val modelsOutcome = safeGet(client, "$base/v1/models")
    val modelsResp = modelsOutcome.responseOrNull() ?: return null
    parseOpenAiModelsResponse(modelsResp, candidate, allowUnauthorizedJson = true)?.let { return it }

    val mgmt = safeGet(client, "$base/v0/management").responseOrNull() ?: return null
    if (mgmt.statusCode in setOf(200, 401, 403) && mgmt.parseJsonObjectOrNull() != null) {
        return GatewayFingerprintResult(gateway = candidate, requiresAuth = true)
    }
    return null
}

/**
 * 8080 端口同时可能运行 `llama-server`、`Sub2API`、`Bifrost` 或普通 Web 服务。
 * 先以 `/props` 精准识别 llama-server，再按 `/v1/models` 识别带鉴权的网关（如 Sub2API / Bifrost）。
 */
private suspend fun probeSharedPort8080(
    base: String,
    candidates: List<AiGatewayPreset>,
    client: HttpClient,
): GatewayFingerprintResult? {
    val llamaCandidate = candidates.firstOrNull { it.id == AiGatewayPresetId.LLAMA_SERVER }
    val gatewayCandidate = candidates.firstOrNull { it.id == AiGatewayPresetId.SUB2API }

    val props = safeGet(client, "$base/props").responseOrNull() ?: return null
    val propsJson = props.takeIf { it.statusCode == 200 }?.parseJsonObjectOrNull()
    val isLlamaProps = propsJson != null && (
        propsJson.containsKey("default_generation_settings") ||
            propsJson.containsKey("build_info") ||
            propsJson.containsKey("model_path")
        )
    if (isLlamaProps) {
        // 若当前协议（如 Gemini）不包含 llama-server，直接排除避免误报。
        val target = llamaCandidate ?: return null
        val models = probeOpenAiModels(base, target, client, allowUnauthorizedJson = false)
        return models ?: GatewayFingerprintResult(gateway = target, requiresAuth = false)
    }

    val modelsResp = safeGet(client, "$base/v1/models").responseOrNull() ?: return null
    val modelsJson = modelsResp.parseJsonObjectOrNull() ?: return null
    val data = modelsJson["data"]?.jsonArrayOrNull()
    if (modelsResp.statusCode in setOf(401, 403) && modelsJson.hasStructuredApiError()) {
        val target = gatewayCandidate ?: return null
        return GatewayFingerprintResult(gateway = target, requiresAuth = true)
    }
    if (modelsResp.statusCode == 200 && data != null && modelsJson["object"].stringOrNull() == "list") {
        if (llamaCandidate != null) {
            return GatewayFingerprintResult(
                gateway = llamaCandidate,
                modelCount = data.size,
                requiresAuth = false,
            )
        }
        // Gemini 模式下仅确认服务端存在 JSON 健康检查时才认作多协议网关。
        if (gatewayCandidate != null) {
            val health = safeGet(client, "$base/health").responseOrNull()
            if (health?.statusCode == 200 && health.parseJsonObjectOrNull() != null) {
                return GatewayFingerprintResult(
                    gateway = gatewayCandidate,
                    modelCount = data.size,
                    requiresAuth = false,
                )
            }
        }
    }
    return null
}

private suspend fun probeVllm(
    base: String,
    candidate: AiGatewayPreset,
    client: HttpClient,
): GatewayFingerprintResult? {
    val modelsResp = safeGet(client, "$base/v1/models").responseOrNull() ?: return null
    parseOpenAiModelsResponse(modelsResp, candidate, allowUnauthorizedJson = true)?.let { return it }

    val version = safeGet(client, "$base/version").responseOrNull() ?: return null
    val versionJson = version.takeIf { it.statusCode == 200 }?.parseJsonObjectOrNull()
    if (!versionJson?.get("version").stringOrNull().isNullOrBlank()) {
        return GatewayFingerprintResult(gateway = candidate, requiresAuth = false)
    }
    return null
}

private suspend fun probeSglang(
    base: String,
    candidate: AiGatewayPreset,
    client: HttpClient,
): GatewayFingerprintResult? {
    val info = safeGet(client, "$base/get_model_info").responseOrNull() ?: return null
    val infoJson = info.takeIf { it.statusCode == 200 }?.parseJsonObjectOrNull()
    if (!infoJson?.get("model_path").stringOrNull().isNullOrBlank()) {
        return GatewayFingerprintResult(gateway = candidate, modelCount = 1, requiresAuth = false)
    }
    return probeOpenAiModels(base, candidate, client, allowUnauthorizedJson = true)
}

private suspend fun probeLiteLlm(
    base: String,
    candidate: AiGatewayPreset,
    client: HttpClient,
): GatewayFingerprintResult? {
    val live = safeGet(client, "$base/health/liveliness").responseOrNull() ?: return null
    val isLive = live.statusCode == 200 && live.body.contains("alive", ignoreCase = true)
    val models = probeOpenAiModels(base, candidate, client, allowUnauthorizedJson = true)
    if (models != null) return models
    return if (isLive) {
        GatewayFingerprintResult(gateway = candidate, requiresAuth = true)
    } else {
        null
    }
}

private suspend fun probeNewApi(
    base: String,
    candidate: AiGatewayPreset,
    client: HttpClient,
): GatewayFingerprintResult? {
    val status = safeGet(client, "$base/api/status").responseOrNull() ?: return null
    val statusJson = status.takeIf { it.statusCode == 200 }?.parseJsonObjectOrNull()
    val success = (statusJson?.get("success") as? JsonPrimitive)?.booleanOrNull == true
    val dataObj = statusJson?.get("data")?.jsonObjectOrNull()
    if (success && dataObj != null && (dataObj.containsKey("system_name") || dataObj.containsKey("version"))) {
        val systemName = dataObj["system_name"].stringOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        return GatewayFingerprintResult(
            gateway = candidate,
            requiresAuth = true,
            detectedName = systemName,
        )
    }
    // 3000 端口常见前端开发服务器，仅接受标准 OpenAI models 列表或结构化 OpenAI 错误 JSON。
    val resp = safeGet(client, "$base/v1/models").responseOrNull() ?: return null
    val json = resp.parseJsonObjectOrNull() ?: return null
    val data = json["data"]?.jsonArrayOrNull()
    if (resp.statusCode == 200 && data != null && json["object"].stringOrNull() == "list") {
        return GatewayFingerprintResult(gateway = candidate, modelCount = data.size, requiresAuth = false)
    }
    if (resp.statusCode in setOf(401, 403) && json.hasStructuredApiError()) {
        return GatewayFingerprintResult(gateway = candidate, requiresAuth = true)
    }
    return null
}

private suspend fun probeClaudeCodeRouter(
    base: String,
    candidate: AiGatewayPreset,
    client: HttpClient,
): GatewayFingerprintResult? {
    val modelsResp = safeGet(client, "$base/v1/models").responseOrNull() ?: return null
    parseOpenAiModelsResponse(modelsResp, candidate, allowUnauthorizedJson = true)?.let { return it }

    val health = safeGet(client, "$base/health").responseOrNull() ?: return null
    val healthJson = health.takeIf { it.statusCode == 200 }?.parseJsonObjectOrNull()
    if (healthJson != null && (healthJson.containsKey("status") || healthJson.containsKey("ok"))) {
        return GatewayFingerprintResult(gateway = candidate, requiresAuth = false)
    }
    return null
}

private suspend fun probeDockerModelRunner(
    base: String,
    candidate: AiGatewayPreset,
    client: HttpClient,
): GatewayFingerprintResult? {
    val resp = safeGet(client, "$base/engines/v1/models").responseOrNull() ?: return null
    val json = resp.takeIf { it.statusCode == 200 }?.parseJsonObjectOrNull() ?: return null
    val data = json["data"]?.jsonArrayOrNull() ?: return null
    return GatewayFingerprintResult(
        gateway = candidate,
        modelCount = data.size,
        requiresAuth = false,
    )
}

private suspend fun probeTabbyApi(
    base: String,
    candidate: AiGatewayPreset,
    client: HttpClient,
): GatewayFingerprintResult? {
    val resp = safeGet(client, "$base/v1/models").responseOrNull() ?: return null
    // macOS AirPlay Receiver 默认占用 5000 端口并返回 AirTunes 头或非 JSON 403，直接排除。
    val server = resp.serverHeader.orEmpty()
    if (server.contains("AirTunes", ignoreCase = true) || server.contains("AirPlay", ignoreCase = true)) {
        return null
    }
    if (!resp.isJsonContent) return null
    return parseOpenAiModelsResponse(resp, candidate, allowUnauthorizedJson = true)
}

private suspend fun probeKoboldCpp(
    base: String,
    candidate: AiGatewayPreset,
    client: HttpClient,
): GatewayFingerprintResult? {
    val model = safeGet(client, "$base/api/v1/model").responseOrNull() ?: return null
    val modelJson = model.takeIf { it.statusCode == 200 }?.parseJsonObjectOrNull()
    if (modelJson?.containsKey("result") == true) {
        val loaded = !modelJson["result"].stringOrNull().isNullOrBlank()
        return GatewayFingerprintResult(
            gateway = candidate,
            modelCount = if (loaded) 1 else 0,
            requiresAuth = false,
        )
    }
    return probeOpenAiModels(base, candidate, client, allowUnauthorizedJson = false)
}

private suspend fun probeOpenAiModels(
    base: String,
    candidate: AiGatewayPreset,
    client: HttpClient,
    allowUnauthorizedJson: Boolean,
): GatewayFingerprintResult? {
    val resp = safeGet(client, "$base/v1/models").responseOrNull() ?: return null
    return parseOpenAiModelsResponse(resp, candidate, allowUnauthorizedJson)
}

private fun parseOpenAiModelsResponse(
    resp: ProbeHttpResponse,
    candidate: AiGatewayPreset,
    allowUnauthorizedJson: Boolean,
): GatewayFingerprintResult? {
    val json = resp.parseJsonObjectOrNull() ?: return null
    val data = json["data"]?.jsonArrayOrNull()
    if (resp.statusCode == 200 && data != null) {
        return GatewayFingerprintResult(
            gateway = candidate,
            modelCount = data.size,
            requiresAuth = false,
        )
    }
    if (allowUnauthorizedJson && resp.statusCode in setOf(401, 403) && json.hasStructuredApiError()) {
        return GatewayFingerprintResult(
            gateway = candidate,
            requiresAuth = true,
        )
    }
    return null
}

private fun JsonObject.hasStructuredApiError(): Boolean {
    val error = this["error"]
    if (error != null) {
        if (error.jsonObjectOrNull()?.get("message").stringOrNull()?.isNotBlank() == true) return true
        if (error.stringOrNull()?.isNotBlank() == true) return true
    }
    return this["detail"].stringOrNull()?.isNotBlank() == true
}

private fun ProbeOutcome.responseOrNull(): ProbeHttpResponse? =
    (this as? ProbeOutcome.Responded)?.response

/**
 * 以流式限字节方式发起探针 GET 请求，达到 [MAX_PROBE_BODY_BYTES] 后立即停止读取并释放剩余响应流。
 */
private suspend fun safeGet(client: HttpClient, targetUrl: String): ProbeOutcome {
    return try {
        client.prepareGet { url(targetUrl) }.execute { response ->
            val (body, truncated) = readBoundedText(response.bodyAsChannel(), MAX_PROBE_BODY_BYTES)
            ProbeOutcome.Responded(
                ProbeHttpResponse(
                    statusCode = response.status.value,
                    contentType = response.headers[HttpHeaders.ContentType],
                    serverHeader = response.headers[HttpHeaders.Server],
                    body = body,
                    truncated = truncated,
                )
            )
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Throwable) {
        ProbeOutcome.TransportError
    }
}

/** 按字节上限流式读取响应文本，超出上限时立即取消通道以避免将超大响应完整读入内存。 */
internal suspend fun readBoundedText(
    channel: ByteReadChannel,
    maxBytes: Int = MAX_PROBE_BODY_BYTES,
): Pair<String, Boolean> {
    val raw = channel.readBuffer(maxBytes.toLong() + 1L).readByteArray()
    val truncated = raw.size > maxBytes
    if (truncated) {
        channel.cancel()
    }
    val text = raw.decodeToString(
        startIndex = 0,
        endIndex = minOf(raw.size, maxBytes),
        throwOnInvalidSequence = false,
    )
    return text to truncated
}

private fun formatHostForUrl(host: String): String =
    if (':' in host && !host.startsWith('[')) "[$host]" else host

private const val PORT_SHARED_8080 = 8080
internal const val MAX_PROBE_BODY_BYTES = 32 * 1024
