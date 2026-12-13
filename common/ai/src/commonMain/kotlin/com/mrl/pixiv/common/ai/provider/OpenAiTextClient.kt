package com.mrl.pixiv.common.ai.provider

import com.mrl.pixiv.common.ai.AiHttpStatusException
import com.mrl.pixiv.common.ai.AiMessageRole
import com.mrl.pixiv.common.ai.AiServicePresets
import com.mrl.pixiv.common.ai.AiTextRequest
import com.mrl.pixiv.common.ai.AiTextResponse
import com.mrl.pixiv.common.ai.AiTokenUsage
import com.mrl.pixiv.common.ai.internal.AiHttpClientHolder
import com.mrl.pixiv.common.ai.internal.configureAiGenerationTimeout
import com.mrl.pixiv.common.ai.internal.jsonArrayOrNull
import com.mrl.pixiv.common.ai.internal.jsonObjectOrNull
import com.mrl.pixiv.common.ai.internal.longOrNull
import com.mrl.pixiv.common.ai.internal.resolveOpenAiApiUrl
import com.mrl.pixiv.common.ai.internal.stringOrNull
import com.mrl.pixiv.common.ai.internal.toJsonObject
import com.mrl.pixiv.common.ai.internal.withExtraBody
import com.mrl.pixiv.common.ai.model.OpenAiApiType
import com.mrl.pixiv.common.data.setting.AiProvider
import com.mrl.pixiv.common.data.setting.AiTranslationConfig
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.sse.SSEClientException
import io.ktor.client.plugins.sse.serverSentEvents
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.produce
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.koin.core.annotation.Single

@Single
class OpenAiTextClient(
    private val httpClientHolder: AiHttpClientHolder,
) : AiTextProviderClient {
    override val provider: AiProvider = AiProvider.OPENAI

    /** 结合请求开关与已知在线预设协议能力，统一决定走 `/responses` 还是 `/chat/completions`。 */
    internal fun resolveApiType(request: AiTextRequest): OpenAiApiType {
        val useResponsesApi = AiServicePresets.effectiveOpenAiResponsesApi(
            AiTranslationConfig(
                provider = AiProvider.OPENAI,
                endpoint = request.endpoint,
                responseApi = request.responseApi,
            )
        )
        return if (useResponsesApi) OpenAiApiType.RESPONSES else OpenAiApiType.CHAT_COMPLETIONS
    }

    override suspend fun generateText(request: AiTextRequest): AiTextResponse =
        httpClientHolder.withClient { client ->
            val apiType = resolveApiType(request)
            val response = client.post {
                url(openAiUrl(request.endpoint, apiType))
                header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                if (request.apiKey.isNotBlank()) {
                    header(HttpHeaders.Authorization, "Bearer ${request.apiKey}")
                }
                configureAiGenerationTimeout(request.generationTimeoutMillis)
                setBody(
                    when (apiType) {
                        OpenAiApiType.CHAT_COMPLETIONS -> buildChatCompletionsBody(request)
                            .withExtraBody(
                                extraBody = request.extraBody,
                                reservedKeys = setOf("model", "messages"),
                                providerName = provider.name,
                            )
                            .toString()

                        OpenAiApiType.RESPONSES -> buildResponsesBody(request)
                            .withExtraBody(
                                extraBody = request.extraBody,
                                reservedKeys = setOf("model", "input"),
                                providerName = provider.name,
                            )
                            .toString()
                    }
                )
            }

            val payload = response.toJsonObject(providerName = provider.name)
            val text = when (apiType) {
                OpenAiApiType.CHAT_COMPLETIONS -> parseChatCompletionsText(payload)
                OpenAiApiType.RESPONSES -> parseResponsesText(payload)
            }.trim()
            val usage = parseOpenAiUsage(payload["usage"]?.jsonObjectOrNull())

            require(text.isNotBlank()) {
                "AI returned empty text response."
            }
            AiTextResponse(text = text, usage = usage)
        }

    override fun generateTextStream(request: AiTextRequest): Flow<AiTextStreamEvent> = flow {
        val apiType = resolveApiType(request)

        suspend fun collectStream(includeUsage: Boolean) {
            val body = buildStreamingBody(request, apiType, includeUsage = includeUsage)
            val expectTrailingUsage = apiType == OpenAiApiType.CHAT_COMPLETIONS &&
                body["stream_options"]?.jsonObjectOrNull()?.get("include_usage")?.toString() == "true"
            httpClientHolder.withClient { client ->
                client.serverSentEvents(
                    request = {
                        method = HttpMethod.Post
                        url(openAiUrl(request.endpoint, apiType))
                        header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                        if (request.apiKey.isNotBlank()) {
                            header(HttpHeaders.Authorization, "Bearer ${request.apiKey}")
                        }
                        configureAiGenerationTimeout(
                            generationTimeoutMillis = request.generationTimeoutMillis,
                            streaming = true,
                        )
                        setBody(body.toString())
                    }
                ) {
                    openAiStreamEvents(
                        dataFrames = incoming.mapNotNull { it.data },
                        apiType = apiType,
                        waitForUsageAfterFinish = expectTrailingUsage,
                    ).collect { event ->
                        this@flow.emit(event)
                    }
                }
            }
        }

        if (apiType == OpenAiApiType.CHAT_COMPLETIONS) {
            var emitted = false
            try {
                val bodyWithUsage = buildStreamingBody(request, apiType, includeUsage = true)
                val injectedIncludeUsage = bodyWithUsage != buildStreamingBody(request, apiType, includeUsage = false)
                if (injectedIncludeUsage) {
                    val expectTrailingUsage = bodyWithUsage["stream_options"]
                        ?.jsonObjectOrNull()
                        ?.get("include_usage")
                        ?.toString() == "true"
                    httpClientHolder.withClient { client ->
                        client.serverSentEvents(
                            request = {
                                method = HttpMethod.Post
                                url(openAiUrl(request.endpoint, apiType))
                                header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                                if (request.apiKey.isNotBlank()) {
                                    header(HttpHeaders.Authorization, "Bearer ${request.apiKey}")
                                }
                                configureAiGenerationTimeout(
                                    generationTimeoutMillis = request.generationTimeoutMillis,
                                    streaming = true,
                                )
                                setBody(bodyWithUsage.toString())
                            }
                        ) {
                            openAiStreamEvents(
                                dataFrames = incoming.mapNotNull { it.data },
                                apiType = apiType,
                                waitForUsageAfterFinish = expectTrailingUsage,
                            ).collect { event ->
                                emitted = true
                                this@flow.emit(event)
                            }
                        }
                    }
                } else {
                    collectStream(includeUsage = false)
                }
            } catch (error: Throwable) {
                // 部分老旧 OpenAI 兼容网关不识别 stream_options，若在尚未输出任何内容前返回 400/422，自动去掉该参数重试一次。
                if (!emitted && error.isUnsupportedStreamOptionsStatus()) {
                    collectStream(includeUsage = false)
                } else {
                    throw error
                }
            }
        } else {
            collectStream(includeUsage = false)
        }
    }

    internal fun openAiUrl(endpoint: String, apiType: OpenAiApiType): String {
        val route = when (apiType) {
            OpenAiApiType.CHAT_COMPLETIONS -> "chat/completions"
            OpenAiApiType.RESPONSES -> "responses"
        }
        return resolveOpenAiApiUrl(endpoint, route)
    }

    internal fun buildChatCompletionsBody(request: AiTextRequest): JsonObject {
        return buildJsonObject {
            put("model", request.model)
            putJsonArray("messages") {
                request.messages.forEach { message ->
                    add(
                        buildJsonObject {
                            put("role", message.role.toOpenAiRole())
                            put("content", message.content)
                        }
                    )
                }
            }
        }
    }

    internal fun buildResponsesBody(request: AiTextRequest): JsonObject {
        return buildJsonObject {
            put("model", request.model)
            put(
                "input",
                buildJsonArray {
                    request.messages.forEach { message ->
                        add(
                            buildJsonObject {
                                put("role", message.role.toOpenAiRole())
                                put(
                                    "content",
                                    buildJsonArray {
                                        add(
                                            buildJsonObject {
                                                put("type", "input_text")
                                                put("text", message.content)
                                            }
                                        )
                                    }
                                )
                            }
                        )
                    }
                }
            )
        }
    }

    internal fun buildStreamingBody(
        request: AiTextRequest,
        apiType: OpenAiApiType,
        includeUsage: Boolean = apiType == OpenAiApiType.CHAT_COMPLETIONS,
    ): JsonObject {
        val base = when (apiType) {
            OpenAiApiType.CHAT_COMPLETIONS -> buildChatCompletionsBody(request)
            OpenAiApiType.RESPONSES -> buildResponsesBody(request)
        }
        val reservedKeys = when (apiType) {
            OpenAiApiType.CHAT_COMPLETIONS -> setOf("model", "messages", "stream")
            OpenAiApiType.RESPONSES -> setOf("model", "input", "stream")
        }
        val merged = base.withExtraBody(
            extraBody = request.extraBody,
            reservedKeys = reservedKeys,
            providerName = provider.name,
        )
        val entries = merged.toMutableMap()
        entries["stream"] = JsonPrimitive(true)
        // 仅在 Chat Completions 且用户未手动覆盖 stream_options 时附带 include_usage，以便流式采集 Token 用量。
        if (includeUsage && apiType == OpenAiApiType.CHAT_COMPLETIONS && "stream_options" !in entries) {
            entries["stream_options"] = buildJsonObject {
                put("include_usage", true)
            }
        }
        return JsonObject(entries)
    }

    private fun parseChatCompletionsText(payload: JsonObject): String {
        val message = payload["choices"]?.jsonArrayOrNull()
            ?.firstOrNull()
            ?.jsonObjectOrNull()
            ?.get("message")
            ?.jsonObjectOrNull()
            ?: return ""
        return extractOpenAiMessageContent(message["content"])
    }

    private fun parseResponsesText(payload: JsonObject): String {
        val outputText = payload["output_text"].stringOrNull()
        if (!outputText.isNullOrBlank()) return outputText

        return payload["output"]?.jsonArrayOrNull()
            ?.joinToString(separator = "") { outputItem ->
                val item = outputItem.jsonObjectOrNull() ?: return@joinToString ""
                when (item["type"].stringOrNull()) {
                    "message" -> item["content"]?.jsonArrayOrNull()
                        ?.joinToString(separator = "") { contentPart ->
                            val part = contentPart.jsonObjectOrNull() ?: return@joinToString ""
                            part["text"].stringOrNull()
                                ?: part["value"].stringOrNull()
                                ?: ""
                        }
                        .orEmpty()

                    "output_text" -> item["text"].stringOrNull().orEmpty()
                    else -> ""
                }
            }
            .orEmpty()
    }

    private fun extractOpenAiMessageContent(content: JsonElement?): String {
        return when (content) {
            is JsonPrimitive -> content.contentOrNull.orEmpty()
            is JsonObject -> content["text"].stringOrNull().orEmpty()
            is JsonArray -> content.joinToString(separator = "") { part ->
                when (part) {
                    is JsonPrimitive -> part.contentOrNull.orEmpty()
                    is JsonObject -> part["text"].stringOrNull().orEmpty()
                    else -> ""
                }
            }

            else -> ""
        }
    }
}

internal data class OpenAiStreamFrame(
    val delta: String = "",
    val completed: Boolean = false,
    val done: Boolean = false,
    val error: String? = null,
    val reasoning: Boolean = false,
    val usage: AiTokenUsage? = null,
)

private const val TRAILING_USAGE_TIMEOUT_MILLIS = 2_000L

@OptIn(ExperimentalCoroutinesApi::class)
internal fun openAiStreamEvents(
    dataFrames: Flow<String>,
    apiType: OpenAiApiType,
    waitForUsageAfterFinish: Boolean = false,
    trailingUsageTimeoutMillis: Long = TRAILING_USAGE_TIMEOUT_MILLIS,
): Flow<AiTextStreamEvent> = flow {
    val accumulated = StringBuilder()
    var latestUsage: AiTokenUsage? = null
    var finishSeen = false
    var completed = false

    suspend fun emitCompleted() {
        val text = accumulated.toString().trim()
        require(text.isNotBlank()) {
            "AI returned empty text response."
        }
        completed = true
        emit(AiTextStreamEvent.Completed(text = text, usage = latestUsage))
    }

    if (!waitForUsageAfterFinish) {
        dataFrames.firstOrNull { data ->
            val frame = parseOpenAiStreamFrame(data, apiType)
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
            if (frame.completed || frame.done) {
                emitCompleted()
            }
            completed
        }
    } else {
        coroutineScope {
            val channel = produce {
                dataFrames.collect { send(it) }
            }
            try {
                while (!completed) {
                    val result = if (finishSeen) {
                        withTimeoutOrNull(trailingUsageTimeoutMillis) {
                            channel.receiveCatching()
                        } ?: break
                    } else {
                        channel.receiveCatching()
                    }
                    if (result.isClosed) {
                        result.exceptionOrNull()?.let { throw it }
                        break
                    }
                    val frame = parseOpenAiStreamFrame(result.getOrThrow(), apiType)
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
                    if (frame.done) {
                        emitCompleted()
                    } else if (frame.completed) {
                        finishSeen = true
                        if (latestUsage != null) {
                            emitCompleted()
                        }
                    } else if (finishSeen && latestUsage != null) {
                        emitCompleted()
                    }
                }
                if (!completed && finishSeen) {
                    emitCompleted()
                }
            } finally {
                channel.cancel()
            }
        }
    }

    check(completed) {
        "AI stream ended before a completion event."
    }
}

internal fun parseOpenAiStreamFrame(
    data: String,
    apiType: OpenAiApiType,
): OpenAiStreamFrame {
    if (data.trim() == "[DONE]") {
        return OpenAiStreamFrame(completed = true, done = true)
    }

    val payload = try {
        com.mrl.pixiv.common.ai.internal.aiJson.parseToJsonElement(data).jsonObjectOrNull()
    } catch (e: Exception) {
        return OpenAiStreamFrame(error = "Invalid OpenAI streaming event.")
    } ?: return OpenAiStreamFrame(error = "Invalid OpenAI streaming event.")

    payload["error"]?.jsonObjectOrNull()?.let { error ->
        return OpenAiStreamFrame(
            error = error["message"].stringOrNull() ?: "OpenAI streaming request failed."
        )
    }

    return when (apiType) {
        OpenAiApiType.CHAT_COMPLETIONS -> {
            val usage = parseOpenAiUsage(payload["usage"]?.jsonObjectOrNull())
            val choice = payload["choices"]?.jsonArrayOrNull()?.firstOrNull()?.jsonObjectOrNull()
                ?: return OpenAiStreamFrame(usage = usage)
            val delta = choice["delta"]?.jsonObjectOrNull()
            val finishReason = choice["finish_reason"]
            OpenAiStreamFrame(
                delta = extractOpenAiStreamContent(delta?.get("content")),
                completed = finishReason != null && finishReason !is JsonNull,
                reasoning = !delta?.get("reasoning_content").stringOrNull().isNullOrEmpty() ||
                    !delta?.get("reasoning").stringOrNull().isNullOrEmpty(),
                usage = usage,
            )
        }

        OpenAiApiType.RESPONSES -> when (payload["type"].stringOrNull()) {
            "response.output_text.delta" -> OpenAiStreamFrame(
                delta = payload["delta"].stringOrNull().orEmpty()
            )

            "response.reasoning_summary_text.delta", "response.reasoning_text.delta" ->
                OpenAiStreamFrame(reasoning = true)

            "response.completed" -> OpenAiStreamFrame(
                completed = true,
                usage = parseOpenAiUsage(
                    payload["response"]?.jsonObjectOrNull()?.get("usage")?.jsonObjectOrNull()
                        ?: payload["usage"]?.jsonObjectOrNull()
                ),
            )
            "response.failed", "response.incomplete", "error" -> OpenAiStreamFrame(
                error = payload["message"].stringOrNull()
                    ?: payload["response"]?.jsonObjectOrNull()
                        ?.get("error")?.jsonObjectOrNull()
                        ?.get("message").stringOrNull()
                    ?: "OpenAI streaming request failed."
            )

            else -> OpenAiStreamFrame()
        }
    }
}

/** 解析 OpenAI Chat Completions 与 Responses API 的 usage 对象。 */
internal fun parseOpenAiUsage(usageObj: JsonObject?): AiTokenUsage? {
    if (usageObj == null) return null
    val inputTokens = usageObj["prompt_tokens"].longOrNull()
        ?: usageObj["input_tokens"].longOrNull()
        ?: 0L
    val outputTokens = usageObj["completion_tokens"].longOrNull()
        ?: usageObj["output_tokens"].longOrNull()
        ?: 0L
    val totalTokens = usageObj["total_tokens"].longOrNull()
        ?: (inputTokens + outputTokens)
    val cachedInputTokens = usageObj["prompt_tokens_details"]?.jsonObjectOrNull()?.get("cached_tokens").longOrNull()
        ?: usageObj["input_tokens_details"]?.jsonObjectOrNull()?.get("cached_tokens").longOrNull()
        ?: 0L
    val reasoningTokens = usageObj["completion_tokens_details"]?.jsonObjectOrNull()?.get("reasoning_tokens").longOrNull()
        ?: usageObj["output_tokens_details"]?.jsonObjectOrNull()?.get("reasoning_tokens").longOrNull()
        ?: 0L
    val usage = AiTokenUsage(
        inputTokens = inputTokens,
        outputTokens = outputTokens,
        totalTokens = totalTokens,
        cachedInputTokens = cachedInputTokens,
        reasoningTokens = reasoningTokens,
    )
    return usage.takeIf { it.hasAnyTokens }
}

private fun Throwable.isUnsupportedStreamOptionsStatus(): Boolean {
    var current: Throwable? = this
    val visited = mutableSetOf<Throwable>()
    while (current != null && visited.add(current)) {
        val status = when (current) {
            is AiHttpStatusException -> current.statusCode
            is ResponseException -> current.response.status.value
            is SSEClientException -> current.response?.status?.value
            else -> null
        }
        if (status == 400 || status == 422) return true
        current = current.cause
    }
    return false
}

private fun extractOpenAiStreamContent(content: JsonElement?): String = when (content) {
    is JsonPrimitive -> content.contentOrNull.orEmpty()
    is JsonObject -> content["text"].stringOrNull().orEmpty()
    is JsonArray -> content.joinToString(separator = "") { item ->
        when (item) {
            is JsonPrimitive -> item.contentOrNull.orEmpty()
            is JsonObject -> item["text"].stringOrNull().orEmpty()
            else -> ""
        }
    }

    else -> ""
}

private fun AiMessageRole.toOpenAiRole(): String = when (this) {
    AiMessageRole.SYSTEM -> "system"
    AiMessageRole.USER -> "user"
    AiMessageRole.ASSISTANT -> "assistant"
}
