package com.mrl.pixiv.common.ai.provider

import com.mrl.pixiv.common.ai.AiFinishReason
import com.mrl.pixiv.common.ai.AiMessageRole
import com.mrl.pixiv.common.ai.AiTextRequest
import com.mrl.pixiv.common.ai.AiTextResponse
import com.mrl.pixiv.common.ai.AiTokenUsage
import com.mrl.pixiv.common.ai.internal.AiHttpClientHolder
import com.mrl.pixiv.common.ai.internal.aiJson
import com.mrl.pixiv.common.ai.internal.configureAiGenerationTimeout
import com.mrl.pixiv.common.ai.internal.jsonArrayOrNull
import com.mrl.pixiv.common.ai.internal.jsonObjectOrNull
import com.mrl.pixiv.common.ai.internal.longOrNull
import com.mrl.pixiv.common.ai.internal.resolveGeminiVersionedBaseUrl
import com.mrl.pixiv.common.ai.internal.stringOrNull
import com.mrl.pixiv.common.ai.internal.toJsonObject
import com.mrl.pixiv.common.ai.internal.withExtraBody
import com.mrl.pixiv.common.data.setting.AiProvider
import io.ktor.client.HttpClient
import io.ktor.client.plugins.sse.serverSentEvents
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.koin.core.annotation.Single

@Single
class GeminiTextClient(
    private val httpClientHolder: AiHttpClientHolder,
) : AiTextProviderClient {
    override val provider: AiProvider = AiProvider.GEMINI

    override suspend fun generateText(request: AiTextRequest): AiTextResponse =
        httpClientHolder.withClient { client -> generateText(request, client) }

    internal suspend fun generateText(
        request: AiTextRequest,
        client: HttpClient,
    ): AiTextResponse {
        val response = client.post {
            url(geminiUrl(request.endpoint, request.model, streaming = false))
            header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
            if (request.apiKey.isNotBlank()) {
                header("x-goog-api-key", request.apiKey)
            }
            configureAiGenerationTimeout(request.generationTimeoutMillis)
            setBody(buildRequestBody(request).toString())
        }

        val payload = response.toJsonObject(providerName = provider.name)
        val usage = parseGeminiUsage(payload["usageMetadata"]?.jsonObjectOrNull())
        val promptBlockReason = extractGeminiPromptBlockReason(payload)
        if (promptBlockReason != null) {
            return AiTextResponse(
                text = "",
                usage = usage,
                finishReason = AiFinishReason.REFUSAL,
                rawFinishReason = "promptFeedback:$promptBlockReason",
            )
        }

        val candidate = firstGeminiCandidate(payload)
        val text = extractGeminiCandidateText(candidate.parts()).trim()
        val rawFinishReason = candidate?.get("finishReason")
            ?.takeUnless { it is JsonNull }
            .stringOrNull()
            ?.takeUnless { it.equals("FINISH_REASON_UNSPECIFIED", ignoreCase = true) }
        val finishReason = mapGeminiFinishReason(rawFinishReason)

        if (finishReason != AiFinishReason.REFUSAL && finishReason != AiFinishReason.LENGTH) {
            require(text.isNotBlank()) {
                "AI returned empty text response."
            }
        }
        return AiTextResponse(
            text = text,
            usage = usage,
            finishReason = finishReason,
            rawFinishReason = rawFinishReason,
        )
    }

    override fun generateTextStream(request: AiTextRequest): Flow<AiTextStreamEvent> = flow {
        httpClientHolder.withClient { client ->
            client.serverSentEvents(
                request = {
                    method = HttpMethod.Post
                    url(geminiUrl(request.endpoint, request.model, streaming = true))
                    header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    if (request.apiKey.isNotBlank()) {
                        header("x-goog-api-key", request.apiKey)
                    }
                    configureAiGenerationTimeout(
                        generationTimeoutMillis = request.generationTimeoutMillis,
                        streaming = true,
                    )
                    setBody(buildRequestBody(request).toString())
                }
            ) {
                geminiStreamEvents(
                    dataFrames = incoming.mapNotNull { it.data },
                ).collect { event ->
                    this@flow.emit(event)
                }
            }
        }
    }

    internal fun buildRequestBody(request: AiTextRequest): JsonObject {
        val systemPrompt = request.messages
            .filter { it.role == AiMessageRole.SYSTEM }
            .joinToString(separator = "\n\n") { it.content }
            .trim()

        val messages = request.messages.filter { it.role != AiMessageRole.SYSTEM }
        require(messages.isNotEmpty()) {
            "Gemini request requires at least one non-system message."
        }

        return buildJsonObject {
            if (systemPrompt.isNotBlank()) {
                put(
                    "system_instruction",
                    buildJsonObject {
                        put(
                            "parts",
                            buildJsonArray {
                                add(buildJsonObject { put("text", systemPrompt) })
                            }
                        )
                    }
                )
            }
            putJsonArray("contents") {
                messages.forEach { message ->
                    add(
                        buildJsonObject {
                            put("role", message.role.toGeminiRole())
                            put(
                                "parts",
                                buildJsonArray {
                                    message.images.forEach { image ->
                                        add(
                                            buildJsonObject {
                                                put(
                                                    "inline_data",
                                                    buildJsonObject {
                                                        put("mime_type", image.mimeType)
                                                        put("data", image.base64Data)
                                                    }
                                                )
                                            }
                                        )
                                    }
                                    if (message.content.isNotEmpty() || message.images.isEmpty()) {
                                        add(buildJsonObject { put("text", message.content) })
                                    }
                                }
                            )
                        }
                    )
                }
            }
            request.maxOutputTokens?.let { maxOutputTokens ->
                put(
                    "generationConfig",
                    buildJsonObject {
                        put("maxOutputTokens", maxOutputTokens)
                    }
                )
            }
        }.withExtraBody(
            extraBody = request.extraBody,
            reservedKeys = setOf("contents", "system_instruction"),
            providerName = provider.name,
        )
    }

    internal fun geminiUrl(
        endpoint: String,
        model: String,
        streaming: Boolean = false,
    ): String {
        val versionedBase = resolveGeminiVersionedBaseUrl(endpoint)
        val modelPath = if (model.startsWith("models/")) model else "models/$model"
        return if (streaming) {
            "$versionedBase/$modelPath:streamGenerateContent?alt=sse"
        } else {
            "$versionedBase/$modelPath:generateContent"
        }
    }
}

internal data class GeminiStreamFrame(
    val delta: String = "",
    val completed: Boolean = false,
    val error: String? = null,
    val reasoning: Boolean = false,
    val usage: AiTokenUsage? = null,
    val finishReason: AiFinishReason? = null,
    val rawFinishReason: String? = null,
)

internal fun geminiStreamEvents(
    dataFrames: Flow<String>,
): Flow<AiTextStreamEvent> = flow {
    val accumulated = StringBuilder()
    var latestUsage: AiTokenUsage? = null
    var completed = false

    dataFrames.firstOrNull { data ->
        if (data.isBlank()) return@firstOrNull false
        val frame = parseGeminiStreamFrame(data)
        frame.error?.let { error ->
            throw IllegalStateException(error)
        }
        frame.usage?.let { latestUsage = it }
        if (frame.reasoning) {
            emit(AiTextStreamEvent.Reasoning)
        }
        if (frame.delta.isNotEmpty()) {
            accumulated.append(frame.delta)
            emit(AiTextStreamEvent.Delta(frame.delta))
        }
        if (frame.completed) {
            val text = accumulated.toString().trim()
            val finishReason = frame.finishReason ?: AiFinishReason.STOP
            if (finishReason != AiFinishReason.REFUSAL && finishReason != AiFinishReason.LENGTH) {
                require(text.isNotBlank()) {
                    "AI returned empty text response."
                }
            }
            completed = true
            emit(
                AiTextStreamEvent.Completed(
                    text = text,
                    usage = latestUsage,
                    finishReason = finishReason,
                    rawFinishReason = frame.rawFinishReason,
                )
            )
        }
        completed
    }

    if (!completed) {
        val text = accumulated.toString().trim()
        check(text.isNotBlank()) {
            "AI stream ended before a completion event."
        }
        emit(AiTextStreamEvent.Completed(text = text, usage = latestUsage))
    }
}

internal fun parseGeminiStreamFrame(data: String): GeminiStreamFrame {
    val payload = try {
        aiJson.parseToJsonElement(data).jsonObjectOrNull()
    } catch (_: Exception) {
        return GeminiStreamFrame(error = "Invalid Gemini streaming event.")
    } ?: return GeminiStreamFrame(error = "Invalid Gemini streaming event.")

    payload["error"]?.jsonObjectOrNull()?.let { error ->
        return GeminiStreamFrame(
            error = error["message"].stringOrNull() ?: "Gemini streaming request failed."
        )
    }

    val usage = parseGeminiUsage(payload["usageMetadata"]?.jsonObjectOrNull())
    val promptBlockReason = extractGeminiPromptBlockReason(payload)
    if (promptBlockReason != null) {
        return GeminiStreamFrame(
            completed = true,
            usage = usage,
            finishReason = AiFinishReason.REFUSAL,
            rawFinishReason = "promptFeedback:$promptBlockReason",
        )
    }
    val candidate = firstGeminiCandidate(payload) ?: return GeminiStreamFrame(usage = usage)
    val parts = candidate.parts()
    val rawFinishReason = candidate["finishReason"]
        ?.takeUnless { it is JsonNull }
        .stringOrNull()
        ?.takeUnless { it.equals("FINISH_REASON_UNSPECIFIED", ignoreCase = true) }
    val isCompleted = rawFinishReason != null
    return GeminiStreamFrame(
        delta = extractGeminiCandidateText(parts),
        completed = isCompleted,
        reasoning = parts?.any { part ->
            val obj = part.jsonObjectOrNull()
            obj?.isThought() == true && !obj["text"].stringOrNull().isNullOrEmpty()
        } == true,
        usage = usage,
        finishReason = rawFinishReason?.let(::mapGeminiFinishReason),
        rawFinishReason = rawFinishReason,
    )
}

/** 提取 Gemini 请求级拦截原因（promptFeedback.blockReason）；未拦截时返回 null。 */
internal fun extractGeminiPromptBlockReason(payload: JsonObject): String? {
    val reason = payload["promptFeedback"]?.jsonObjectOrNull()?.get("blockReason").stringOrNull()?.trim()
    if (reason.isNullOrEmpty()) return null
    if (reason.equals("BLOCK_REASON_UNSPECIFIED", ignoreCase = true) ||
        reason.equals("BLOCKED_REASON_UNSPECIFIED", ignoreCase = true)
    ) {
        return null
    }
    return reason
}

/** 将 Gemini candidate.finishReason 映射为结构化结束原因，含 RECITATION / SPII / BLOCKLIST 等上游拦截。 */
internal fun mapGeminiFinishReason(rawReason: String?): AiFinishReason =
    when (rawReason?.trim()?.uppercase()) {
        null, "", "STOP" -> AiFinishReason.STOP
        "MAX_TOKENS" -> AiFinishReason.LENGTH
        "SAFETY",
        "RECITATION",
        "BLOCKLIST",
        "PROHIBITED_CONTENT",
        "SPII",
        "IMAGE_SAFETY",
        "IMAGE_PROHIBITED_CONTENT",
        "IMAGE_RECITATION",
        -> AiFinishReason.REFUSAL

        else -> AiFinishReason.OTHER
    }

/** 解析 Gemini usageMetadata；将 thoughtsTokenCount 归入输出与推理细分，与 OpenAI 口径一致。 */
internal fun parseGeminiUsage(usageObj: JsonObject?): AiTokenUsage? {
    if (usageObj == null) return null
    val inputTokens = usageObj["promptTokenCount"].longOrNull() ?: 0L
    val candidatesTokens = usageObj["candidatesTokenCount"].longOrNull() ?: 0L
    val thoughtsTokens = usageObj["thoughtsTokenCount"].longOrNull() ?: 0L
    val outputTokens = candidatesTokens + thoughtsTokens
    val cachedInputTokens = usageObj["cachedContentTokenCount"].longOrNull() ?: 0L
    val totalTokens = usageObj["totalTokenCount"].longOrNull()
        ?: (inputTokens + outputTokens)
    val usage = AiTokenUsage(
        inputTokens = inputTokens,
        outputTokens = outputTokens,
        totalTokens = totalTokens,
        cachedInputTokens = cachedInputTokens,
        reasoningTokens = thoughtsTokens,
    )
    return usage.takeIf { it.hasAnyTokens }
}

private fun firstGeminiCandidate(payload: JsonObject): JsonObject? =
    payload["candidates"]?.jsonArrayOrNull()?.firstOrNull()?.jsonObjectOrNull()

private fun JsonObject?.parts(): JsonArray? =
    this?.get("content")?.jsonObjectOrNull()?.get("parts")?.jsonArrayOrNull()

private fun JsonObject.isThought(): Boolean =
    (this["thought"] as? JsonPrimitive)?.booleanOrNull == true

private fun extractGeminiCandidateText(parts: JsonArray?): String =
    parts?.joinToString(separator = "") { part ->
        val obj = part.jsonObjectOrNull() ?: return@joinToString ""
        if (obj.isThought()) "" else obj["text"].stringOrNull().orEmpty()
    }.orEmpty()

private fun AiMessageRole.toGeminiRole(): String = when (this) {
    AiMessageRole.SYSTEM -> "user"
    AiMessageRole.USER -> "user"
    AiMessageRole.ASSISTANT -> "model"
}
