package com.mrl.pixiv.common.repository.manga

import com.mrl.pixiv.common.ai.AI_REFUSAL_MARKER
import com.mrl.pixiv.common.ai.AiContentFilteredException
import com.mrl.pixiv.common.ai.AiFinishReason
import com.mrl.pixiv.common.ai.AiImageInput
import com.mrl.pixiv.common.ai.AiMessageRole
import com.mrl.pixiv.common.ai.AiOutputTruncatedException
import com.mrl.pixiv.common.ai.AiServicePresets
import com.mrl.pixiv.common.ai.AiSoftRefusalDetector
import com.mrl.pixiv.common.ai.AiTextMessage
import com.mrl.pixiv.common.ai.AiTextRequest
import com.mrl.pixiv.common.ai.AiVisionBoxConvention
import com.mrl.pixiv.common.ai.AiVisionProbe
import com.mrl.pixiv.common.ai.AiVisionProfile
import com.mrl.pixiv.common.ai.provider.AiTextProviderClient
import com.mrl.pixiv.common.ai.provider.ClaudeTextClient
import com.mrl.pixiv.common.ai.provider.GeminiTextClient
import com.mrl.pixiv.common.ai.provider.OpenAiTextClient
import com.mrl.pixiv.common.data.manga.MangaNormalizedRect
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
import com.mrl.pixiv.common.util.SomAnnotationBox
import com.mrl.pixiv.common.util.currentTimeMillis
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import org.koin.core.annotation.Single
import kotlin.io.encoding.Base64

/** 当前选定的自定义 AI 模型或端点不支持多模态图片输入。 */
class MangaVisionUnsupportedException(
    message: String = "Current AI model does not support image input.",
) : IllegalStateException(message)

/**
 * 检测到超长条漫（高宽比超过阈值），阶段 1 在线 VLM 默认不自动切片以避免放大费用，
 * 抛出该异常交由界面向用户提示并决定是否改用单次请求的阅读顺序列表模式。
 */
class MangaLongStripDetectedException(
    val imageWidth: Int,
    val imageHeight: Int,
    val aspectRatio: Float,
) : IllegalStateException("Long strip comic detected (${imageWidth}x${imageHeight}, ratio=$aspectRatio).")

/** 漫画页面上下文（用于辅助 VLM 更准确地统一角色名与专有名词译法）。 */
data class MangaPageWorkContext(
    val illustId: Long,
    val title: String = "",
    val tags: List<String> = emptyList(),
)

/** 在线 VLM 单页翻译产出。 */
data class MangaVlmTranslationOutput(
    val payload: MangaPageBlocksPayload,
    val sourceImageWidth: Int,
    val sourceImageHeight: Int,
    val visionProfile: AiVisionProfile,
)

private val mangaVlmJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

/**
 * 阶段 1 在线 VLM 漫画单页翻译服务。
 *
 * 1. 先检查高宽比，对 `height / width > 3.0` 的超长条图默认阻断自动切片，支持用户确认后走单次请求列表面板；
 * 2. 按 `(provider, endpoint, model)` 缓存 1200×800 探针校准结果，测定视觉支持与归一化坐标可靠度；
 * 3. 依据供应商约定坐标（Gemini `YX_1000` / OpenAI & Claude `XY_1000`）请求严格 JSON，识别 `"refused": true` 与软/硬拒答；
 * 4. 交由 [ComicBubbleSurfaceAnalyzer] 完成坐标自检、640px 表面颜色采样与阅读顺序排序。
 */
class MangaVlmTranslationService internal constructor(
    private val clientFor: (AiProvider) -> AiTextProviderClient,
    private val imageCodec: PlatformImageCodec = DefaultPlatformImageCodec,
    private val visionProfileStore: MangaVisionProfileStore,
    private val translationLimiter: NovelTranslationLimiter = NovelTranslationLimiter(),
    private val usageRecorder: AiUsageRecorder? = null,
    private val nowProvider: () -> Long = { currentTimeMillis() },
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val probeMutex = Mutex()
    private val probeLocks = mutableMapOf<String, Mutex>()

    constructor(
        openAiTextClient: OpenAiTextClient,
        claudeTextClient: ClaudeTextClient,
        geminiTextClient: GeminiTextClient,
        visionProfileStore: MangaVisionProfileStore,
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
        visionProfileStore = visionProfileStore,
        translationLimiter = translationLimiter,
        usageRecorder = usageRecorder,
    )

    /** 校验或获取指定模型配置缓存的多模态与坐标定位探针画像。 */
    suspend fun ensureVisionProfile(
        config: AiTranslationConfig,
        beforeRemoteRequest: (() -> Unit)? = null,
    ): AiVisionProfile {
        val key = buildMangaVisionProfileKey(config.provider, config.endpoint, config.model)
        visionProfileStore.get(key)?.let { return it }

        val keyMutex = probeMutex.withLock {
            probeLocks.getOrPut(key) { Mutex() }
        }
        return keyMutex.withLock {
            visionProfileStore.get(key)?.let { return@withLock it }
            val probeBase64 = withContext(computeDispatcher) {
                Base64.encode(imageCodec.createProbeImageJpeg())
            }
            val request = AiVisionProbe.buildProbeRequest(
                provider = config.provider,
                endpoint = config.endpoint.trim(),
                apiKey = config.apiKey.trim(),
                model = config.model.trim(),
                probeImageBase64 = probeBase64,
                responseApi = AiServicePresets.effectiveOpenAiResponsesApi(config),
                extraBody = config.extraBody,
                generationTimeoutMillis = minOf(
                    config.generationTimeoutSeconds.toLong() * MILLIS_PER_SECOND,
                    PROBE_TIMEOUT_MILLIS,
                ),
            )
            var usageRecorded = false
            val profile = try {
                val response = translationLimiter.withPermit(config.maxConcurrentRequests) {
                    beforeRemoteRequest?.invoke()
                    clientFor(config.provider).generateText(request)
                }
                val probeFailure = when (response.finishReason) {
                    AiFinishReason.REFUSAL -> AiContentFilteredException(
                        rawReason = response.rawFinishReason,
                        refusalText = response.refusalText ?: response.text.takeIf { it.isNotBlank() },
                    )

                    // 探测输出因 token 上限被截断时属于可重试异常，禁止写入不支持视觉的否定缓存。
                    AiFinishReason.LENGTH -> AiOutputTruncatedException(rawReason = response.rawFinishReason)
                    AiFinishReason.STOP, AiFinishReason.OTHER -> null
                }
                usageRecorded = true
                withContext(NonCancellable) {
                    usageRecorder?.recordCall(
                        provider = config.provider,
                        model = config.model.trim(),
                        success = probeFailure == null,
                        usage = response.usage,
                        sourceChars = 0L,
                        outputChars = response.text.length.toLong(),
                    )
                }
                if (probeFailure != null) {
                    throw probeFailure
                }
                AiVisionProbe.evaluateResponse(
                    provider = config.provider,
                    responseText = response.text,
                    probedAtMillis = nowProvider(),
                )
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
                if (AiVisionProbe.isUnsupportedVisionError(error)) {
                    val unsupported = AiVisionProfile(
                        supported = false,
                        obeysNormalizedFormat = false,
                        groundingReliable = false,
                        boxConvention = AiVisionProbe.defaultConvention(config.provider),
                        measuredIou = 0f,
                        probedAtMillis = nowProvider(),
                    )
                    visionProfileStore.put(key, unsupported)
                    return@withLock unsupported
                }
                throw error
            }
            visionProfileStore.put(key, profile)
            profile
        }
    }

    /**
     * 使用在线 VLM 翻译单页漫画并返回带配色与排序的结构化译文。
     *
     * @param anchorBoxes 可选本地检出的 Set-of-Mark（SoM）编号锚框；非空时会在发往 VLM 的图片上绘制编号红框，
     *   VLM 仅需按框编号返回译文而无需预测坐标，即使模型定位探针未达标也能获得精准叠加层。
     */
    suspend fun translatePage(
        imageBytes: ByteArray,
        targetLanguageTag: String,
        config: AiTranslationConfig,
        readingDirection: MangaReadingDirection,
        workContext: MangaPageWorkContext? = null,
        allowLongStripListOnly: Boolean = false,
        anchorBoxes: List<SomAnnotationBox> = emptyList(),
        beforeRemoteRequest: (() -> Unit)? = null,
    ): MangaVlmTranslationOutput {
        val originalDimensions = withContext(computeDispatcher) {
            imageCodec.readDimensions(imageBytes)
        } ?: throw IllegalArgumentException("Unable to decode manga image dimensions.")

        val isLongStrip = originalDimensions.heightToWidthRatio > LONG_STRIP_ASPECT_THRESHOLD
        if (isLongStrip && !allowLongStripListOnly) {
            throw MangaLongStripDetectedException(
                imageWidth = originalDimensions.width,
                imageHeight = originalDimensions.height,
                aspectRatio = originalDimensions.heightToWidthRatio,
            )
        }

        val profile = ensureVisionProfile(
            config = config,
            beforeRemoteRequest = beforeRemoteRequest,
        )
        if (!profile.supported) {
            throw MangaVisionUnsupportedException()
        }

        val useSomAnchors = !isLongStrip && anchorBoxes.isNotEmpty()
        val encoded = withContext(computeDispatcher) {
            imageCodec.prepareForVlm(
                imageBytes = imageBytes,
                maxLongSide = PlatformImageCodec.DEFAULT_VLM_MAX_LONG_SIDE,
                jpegQuality = PlatformImageCodec.DEFAULT_VLM_JPEG_QUALITY,
                somBoxes = if (useSomAnchors) anchorBoxes else emptyList(),
            )
        }

        val requestBoxes = !isLongStrip && (useSomAnchors || profile.groundingReliable)
        val prompt = if (useSomAnchors) {
            buildMangaSomVlmPrompt(
                targetLanguage = toNovelTranslationDisplayLanguage(targetLanguageTag),
                anchorIds = anchorBoxes.map { it.id },
                readingDirection = readingDirection,
                workContext = workContext,
            )
        } else {
            buildMangaVlmPrompt(
                targetLanguage = toNovelTranslationDisplayLanguage(targetLanguageTag),
                convention = profile.boxConvention,
                readingDirection = readingDirection,
                includeBoxes = requestBoxes,
                workContext = workContext,
            )
        }
        val request = AiTextRequest(
            provider = config.provider,
            endpoint = config.endpoint.trim(),
            apiKey = config.apiKey.trim(),
            model = config.model.trim(),
            messages = listOf(
                AiTextMessage(
                    role = AiMessageRole.USER,
                    content = prompt,
                    images = listOf(
                        AiImageInput(
                            base64Data = encoded.base64,
                            mimeType = "image/jpeg",
                            detail = "high",
                        )
                    ),
                )
            ),
            responseApi = AiServicePresets.effectiveOpenAiResponsesApi(config),
            extraBody = config.extraBody,
            generationTimeoutMillis = config.generationTimeoutSeconds.toLong() * MILLIS_PER_SECOND,
        )

        var usageRecorded = false
        val response = try {
            val res = translationLimiter.withPermit(config.maxConcurrentRequests) {
                beforeRemoteRequest?.invoke()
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
                        sourceChars = 0L,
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

        val parsed = try {
            if (useSomAnchors) {
                parseMangaSomVlmResponse(
                    rawText = response.text,
                    anchorBoxes = anchorBoxes,
                )
            } else {
                parseMangaVlmResponse(
                    rawText = response.text,
                    convention = profile.boxConvention,
                )
            }
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            withContext(NonCancellable) {
                usageRecorder?.recordCall(
                    provider = config.provider,
                    model = config.model.trim(),
                    success = false,
                    usage = response.usage,
                    sourceChars = 0L,
                    outputChars = response.text.length.toLong(),
                )
            }
            throw error
        }

        withContext(NonCancellable) {
            usageRecorder?.recordCall(
                provider = config.provider,
                model = config.model.trim(),
                success = true,
                usage = response.usage,
                sourceChars = parsed.sumOf { it.sourceText.length.toLong() },
                outputChars = parsed.sumOf { it.translatedText.length.toLong() },
            )
        }

        val sampledRgba = if (requestBoxes && parsed.isNotEmpty()) {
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
            rawBlocks = parsed,
            sampledImage = sampledRgba,
            readingDirection = readingDirection,
            groundingReliable = requestBoxes,
            isLongStrip = isLongStrip,
        )

        return MangaVlmTranslationOutput(
            payload = payload,
            sourceImageWidth = encoded.encodedWidth,
            sourceImageHeight = encoded.encodedHeight,
            visionProfile = profile,
        )
    }

    companion object {
        const val LONG_STRIP_ASPECT_THRESHOLD = 3.0f
        private const val MILLIS_PER_SECOND = 1_000L
        private const val PROBE_TIMEOUT_MILLIS = 30_000L
    }
}

@Single
fun provideMangaVlmTranslationService(
    openAiTextClient: OpenAiTextClient,
    claudeTextClient: ClaudeTextClient,
    geminiTextClient: GeminiTextClient,
    visionProfileStore: MangaVisionProfileStore,
    translationLimiter: NovelTranslationLimiter,
    aiUsageRepository: AiUsageRepository,
): MangaVlmTranslationService = MangaVlmTranslationService(
    openAiTextClient = openAiTextClient,
    claudeTextClient = claudeTextClient,
    geminiTextClient = geminiTextClient,
    visionProfileStore = visionProfileStore,
    translationLimiter = translationLimiter,
    usageRecorder = aiUsageRepository,
)

/** 构造漫画单页 VLM 翻译提示词，按供应商显式规定坐标格式与软拒答协议。 */
internal fun buildMangaVlmPrompt(
    targetLanguage: String,
    convention: AiVisionBoxConvention,
    readingDirection: MangaReadingDirection,
    includeBoxes: Boolean,
    workContext: MangaPageWorkContext?,
): String {
    val directionHint = when (readingDirection) {
        MangaReadingDirection.RTL -> "right-to-left, top-to-bottom (Japanese manga reading order)"
        MangaReadingDirection.LTR -> "left-to-right, top-to-bottom"
    }
    val contextBlock = buildString {
        if (workContext != null) {
            val title = workContext.title.trim()
            val tags = workContext.tags.map { it.trim() }.filter { it.isNotEmpty() }.take(8)
            if (title.isNotEmpty() || tags.isNotEmpty()) {
                appendLine()
                appendLine("Artwork context (for accurate character names and tone):")
                if (title.isNotEmpty()) appendLine("- Title: $title")
                if (tags.isNotEmpty()) appendLine("- Tags: ${tags.joinToString(", ")}")
            }
        }
    }
    val schemaBlock = if (!includeBoxes) {
        """
        Return ONLY a strict JSON object with no Markdown fences or extra text:
        {"refused":false,"blocks":[{"source":"original text","translation":"translated text"}]}
        """.trimIndent()
    } else when (convention) {
        AiVisionBoxConvention.YX_1000 -> """
        Return ONLY a strict JSON object with no Markdown fences or extra text:
        {"refused":false,"blocks":[{"source":"original text","translation":"translated text","box_2d":[ymin,xmin,ymax,xmax]}]}
        Each box_2d MUST be 4 integers normalized to 0..1000 ([0,0] top-left, [1000,1000] bottom-right) tightly covering the speech bubble or text region.
        """.trimIndent()

        AiVisionBoxConvention.XY_1000 -> """
        Return ONLY a strict JSON object with no Markdown fences or extra text:
        {"refused":false,"blocks":[{"source":"original text","translation":"translated text","box":[x1,y1,x2,y2]}]}
        Each box MUST be 4 integers normalized to 0..1000 ([0,0] top-left, [1000,1000] bottom-right) tightly covering the speech bubble or text region.
        """.trimIndent()
    }

    return """
        You are an expert manga translator. Detect and translate all readable dialogue, narration, and meaningful captions in this comic page into $targetLanguage.
        Order the blocks in natural $directionHint.
        Merge multiple lines inside the same speech bubble or text box into ONE block instead of splitting line by line.
        Ignore tiny artist watermarks, page numbers, and pure decorative strokes.
        If there is no readable text in the image, return {"refused":false,"blocks":[]}.
        If you cannot translate this image due to safety or content policy, return ONLY {"refused":true,"blocks":[]} with no apology or explanation.
        $schemaBlock$contextBlock
    """.trimIndent()
}

/**
 * 解析 VLM 漫画翻译 JSON 响应，并检测 `"refused": true` 或非 JSON 婉拒话术。
 */
internal fun parseMangaVlmResponse(
    rawText: String,
    convention: AiVisionBoxConvention,
): List<RawMangaBlock> {
    val trimmed = rawText.trim()
    if (trimmed.isEmpty()) {
        throw IllegalArgumentException("AI returned empty manga translation response.")
    }

    val cleaned = stripCodeFences(trimmed)
    val jsonRoot = runCatching { mangaVlmJson.parseToJsonElement(cleaned) }
        .getOrNull()
        ?.takeIf { it is JsonObject || it is JsonArray }
        ?: extractFirstJsonContainer(cleaned)

    if (jsonRoot == null) {
        if (AiSoftRefusalDetector.isRefusalText(trimmed)) {
            throw AiContentFilteredException(
                rawReason = "vlm_soft_refusal_text",
                refusalText = trimmed,
            )
        }
        throw IllegalArgumentException("AI manga translation response is not valid JSON.")
    }

    val blocksArray: JsonArray = when (jsonRoot) {
        is JsonObject -> {
            val refused = (jsonRoot["refused"] as? JsonPrimitive)?.booleanOrNull == true
            if (refused) {
                throw AiContentFilteredException(
                    rawReason = "vlm_json_refused",
                    refusalText = (jsonRoot["reason"] as? JsonPrimitive)?.contentOrNull,
                )
            }
            (jsonRoot["blocks"] as? JsonArray)
                ?: (jsonRoot["items"] as? JsonArray)
                ?: (jsonRoot["bubbles"] as? JsonArray)
                ?: throw IllegalArgumentException("AI manga translation JSON is missing 'blocks' array.")
        }

        is JsonArray -> jsonRoot
        else -> throw IllegalArgumentException("Unexpected AI manga translation JSON root.")
    }

    val preferredKey = if (convention == AiVisionBoxConvention.YX_1000) "box_2d" else "box"
    val fallbackKey = if (convention == AiVisionBoxConvention.YX_1000) "box" else "box_2d"

    // 显式返回空数组表示无文字页面；存在畸形条目或空白译文时必须报错，避免写入残缺或误空缓存。
    val result = blocksArray.map { element ->
        val obj = element as? JsonObject
            ?: throw IllegalArgumentException("AI manga translation block must be a JSON object.")
        val source = (obj["source"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: (obj["original"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: (obj["text"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: ""
        val translation = (obj["translation"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: (obj["translated"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: ""
        require(translation.isNotBlank()) {
            "AI manga translation block is missing a non-blank translation."
        }

        val coordsArray = (obj[preferredKey] as? JsonArray) ?: (obj[fallbackKey] as? JsonArray)
        val rect = coordsArray?.let { arr ->
            val numbers = arr.mapNotNull { (it as? JsonPrimitive)?.doubleOrNull }
            val boxConvention = if (obj[preferredKey] is JsonArray) {
                convention
            } else if (fallbackKey == "box_2d") {
                AiVisionBoxConvention.YX_1000
            } else {
                AiVisionBoxConvention.XY_1000
            }
            AiVisionProbe.parseNormalized1000Rect(numbers, boxConvention)?.let { r ->
                MangaNormalizedRect(r.left, r.top, r.right, r.bottom)
            }
        }
        RawMangaBlock(
            sourceText = source.trim(),
            translatedText = translation.trim(),
            rect = rect,
        )
    }

    // 合法结构化译文优先放行，仅拦截显式拒答协议标记，避免误杀拒绝类漫画对白。
    val single = result.singleOrNull()
    if (single != null &&
        !single.sourceText.contains(AI_REFUSAL_MARKER, ignoreCase = true) &&
        AiSoftRefusalDetector.isProtocolRefusalMarker(single.translatedText)
    ) {
        throw AiContentFilteredException(
            rawReason = "vlm_soft_refusal_marker",
            refusalText = single.translatedText,
        )
    }

    return result
}

/** 构造 Set-of-Mark（SoM）编号锚框增强 VLM 提示词：仅要求按编号返回译文，坐标完全锁定本地锚框。 */
internal fun buildMangaSomVlmPrompt(
    targetLanguage: String,
    anchorIds: List<Int>,
    readingDirection: MangaReadingDirection,
    workContext: MangaPageWorkContext?,
): String {
    val directionHint = when (readingDirection) {
        MangaReadingDirection.RTL -> "right-to-left, top-to-bottom (Japanese manga reading order)"
        MangaReadingDirection.LTR -> "left-to-right, top-to-bottom"
    }
    val contextBlock = buildString {
        if (workContext != null) {
            val title = workContext.title.trim()
            val tags = workContext.tags.map { it.trim() }.filter { it.isNotEmpty() }.take(8)
            if (title.isNotEmpty() || tags.isNotEmpty()) {
                appendLine()
                appendLine("Artwork context (for accurate character names and tone):")
                if (title.isNotEmpty()) appendLine("- Title: $title")
                if (tags.isNotEmpty()) appendLine("- Tags: ${tags.joinToString(", ")}")
            }
        }
    }
    return """
        You are an expert manga translator. Red numbered anchor boxes (${anchorIds.joinToString(", ")}) have been drawn on this comic page marking detected text regions.
        Translate the dialogue or text inside each numbered box into natural $targetLanguage, considering full visual context and $directionHint continuity.
        Skip boxes that only contain non-text artwork, watermarks, or empty noise.
        If you cannot translate this image due to safety or content policy, return ONLY {"refused":true,"blocks":[]} with no apology or explanation.
        Return ONLY a strict JSON object with no Markdown fences or extra text:
        {"refused":false,"blocks":[{"id":1,"source":"original text","translation":"translated text"}]}$contextBlock
    """.trimIndent()
}

/** 解析 SoM 编号锚框 VLM 响应，并将每条译文精确挂接回对应本地锚框的 `0..1` 坐标。 */
internal fun parseMangaSomVlmResponse(
    rawText: String,
    anchorBoxes: List<SomAnnotationBox>,
): List<RawMangaBlock> {
    val trimmed = rawText.trim()
    if (trimmed.isEmpty()) {
        throw IllegalArgumentException("AI returned empty SoM manga translation response.")
    }
    val cleaned = stripCodeFences(trimmed)
    val jsonRoot = runCatching { mangaVlmJson.parseToJsonElement(cleaned) }
        .getOrNull()
        ?.takeIf { it is JsonObject || it is JsonArray }
        ?: extractFirstJsonContainer(cleaned)

    if (jsonRoot == null) {
        if (AiSoftRefusalDetector.isRefusalText(trimmed)) {
            throw AiContentFilteredException(
                rawReason = "vlm_som_soft_refusal_text",
                refusalText = trimmed,
            )
        }
        throw IllegalArgumentException("AI SoM manga translation response is not valid JSON.")
    }

    val blocksArray: JsonArray = when (jsonRoot) {
        is JsonObject -> {
            if ((jsonRoot["refused"] as? JsonPrimitive)?.booleanOrNull == true) {
                throw AiContentFilteredException(
                    rawReason = "vlm_som_json_refused",
                    refusalText = (jsonRoot["reason"] as? JsonPrimitive)?.contentOrNull,
                )
            }
            (jsonRoot["blocks"] as? JsonArray)
                ?: (jsonRoot["items"] as? JsonArray)
                ?: (jsonRoot["bubbles"] as? JsonArray)
                ?: throw IllegalArgumentException("AI SoM manga translation JSON is missing 'blocks' array.")
        }

        is JsonArray -> jsonRoot
        else -> throw IllegalArgumentException("Unexpected AI SoM manga translation JSON root.")
    }

    val boxById = anchorBoxes.associateBy { it.id }
    val seenIds = mutableSetOf<Int>()
    val result = blocksArray.map { element ->
        val obj = element as? JsonObject
            ?: throw IllegalArgumentException("AI SoM manga translation block must be a JSON object.")
        val id = (obj["id"] as? JsonPrimitive)?.intOrNull
            ?: throw IllegalArgumentException("AI SoM manga translation block is missing an integer 'id'.")
        val box = boxById[id]
            ?: throw IllegalArgumentException("AI SoM manga translation block references unknown id=$id.")
        require(seenIds.add(id)) {
            "AI SoM manga translation block contains duplicate id=$id."
        }
        val source = (obj["source"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: (obj["original"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: ""
        val translation = (obj["translation"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: (obj["translated"] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: ""
        require(translation.isNotBlank()) {
            "AI SoM manga translation block id=$id is missing a non-blank translation."
        }
        RawMangaBlock(
            sourceText = source.trim(),
            translatedText = translation.trim(),
            rect = MangaNormalizedRect(
                left = box.left.coerceIn(0f, 1f),
                top = box.top.coerceIn(0f, 1f),
                right = box.right.coerceIn(0f, 1f),
                bottom = box.bottom.coerceIn(0f, 1f),
            ),
        )
    }

    val single = result.singleOrNull()
    if (single != null &&
        !single.sourceText.contains(AI_REFUSAL_MARKER, ignoreCase = true) &&
        AiSoftRefusalDetector.isProtocolRefusalMarker(single.translatedText)
    ) {
        throw AiContentFilteredException(
            rawReason = "vlm_som_soft_refusal_marker",
            refusalText = single.translatedText,
        )
    }

    return result
}

private fun stripCodeFences(raw: String): String {
    val trimmed = raw.trim()
    if (!trimmed.startsWith("```")) return trimmed
    val firstNewline = trimmed.indexOf('\n')
    val withoutOpen = if (firstNewline >= 0) trimmed.substring(firstNewline + 1) else trimmed.removePrefix("```")
    return withoutOpen.removeSuffix("```").trim()
}

private fun extractFirstJsonContainer(text: String): kotlinx.serialization.json.JsonElement? {
    val objStart = text.indexOf('{')
    val objEnd = text.lastIndexOf('}')
    if (objStart >= 0 && objEnd > objStart) {
        runCatching { mangaVlmJson.parseToJsonElement(text.substring(objStart, objEnd + 1)) }
            .getOrNull()
            ?.let { return it }
    }
    val arrStart = text.indexOf('[')
    val arrEnd = text.lastIndexOf(']')
    if (arrStart >= 0 && arrEnd > arrStart) {
        runCatching { mangaVlmJson.parseToJsonElement(text.substring(arrStart, arrEnd + 1)) }
            .getOrNull()
            ?.let { return it }
    }
    return null
}
