package com.mrl.pixiv.common.ai.provider

import com.mrl.pixiv.common.ai.AiMessageRole
import com.mrl.pixiv.common.ai.AiTextRequest
import com.mrl.pixiv.common.ai.AiTextResponse
import com.mrl.pixiv.common.ai.internal.AiHttpClientHolder
import com.mrl.pixiv.common.ai.internal.aiJson
import com.mrl.pixiv.common.ai.internal.configureAiGenerationTimeout
import com.mrl.pixiv.common.ai.internal.jsonArrayOrNull
import com.mrl.pixiv.common.ai.internal.jsonObjectOrNull
import com.mrl.pixiv.common.ai.internal.normalizeBaseUrl
import com.mrl.pixiv.common.ai.internal.stringOrNull
import com.mrl.pixiv.common.ai.internal.toJsonObject
import com.mrl.pixiv.common.ai.internal.withExtraBody
import com.mrl.pixiv.common.data.setting.AiProvider
import io.ktor.client.plugins.sse.serverSentEvents
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.URLBuilder
import io.ktor.http.path
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapNotNull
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
        httpClientHolder.withClient { client ->
            val response = client.post {
                url(geminiUrl(request.endpoint, request.model, streaming = false))
                header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                header("x-goog-api-key", request.apiKey)
                configureAiGenerationTimeout(request.generationTimeoutMillis)
                setBody(buildRequestBody(request).toString())
            }

            val payload = response.toJsonObject(providerName = provider.name)
            val text = extractGeminiCandidateText(payload).trim()

            require(text.isNotBlank()) {
                "AI returned empty text response."
            }
            AiTextResponse(text = text)
        }

    override fun generateTextStream(request: AiTextRequest): Flow<AiTextStreamEvent> = flow {
        httpClientHolder.withClient { client ->
            client.serverSentEvents(
                request = {
                    method = HttpMethod.Post
                    url(geminiUrl(request.endpoint, request.model, streaming = true))
                    header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    header("x-goog-api-key", request.apiKey)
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
                                    add(buildJsonObject { put("text", message.content) })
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
        val base = normalizeBaseUrl(endpoint)
        val versionedBase = URLBuilder(base).apply {
            path("v1beta")
        }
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
)

internal fun geminiStreamEvents(
    dataFrames: Flow<String>,
): Flow<AiTextStreamEvent> = flow {
    val accumulated = StringBuilder()
    var completed = false

    dataFrames.firstOrNull { data ->
        if (data.isBlank()) return@firstOrNull false
        val frame = parseGeminiStreamFrame(data)
        frame.error?.let { error ->
            throw IllegalStateException(error)
        }
        if (frame.delta.isNotEmpty()) {
            accumulated.append(frame.delta)
            emit(AiTextStreamEvent.Delta(frame.delta))
        }
        if (frame.completed) {
            val text = accumulated.toString().trim()
            require(text.isNotBlank()) {
                "AI returned empty text response."
            }
            completed = true
            emit(AiTextStreamEvent.Completed(text))
        }
        completed
    }

    if (!completed) {
        val text = accumulated.toString().trim()
        check(text.isNotBlank()) {
            "AI stream ended before a completion event."
        }
        emit(AiTextStreamEvent.Completed(text))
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

    val candidate = payload["candidates"]?.jsonArrayOrNull()
        ?.firstOrNull()?.jsonObjectOrNull()
        ?: return GeminiStreamFrame()

    val delta = extractGeminiCandidateText(payload)
    val finishReason = candidate["finishReason"]
    val completed = finishReason != null && finishReason !is JsonNull
    return GeminiStreamFrame(delta = delta, completed = completed)
}

private fun extractGeminiCandidateText(payload: JsonObject): String =
    payload["candidates"]?.jsonArrayOrNull()
        ?.firstOrNull()?.jsonObjectOrNull()?.get("content")
        ?.jsonObjectOrNull()?.get("parts")
        ?.jsonArrayOrNull()?.mapNotNull { part ->
            val obj = part.jsonObjectOrNull() ?: return@mapNotNull null
            // 过滤思考模型的内部推理片段，避免思考文本混入译文。
            val isThought = (obj["thought"] as? JsonPrimitive)?.booleanOrNull == true
            if (isThought) return@mapNotNull null
            obj["text"].stringOrNull()
        }
        ?.joinToString(separator = "")
        .orEmpty()

private fun AiMessageRole.toGeminiRole(): String = when (this) {
    AiMessageRole.SYSTEM -> "user"
    AiMessageRole.USER -> "user"
    AiMessageRole.ASSISTANT -> "model"
}
