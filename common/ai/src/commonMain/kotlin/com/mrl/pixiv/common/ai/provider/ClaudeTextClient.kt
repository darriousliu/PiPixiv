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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.koin.core.annotation.Single

@Single
class ClaudeTextClient(
    private val httpClientHolder: AiHttpClientHolder,
) : AiTextProviderClient {
    override val provider: AiProvider = AiProvider.CLAUDE

    override suspend fun generateText(request: AiTextRequest): AiTextResponse =
        httpClientHolder.withClient { client ->
            val response = client.post {
                url(claudeUrl(request.endpoint))
                header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                header("anthropic-version", ANTHROPIC_VERSION)
                if (request.apiKey.isNotBlank()) {
                    header("x-api-key", request.apiKey)
                }
                configureAiGenerationTimeout(request.generationTimeoutMillis)
                setBody(buildRequestBody(request, streaming = false).toString())
            }

            val payload = response.toJsonObject(providerName = provider.name)
            val text = payload["content"]?.jsonArrayOrNull()
                ?.mapNotNull { item ->
                    val obj = item.jsonObjectOrNull() ?: return@mapNotNull null
                    if (obj["type"].stringOrNull() != "text") return@mapNotNull null
                    obj["text"].stringOrNull()
                }
                ?.joinToString(separator = "")
                ?.trim()
                .orEmpty()
            val rawStopReason = payload["stop_reason"].stringOrNull()
            val finishReason = mapClaudeFinishReason(rawStopReason)

            if (finishReason != AiFinishReason.REFUSAL && finishReason != AiFinishReason.LENGTH) {
                require(text.isNotBlank()) {
                    "AI returned empty text response."
                }
            }
            val usage = parseClaudeUsage(payload["usage"]?.jsonObjectOrNull())
            AiTextResponse(
                text = text,
                usage = usage,
                finishReason = finishReason,
                rawFinishReason = rawStopReason,
            )
        }

    override fun generateTextStream(request: AiTextRequest): Flow<AiTextStreamEvent> = flow {
        httpClientHolder.withClient { client ->
            client.serverSentEvents(
                request = {
                    method = HttpMethod.Post
                    url(claudeUrl(request.endpoint))
                    header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                    header("anthropic-version", ANTHROPIC_VERSION)
                    if (request.apiKey.isNotBlank()) {
                        header("x-api-key", request.apiKey)
                    }
                    configureAiGenerationTimeout(
                        generationTimeoutMillis = request.generationTimeoutMillis,
                        streaming = true,
                    )
                    setBody(buildRequestBody(request, streaming = true).toString())
                }
            ) {
                claudeStreamEvents(
                    dataFrames = incoming.mapNotNull { it.data },
                ).collect { event ->
                    this@flow.emit(event)
                }
            }
        }
    }

    internal fun buildRequestBody(
        request: AiTextRequest,
        streaming: Boolean,
    ): JsonObject {
        val systemPrompt = request.messages
            .filter { it.role == AiMessageRole.SYSTEM }
            .joinToString(separator = "\n\n") { it.content }
            .trim()

        val messages = request.messages.filter { it.role != AiMessageRole.SYSTEM }
        require(messages.isNotEmpty()) {
            "Claude request requires at least one non-system message."
        }

        val base = buildJsonObject {
            put("model", request.model)
            put("max_tokens", request.maxOutputTokens ?: DEFAULT_MAX_OUTPUT_TOKENS)
            if (systemPrompt.isNotBlank()) {
                put("system", systemPrompt)
            }
            putJsonArray("messages") {
                messages.forEach { message ->
                    add(
                        buildJsonObject {
                            put("role", message.role.toClaudeRole())
                            if (message.images.isEmpty()) {
                                put("content", message.content)
                            } else {
                                putJsonArray("content") {
                                    message.images.forEach { image ->
                                        add(
                                            buildJsonObject {
                                                put("type", "image")
                                                put(
                                                    "source",
                                                    buildJsonObject {
                                                        put("type", "base64")
                                                        put("media_type", image.mimeType)
                                                        put("data", image.base64Data)
                                                    }
                                                )
                                            }
                                        )
                                    }
                                    if (message.content.isNotEmpty()) {
                                        add(
                                            buildJsonObject {
                                                put("type", "text")
                                                put("text", message.content)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    )
                }
            }
        }
        val reservedKeys = if (streaming) {
            setOf("model", "messages", "system", "stream")
        } else {
            setOf("model", "messages", "system")
        }
        val merged = base.withExtraBody(
            extraBody = request.extraBody,
            reservedKeys = reservedKeys,
            providerName = provider.name,
        )
        return if (streaming) {
            JsonObject(merged + ("stream" to JsonPrimitive(true)))
        } else {
            merged
        }
    }

    private fun claudeUrl(endpoint: String): String {
        val base = normalizeBaseUrl(endpoint)
        return when {
            base.endsWith("/messages") -> base
            base.endsWith("/v1") -> "$base/messages"
            else -> "$base/v1/messages"
        }
    }

    private companion object {
        private const val ANTHROPIC_VERSION = "2023-06-01"
        private const val DEFAULT_MAX_OUTPUT_TOKENS = 64 * 1024
    }
}

internal data class ClaudeStreamFrame(
    val delta: String = "",
    val completed: Boolean = false,
    val error: String? = null,
    val reasoning: Boolean = false,
    val usage: AiTokenUsage? = null,
    val finishReason: AiFinishReason? = null,
    val rawFinishReason: String? = null,
)

internal fun claudeStreamEvents(
    dataFrames: Flow<String>,
): Flow<AiTextStreamEvent> = flow {
    val accumulated = StringBuilder()
    var mergedUsage: AiTokenUsage? = null
    var latestFinishReason: AiFinishReason? = null
    var latestRawFinishReason: String? = null
    var completed = false

    dataFrames.firstOrNull { data ->
        if (data.isBlank()) return@firstOrNull false
        val frame = parseClaudeStreamFrame(data)
        frame.error?.let { error ->
            throw IllegalStateException(error)
        }
        frame.usage?.let { usage ->
            mergedUsage = mergeClaudeUsage(mergedUsage, usage)
        }
        if (frame.finishReason != null) {
            latestFinishReason = frame.finishReason
            latestRawFinishReason = frame.rawFinishReason
        }
        if (frame.reasoning) {
            emit(AiTextStreamEvent.Reasoning)
        }
        if (frame.delta.isNotEmpty()) {
            accumulated.append(frame.delta)
            emit(AiTextStreamEvent.Delta(frame.delta))
        }
        if (frame.completed) {
            val text = accumulated.toString().trim()
            val finishReason = latestFinishReason ?: AiFinishReason.STOP
            if (finishReason != AiFinishReason.REFUSAL && finishReason != AiFinishReason.LENGTH) {
                require(text.isNotBlank()) {
                    "AI returned empty text response."
                }
            }
            completed = true
            emit(
                AiTextStreamEvent.Completed(
                    text = text,
                    usage = mergedUsage,
                    finishReason = finishReason,
                    rawFinishReason = latestRawFinishReason,
                )
            )
        }
        completed
    }

    if (!completed) {
        val text = accumulated.toString().trim()
        val finishReason = latestFinishReason ?: AiFinishReason.STOP
        if (finishReason != AiFinishReason.REFUSAL && finishReason != AiFinishReason.LENGTH) {
            check(text.isNotBlank()) {
                "AI stream ended before a completion event."
            }
        }
        emit(
            AiTextStreamEvent.Completed(
                text = text,
                usage = mergedUsage,
                finishReason = finishReason,
                rawFinishReason = latestRawFinishReason,
            )
        )
    }
}

internal fun parseClaudeStreamFrame(data: String): ClaudeStreamFrame {
    val payload = try {
        aiJson.parseToJsonElement(data).jsonObjectOrNull()
    } catch (_: Exception) {
        return ClaudeStreamFrame(error = "Invalid Claude streaming event.")
    } ?: return ClaudeStreamFrame(error = "Invalid Claude streaming event.")

    return when (payload["type"].stringOrNull()) {
        "message_start" -> {
            val message = payload["message"]?.jsonObjectOrNull()
            val rawStopReason = message?.get("stop_reason").stringOrNull()
            ClaudeStreamFrame(
                usage = parseClaudeUsage(message?.get("usage")?.jsonObjectOrNull()),
                finishReason = rawStopReason?.let(::mapClaudeFinishReason),
                rawFinishReason = rawStopReason,
            )
        }

        "message_delta" -> {
            val rawStopReason = payload["delta"]?.jsonObjectOrNull()?.get("stop_reason").stringOrNull()
            ClaudeStreamFrame(
                usage = parseClaudeUsage(payload["usage"]?.jsonObjectOrNull()),
                finishReason = rawStopReason?.let(::mapClaudeFinishReason),
                rawFinishReason = rawStopReason,
            )
        }

        "content_block_start" -> {
            val block = payload["content_block"]?.jsonObjectOrNull()
            val text = if (block?.get("type").stringOrNull() == "text") {
                block?.get("text").stringOrNull().orEmpty()
            } else {
                ""
            }
            ClaudeStreamFrame(delta = text)
        }

        "content_block_delta" -> {
            val deltaObj = payload["delta"]?.jsonObjectOrNull()
            when (deltaObj?.get("type").stringOrNull()) {
                "thinking_delta" -> ClaudeStreamFrame(reasoning = true)
                "text_delta" -> ClaudeStreamFrame(delta = deltaObj?.get("text").stringOrNull().orEmpty())
                else -> ClaudeStreamFrame()
            }
        }

        "message_stop" -> ClaudeStreamFrame(completed = true)

        "error" -> {
            val message = payload["error"]?.jsonObjectOrNull()?.get("message").stringOrNull()
                ?: payload["message"].stringOrNull()
                ?: "Claude streaming request failed."
            ClaudeStreamFrame(error = message)
        }

        else -> {
            payload["error"]?.jsonObjectOrNull()?.let { error ->
                return ClaudeStreamFrame(
                    error = error["message"].stringOrNull() ?: "Claude streaming request failed."
                )
            }
            ClaudeStreamFrame()
        }
    }
}

/** 解析 Claude Messages API 的 usage 字段，并将缓存读写计入总输入以与 OpenAI/Gemini 口径一致。 */
internal fun parseClaudeUsage(usageObj: JsonObject?): AiTokenUsage? {
    if (usageObj == null) return null
    val baseInput = usageObj["input_tokens"].longOrNull() ?: 0L
    val cacheCreation = usageObj["cache_creation_input_tokens"].longOrNull() ?: 0L
    val cacheRead = usageObj["cache_read_input_tokens"].longOrNull() ?: 0L
    val inputTokens = baseInput + cacheCreation + cacheRead
    val outputTokens = usageObj["output_tokens"].longOrNull() ?: 0L
    val usage = AiTokenUsage(
        inputTokens = inputTokens,
        outputTokens = outputTokens,
        totalTokens = inputTokens + outputTokens,
        cachedInputTokens = cacheRead,
    )
    return usage.takeIf { it.hasAnyTokens }
}

/** 合并 Claude 流式 message_start（输入用量）与 message_delta（最终累计输出用量）。 */
private fun mergeClaudeUsage(previous: AiTokenUsage?, next: AiTokenUsage): AiTokenUsage {
    if (previous == null) return next
    val inputTokens = if (next.inputTokens > 0L) next.inputTokens else previous.inputTokens
    val outputTokens = if (next.outputTokens > 0L) next.outputTokens else previous.outputTokens
    val cachedInputTokens = if (next.cachedInputTokens > 0L) next.cachedInputTokens else previous.cachedInputTokens
    return AiTokenUsage(
        inputTokens = inputTokens,
        outputTokens = outputTokens,
        totalTokens = inputTokens + outputTokens,
        cachedInputTokens = cachedInputTokens,
    )
}

/** 将 Claude Messages API 的 stop_reason 映射为结构化结束原因。 */
internal fun mapClaudeFinishReason(rawStopReason: String?): AiFinishReason =
    when (rawStopReason?.trim()?.lowercase()) {
        null, "", "end_turn", "stop_sequence" -> AiFinishReason.STOP
        "max_tokens", "model_context_window_exceeded" -> AiFinishReason.LENGTH
        "refusal" -> AiFinishReason.REFUSAL
        else -> AiFinishReason.OTHER
    }

private fun AiMessageRole.toClaudeRole(): String = when (this) {
    AiMessageRole.SYSTEM -> "user"
    AiMessageRole.USER -> "user"
    AiMessageRole.ASSISTANT -> "assistant"
}
