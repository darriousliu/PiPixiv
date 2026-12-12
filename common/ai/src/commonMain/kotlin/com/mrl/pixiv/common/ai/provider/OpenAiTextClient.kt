package com.mrl.pixiv.common.ai.provider

import com.mrl.pixiv.common.ai.AiFinishReason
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
            val parsed = when (apiType) {
                OpenAiApiType.CHAT_COMPLETIONS -> parseChatCompletionsResult(payload)
                OpenAiApiType.RESPONSES -> parseResponsesResult(payload)
            }
            val usage = parseOpenAiUsage(payload["usage"]?.jsonObjectOrNull())

            if (parsed.finishReason != AiFinishReason.REFUSAL && parsed.finishReason != AiFinishReason.LENGTH) {
                require(parsed.text.isNotBlank()) {
                    "AI returned empty text response."
                }
            }
            AiTextResponse(
                text = parsed.text,
                usage = usage,
                finishReason = parsed.finishReason,
                rawFinishReason = parsed.rawFinishReason,
                refusalText = parsed.refusalText,
            )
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
                            if (message.images.isEmpty()) {
                                put("content", message.content)
                            } else {
                                putJsonArray("content") {
                                    if (message.content.isNotEmpty()) {
                                        add(
                                            buildJsonObject {
                                                put("type", "text")
                                                put("text", message.content)
                                            }
                                        )
                                    }
                                    message.images.forEach { image ->
                                        add(
                                            buildJsonObject {
                                                put("type", "image_url")
                                                put(
                                                    "image_url",
                                                    buildJsonObject {
                                                        put("url", "data:${image.mimeType};base64,${image.base64Data}")
                                                        image.detail?.takeIf { it.isNotBlank() }?.let { detail ->
                                                            put("detail", detail)
                                                        }
                                                    }
                                                )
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
                                        if (message.content.isNotEmpty() || message.images.isEmpty()) {
                                            add(
                                                buildJsonObject {
                                                    put("type", "input_text")
                                                    put("text", message.content)
                                                }
                                            )
                                        }
                                        message.images.forEach { image ->
                                            add(
                                                buildJsonObject {
                                                    put("type", "input_image")
                                                    put("image_url", "data:${image.mimeType};base64,${image.base64Data}")
                                                    image.detail?.takeIf { it.isNotBlank() }?.let { detail ->
                                                        put("detail", detail)
                                                    }
                                                }
                                            )
                                        }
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

    private fun parseChatCompletionsResult(payload: JsonObject): ParsedOpenAiTextResult {
        val choice = payload["choices"]?.jsonArrayOrNull()
            ?.firstOrNull()
            ?.jsonObjectOrNull()
        val message = choice?.get("message")?.jsonObjectOrNull()
        val text = extractOpenAiMessageContent(message?.get("content")).trim()
        val refusal = message?.get("refusal").stringOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        val rawReason = choice?.get("finish_reason").takeUnless { it is JsonNull }.stringOrNull()
        val finishReason = mapOpenAiFinishReason(rawReason, hasRefusal = refusal != null)
        val resolvedRawReason = resolveOpenAiRawFinishReason(rawReason, finishReason)
        return ParsedOpenAiTextResult(
            text = text,
            finishReason = finishReason,
            rawFinishReason = resolvedRawReason,
            refusalText = refusal,
        )
    }

    private fun parseResponsesResult(payload: JsonObject): ParsedOpenAiTextResult {
        val status = payload["status"].stringOrNull()
        if (status == "failed") {
            val message = payload["error"]?.jsonObjectOrNull()?.get("message").stringOrNull()
                ?: "OpenAI response failed."
            throw IllegalStateException(message)
        }
        val text = parseResponsesText(payload).trim()
        val refusal = parseResponsesRefusal(payload)?.trim()?.takeIf { it.isNotEmpty() }
        val incompleteReason = payload["incomplete_details"]?.jsonObjectOrNull()?.get("reason").stringOrNull()
        if (status == "incomplete" || incompleteReason != null) {
            val mapped = mapOpenAiIncompleteReason(incompleteReason, hasRefusal = refusal != null)
                ?: throw IllegalStateException(
                    "OpenAI response incomplete (${incompleteReason ?: "unknown"})."
                )
            return ParsedOpenAiTextResult(
                text = text,
                finishReason = mapped,
                rawFinishReason = incompleteReason ?: if (refusal != null) "refusal" else "incomplete",
                refusalText = refusal,
            )
        }
        if (refusal != null) {
            return ParsedOpenAiTextResult(
                text = text,
                finishReason = AiFinishReason.REFUSAL,
                rawFinishReason = "refusal",
                refusalText = refusal,
            )
        }
        return ParsedOpenAiTextResult(
            text = text,
            finishReason = AiFinishReason.STOP,
            rawFinishReason = status,
            refusalText = null,
        )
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
                            if (part["type"].stringOrNull() == "refusal") return@joinToString ""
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

private data class ParsedOpenAiTextResult(
    val text: String,
    val finishReason: AiFinishReason,
    val rawFinishReason: String?,
    val refusalText: String?,
)

internal data class OpenAiStreamFrame(
    val delta: String = "",
    val refusalDelta: String = "",
    val refusalFinal: String? = null,
    val completed: Boolean = false,
    val done: Boolean = false,
    val error: String? = null,
    val reasoning: Boolean = false,
    val usage: AiTokenUsage? = null,
    val finishReason: AiFinishReason? = null,
    val rawFinishReason: String? = null,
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
    val refusalAccumulated = StringBuilder()
    var latestUsage: AiTokenUsage? = null
    var latestFinishReason: AiFinishReason? = null
    var latestRawFinishReason: String? = null
    var finishSeen = false
    var completed = false

    fun acceptFrameMetadata(frame: OpenAiStreamFrame) {
        frame.usage?.let { latestUsage = it }
        if (frame.refusalDelta.isNotEmpty()) {
            refusalAccumulated.append(frame.refusalDelta)
        }
        frame.refusalFinal?.takeIf { it.isNotBlank() }?.let { finalRefusal ->
            refusalAccumulated.clear()
            refusalAccumulated.append(finalRefusal)
        }
        if (frame.finishReason != null) {
            latestFinishReason = frame.finishReason
            latestRawFinishReason = frame.rawFinishReason
        }
    }

    suspend fun emitCompleted() {
        val text = accumulated.toString().trim()
        val refusalText = refusalAccumulated.toString().trim().takeIf { it.isNotEmpty() }
        val finishReason = when {
            latestFinishReason == AiFinishReason.REFUSAL || refusalText != null -> AiFinishReason.REFUSAL
            latestFinishReason == AiFinishReason.LENGTH -> AiFinishReason.LENGTH
            else -> latestFinishReason ?: AiFinishReason.STOP
        }
        val rawFinishReason = resolveOpenAiRawFinishReason(latestRawFinishReason, finishReason)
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
                rawFinishReason = rawFinishReason,
                refusalText = refusalText,
            )
        )
    }

    if (!waitForUsageAfterFinish) {
        dataFrames.firstOrNull { data ->
            val frame = parseOpenAiStreamFrame(data, apiType)
            frame.error?.let { error ->
                throw IllegalStateException(error)
            }
            acceptFrameMetadata(frame)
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
                    acceptFrameMetadata(frame)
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
            val refusalDelta = delta?.get("refusal").stringOrNull().orEmpty()
            val finishReasonElement = choice["finish_reason"]
            val hasFinishReason = finishReasonElement != null && finishReasonElement !is JsonNull
            val rawFinishReason = if (hasFinishReason) finishReasonElement.stringOrNull() else null
            val mappedFinishReason = if (hasFinishReason) {
                mapOpenAiFinishReason(rawFinishReason, hasRefusal = refusalDelta.isNotEmpty())
            } else {
                null
            }
            OpenAiStreamFrame(
                delta = extractOpenAiStreamContent(delta?.get("content")),
                refusalDelta = refusalDelta,
                completed = hasFinishReason,
                reasoning = !delta?.get("reasoning_content").stringOrNull().isNullOrEmpty() ||
                    !delta?.get("reasoning").stringOrNull().isNullOrEmpty(),
                usage = usage,
                finishReason = mappedFinishReason,
                rawFinishReason = rawFinishReason,
            )
        }

        OpenAiApiType.RESPONSES -> when (payload["type"].stringOrNull()) {
            "response.output_text.delta" -> OpenAiStreamFrame(
                delta = payload["delta"].stringOrNull().orEmpty()
            )

            "response.refusal.delta" -> OpenAiStreamFrame(
                refusalDelta = payload["delta"].stringOrNull().orEmpty()
            )

            "response.refusal.done" -> OpenAiStreamFrame(
                refusalFinal = payload["refusal"].stringOrNull()?.takeIf { it.isNotBlank() }
            )

            "response.reasoning_summary_text.delta", "response.reasoning_text.delta" ->
                OpenAiStreamFrame(reasoning = true)

            "response.completed" -> {
                val responseObj = payload["response"]?.jsonObjectOrNull()
                val usage = parseOpenAiUsage(
                    responseObj?.get("usage")?.jsonObjectOrNull()
                        ?: payload["usage"]?.jsonObjectOrNull()
                )
                val responseRefusal = responseObj?.let(::parseResponsesRefusal)?.trim()?.takeIf { it.isNotEmpty() }
                val status = responseObj?.get("status").stringOrNull()
                val incompleteReason = responseObj?.get("incomplete_details")?.jsonObjectOrNull()?.get("reason").stringOrNull()
                if (status == "incomplete" || incompleteReason != null) {
                    val mapped = mapOpenAiIncompleteReason(incompleteReason, hasRefusal = responseRefusal != null)
                    if (mapped != null) {
                        OpenAiStreamFrame(
                            completed = true,
                            usage = usage,
                            finishReason = mapped,
                            rawFinishReason = incompleteReason ?: if (responseRefusal != null) "refusal" else "incomplete",
                            refusalFinal = responseRefusal,
                        )
                    } else {
                        OpenAiStreamFrame(
                            error = "OpenAI streaming response incomplete (${incompleteReason ?: "unknown"})."
                        )
                    }
                } else if (responseRefusal != null) {
                    OpenAiStreamFrame(
                        completed = true,
                        usage = usage,
                        finishReason = AiFinishReason.REFUSAL,
                        rawFinishReason = "refusal",
                        refusalFinal = responseRefusal,
                    )
                } else {
                    OpenAiStreamFrame(
                        completed = true,
                        usage = usage,
                        finishReason = AiFinishReason.STOP,
                        rawFinishReason = status,
                    )
                }
            }

            "response.incomplete" -> {
                val responseObj = payload["response"]?.jsonObjectOrNull()
                val usage = parseOpenAiUsage(
                    responseObj?.get("usage")?.jsonObjectOrNull()
                        ?: payload["usage"]?.jsonObjectOrNull()
                )
                val responseRefusal = responseObj?.let(::parseResponsesRefusal)?.trim()?.takeIf { it.isNotEmpty() }
                val incompleteReason = responseObj?.get("incomplete_details")?.jsonObjectOrNull()?.get("reason").stringOrNull()
                    ?: payload["incomplete_details"]?.jsonObjectOrNull()?.get("reason").stringOrNull()
                val mapped = mapOpenAiIncompleteReason(incompleteReason, hasRefusal = responseRefusal != null)
                if (mapped != null) {
                    OpenAiStreamFrame(
                        completed = true,
                        usage = usage,
                        finishReason = mapped,
                        rawFinishReason = incompleteReason ?: if (responseRefusal != null) "refusal" else "incomplete",
                        refusalFinal = responseRefusal,
                    )
                } else {
                    OpenAiStreamFrame(
                        error = payload["message"].stringOrNull()
                            ?: responseObj?.get("error")?.jsonObjectOrNull()?.get("message").stringOrNull()
                            ?: "OpenAI streaming response incomplete (${incompleteReason ?: "unknown"})."
                    )
                }
            }

            "response.failed", "error" -> OpenAiStreamFrame(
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

/** 从 OpenAI Responses API 的 output 数组中提取拒答文本。 */
internal fun parseResponsesRefusal(payload: JsonObject): String? {
    val refusal = payload["output"]?.jsonArrayOrNull()
        ?.joinToString(separator = "") { outputItem ->
            val item = outputItem.jsonObjectOrNull() ?: return@joinToString ""
            when (item["type"].stringOrNull()) {
                "message" -> item["content"]?.jsonArrayOrNull()
                    ?.joinToString(separator = "") { contentPart ->
                        val part = contentPart.jsonObjectOrNull() ?: return@joinToString ""
                        if (part["type"].stringOrNull() != "refusal") return@joinToString ""
                        part["refusal"].stringOrNull()
                            ?: part["text"].stringOrNull()
                            ?: ""
                    }
                    .orEmpty()

                "refusal" -> item["refusal"].stringOrNull()
                    ?: item["text"].stringOrNull()
                    ?: ""

                else -> ""
            }
        }
        ?.trim()
    return refusal?.takeIf { it.isNotEmpty() }
}

/** 将 OpenAI Chat Completions / 兼容代理的 finish_reason 映射为结构化结束原因。 */
internal fun mapOpenAiFinishReason(
    rawReason: String?,
    hasRefusal: Boolean = false,
): AiFinishReason {
    if (hasRefusal) return AiFinishReason.REFUSAL
    return when (rawReason?.trim()?.lowercase()) {
        "content_filter", "refusal" -> AiFinishReason.REFUSAL
        "length", "max_tokens", "max_output_tokens" -> AiFinishReason.LENGTH
        null, "", "stop", "end_turn", "stop_sequence", "eos" -> AiFinishReason.STOP
        else -> AiFinishReason.OTHER
    }
}

/** 将 OpenAI Responses API 的 incomplete_details.reason 映射为可处理的结束原因；未知原因返回 null。 */
internal fun mapOpenAiIncompleteReason(
    rawReason: String?,
    hasRefusal: Boolean = false,
): AiFinishReason? {
    if (hasRefusal) return AiFinishReason.REFUSAL
    return when (rawReason?.trim()?.lowercase()) {
        "max_output_tokens", "length", "max_tokens" -> AiFinishReason.LENGTH
        "content_filter", "refusal" -> AiFinishReason.REFUSAL
        else -> null
    }
}

private fun resolveOpenAiRawFinishReason(
    rawReason: String?,
    finishReason: AiFinishReason,
): String? {
    if (finishReason == AiFinishReason.REFUSAL) {
        val normalized = rawReason?.trim()?.lowercase()
        if (normalized.isNullOrEmpty() || normalized == "stop" || normalized == "completed") {
            return "refusal"
        }
    }
    return rawReason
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
