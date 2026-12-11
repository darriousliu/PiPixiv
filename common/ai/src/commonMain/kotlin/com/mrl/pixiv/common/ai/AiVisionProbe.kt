package com.mrl.pixiv.common.ai

import com.mrl.pixiv.common.ai.internal.aiJson
import com.mrl.pixiv.common.ai.internal.jsonArrayOrNull
import com.mrl.pixiv.common.ai.internal.jsonObjectOrNull
import com.mrl.pixiv.common.ai.internal.stringOrNull
import com.mrl.pixiv.common.data.setting.AiProvider
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.max
import kotlin.math.min

/** 漫画 VLM 输出边界框的坐标约定。 */
@Serializable
enum class AiVisionBoxConvention {
    /** `[x1, y1, x2, y2]`，0–1000 归一化（OpenAI / Claude 等默认由提示词约定）。 */
    XY_1000,

    /** `[ymin, xmin, ymax, xmax]`，0–1000 归一化（Gemini 原生 `box_2d` 格式）。 */
    YX_1000,
}

/** 相对整页宽高的 `0f..1f` 归一化矩形。 */
@Serializable
data class AiNormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val area: Float get() = width * height
    val isValid: Boolean
        get() = left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite() &&
            left >= 0f && top >= 0f && right <= 1f && bottom <= 1f &&
            right > left && bottom > top
}

/** 针对指定 `(provider, endpoint, model)` 的多模态与定位探针评估结果。 */
@Serializable
data class AiVisionProfile(
    val supported: Boolean,
    val obeysNormalizedFormat: Boolean,
    val groundingReliable: Boolean,
    val boxConvention: AiVisionBoxConvention,
    val measuredIou: Float = 0f,
    val probedAtMillis: Long = 0L,
)

/**
 * 1200×800 合成探针图校准器。
 *
 * 在右下像素区 `[x1=1020, y1=640, x2=1140, y2=720]` 放置 `"739"`，一次调用同时测定：
 * 1. 模型是否支持多模态图片输入并正确读出 `"739"`；
 * 2. 模型是否严格遵从本供应商约定的 0–1000 归一化坐标格式（`XY_1000` 或 Gemini `YX_1000`）；
 * 3. 定位误差是否在容忍范围内（IoU ≥ 0.45），以决定纯 VLM 模式走叠加层还是退回译文列表面板。
 */
object AiVisionProbe {
    const val PROBE_IMAGE_WIDTH = 1200
    const val PROBE_IMAGE_HEIGHT = 800
    const val PROBE_TARGET_TEXT = "739"
    const val PROBE_BOX_LEFT_PX = 1020
    const val PROBE_BOX_TOP_PX = 640
    const val PROBE_BOX_RIGHT_PX = 1140
    const val PROBE_BOX_BOTTOM_PX = 720
    const val MIN_RELIABLE_IOU = 0.45f

    /** 探针图中 `"739"` 区域的精确 0..1 归一化坐标 `[0.85, 0.80, 0.95, 0.90]`。 */
    val EXPECTED_RECT = AiNormalizedRect(
        left = PROBE_BOX_LEFT_PX.toFloat() / PROBE_IMAGE_WIDTH,
        top = PROBE_BOX_TOP_PX.toFloat() / PROBE_IMAGE_HEIGHT,
        right = PROBE_BOX_RIGHT_PX.toFloat() / PROBE_IMAGE_WIDTH,
        bottom = PROBE_BOX_BOTTOM_PX.toFloat() / PROBE_IMAGE_HEIGHT,
    )

    fun defaultConvention(provider: AiProvider): AiVisionBoxConvention = when (provider) {
        AiProvider.GEMINI -> AiVisionBoxConvention.YX_1000
        AiProvider.OPENAI, AiProvider.CLAUDE -> AiVisionBoxConvention.XY_1000
    }

    /** 构造用于校验多模态与归一化坐标遵从度的探测请求。 */
    fun buildProbeRequest(
        provider: AiProvider,
        endpoint: String,
        apiKey: String,
        model: String,
        probeImageBase64: String,
        responseApi: Boolean = false,
        extraBody: String = "",
        generationTimeoutMillis: Long = 30_000L,
    ): AiTextRequest {
        val convention = defaultConvention(provider)
        val prompt = when (convention) {
            AiVisionBoxConvention.YX_1000 -> """
                Read the number shown in the image and locate its tight bounding box.
                Return ONLY a strict JSON object with no Markdown fences:
                {"text":"<digits>","box_2d":[ymin,xmin,ymax,xmax]}
                Coordinates MUST be integers normalized to 0..1000 where [0,0] is top-left and [1000,1000] is bottom-right.
            """.trimIndent()

            AiVisionBoxConvention.XY_1000 -> """
                Read the number shown in the image and locate its tight bounding box.
                Return ONLY a strict JSON object with no Markdown fences:
                {"text":"<digits>","box":[x1,y1,x2,y2]}
                Coordinates MUST be integers normalized to 0..1000 where [0,0] is top-left and [1000,1000] is bottom-right.
            """.trimIndent()
        }
        return AiTextRequest(
            provider = provider,
            endpoint = endpoint,
            apiKey = apiKey,
            model = model,
            messages = listOf(
                AiTextMessage(
                    role = AiMessageRole.USER,
                    content = prompt,
                    images = listOf(
                        AiImageInput(
                            base64Data = probeImageBase64,
                            mimeType = "image/jpeg",
                            detail = "high",
                        )
                    ),
                )
            ),
            maxOutputTokens = 256,
            responseApi = responseApi,
            extraBody = extraBody,
            generationTimeoutMillis = generationTimeoutMillis,
        )
    }

    /** 根据探针返回文本评估视觉支持与归一化定位可靠度。 */
    fun evaluateResponse(
        provider: AiProvider,
        responseText: String,
        probedAtMillis: Long = 0L,
    ): AiVisionProfile {
        val convention = defaultConvention(provider)
        val normalizedRaw = responseText.trim()
        val parsedObj = extractProbeObject(normalizedRaw)
        val extractedText = parsedObj?.get("text").stringOrNull().orEmpty()
        val readTarget = extractedText.contains(PROBE_TARGET_TEXT) ||
            (parsedObj == null && normalizedRaw.contains(PROBE_TARGET_TEXT))

        if (!readTarget) {
            return AiVisionProfile(
                supported = false,
                obeysNormalizedFormat = false,
                groundingReliable = false,
                boxConvention = convention,
                measuredIou = 0f,
                probedAtMillis = probedAtMillis,
            )
        }

        val boxKey = if (convention == AiVisionBoxConvention.YX_1000) "box_2d" else "box"
        val rawCoords = parsedObj?.get(boxKey)?.jsonArrayOrNull()
            ?.mapNotNull { (it as? JsonPrimitive)?.doubleOrNull }
        val parsedRect = if (rawCoords != null && rawCoords.size == 4) {
            parseNormalized1000Rect(rawCoords, convention)
        } else {
            null
        }
        val obeysFormat = parsedRect != null && parsedRect.isValid
        val iou = if (parsedRect != null && parsedRect.isValid) computeIoU(parsedRect, EXPECTED_RECT) else 0f
        val reliable = obeysFormat && iou >= MIN_RELIABLE_IOU

        return AiVisionProfile(
            supported = true,
            obeysNormalizedFormat = obeysFormat,
            groundingReliable = reliable,
            boxConvention = convention,
            measuredIou = iou,
            probedAtMillis = probedAtMillis,
        )
    }

    /** 将严格遵守 0..1000 范围的 4 元坐标数组按约定转为 0..1 归一化矩形；超界或退化返回 null。 */
    fun parseNormalized1000Rect(
        coords: List<Double>,
        convention: AiVisionBoxConvention,
    ): AiNormalizedRect? {
        if (coords.size != 4) return null
        if (coords.any { !it.isFinite() || it < 0.0 || it > 1000.0 }) return null
        val (left, top, right, bottom) = when (convention) {
            AiVisionBoxConvention.XY_1000 -> listOf(coords[0], coords[1], coords[2], coords[3])
            AiVisionBoxConvention.YX_1000 -> listOf(coords[1], coords[0], coords[3], coords[2])
        }
        if (right <= left || bottom <= top) return null
        return AiNormalizedRect(
            left = (left / 1000.0).toFloat().coerceIn(0f, 1f),
            top = (top / 1000.0).toFloat().coerceIn(0f, 1f),
            right = (right / 1000.0).toFloat().coerceIn(0f, 1f),
            bottom = (bottom / 1000.0).toFloat().coerceIn(0f, 1f),
        )
    }

    /** 计算两个归一化矩形的交并比（IoU）。 */
    fun computeIoU(a: AiNormalizedRect, b: AiNormalizedRect): Float {
        if (!a.isValid || !b.isValid) return 0f
        val interLeft = max(a.left, b.left)
        val interTop = max(a.top, b.top)
        val interRight = min(a.right, b.right)
        val interBottom = min(a.bottom, b.bottom)
        val interW = (interRight - interLeft).coerceAtLeast(0f)
        val interH = (interBottom - interTop).coerceAtLeast(0f)
        val interArea = interW * interH
        if (interArea <= 0f) return 0f
        val unionArea = a.area + b.area - interArea
        return if (unionArea <= 0f) 0f else (interArea / unionArea).coerceIn(0f, 1f)
    }

    /** 判断上游错误是否明确表示当前模型/端点不支持多模态图片输入。 */
    fun isUnsupportedVisionError(error: Throwable): Boolean {
        var current: Throwable? = error
        val visited = mutableSetOf<Throwable>()
        while (current != null && visited.add(current)) {
            val status = (current as? AiHttpStatusException)?.statusCode
            val message = current.message.orEmpty().lowercase()
            val mentionsVisionUnsupported = UNSUPPORTED_VISION_KEYWORDS.any { message.contains(it) }
            if (mentionsVisionUnsupported && (status == null || status in 400..499)) {
                return true
            }
            current = current.cause
        }
        return false
    }

    private fun extractProbeObject(raw: String): JsonObject? {
        val cleaned = stripMarkdownCodeFences(raw)
        val direct = runCatching { aiJson.parseToJsonElement(cleaned) }.getOrNull()
        val directObj = when (direct) {
            is JsonObject -> unwrapSingleProbeItem(direct)
            is JsonArray -> direct.firstOrNull()?.jsonObjectOrNull()
            else -> null
        }
        if (directObj != null) return directObj

        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val sliced = runCatching {
            aiJson.parseToJsonElement(cleaned.substring(start, end + 1))
        }.getOrNull() as? JsonObject ?: return null
        return unwrapSingleProbeItem(sliced)
    }

    private fun unwrapSingleProbeItem(obj: JsonObject): JsonObject {
        if (obj.containsKey("text") || obj.containsKey("box") || obj.containsKey("box_2d")) {
            return obj
        }
        val nested = obj["items"]?.jsonArrayOrNull()
            ?: obj["blocks"]?.jsonArrayOrNull()
            ?: obj["detections"]?.jsonArrayOrNull()
        return nested?.firstOrNull()?.jsonObjectOrNull() ?: obj
    }

    private fun stripMarkdownCodeFences(raw: String): String {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("```")) return trimmed
        val firstNewline = trimmed.indexOf('\n')
        val withoutOpen = if (firstNewline >= 0) trimmed.substring(firstNewline + 1) else trimmed.removePrefix("```")
        return withoutOpen.removeSuffix("```").trim()
    }

    private val UNSUPPORTED_VISION_KEYWORDS = listOf(
        "does not support image",
        "does not support vision",
        "image input not supported",
        "images are not supported",
        "unsupported content type: image",
        "image_url is not supported",
        "input_image is not supported",
        "multimodal is not supported",
        "not a multimodal model",
        "vision is not supported",
        "cannot read images",
        "不支持图片",
        "不支持图像",
        "不支持多模态",
    )
}
