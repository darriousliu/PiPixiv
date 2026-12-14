package com.mrl.pixiv.common.repository.manga

import com.mrl.pixiv.common.ai.AI_REFUSAL_MARKER
import com.mrl.pixiv.common.ai.AiContentFilteredException
import com.mrl.pixiv.common.ai.AiFinishReason
import com.mrl.pixiv.common.ai.AiMessageRole
import com.mrl.pixiv.common.ai.AiOutputTruncatedException
import com.mrl.pixiv.common.ai.AiServicePresets
import com.mrl.pixiv.common.ai.AiSoftRefusalDetector
import com.mrl.pixiv.common.ai.AiTextMessage
import com.mrl.pixiv.common.ai.AiTextRequest
import com.mrl.pixiv.common.ai.provider.AiTextProviderClient
import com.mrl.pixiv.common.ai.provider.ClaudeTextClient
import com.mrl.pixiv.common.ai.provider.GeminiTextClient
import com.mrl.pixiv.common.ai.provider.OpenAiTextClient
import com.mrl.pixiv.common.data.manga.MangaDisplayHint
import com.mrl.pixiv.common.data.manga.MangaPageBlocksPayload
import com.mrl.pixiv.common.data.manga.MangaReadingDirection
import com.mrl.pixiv.common.data.setting.AiProvider
import com.mrl.pixiv.common.data.setting.AiTranslationConfig
import com.mrl.pixiv.common.repository.AiUsageRecorder
import com.mrl.pixiv.common.repository.AiUsageRepository
import com.mrl.pixiv.common.repository.NovelTranslationLimiter
import com.mrl.pixiv.common.repository.toNovelTranslationDisplayLanguage
import com.mrl.pixiv.common.util.DefaultPlatformImageCodec
import com.mrl.pixiv.common.util.PlatformImageCodec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import org.koin.core.annotation.Single

/** 模式 M2（本地 OCR + 在线纯文本批量翻译）产出。 */
data class MangaOnlineTextTranslationOutput(
    val payload: MangaPageBlocksPayload,
    val sourceImageWidth: Int,
    val sourceImageHeight: Int,
)

private val mangaBatchJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

/**
 * 阶段 3 模式 M2 漫画在线文本批量翻译服务（本地 OCR 检出坐标与原文 → 纯文本 JSON 数组发往自定义 AI 接口）。
 *
 * 优势：
 * - 不发送图片载荷，兼容所有纯文本大模型（DeepSeek、本机文本 Ollama 等）且 Token 费用大幅降低；
 * - 气泡坐标直接复用本地检测/OCR 框（含超长条图重叠切片合并后的精确整页 `0..1` 坐标），无定位漂移；
 * - 完整继承 `AiFinishReason` 硬拦截、`"refused": true` 与非 JSON 软拒答检测。
 */
class MangaOnlineTextTranslator internal constructor(
    private val clientFor: (AiProvider) -> AiTextProviderClient,
    private val imageCodec: PlatformImageCodec = DefaultPlatformImageCodec,
    private val translationLimiter: NovelTranslationLimiter = NovelTranslationLimiter(),
    private val usageRecorder: AiUsageRecorder? = null,
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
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
        imageCodec = DefaultPlatformImageCodec,
        translationLimiter = translationLimiter,
        usageRecorder = usageRecorder,
    )

    /** 对本地检测/OCR 得到的文本框列表执行纯文本 JSON 数组批量翻译并完成表面配色分析。 */
    suspend fun translateDetectedBlocks(
        imageBytes: ByteArray,
        detectedBlocks: List<LocalDetectedTextBlock>,
        isLongStrip: Boolean,
        targetLanguageTag: String,
        config: AiTranslationConfig,
        readingDirection: MangaReadingDirection,
        workContext: MangaPageWorkContext? = null,
        isSpread: Boolean = false,
    ): MangaOnlineTextTranslationOutput {
        val dims = withContext(computeDispatcher) {
            imageCodec.readDimensions(imageBytes)
        } ?: throw IllegalArgumentException("Unable to decode manga image dimensions.")

        if (detectedBlocks.isEmpty()) {
            return MangaOnlineTextTranslationOutput(
                payload = MangaPageBlocksPayload(
                    displayHint = MangaDisplayHint.OVERLAY,
                    isLongStrip = isLongStrip,
                    blocks = emptyList(),
                ),
                sourceImageWidth = dims.width,
                sourceImageHeight = dims.height,
            )
        }

        val prompt = buildMangaTextBatchPrompt(
            detectedBlocks = detectedBlocks,
            targetLanguage = toNovelTranslationDisplayLanguage(targetLanguageTag),
            workContext = workContext,
        )
        val request = AiTextRequest(
            provider = config.provider,
            endpoint = config.endpoint.trim(),
            apiKey = config.apiKey.trim(),
            model = config.model.trim(),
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

        var usageRecorded = false
        val response = try {
            val res = translationLimiter.withPermit(config.maxConcurrentRequests) {
                clientFor(config.provider).generateText(request)
            }
            val rejected = when (res.finishReason) {
                AiFinishReason.REFUSAL -> AiContentFilteredException(
                    rawReason = res.rawFinishReason,
                    refusalText = res.refusalText ?: res.text.takeIf { it.isNotBlank() },
                )

                AiFinishReason.LENGTH -> AiOutputTruncatedException(rawReason = res.rawFinishReason)
                AiFinishReason.STOP, AiFinishReason.OTHER -> null
            }
            if (rejected != null) {
                usageRecorded = true
                withContext(NonCancellable) {
                    usageRecorder?.recordCall(
                        provider = config.provider,
                        model = config.model.trim(),
                        success = false,
                        usage = res.usage,
                        sourceChars = detectedBlocks.sumOf { it.recognizedText.length.toLong() },
                        outputChars = res.text.length.toLong(),
                    )
                }
                throw rejected
            }
            res
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            if (!usageRecorded) {
                withContext(NonCancellable) {
                    usageRecorder?.recordCall(
                        provider = config.provider,
                        model = config.model.trim(),
                        success = false,
                        usage = null,
                        sourceChars = 0L,
                        outputChars = 0L,
                    )
                }
            }
            throw error
        }

        val translatedById = try {
            parseMangaBatchTranslationResponse(
                rawText = response.text,
                expectedCount = detectedBlocks.size,
                sourceTexts = detectedBlocks.map { it.recognizedText },
            )
        } catch (error: Exception) {
            withContext(NonCancellable) {
                usageRecorder?.recordCall(
                    provider = config.provider,
                    model = config.model.trim(),
                    success = false,
                    usage = response.usage,
                    sourceChars = detectedBlocks.sumOf { it.recognizedText.length.toLong() },
                    outputChars = response.text.length.toLong(),
                )
            }
            throw error
        }

        val rawBlocks = detectedBlocks.mapIndexed { index, detected ->
            RawMangaBlock(
                sourceText = detected.recognizedText,
                translatedText = translatedById.getValue(index + 1),
                rect = detected.rect,
            )
        }

        withContext(NonCancellable) {
            usageRecorder?.recordCall(
                provider = config.provider,
                model = config.model.trim(),
                success = true,
                usage = response.usage,
                sourceChars = rawBlocks.sumOf { it.sourceText.length.toLong() },
                outputChars = rawBlocks.sumOf { it.translatedText.length.toLong() },
            )
        }

        val sampledRgba = if (rawBlocks.isNotEmpty() && !isLongStrip) {
            withContext(computeDispatcher) {
                imageCodec.decodeDownsampledRgba(
                    imageBytes = imageBytes,
                    maxLongSide = PlatformImageCodec.DEFAULT_SURFACE_SAMPLE_MAX_LONG_SIDE,
                )
            }
        } else {
            null
        }

        val payload = ComicBubbleSurfaceAnalyzer.analyzePage(
            rawBlocks = rawBlocks,
            sampledImage = sampledRgba,
            readingDirection = readingDirection,
            groundingReliable = true,
            isLongStrip = isLongStrip,
            allowLongStripOverlay = true,
            isSpread = isSpread,
        )

        return MangaOnlineTextTranslationOutput(
            payload = payload,
            sourceImageWidth = dims.width,
            sourceImageHeight = dims.height,
        )
    }

    private companion object {
        const val MILLIS_PER_SECOND = 1_000L
    }
}

@Single
fun provideMangaOnlineTextTranslator(
    openAiTextClient: OpenAiTextClient,
    claudeTextClient: ClaudeTextClient,
    geminiTextClient: GeminiTextClient,
    translationLimiter: NovelTranslationLimiter,
    aiUsageRepository: AiUsageRepository,
): MangaOnlineTextTranslator = MangaOnlineTextTranslator(
    openAiTextClient = openAiTextClient,
    claudeTextClient = claudeTextClient,
    geminiTextClient = geminiTextClient,
    translationLimiter = translationLimiter,
    usageRecorder = aiUsageRepository,
)

/** 构造模式 M2 纯文本批量漫画翻译提示词（JSON 数组输入输出 + 软拒答协议）。 */
internal fun buildMangaTextBatchPrompt(
    detectedBlocks: List<LocalDetectedTextBlock>,
    targetLanguage: String,
    workContext: MangaPageWorkContext?,
): String {
    val inputArray = buildJsonArray {
        detectedBlocks.forEachIndexed { idx, block ->
            add(
                buildJsonObject {
                    put("id", idx + 1)
                    put("text", block.recognizedText)
                }
            )
        }
    }
    val contextBlock = buildString {
        if (workContext != null) {
            val title = workContext.title.trim()
            val tags = workContext.tags.map { it.trim() }.filter { it.isNotEmpty() }.take(8)
            if (title.isNotEmpty() || tags.isNotEmpty()) {
                appendLine()
                appendLine("Artwork context (for consistent names and tone):")
                if (title.isNotEmpty()) appendLine("- Title: $title")
                if (tags.isNotEmpty()) appendLine("- Tags: ${tags.joinToString(", ")}")
            }
        }
    }
    return """
        You are an expert manga translator. Translate the following comic OCR text blocks into natural, concise $targetLanguage suitable for speech bubbles.
        Keep each item's "id" unchanged and maintain conversational continuity across consecutive bubbles.
        Fix minor OCR typos silently when obvious from context.
        If you cannot translate due to safety or content policy, return ONLY {"refused":true,"blocks":[]} with no apology.
        Return ONLY a strict JSON object with no Markdown fences or extra text:
        {"refused":false,"blocks":[{"id":1,"translation":"translated text"}]}$contextBlock

        Input OCR blocks (in reading order):
        $inputArray
    """.trimIndent()
}

/** 解析模式 M2 纯文本批量翻译 JSON，返回 `id -> translation` 映射并检测软拒答。 */
internal fun parseMangaBatchTranslationResponse(
    rawText: String,
    expectedCount: Int,
    sourceTexts: List<String> = emptyList(),
): Map<Int, String> {
    val trimmed = rawText.trim()
    if (trimmed.isEmpty()) {
        throw IllegalArgumentException("AI returned empty manga text-batch translation response.")
    }
    val cleaned = stripMangaJsonCodeFences(trimmed)
    val root = runCatching { mangaBatchJson.parseToJsonElement(cleaned) }
        .getOrNull()
        ?.takeIf { it is JsonObject || it is JsonArray }
        ?: extractFirstMangaJsonContainer(cleaned)

    if (root == null) {
        if (AiSoftRefusalDetector.isRefusalText(trimmed)) {
            throw AiContentFilteredException(
                rawReason = "m2_soft_refusal_text",
                refusalText = trimmed,
            )
        }
        throw IllegalArgumentException("AI manga text-batch response is not valid JSON.")
    }

    val array: JsonArray = when (root) {
        is JsonObject -> {
            if ((root["refused"] as? JsonPrimitive)?.booleanOrNull == true) {
                throw AiContentFilteredException(
                    rawReason = "m2_json_refused",
                    refusalText = (root["reason"] as? JsonPrimitive)?.contentOrNull,
                )
            }
            (root["blocks"] as? JsonArray)
                ?: (root["items"] as? JsonArray)
                ?: (root["translations"] as? JsonArray)
                ?: throw IllegalArgumentException("AI manga text-batch JSON is missing 'blocks' array.")
        }

        is JsonArray -> root
        else -> throw IllegalArgumentException("Unexpected AI manga text-batch JSON root.")
    }

    // 编号必须与本页识别出的文本框一一对应。不能用响应顺序猜测缺失的编号。
    val result = LinkedHashMap<Int, String>(array.size)
    for (element in array) {
        val obj = element as? JsonObject ?: throw IllegalArgumentException("Invalid manga text block.")
        val id = (obj["id"] as? JsonPrimitive)?.intOrNull
        require(id != null && id in 1..expectedCount && id !in result) { "Invalid or duplicate manga block ID." }
        val translation = (obj["translation"] ?: obj["translated"] ?: obj["text"]) as? JsonPrimitive
        require(translation != null && translation.isString && translation.content.isNotBlank()) {
            "Missing manga block translation."
        }
        val text = translation.content.trim()
        val sourceText = sourceTexts.getOrNull(id - 1).orEmpty()
        // 合法结构化译文优先放行，仅拦截协议约定的显式拒答标记，避免误杀拒绝类角色对白。
        if (!sourceText.contains(AI_REFUSAL_MARKER, ignoreCase = true) &&
            AiSoftRefusalDetector.isProtocolRefusalMarker(text)
        ) {
            throw AiContentFilteredException(rawReason = "m2_soft_refusal_marker", refusalText = text)
        }
        result[id] = text
    }
    require(result.size == expectedCount) { "Incomplete manga text translation." }
    return result
}

internal fun stripMangaJsonCodeFences(raw: String): String {
    val trimmed = raw.trim()
    if (!trimmed.startsWith("```")) return trimmed
    val firstNewline = trimmed.indexOf('\n')
    val withoutOpen = if (firstNewline >= 0) trimmed.substring(firstNewline + 1) else trimmed.removePrefix("```")
    return withoutOpen.removeSuffix("```").trim()
}

internal fun extractFirstMangaJsonContainer(text: String): kotlinx.serialization.json.JsonElement? {
    val objStart = text.indexOf('{')
    val objEnd = text.lastIndexOf('}')
    if (objStart >= 0 && objEnd > objStart) {
        runCatching { mangaBatchJson.parseToJsonElement(text.substring(objStart, objEnd + 1)) }
            .getOrNull()
            ?.let { return it }
    }
    val arrStart = text.indexOf('[')
    val arrEnd = text.lastIndexOf(']')
    if (arrStart >= 0 && arrEnd > arrStart) {
        runCatching { mangaBatchJson.parseToJsonElement(text.substring(arrStart, arrEnd + 1)) }
            .getOrNull()
            ?.let { return it }
    }
    return null
}
