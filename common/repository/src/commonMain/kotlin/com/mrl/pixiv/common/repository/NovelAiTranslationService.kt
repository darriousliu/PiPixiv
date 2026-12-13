package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.ai.AI_REFUSAL_MARKER
import com.mrl.pixiv.common.ai.AiContentFilteredException
import com.mrl.pixiv.common.ai.AiFinishReason
import com.mrl.pixiv.common.ai.AiMessageRole
import com.mrl.pixiv.common.ai.AiOutputTruncatedException
import com.mrl.pixiv.common.ai.AiServicePresets
import com.mrl.pixiv.common.ai.AiSoftRefusalDetector
import com.mrl.pixiv.common.ai.AiTextMessage
import com.mrl.pixiv.common.ai.AiTextRequest
import com.mrl.pixiv.common.ai.AiTextResponse
import com.mrl.pixiv.common.ai.provider.AiTextProviderClient
import com.mrl.pixiv.common.ai.provider.AiTextStreamEvent
import com.mrl.pixiv.common.ai.provider.ClaudeTextClient
import com.mrl.pixiv.common.ai.provider.GeminiTextClient
import com.mrl.pixiv.common.ai.provider.OpenAiTextClient
import com.mrl.pixiv.common.data.setting.AiProvider
import com.mrl.pixiv.common.data.setting.AiTranslationConfig
import com.mrl.pixiv.common.util.isAndroid
import com.mrl.pixiv.common.util.platform
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.single
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import org.koin.core.annotation.Single
import kotlin.time.Duration.Companion.seconds

/** 分块规则或每块的提示词变化时加 1，使旧草稿失效。 */
internal const val CHUNK_PLAN_VERSION = 1

private const val MAX_CHUNK_RETRIES = 3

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

class NovelAiTranslationService internal constructor(
    private val clientFor: (AiProvider) -> AiTextProviderClient,
    private val translationLimiter: NovelTranslationLimiter,
    private val usageRecorder: AiUsageRecorder? = null,
) {
    constructor(
        openAiTextClient: OpenAiTextClient,
        claudeTextClient: ClaudeTextClient,
        geminiTextClient: GeminiTextClient,
        translationLimiter: NovelTranslationLimiter = NovelTranslationLimiter(),
        usageRecorder: AiUsageRecorder? = null,
    ) : this(
        clientFor = { provider ->
            when (provider) {
                AiProvider.OPENAI -> openAiTextClient
                AiProvider.CLAUDE -> claudeTextClient
                AiProvider.GEMINI -> geminiTextClient
            }
        },
        translationLimiter = translationLimiter,
        usageRecorder = usageRecorder,
    )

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
        val sourceChars = (title.length + caption.length).toLong()
        val metadataSource = "$title\n$caption"
        return flow {
            val metadata = translationLimiter.withPermit(config.maxConcurrentRequests) {
                var usageRecorded = false
                try {
                    val response = clientFor(config.provider).generateText(request)
                    suspend fun recordFailedUsage() {
                        usageRecorded = true
                        withContext(NonCancellable) {
                            usageRecorder?.recordCall(
                                provider = config.provider,
                                model = config.model,
                                success = false,
                                usage = response.usage,
                                sourceChars = sourceChars,
                                outputChars = response.text.length.toLong(),
                            )
                        }
                    }

                    // 先校验服务端显式拒答与输出截断；合法结构化 JSON 优先直接解析，避免误杀拒绝对白式标题。
                    validateNonStreamingResponse(
                        response = response,
                        sourceText = metadataSource,
                        targetLanguageTag = targetLanguageTag,
                        checkSoftRefusal = false,
                        onRejected = ::recordFailedUsage,
                    )
                    if (!metadataSource.contains(AI_REFUSAL_MARKER, ignoreCase = true) &&
                        AiSoftRefusalDetector.isProtocolRefusalMarker(response.text)
                    ) {
                        recordFailedUsage()
                        throw AiContentFilteredException(
                            rawReason = "soft_refusal_marker",
                            refusalText = response.text,
                        )
                    }

                    val parsed = try {
                        parseNovelMetadataTranslation(response.text)
                    } catch (parseError: Throwable) {
                        if (parseError is CancellationException) throw parseError
                        recordFailedUsage()
                        val softRefusal = AiSoftRefusalDetector.detectSoftRefusal(
                            sourceText = metadataSource,
                            translatedText = response.text,
                            targetLanguageTag = targetLanguageTag,
                        )
                        if (softRefusal != null) {
                            throw AiContentFilteredException(
                                rawReason = softRefusal.reason,
                                refusalText = response.text,
                            )
                        }
                        throw parseError
                    }

                    val titleMarkedRefused = !title.contains(AI_REFUSAL_MARKER, ignoreCase = true) &&
                        AiSoftRefusalDetector.isProtocolRefusalMarker(parsed.title)
                    val captionMarkedRefused = !caption.contains(AI_REFUSAL_MARKER, ignoreCase = true) &&
                        AiSoftRefusalDetector.isProtocolRefusalMarker(parsed.caption)
                    if (titleMarkedRefused || captionMarkedRefused) {
                        recordFailedUsage()
                        throw AiContentFilteredException(
                            rawReason = "soft_refusal_marker",
                            refusalText = response.text,
                        )
                    }

                    usageRecorded = true
                    withContext(NonCancellable) {
                        usageRecorder?.recordCall(
                            provider = config.provider,
                            model = config.model,
                            success = true,
                            usage = response.usage,
                            sourceChars = sourceChars,
                            outputChars = response.text.length.toLong(),
                        )
                    }
                    parsed
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    if (!usageRecorded) {
                        withContext(NonCancellable) {
                            usageRecorder?.recordCall(
                                provider = config.provider,
                                model = config.model,
                                success = false,
                                usage = null,
                                sourceChars = sourceChars,
                                outputChars = 0L,
                            )
                        }
                    }
                    throw error
                }
            }
            emit(metadata)
        }.retryWhen { error, attempt -> retryTranslation(error, attempt) }.single()
    }

    internal fun planChunks(text: String): List<String> = splitChunks(text.trim()).chunks

    fun translateStreaming(
        text: String,
        targetLanguageTag: String,
        config: AiTranslationConfig,
        draftChunks: Map<Int, String> = emptyMap(),
        onChunkCompleted: suspend (chunkIndex: Int, text: String) -> Unit = { _, _ -> },
        progress: NovelTranslationProgressTracker? = null,
        storyBibleContext: String? = null,
        sequentialCoherence: Boolean = false,
    ): Flow<NovelTranslationStreamProgress> = flow {
        val chunkPlan = splitChunks(text.trim())
        val chunks = chunkPlan.chunks
        if (chunks.isEmpty()) {
            emit(
                NovelTranslationStreamProgress(
                    text = "",
                    completedChunks = 0,
                    totalChunks = 0,
                    isComplete = true,
                )
            )
            return@flow
        }

        val modelName = config.model.trim()
        val client = clientFor(config.provider)

        if (sequentialCoherence && chunks.size > 1) {
            // 单篇顺序连贯模式：按分片顺序依次执行，并将上一片译文尾部上下文传给下一片。
            val committedPrefix = StringBuilder()
            var previousTail: String? = null
            for (index in chunks.indices) {
                val draft = draftChunks[index]
                if (draft != null) {
                    progress?.onDraftHit(index)
                    if (committedPrefix.isNotEmpty()) committedPrefix.append('\n')
                    committedPrefix.append(draft)
                    previousTail = draft.takeLast(SEQUENTIAL_TAIL_CHARS)
                    emit(
                        NovelTranslationStreamProgress(
                            text = committedPrefix.toString(),
                            completedChunks = index + 1,
                            totalChunks = chunks.size,
                            isComplete = index + 1 == chunks.size,
                        )
                    )
                    continue
                }
                val chunkText = chunks[index]
                val chunkBuffer = StringBuilder()
                val needsSeparator = committedPrefix.isNotEmpty()
                var completedText: String? = null
                generateTextStream(
                    client = client,
                    chunkText = chunkText,
                    targetLanguageTag = targetLanguageTag,
                    initialPreviousTail = previousTail,
                    requestBuilder = { textPart, tail ->
                        buildRequest(
                            config = config,
                            model = modelName,
                            targetLanguageTag = targetLanguageTag,
                            chunk = textPart,
                            chunkIndex = index + 1,
                            totalChunks = chunks.size,
                            maxParagraphCount = chunkPlan.maxParagraphCount,
                            storyBibleContext = storyBibleContext,
                            previousTranslatedTail = tail,
                        )
                    },
                    maxConcurrentRequests = 1,
                    index = index,
                    onPermitAcquired = {},
                    onChunkCompleted = onChunkCompleted,
                    progress = progress,
                ).collect { event ->
                    when (event) {
                        is ChunkStreamEvent.Delta -> {
                            if (completedText == null && event.text.isNotEmpty()) {
                                chunkBuffer.append(event.text)
                                val combined = if (needsSeparator) {
                                    "$committedPrefix\n$chunkBuffer"
                                } else {
                                    chunkBuffer.toString()
                                }
                                emit(
                                    NovelTranslationStreamProgress(
                                        text = combined,
                                        completedChunks = index,
                                        totalChunks = chunks.size,
                                        isComplete = false,
                                    )
                                )
                            }
                        }

                        ChunkStreamEvent.Reset -> {
                            chunkBuffer.clear()
                            emit(
                                NovelTranslationStreamProgress(
                                    text = committedPrefix.toString(),
                                    completedChunks = index,
                                    totalChunks = chunks.size,
                                    isComplete = false,
                                )
                            )
                        }

                        is ChunkStreamEvent.Completed -> {
                            completedText = event.text
                            if (needsSeparator) committedPrefix.append('\n')
                            committedPrefix.append(event.text)
                            previousTail = event.text.takeLast(SEQUENTIAL_TAIL_CHARS)
                            emit(
                                NovelTranslationStreamProgress(
                                    text = committedPrefix.toString(),
                                    completedChunks = index + 1,
                                    totalChunks = chunks.size,
                                    isComplete = index + 1 == chunks.size,
                                )
                            )
                        }
                    }
                }
                check(completedText != null) { "AI stream ended before a completion event." }
            }
            return@flow
        }

        coroutineScope {
            fun chunkStream(index: Int, onPermitAcquired: () -> Unit = {}): Flow<ChunkStreamEvent> {
                val draft = draftChunks[index]
                if (draft != null) return flow {
                    progress?.onDraftHit(index)
                    emit(ChunkStreamEvent.Completed(draft))
                }
                val chunkText = chunks[index]
                return generateTextStream(
                    client = client,
                    chunkText = chunkText,
                    targetLanguageTag = targetLanguageTag,
                    initialPreviousTail = null,
                    requestBuilder = { textPart, tail ->
                        buildRequest(
                            config = config,
                            model = modelName,
                            targetLanguageTag = targetLanguageTag,
                            chunk = textPart,
                            chunkIndex = index + 1,
                            totalChunks = chunks.size,
                            maxParagraphCount = chunkPlan.maxParagraphCount,
                            storyBibleContext = storyBibleContext,
                            previousTranslatedTail = tail,
                        )
                    },
                    maxConcurrentRequests = config.maxConcurrentRequests,
                    index = index,
                    onPermitAcquired = onPermitAcquired,
                    onChunkCompleted = onChunkCompleted,
                    progress = progress,
                )
            }
            val remainingStreams = (1 until chunks.size).map { index ->
                launchBufferedChunkStream(chunkStream(index))
            }
            if (0 in draftChunks) remainingStreams.forEach { it.start() }
            combineTranslatedChunks(
                firstChunk = chunkStream(0) { remainingStreams.forEach { it.start() } },
                remainingChunks = remainingStreams,
                totalChunks = chunks.size,
            ).collect { emit(it) }
        }
    }

    /** 基于本话原文与译文，向 AI 提炼人名、专有名词与简短剧情尾段摘要，用于后续章节 Story Bible 注入。 */
    suspend fun extractStoryBible(
        sourceText: String,
        translatedText: String,
        existingTerms: List<StoryBibleTerm>,
        targetLanguageTag: String,
        config: AiTranslationConfig,
    ): ExtractedStoryBible {
        val sourceExcerpt = sourceText.trim().take(STORY_BIBLE_EXTRACT_SOURCE_CHARS)
        val request = AiTextRequest(
            provider = config.provider,
            endpoint = config.endpoint.trim(),
            apiKey = config.apiKey.trim(),
            model = config.model.trim(),
            messages = listOf(
                AiTextMessage(
                    role = AiMessageRole.USER,
                    content = buildStoryBibleExtractionPrompt(
                        sourceExcerpt = sourceExcerpt,
                        translatedExcerpt = translatedText.trim().takeLast(STORY_BIBLE_EXTRACT_TRANSLATED_CHARS),
                        existingTerms = existingTerms,
                        targetLanguage = toNovelTranslationDisplayLanguage(targetLanguageTag),
                    ),
                )
            ),
            responseApi = AiServicePresets.effectiveOpenAiResponsesApi(config),
            extraBody = config.extraBody,
            generationTimeoutMillis = config.generationTimeoutSeconds.toLong() * MILLIS_PER_SECOND,
        )
        val raw = translationLimiter.withPermit(config.maxConcurrentRequests) {
            var usageRecorded = false
            try {
                val response = clientFor(config.provider).generateText(request)
                validateNonStreamingResponse(
                    response = response,
                    sourceText = sourceExcerpt,
                    targetLanguageTag = targetLanguageTag,
                    checkSoftRefusal = false,
                    onRejected = {
                        usageRecorded = true
                        withContext(NonCancellable) {
                            usageRecorder?.recordCall(
                                provider = config.provider,
                                model = config.model,
                                success = false,
                                usage = response.usage,
                                sourceChars = sourceExcerpt.length.toLong(),
                                outputChars = response.text.length.toLong(),
                            )
                        }
                    },
                )
                usageRecorded = true
                withContext(NonCancellable) {
                    usageRecorder?.recordCall(
                        provider = config.provider,
                        model = config.model,
                        success = true,
                        usage = response.usage,
                        sourceChars = sourceExcerpt.length.toLong(),
                        outputChars = response.text.length.toLong(),
                    )
                }
                response.text
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                if (!usageRecorded) {
                    withContext(NonCancellable) {
                        usageRecorder?.recordCall(
                            provider = config.provider,
                            model = config.model,
                            success = false,
                            usage = null,
                            sourceChars = sourceExcerpt.length.toLong(),
                            outputChars = 0L,
                        )
                    }
                }
                throw error
            }
        }
        return parseExtractedStoryBible(raw)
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
                        targetLanguage = toNovelTranslationDisplayLanguage(targetLanguageTag),
                    ),
                )
            ),
            responseApi = AiServicePresets.effectiveOpenAiResponsesApi(config),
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
        storyBibleContext: String?,
        previousTranslatedTail: String?,
    ): AiTextRequest {
        val prompt = buildPrompt(
            chunk = chunk,
            targetLanguageTag = targetLanguageTag,
            chunkIndex = chunkIndex,
            totalChunks = totalChunks,
            maxParagraphCount = maxParagraphCount,
            storyBibleContext = storyBibleContext,
            previousTranslatedTail = previousTranslatedTail,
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
            responseApi = AiServicePresets.effectiveOpenAiResponsesApi(config),
            extraBody = config.extraBody,
            generationTimeoutMillis = config.generationTimeoutSeconds.toLong() * MILLIS_PER_SECOND,
        )
    }

    private fun generateTextStream(
        client: AiTextProviderClient,
        chunkText: String,
        targetLanguageTag: String,
        initialPreviousTail: String?,
        requestBuilder: (chunkText: String, previousTranslatedTail: String?) -> AiTextRequest,
        maxConcurrentRequests: Int,
        index: Int,
        onPermitAcquired: () -> Unit,
        onChunkCompleted: suspend (Int, String) -> Unit,
        progress: NovelTranslationProgressTracker?,
    ): Flow<ChunkStreamEvent> = flow {
        var permitNotified = false
        val notifyPermitOnce = {
            if (!permitNotified) {
                permitNotified = true
                onPermitAcquired()
            }
        }

        val finalText = try {
            var fullResult: String? = null
            streamSingleChunkRequest(
                client = client,
                request = requestBuilder(chunkText, initialPreviousTail),
                sourceChunkText = chunkText,
                targetLanguageTag = targetLanguageTag,
                maxConcurrentRequests = maxConcurrentRequests,
                index = index,
                onPermitAcquired = notifyPermitOnce,
                progress = progress,
                onRetryReset = {
                    progress?.onReset(index)
                    emit(ChunkStreamEvent.Reset)
                },
            ).collect { event ->
                when (event) {
                    is ChunkStreamEvent.Completed -> fullResult = event.text
                    is ChunkStreamEvent.Delta, ChunkStreamEvent.Reset -> emit(event)
                }
            }
            checkNotNull(fullResult) { "AI stream ended before a completion event." }
        } catch (truncated: AiOutputTruncatedException) {
            // 触发输出长度上限时自动按段落对半拆分并重试一次（单块最多拆一次）。
            val halves = splitChunkInHalf(chunkText) ?: throw truncated
            progress?.onReset(index)
            emit(ChunkStreamEvent.Reset)

            var firstResult: String? = null
            streamSingleChunkRequest(
                client = client,
                request = requestBuilder(halves.first, initialPreviousTail),
                sourceChunkText = halves.first,
                targetLanguageTag = targetLanguageTag,
                maxConcurrentRequests = maxConcurrentRequests,
                index = index,
                onPermitAcquired = notifyPermitOnce,
                progress = progress,
                onRetryReset = {
                    progress?.onReset(index)
                    emit(ChunkStreamEvent.Reset)
                },
            ).collect { event ->
                when (event) {
                    is ChunkStreamEvent.Completed -> firstResult = event.text
                    is ChunkStreamEvent.Delta, ChunkStreamEvent.Reset -> emit(event)
                }
            }
            val committedFirst = checkNotNull(firstResult) { "AI stream ended before a completion event." }
            if (halves.separator.isNotEmpty()) {
                progress?.onDelta(index, halves.separator.length)
                emit(ChunkStreamEvent.Delta(halves.separator))
            }

            val secondPrefix = committedFirst + halves.separator
            var secondResult: String? = null
            streamSingleChunkRequest(
                client = client,
                request = requestBuilder(halves.second, committedFirst.takeLast(SEQUENTIAL_TAIL_CHARS)),
                sourceChunkText = halves.second,
                targetLanguageTag = targetLanguageTag,
                maxConcurrentRequests = maxConcurrentRequests,
                index = index,
                onPermitAcquired = notifyPermitOnce,
                progress = progress,
                onRetryReset = {
                    // 后半段瞬时重试时保留前半段已译内容，避免界面闪烁回退到空白。
                    progress?.onReset(index)
                    progress?.onDelta(index, secondPrefix.length)
                    emit(ChunkStreamEvent.Reset)
                    if (secondPrefix.isNotEmpty()) {
                        emit(ChunkStreamEvent.Delta(secondPrefix))
                    }
                },
            ).collect { event ->
                when (event) {
                    is ChunkStreamEvent.Completed -> secondResult = event.text
                    is ChunkStreamEvent.Delta, ChunkStreamEvent.Reset -> emit(event)
                }
            }
            val committedSecond = checkNotNull(secondResult) { "AI stream ended before a completion event." }
            secondPrefix + committedSecond
        }

        onChunkCompleted(index, finalText)
        progress?.onCompleted(index)
        emit(ChunkStreamEvent.Completed(finalText))
    }

    private fun streamSingleChunkRequest(
        client: AiTextProviderClient,
        request: AiTextRequest,
        sourceChunkText: String,
        targetLanguageTag: String,
        maxConcurrentRequests: Int,
        index: Int,
        onPermitAcquired: () -> Unit,
        progress: NovelTranslationProgressTracker?,
        onRetryReset: suspend FlowCollector<ChunkStreamEvent>.() -> Unit,
    ): Flow<ChunkStreamEvent> = flow {
        val sourceChars = sourceChunkText.length.toLong()
        var completed = false
        flow {
            translationLimiter.withPermit(maxConcurrentRequests) {
                onPermitAcquired()
                var usageRecorded = false
                try {
                    client.generateTextStream(request).collect { event ->
                        when (event) {
                            is AiTextStreamEvent.Delta -> {
                                progress?.onDelta(index, event.text.length)
                                emit(ChunkStreamEvent.Delta(event.text))
                            }

                            AiTextStreamEvent.Reasoning -> progress?.onReasoning(index)
                            is AiTextStreamEvent.Completed -> {
                                check(!completed) { "AI emitted more than one completion event." }
                                val rejection = detectCompletionRejection(
                                    finishReason = event.finishReason,
                                    rawFinishReason = event.rawFinishReason,
                                    text = event.text,
                                    refusalText = event.refusalText,
                                    sourceText = sourceChunkText,
                                    targetLanguageTag = targetLanguageTag,
                                    checkSoftRefusal = true,
                                )
                                if (rejection != null) {
                                    usageRecorded = true
                                    withContext(NonCancellable) {
                                        usageRecorder?.recordCall(
                                            provider = request.provider,
                                            model = request.model,
                                            success = false,
                                            usage = event.usage,
                                            sourceChars = sourceChars,
                                            outputChars = event.text.length.toLong(),
                                        )
                                    }
                                    throw rejection
                                }
                                require(event.text.isNotBlank()) { "AI returned empty translation." }
                                completed = true
                                usageRecorded = true
                                withContext(NonCancellable) {
                                    usageRecorder?.recordCall(
                                        provider = request.provider,
                                        model = request.model,
                                        success = true,
                                        usage = event.usage,
                                        sourceChars = sourceChars,
                                        outputChars = event.text.length.toLong(),
                                    )
                                }
                                emit(ChunkStreamEvent.Completed(event.text))
                            }
                        }
                    }
                    check(completed) { "AI stream ended before a completion event." }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    if (!completed && !usageRecorded) {
                        withContext(NonCancellable) {
                            usageRecorder?.recordCall(
                                provider = request.provider,
                                model = request.model,
                                success = false,
                                usage = null,
                                sourceChars = sourceChars,
                                outputChars = 0L,
                            )
                        }
                    }
                    throw error
                }
            }
        }.retryWhen { error, attempt ->
            !completed && retryTranslation(error, attempt) {
                onRetryReset()
            }
        }.collect { emit(it) }
    }

    private suspend fun validateNonStreamingResponse(
        response: AiTextResponse,
        sourceText: String,
        targetLanguageTag: String,
        checkSoftRefusal: Boolean,
        onRejected: suspend () -> Unit,
    ) {
        val rejection = detectCompletionRejection(
            finishReason = response.finishReason,
            rawFinishReason = response.rawFinishReason,
            text = response.text,
            refusalText = response.refusalText,
            sourceText = sourceText,
            targetLanguageTag = targetLanguageTag,
            checkSoftRefusal = checkSoftRefusal,
        )
        if (rejection != null) {
            onRejected()
            throw rejection
        }
    }

    private fun detectCompletionRejection(
        finishReason: AiFinishReason,
        rawFinishReason: String?,
        text: String,
        refusalText: String?,
        sourceText: String,
        targetLanguageTag: String,
        checkSoftRefusal: Boolean,
    ): Throwable? {
        when (finishReason) {
            AiFinishReason.REFUSAL -> return AiContentFilteredException(
                rawReason = rawFinishReason,
                refusalText = refusalText ?: text.takeIf { it.isNotBlank() },
            )

            AiFinishReason.LENGTH -> return AiOutputTruncatedException(
                rawReason = rawFinishReason,
            )

            AiFinishReason.STOP, AiFinishReason.OTHER -> Unit
        }
        if (checkSoftRefusal && text.isNotBlank()) {
            val softRefusal = AiSoftRefusalDetector.detectSoftRefusal(
                sourceText = sourceText,
                translatedText = text,
                targetLanguageTag = targetLanguageTag,
            )
            if (softRefusal != null) {
                return AiContentFilteredException(
                    rawReason = softRefusal.reason,
                    refusalText = text,
                )
            }
        }
        return null
    }

    private fun buildPrompt(
        chunk: String,
        targetLanguageTag: String,
        chunkIndex: Int,
        totalChunks: Int,
        maxParagraphCount: Int,
        storyBibleContext: String?,
        previousTranslatedTail: String?,
    ): String {
        val contextSection = buildString {
            if (!storyBibleContext.isNullOrBlank()) {
                appendLine()
                appendLine(storyBibleContext)
            }
            if (!previousTranslatedTail.isNullOrBlank()) {
                appendLine()
                appendLine("上一分片译文结尾（仅供衔接语气与人称，请勿重复翻译）：")
                appendLine(previousTranslatedTail.trim())
            }
        }
        return """
            你是一名专业的文学翻译。请将以下小说正文翻译为 ${toNovelTranslationDisplayLanguage(targetLanguageTag)}。
            这是第 ${chunkIndex}/${totalChunks} 段内容。
            当前分片策略：每批最多 $maxParagraphCount 个段落。

            约束：
            1. 只返回翻译后的正文，不要添加任何解释、标题、注释或额外内容。
            2. 必须尽量保持原有段落与换行结构。
            3. 必须保留原文中的特殊标记、URL、数字和符号格式（例如 [newpage]、[chapter]、#、@、链接）。
            4. 人名和专有名词保持前后一致。
            5. 对对话、拟声词和语气词进行自然本地化，但不要改写剧情。
            6. 若因安全或内容政策无法翻译，请仅输出 $AI_REFUSAL_MARKER，不要输出任何解释或道歉。$contextSection

            原文：
            $chunk
        """.trimIndent()
    }

    private fun splitChunks(text: String): ChunkPlan {
        if (text.isEmpty()) return ChunkPlan(emptyList(), maxParagraphCount = 1)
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

    companion object {
        private const val MAX_CHARS_PER_CHUNK = 3000
        private const val MILLIS_PER_SECOND = 1_000L
    }
}

/**
 * 解析小说翻译使用的目标语言标签。
 *
 * Android 的界面语言由系统/AppCompat 的应用级语言管理，不依赖 `UserPreference.appLanguage` 生效，
 * 因此始终以当前界面 locale 为准，避免跨平台备份恢复或历史遗留的 `appLanguage` 覆盖当前语言。
 * iOS 与桌面端切换语言后 `LocalLocale` 可能要重启才刷新，因此优先使用显式保存的 [appLanguage]。
 */
fun resolveNovelTranslationTargetLanguage(
    appLanguage: String?,
    currentLocaleTag: String,
    useAppLanguageOverride: Boolean = !platform.isAndroid(),
): String {
    val preferred = if (useAppLanguageOverride) {
        appLanguage?.trim()?.takeIf { it.isNotBlank() }
    } else {
        null
    }
    return preferred ?: currentLocaleTag.trim().ifBlank { "en" }
}

/** 将 BCP 47 语言标签转换为写入翻译提示词的目标语言名称。 */
internal fun toNovelTranslationDisplayLanguage(languageTag: String): String {
    val normalized = languageTag.trim().replace('_', '-')
    val lower = normalized.lowercase()
    return when {
        lower == "zh" || lower == "zh-cn" || lower == "zh-sg" || lower.startsWith("zh-hans") -> "简体中文"
        lower == "zh-tw" || lower == "zh-hk" || lower == "zh-mo" || lower.startsWith("zh-hant") -> "繁体中文"
        lower == "en" || lower.startsWith("en-") -> "English"
        lower == "ja" || lower.startsWith("ja-") -> "日本語"
        lower == "ko" || lower.startsWith("ko-") -> "한국어"
        lower == "es" || lower.startsWith("es-") -> "Español"
        lower == "fr" || lower.startsWith("fr-") -> "Français"
        lower == "de" || lower.startsWith("de-") -> "Deutsch"
        lower == "pt" || lower.startsWith("pt-") -> "Português"
        lower == "ru" || lower.startsWith("ru-") -> "Русский"
        lower == "ar" || lower.startsWith("ar-") -> "العربية"
        lower == "hi" || lower.startsWith("hi-") -> "हिन्दी"
        lower == "tr" || lower.startsWith("tr-") -> "Türkçe"
        else -> normalized
    }
}

private suspend fun retryTranslation(
    error: Throwable,
    attempt: Long,
    onRetry: suspend () -> Unit = {},
): Boolean {
    if (error is CancellationException || attempt >= MAX_CHUNK_RETRIES || !error.isTransientQueueFailure()) {
        return false
    }
    onRetry()
    delay((1 shl attempt.toInt()).seconds)
    return true
}

@Single
fun provideNovelAiTranslationService(
    openAiTextClient: OpenAiTextClient,
    claudeTextClient: ClaudeTextClient,
    geminiTextClient: GeminiTextClient,
    translationLimiter: NovelTranslationLimiter,
    aiUsageRepository: AiUsageRepository,
): NovelAiTranslationService {
    return NovelAiTranslationService(
        openAiTextClient = openAiTextClient,
        claudeTextClient = claudeTextClient,
        geminiTextClient = geminiTextClient,
        translationLimiter = translationLimiter,
        usageRecorder = aiUsageRepository,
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
        6. 若因安全或内容政策无法翻译，请仅输出 $AI_REFUSAL_MARKER，不要输出任何解释或道歉。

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

private const val SEQUENTIAL_TAIL_CHARS = 240
private const val STORY_BIBLE_EXTRACT_SOURCE_CHARS = 4500
private const val STORY_BIBLE_EXTRACT_TRANSLATED_CHARS = 4500

private fun buildStoryBibleExtractionPrompt(
    sourceExcerpt: String,
    translatedExcerpt: String,
    existingTerms: List<StoryBibleTerm>,
    targetLanguage: String,
): String {
    val existingBlock = if (existingTerms.isEmpty()) {
        "无"
    } else {
        existingTerms.take(40).joinToString("\n") { "${it.source} => ${it.target}" }
    }
    return """
        请从以下轻小说章节的原文与 $targetLanguage 译文中，提炼需要跨话保持一致的专有名词（人名、称谓、地名、组织、技能/道具名），并写出不超过 120 字的章节末尾剧情摘要。
        只返回严格 JSON 对象，不要包含 Markdown 代码块或任何额外解释，结构如下：
        {"terms":[{"source":"原文词","target":"译文词","category":"人名/地名/设定"}],"summary":"简短尾段摘要"}

        已有术语表（若译法已一致无需重复改名）：
        $existingBlock

        原文节选：
        $sourceExcerpt

        译文节选：
        $translatedExcerpt
    """.trimIndent()
}

/** 宽容解析 AI 返回的术语表 JSON（兼容包裹在 Markdown 代码块中的情况），解析失败返回空结果不影响主流程。 */
internal fun parseExtractedStoryBible(raw: String): ExtractedStoryBible {
    val trimmed = raw.trim()
        .removePrefix("```json")
        .removePrefix("```")
        .removeSuffix("```")
        .trim()
    val start = trimmed.indexOf('{')
    val end = trimmed.lastIndexOf('}')
    if (start < 0 || end <= start) return ExtractedStoryBible(emptyList(), "")
    val obj = runCatching {
        Json.parseToJsonElement(trimmed.substring(start, end + 1)) as? JsonObject
    }.getOrNull() ?: return ExtractedStoryBible(emptyList(), "")

    val terms = (obj["terms"] as? JsonArray).orEmpty().mapNotNull { element ->
        val item = element as? JsonObject ?: return@mapNotNull null
        val source = (item["source"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val target = (item["target"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val category = (item["category"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        if (source.isNotEmpty() && target.isNotEmpty()) {
            StoryBibleTerm(source = source, target = target, category = category)
        } else {
            null
        }
    }
    val summary = (obj["summary"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
    return ExtractedStoryBible(terms = terms, summaryTail = summary)
}

private data class ChunkPlan(
    val chunks: List<String>,
    val maxParagraphCount: Int,
)

/** 输出触及上限时对单个分块按段落/句界对半拆分后的结果。 */
internal data class SplitChunkHalves(
    val first: String,
    val second: String,
    val separator: String,
)

private const val MIN_SPLITTABLE_SINGLE_LINE_CHARS = 40
private val SENTENCE_SPLIT_DELIMITERS = setOf('。', '！', '？', '」', '』', '.', '!', '?')

/**
 * 将触发长度上限的分块尽量在靠近中点的段落边界对半拆分；
 * 若单段无换行且长度足够，则退化到中点附近的句末标点或安全字符边界拆分。
 */
internal fun splitChunkInHalf(chunk: String): SplitChunkHalves? {
    if (chunk.length < 2) return null
    val midpoint = chunk.length / 2

    var bestNewline = -1
    var bestDistance = Int.MAX_VALUE
    for (i in chunk.indices) {
        if (chunk[i] == '\n') {
            val distance = kotlin.math.abs(i - midpoint)
            if (distance < bestDistance &&
                chunk.substring(0, i).isNotBlank() &&
                chunk.substring(i + 1).isNotBlank()
            ) {
                bestDistance = distance
                bestNewline = i
            }
        }
    }
    if (bestNewline > 0) {
        return SplitChunkHalves(
            first = chunk.substring(0, bestNewline),
            second = chunk.substring(bestNewline + 1),
            separator = "\n",
        )
    }

    if (chunk.length < MIN_SPLITTABLE_SINGLE_LINE_CHARS) return null

    val rangeStart = chunk.length / 4
    val rangeEnd = (chunk.length * 3) / 4
    var bestSentenceEnd = -1
    var bestSentenceDistance = Int.MAX_VALUE
    for (i in rangeStart until rangeEnd) {
        if (chunk[i] in SENTENCE_SPLIT_DELIMITERS) {
            val splitIndex = i + 1
            val distance = kotlin.math.abs(splitIndex - midpoint)
            if (distance < bestSentenceDistance &&
                chunk.substring(0, splitIndex).isNotBlank() &&
                chunk.substring(splitIndex).isNotBlank()
            ) {
                bestSentenceDistance = distance
                bestSentenceEnd = splitIndex
            }
        }
    }
    if (bestSentenceEnd > 0) {
        return SplitChunkHalves(
            first = chunk.substring(0, bestSentenceEnd),
            second = chunk.substring(bestSentenceEnd),
            separator = "",
        )
    }

    var safeMid = midpoint
    if (safeMid in 1 until chunk.length &&
        chunk[safeMid - 1].isHighSurrogate() &&
        chunk[safeMid].isLowSurrogate()
    ) {
        safeMid++
    }
    if (safeMid <= 0 || safeMid >= chunk.length) return null
    val first = chunk.substring(0, safeMid)
    val second = chunk.substring(safeMid)
    if (first.isBlank() || second.isBlank()) return null
    return SplitChunkHalves(first = first, second = second, separator = "")
}

internal sealed interface ChunkStreamEvent {
    data class Delta(val text: String) : ChunkStreamEvent
    data class Completed(val text: String) : ChunkStreamEvent
    data object Reset : ChunkStreamEvent
}

/**
 * 封装单个后续分片的后台流式任务与无界增量缓冲区。
 *
 * - 并发 = 1 时按队列顺序获取许可并实时流式吐出，不再出现第 1 片后干转 loading；
 * - 并发 > 1 时可提前并发预跑并缓冲增量，轮到该片展示时合并吐出已有缓冲并无缝续接实时流。
 */
internal class StreamingChunkHandle(
    private val events: ReceiveChannel<ChunkStreamEvent>,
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

    fun asFlow(): Flow<ChunkStreamEvent> = flow {
        val pendingDelta = StringBuilder()
        while (true) {
            val first = events.receiveCatching()
            if (first.isClosed) {
                first.exceptionOrNull()?.let { throw it }
                break
            }
            var boundary: ChunkStreamEvent? = null

            fun accept(event: ChunkStreamEvent) {
                when (event) {
                    is ChunkStreamEvent.Delta -> pendingDelta.append(event.text)
                    is ChunkStreamEvent.Completed, ChunkStreamEvent.Reset -> boundary = event
                }
            }

            accept(first.getOrThrow())
            // 合并缓冲区里已经到达的连续增量，避免后台预跑分片切换时逐 token 重复拼接整篇文本。
            while (boundary == null) {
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

            val event = boundary
            if (event != null) {
                pendingDelta.clear()
                emit(event)
            } else if (pendingDelta.isNotEmpty()) {
                emit(ChunkStreamEvent.Delta(pendingDelta.toString()))
                pendingDelta.clear()
            }
        }
        job.join()
    }
}

internal fun CoroutineScope.launchBufferedChunkStream(
    stream: Flow<ChunkStreamEvent>,
    start: CoroutineStart = CoroutineStart.LAZY,
): StreamingChunkHandle {
    val channel = Channel<ChunkStreamEvent>(Channel.UNLIMITED)
    val job = launch(start = start) {
        try {
            stream.collect { event ->
                channel.send(event)
            }
            channel.close()
        } catch (throwable: Throwable) {
            channel.close(throwable)
            throw throwable
        }
    }
    return StreamingChunkHandle(channel, job)
}

internal fun combineTranslatedChunks(
    firstChunk: Flow<ChunkStreamEvent>,
    remainingChunks: List<StreamingChunkHandle>,
    totalChunks: Int,
): Flow<NovelTranslationStreamProgress> = flow {
    val committedPrefix = StringBuilder()
    var completedChunks = 0

    suspend fun FlowCollector<NovelTranslationStreamProgress>.collectChunk(
        chunkEvents: Flow<ChunkStreamEvent>,
        chunkIndex: Int,
    ) {
        val chunkBuffer = StringBuilder()
        var chunkCompleted = false
        val needsSeparator = committedPrefix.isNotEmpty()

        chunkEvents.collect { event ->
            when (event) {
                is ChunkStreamEvent.Delta -> {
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

                ChunkStreamEvent.Reset -> {
                    chunkBuffer.clear()
                    emit(
                        NovelTranslationStreamProgress(
                            text = committedPrefix.toString(),
                            completedChunks = completedChunks,
                            totalChunks = totalChunks,
                            isComplete = false,
                        )
                    )
                }

                is ChunkStreamEvent.Completed -> {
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
