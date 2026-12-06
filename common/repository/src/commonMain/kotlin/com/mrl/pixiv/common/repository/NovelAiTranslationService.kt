package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.ai.AiMessageRole
import com.mrl.pixiv.common.ai.AiTextMessage
import com.mrl.pixiv.common.ai.AiTextRequest
import com.mrl.pixiv.common.ai.provider.AiTextProviderClient
import com.mrl.pixiv.common.ai.provider.AiTextStreamEvent
import com.mrl.pixiv.common.ai.provider.ClaudeTextClient
import com.mrl.pixiv.common.ai.provider.GeminiTextClient
import com.mrl.pixiv.common.ai.provider.OpenAiTextClient
import com.mrl.pixiv.common.data.setting.AiProvider
import com.mrl.pixiv.common.data.setting.AiTranslationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.koin.core.annotation.Single

data class NovelMetadataTranslation(
    val title: String,
    val caption: String,
)

data class NovelTranslationStreamProgress(
    val text: String,
    val completedChunks: Int,
    val totalChunks: Int,
    val isComplete: Boolean,
)

class NovelAiTranslationService(
    private val openAiTextClient: OpenAiTextClient,
    private val claudeTextClient: ClaudeTextClient,
    private val geminiTextClient: GeminiTextClient,
    private val translationLimiter: NovelTranslationLimiter = NovelTranslationLimiter(),
) {
    suspend fun translate(
        text: String,
        targetLanguageTag: String,
        config: AiTranslationConfig,
    ): String {
        return translateStreaming(
            text = text,
            targetLanguageTag = targetLanguageTag,
            config = config,
        ).last().text
    }

    suspend fun translateMetadata(
        title: String,
        caption: String,
        targetLanguageTag: String,
        config: AiTranslationConfig,
    ): NovelMetadataTranslation {
        val request = buildMetadataRequest(
            title = title,
            caption = caption,
            targetLanguageTag = targetLanguageTag,
            config = config,
        )
        val translated = translationLimiter.withPermit(config.maxConcurrentRequests) {
            clientFor(config.provider).generateText(request).text
        }
        return parseNovelMetadataTranslation(translated)
    }

    fun translateStreaming(
        text: String,
        targetLanguageTag: String,
        config: AiTranslationConfig,
    ): Flow<NovelTranslationStreamProgress> = flow {
        val sourceText = text.trim()
        if (sourceText.isEmpty()) {
            emit(
                NovelTranslationStreamProgress(
                    text = sourceText,
                    completedChunks = 0,
                    totalChunks = 0,
                    isComplete = true,
                )
            )
            return@flow
        }

        val modelName = config.model.trim()
        val chunkPlan = splitChunks(sourceText)
        val chunks = chunkPlan.chunks
        val client = clientFor(config.provider)

        coroutineScope {
            val requests = chunks.mapIndexed { index, chunk ->
                buildRequest(
                    config = config,
                    model = modelName,
                    targetLanguageTag = targetLanguageTag,
                    chunk = chunk,
                    chunkIndex = index + 1,
                    totalChunks = chunks.size,
                    maxParagraphCount = chunkPlan.maxParagraphCount,
                )
            }
            val remainingStreams = requests.drop(1).map { request ->
                launchBufferedChunkStream(
                    generateTextStream(
                        client = client,
                        request = request,
                        maxConcurrentRequests = config.maxConcurrentRequests,
                        onPermitAcquired = {},
                    )
                )
            }
            combineTranslatedChunks(
                firstChunk = generateTextStream(
                    client = client,
                    request = requests.first(),
                    maxConcurrentRequests = config.maxConcurrentRequests,
                    onPermitAcquired = {
                        remainingStreams.forEach { it.start() }
                    },
                ),
                remainingChunks = remainingStreams,
                totalChunks = chunks.size,
            ).collect { emit(it) }
        }
    }

    private fun clientFor(provider: AiProvider): AiTextProviderClient = when (provider) {
        AiProvider.OPENAI -> openAiTextClient
        AiProvider.CLAUDE -> claudeTextClient
        AiProvider.GEMINI -> geminiTextClient
    }

    private fun buildMetadataRequest(
        title: String,
        caption: String,
        targetLanguageTag: String,
        config: AiTranslationConfig,
    ): AiTextRequest {
        return AiTextRequest(
            provider = config.provider,
            endpoint = config.endpoint.trim(),
            apiKey = config.apiKey.trim(),
            model = config.model.trim(),
            messages = listOf(
                AiTextMessage(
                    role = AiMessageRole.USER,
                    content = buildNovelMetadataTranslationPrompt(
                        title = title,
                        caption = caption,
                        targetLanguage = toDisplayLanguage(targetLanguageTag),
                    ),
                )
            ),
            responseApi = config.responseApi,
            extraBody = config.extraBody,
            generationTimeoutMillis =
                config.generationTimeoutSeconds.toLong() * MILLIS_PER_SECOND,
        )
    }

    private fun buildRequest(
        config: AiTranslationConfig,
        model: String,
        targetLanguageTag: String,
        chunk: String,
        chunkIndex: Int,
        totalChunks: Int,
        maxParagraphCount: Int,
    ): AiTextRequest {
        val prompt = buildPrompt(
            chunk = chunk,
            targetLanguageTag = targetLanguageTag,
            chunkIndex = chunkIndex,
            totalChunks = totalChunks,
            maxParagraphCount = maxParagraphCount,
        )

        return AiTextRequest(
            provider = config.provider,
            endpoint = config.endpoint.trim(),
            apiKey = config.apiKey.trim(),
            model = model.trim(),
            messages = listOf(
                AiTextMessage(
                    role = AiMessageRole.USER,
                    content = prompt,
                )
            ),
            responseApi = config.responseApi,
            extraBody = config.extraBody,
            generationTimeoutMillis = config.generationTimeoutSeconds.toLong() * MILLIS_PER_SECOND,
        )
    }

    private fun generateTextStream(
        client: AiTextProviderClient,
        request: AiTextRequest,
        maxConcurrentRequests: Int,
        onPermitAcquired: () -> Unit,
    ): Flow<AiTextStreamEvent> = flow {
        translationLimiter.withPermit(maxConcurrentRequests) {
            onPermitAcquired()
            client.generateTextStream(request).collect { event ->
                emit(event)
            }
        }
    }

    private fun buildPrompt(
        chunk: String,
        targetLanguageTag: String,
        chunkIndex: Int,
        totalChunks: Int,
        maxParagraphCount: Int,
    ): String {
        return """
            你是一名专业的文学翻译。请将以下小说正文翻译为 ${toDisplayLanguage(targetLanguageTag)}。
            这是第 ${chunkIndex}/${totalChunks} 段内容。
            当前分片策略：每批最多 $maxParagraphCount 个段落。

            约束：
            1. 只返回翻译后的正文，不要添加任何解释、标题、注释或额外内容。
            2. 必须尽量保持原有段落与换行结构。
            3. 必须保留原文中的特殊标记、URL、数字和符号格式（例如 [newpage]、[chapter]、#、@、链接）。
            4. 人名和专有名词保持前后一致。
            5. 对对话、拟声词和语气词进行自然本地化，但不要改写剧情。

            原文：
            $chunk
        """.trimIndent()
    }

    private fun splitChunks(text: String): ChunkPlan {
        val paragraphs = text.split("\n")
        if (text.length <= MAX_CHARS_PER_CHUNK) {
            return ChunkPlan(
                chunks = listOf(text),
                maxParagraphCount = paragraphs.size.coerceAtLeast(1),
            )
        }

        val chunks = mutableListOf<String>()
        val currentParagraphs = mutableListOf<String>()
        var currentLength = 0
        var maxParagraphCount = 1

        fun flushCurrentChunk() {
            if (currentParagraphs.isEmpty()) return
            maxParagraphCount = maxParagraphCount.coerceAtLeast(currentParagraphs.size)
            chunks += currentParagraphs.joinToString(separator = "\n")
            currentParagraphs.clear()
            currentLength = 0
        }

        paragraphs.forEach { paragraph ->
            if (paragraph.length > MAX_CHARS_PER_CHUNK) {
                flushCurrentChunk()
                paragraph.chunked(MAX_CHARS_PER_CHUNK).forEach { piece ->
                    chunks += piece
                }
                return@forEach
            }

            val appendedLength = if (currentParagraphs.isEmpty()) {
                paragraph.length
            } else {
                paragraph.length + 1
            }

            if (currentParagraphs.isNotEmpty() && currentLength + appendedLength > MAX_CHARS_PER_CHUNK) {
                flushCurrentChunk()
            }

            currentParagraphs += paragraph
            currentLength += if (currentParagraphs.size == 1) {
                paragraph.length
            } else {
                paragraph.length + 1
            }
        }

        flushCurrentChunk()

        return ChunkPlan(
            chunks = chunks.filter { it.isNotEmpty() },
            maxParagraphCount = maxParagraphCount,
        )
    }

    private fun toDisplayLanguage(languageTag: String): String = when (languageTag) {
        "zh-CN" -> "简体中文"
        "zh-TW" -> "繁体中文"
        "en" -> "English"
        "ja" -> "日本語"
        "ko" -> "한국어"
        "es" -> "Español"
        "fr" -> "Français"
        "de" -> "Deutsch"
        "pt" -> "Português"
        "ru" -> "Русский"
        "ar" -> "العربية"
        "hi" -> "हिन्दी"
        else -> languageTag
    }

    companion object {
        private const val MAX_CHARS_PER_CHUNK = 3000
        private const val MILLIS_PER_SECOND = 1_000L
    }
}

@Single
fun provideNovelAiTranslationService(
    openAiTextClient: OpenAiTextClient,
    claudeTextClient: ClaudeTextClient,
    geminiTextClient: GeminiTextClient,
    translationLimiter: NovelTranslationLimiter,
): NovelAiTranslationService {
    return NovelAiTranslationService(
        openAiTextClient = openAiTextClient,
        claudeTextClient = claudeTextClient,
        geminiTextClient = geminiTextClient,
        translationLimiter = translationLimiter,
    )
}

internal fun buildNovelMetadataTranslationPrompt(
    title: String,
    caption: String,
    targetLanguage: String,
): String {
    val input = buildJsonObject {
        put("title", title)
        put("caption", caption)
    }
    return """
        你是一名专业的文学翻译。请将下面同一部小说的标题和简介翻译为 $targetLanguage。

        约束：
        1. 只返回一个 JSON 对象，不要使用 Markdown 代码块或添加任何解释。
        2. JSON 必须且只能包含 "title" 和 "caption" 两个字符串字段。
        3. "title" 必须为非空译文；原简介为空时 "caption" 可以为空字符串。
        4. 必须完整保留简介中的 HTML 标签、属性和结构。
        5. 必须原样保留所有 URL、数字和特殊符号。

        输入 JSON：
        $input
    """.trimIndent()
}

internal fun parseNovelMetadataTranslation(text: String): NovelMetadataTranslation {
    val payload = Json.parseToJsonElement(text.trim()) as? JsonObject
        ?: throw IllegalArgumentException("AI metadata translation must be a JSON object.")
    require(payload.keys == METADATA_TRANSLATION_KEYS) {
        "AI metadata translation must contain only title and caption."
    }

    val title = payload.requiredString("title")
    val caption = payload.requiredString("caption")
    require(title.isNotBlank()) {
        "AI metadata translation title must not be blank."
    }
    return NovelMetadataTranslation(
        title = title.trim(),
        caption = caption,
    )
}

private fun JsonObject.requiredString(key: String): String {
    val value = this[key] as? JsonPrimitive
    require(value?.isString == true) {
        "AI metadata translation field $key must be a string."
    }
    return value.content
}

private val METADATA_TRANSLATION_KEYS = setOf("title", "caption")

private data class ChunkPlan(
    val chunks: List<String>,
    val maxParagraphCount: Int,
)

/**
 * 封装单个后续分片的后台流式任务与无界增量缓冲区。
 *
 * - 并发 = 1 时按队列顺序获取许可并实时流式吐出，不再出现第 1 片后干转 loading；
 * - 并发 > 1 时可提前并发预跑并缓冲增量，轮到该片展示时合并吐出已有缓冲并无缝续接实时流。
 */
internal class StreamingChunkHandle(
    private val events: ReceiveChannel<AiTextStreamEvent>,
    private val job: Job,
) {
    val isCancelled: Boolean
        get() = job.isCancelled

    fun start() {
        job.start()
    }

    fun cancel() {
        if (!job.isCompleted) job.cancel()
        events.cancel()
    }

    fun asFlow(): Flow<AiTextStreamEvent> = flow {
        val pendingDelta = StringBuilder()
        while (true) {
            val first = events.receiveCatching()
            if (first.isClosed) {
                first.exceptionOrNull()?.let { throw it }
                break
            }
            var completedEvent: AiTextStreamEvent.Completed? = null

            fun accept(event: AiTextStreamEvent) {
                when (event) {
                    is AiTextStreamEvent.Delta -> pendingDelta.append(event.text)
                    is AiTextStreamEvent.Completed -> completedEvent = event
                }
            }

            accept(first.getOrThrow())
            // 合并缓冲区里已经到达的连续增量，避免后台预跑分片切换时逐 token 重复拼接整篇文本。
            while (completedEvent == null) {
                val next = events.tryReceive()
                if (next.isSuccess) {
                    accept(next.getOrThrow())
                } else {
                    if (next.isClosed) {
                        next.exceptionOrNull()?.let { throw it }
                    }
                    break
                }
            }

            val completed = completedEvent
            if (completed != null) {
                pendingDelta.clear()
                emit(completed)
            } else if (pendingDelta.isNotEmpty()) {
                emit(AiTextStreamEvent.Delta(pendingDelta.toString()))
                pendingDelta.clear()
            }
        }
        job.join()
    }
}

internal fun CoroutineScope.launchBufferedChunkStream(
    stream: Flow<AiTextStreamEvent>,
    start: CoroutineStart = CoroutineStart.LAZY,
): StreamingChunkHandle {
    val channel = Channel<AiTextStreamEvent>(Channel.UNLIMITED)
    val job = launch(start = start) {
        try {
            stream.collect { event ->
                channel.send(event)
            }
            channel.close()
        } catch (cancelled: CancellationException) {
            channel.close(cancelled)
            throw cancelled
        } catch (throwable: Throwable) {
            channel.close(throwable)
        }
    }
    return StreamingChunkHandle(channel, job)
}

internal fun combineTranslatedChunks(
    firstChunk: Flow<AiTextStreamEvent>,
    remainingChunks: List<StreamingChunkHandle>,
    totalChunks: Int,
): Flow<NovelTranslationStreamProgress> = flow {
    val committedPrefix = StringBuilder()
    var completedChunks = 0

    suspend fun FlowCollector<NovelTranslationStreamProgress>.collectChunk(
        chunkEvents: Flow<AiTextStreamEvent>,
        chunkIndex: Int,
    ) {
        val chunkBuffer = StringBuilder()
        var chunkCompleted = false
        val needsSeparator = committedPrefix.isNotEmpty()

        chunkEvents.collect { event ->
            when (event) {
                is AiTextStreamEvent.Delta -> {
                    if (!chunkCompleted && event.text.isNotEmpty()) {
                        chunkBuffer.append(event.text)
                        val combined = if (needsSeparator) {
                            buildString(committedPrefix.length + 1 + chunkBuffer.length) {
                                append(committedPrefix)
                                append('\n')
                                append(chunkBuffer)
                            }
                        } else {
                            chunkBuffer.toString()
                        }
                        emit(
                            NovelTranslationStreamProgress(
                                text = combined,
                                completedChunks = completedChunks,
                                totalChunks = totalChunks,
                                isComplete = false,
                            )
                        )
                    }
                }

                is AiTextStreamEvent.Completed -> {
                    check(!chunkCompleted) {
                        "AI emitted more than one completion event."
                    }
                    require(event.text.isNotBlank()) {
                        "AI returned empty translation."
                    }
                    if (needsSeparator) committedPrefix.append('\n')
                    committedPrefix.append(event.text)
                    chunkCompleted = true
                    completedChunks = chunkIndex + 1
                    emit(
                        NovelTranslationStreamProgress(
                            text = committedPrefix.toString(),
                            completedChunks = completedChunks,
                            totalChunks = totalChunks,
                            isComplete = completedChunks == totalChunks,
                        )
                    )
                }
            }
        }

        check(chunkCompleted) {
            "AI stream ended before a completion event."
        }
    }

    try {
        collectChunk(firstChunk, chunkIndex = 0)
        remainingChunks.forEachIndexed { offset, handle ->
            collectChunk(handle.asFlow(), chunkIndex = offset + 1)
        }
    } finally {
        remainingChunks.forEach { handle ->
            handle.cancel()
        }
    }
}
