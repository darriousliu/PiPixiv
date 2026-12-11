package com.mrl.pixiv.common.util

import kotlin.io.encoding.Base64

/** 图片原始像素尺寸。 */
data class ImageDimensions(
    val width: Int,
    val height: Int,
) {
    /** 高宽比（高度 / 宽度），用于识别超长条漫。 */
    val heightToWidthRatio: Float
        get() = if (width > 0) height.toFloat() / width.toFloat() else 0f
}

/** Set-of-Mark（SoM）绘制在缩放图上的编号框（0..1 相对整页归一化坐标）。 */
data class SomAnnotationBox(
    val id: Int,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

/** 待烘焙至原分辨率漫画图上的单个译文气泡块（使用 0..1 相对整页归一化坐标）。 */
data class MangaBakeOverlayBlock(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val translatedText: String,
    val backgroundArgb: Int,
    val textArgb: Int,
    val drawScrimBorder: Boolean = false,
)

/** 经过降采样与可选 SoM 标注后准备发往 VLM 的编码图片。 */
data class EncodedVlmImage(
    val jpegBytes: ByteArray,
    val base64: String,
    val encodedWidth: Int,
    val encodedHeight: Int,
    val originalWidth: Int,
    val originalHeight: Int,
)

/** 降采样后的内存像素缓冲（每像素按 0xAARRGGBB 排列）。 */
class RgbaImage(
    val width: Int,
    val height: Int,
    val argbPixels: IntArray,
) {
    init {
        require(width > 0 && height > 0) { "Invalid RgbaImage dimensions: ${width}x${height}" }
        require(argbPixels.size == width * height) {
            "RgbaImage pixel buffer size mismatch: expected ${width * height}, got ${argbPixels.size}"
        }
    }

    fun pixelAt(x: Int, y: Int): Int {
        val clampedX = x.coerceIn(0, width - 1)
        val clampedY = y.coerceIn(0, height - 1)
        return argbPixels[clampedY * width + clampedX]
    }
}

/**
 * 跨平台轻量图片编解码接口。
 *
 * 三端各自使用原生低内存路径实现（Android `BitmapFactory`、iOS ImageIO 缩略图解码、Desktop JDK `ImageIO`/`BufferedImage`），
 * 避免解码大图时触发内存峰值。
 */
interface PlatformImageCodec {
    /** 仅读取图片宽高而不解码完整像素；格式不受支持或损坏时返回 null。 */
    fun readDimensions(imageBytes: ByteArray): ImageDimensions?

    /** 按长边上限降采样、可选绘制 SoM 编号框并编码为 JPEG/Base64。 */
    fun prepareForVlm(
        imageBytes: ByteArray,
        maxLongSide: Int = DEFAULT_VLM_MAX_LONG_SIDE,
        jpegQuality: Int = DEFAULT_VLM_JPEG_QUALITY,
        somBoxes: List<SomAnnotationBox> = emptyList(),
    ): EncodedVlmImage

    /** 将图片降采样解码为 0xAARRGGBB 像素数组，用于气泡表面背景色分析。 */
    fun decodeDownsampledRgba(
        imageBytes: ByteArray,
        maxLongSide: Int = DEFAULT_SURFACE_SAMPLE_MAX_LONG_SIDE,
    ): RgbaImage

    /** 合成 1200×800 白底黑字探针图（右下 `[1020, 640, 1140, 720]` 绘制 `"739"`）并编码为 JPEG。 */
    fun createProbeImageJpeg(): ByteArray

    /** 将像素缓冲编码为无损 PNG 字节数组。 */
    fun encodePng(image: RgbaImage): ByteArray

    /**
     * 裁剪竖向切片 `[topPx, topPx + sliceHeightPx)` 并按 [maxLongSide] 降采样编码为 JPEG，
     * 专供超长条漫（Webtoon）本地重叠分片检测与 OCR 使用，避免整张超长图全量解码或压缩糊字。
     */
    fun cropVerticalSlice(
        imageBytes: ByteArray,
        topPx: Int,
        sliceHeightPx: Int,
        maxLongSide: Int = DEFAULT_VLM_MAX_LONG_SIDE,
        jpegQuality: Int = DEFAULT_VLM_JPEG_QUALITY,
    ): ByteArray

    /**
     * 在原图全分辨率上将漫画译文气泡叠加烘焙为无损 PNG（输出宽高严格等于原图像素尺寸）。
     */
    fun bakeMangaTranslationPng(
        imageBytes: ByteArray,
        blocks: List<MangaBakeOverlayBlock>,
    ): ByteArray

    companion object {
        const val DEFAULT_VLM_MAX_LONG_SIDE = 1568
        const val DEFAULT_VLM_JPEG_QUALITY = 85
        const val DEFAULT_SURFACE_SAMPLE_MAX_LONG_SIDE = 640
    }
}

/** 各平台默认的 [PlatformImageCodec] 实现。 */
expect object DefaultPlatformImageCodec : PlatformImageCodec

/** 计算保持宽高比且长边不超过 [maxLongSide] 的目标像素尺寸。 */
internal fun computeScaledDimensions(
    width: Int,
    height: Int,
    maxLongSide: Int,
): ImageDimensions {
    require(width > 0 && height > 0) { "Invalid source dimensions: ${width}x${height}" }
    val longSide = maxOf(width, height)
    if (maxLongSide <= 0 || longSide <= maxLongSide) {
        return ImageDimensions(width, height)
    }
    val scale = maxLongSide.toDouble() / longSide.toDouble()
    val targetW = (width * scale).toInt().coerceAtLeast(1)
    val targetH = (height * scale).toInt().coerceAtLeast(1)
    return ImageDimensions(targetW, targetH)
}

/** 使用 Kotlin 标准库对字节数组执行标准 Base64 编码。 */
internal fun ByteArray.encodeBase64String(): String = Base64.encode(this)

/**
 * 探针图 `"739"` 的跨平台矢量化笔划定义（无字体依赖，确保三端与无头环境完全一致）。
 *
 * 每个元素为一条折线，点坐标位于各自字格的 `0f..1f` 归一化坐标系内。
 */
internal object ProbeGlyphStrokes {
    val digit7: List<List<Pair<Float, Float>>> = listOf(
        listOf(0.15f to 0.14f, 0.85f to 0.14f, 0.38f to 0.88f),
    )

    val digit3: List<List<Pair<Float, Float>>> = listOf(
        listOf(
            0.18f to 0.18f,
            0.52f to 0.12f,
            0.82f to 0.24f,
            0.78f to 0.42f,
            0.46f to 0.50f,
            0.82f to 0.60f,
            0.84f to 0.78f,
            0.52f to 0.88f,
            0.18f to 0.80f,
        ),
    )

    val digit9: List<List<Pair<Float, Float>>> = listOf(
        listOf(
            0.82f to 0.36f,
            0.66f to 0.14f,
            0.34f to 0.14f,
            0.16f to 0.32f,
            0.22f to 0.50f,
            0.52f to 0.54f,
            0.82f to 0.40f,
            0.78f to 0.68f,
            0.58f to 0.86f,
            0.24f to 0.84f,
        ),
    )

    val targetDigits: List<List<List<Pair<Float, Float>>>> = listOf(digit7, digit3, digit9)

    /** 0–9 通用矢量化数字折线（供 iOS CoreGraphics 无字体依赖绘制 SoM 编号角标）。 */
    fun strokesForDigit(ch: Char): List<List<Pair<Float, Float>>> = when (ch) {
        '0' -> listOf(
            listOf(0.50f to 0.12f, 0.80f to 0.28f, 0.80f to 0.72f, 0.50f to 0.88f, 0.20f to 0.72f, 0.20f to 0.28f, 0.50f to 0.12f),
        )
        '1' -> listOf(
            listOf(0.32f to 0.26f, 0.54f to 0.14f, 0.54f to 0.88f),
            listOf(0.28f to 0.88f, 0.78f to 0.88f),
        )
        '2' -> listOf(
            listOf(0.20f to 0.28f, 0.48f to 0.12f, 0.80f to 0.26f, 0.78f to 0.44f, 0.20f to 0.88f, 0.84f to 0.88f),
        )
        '3' -> digit3
        '4' -> listOf(
            listOf(0.68f to 0.88f, 0.68f to 0.14f, 0.18f to 0.64f, 0.84f to 0.64f),
        )
        '5' -> listOf(
            listOf(0.80f to 0.14f, 0.24f to 0.14f, 0.22f to 0.46f, 0.60f to 0.44f, 0.82f to 0.62f, 0.76f to 0.82f, 0.46f to 0.88f, 0.20f to 0.78f),
        )
        '6' -> listOf(
            listOf(0.76f to 0.16f, 0.42f to 0.14f, 0.20f to 0.42f, 0.20f to 0.74f, 0.48f to 0.88f, 0.80f to 0.72f, 0.78f to 0.50f, 0.48f to 0.44f, 0.20f to 0.56f),
        )
        '7' -> digit7
        '8' -> listOf(
            listOf(0.50f to 0.48f, 0.24f to 0.34f, 0.28f to 0.16f, 0.50f to 0.12f, 0.72f to 0.16f, 0.76f to 0.34f, 0.50f to 0.48f, 0.80f to 0.64f, 0.76f to 0.82f, 0.50f to 0.88f, 0.24f to 0.82f, 0.20f to 0.64f, 0.50f to 0.48f),
        )
        '9' -> digit9
        else -> emptyList()
    }

    const val PROBE_WIDTH = 1200
    const val PROBE_HEIGHT = 800
    const val BOX_LEFT = 1020
    const val BOX_TOP = 640
    const val BOX_RIGHT = 1140
    const val BOX_BOTTOM = 720
}

/** 译图烘焙时的行首禁则字符集，确保各端离线导出的换行表现与 Compose 叠加层一致。 */
private val MANGA_BAKE_NO_LINE_START: Set<Char> = setOf(
    '，', '。', '、', '！', '？', '；', '：', '）', '》', '」', '』', '】', '〕', '〉', '”', '’',
    '…', '—', '·', '・', 'ー', 'ぁ', 'ぃ', 'ぅ', 'ぇ', 'ぉ', 'っ', 'ゃ', 'ゅ', 'ょ',
    'ァ', 'ィ', 'ゥ', 'ェ', 'ォ', 'ッ', 'ャ', 'ュ', 'ョ',
    ',', '.', '!', '?', ';', ':', ')', ']', '}',
)

/** 自适应字号与换行计算结果（像素坐标系）。 */
internal data class MangaBakedTextLayout(
    val fontSizePx: Float,
    val lineHeightPx: Float,
    val lines: List<String>,
)

/**
 * 跨平台共用的原图译文气泡排版算法：二分搜索最大不溢出字号，遵循 `NO_LINE_START` 避头尾禁则。
 */
internal fun computeAdaptiveMangaBakeTextLayout(
    rawText: String,
    maxWidthPx: Float,
    maxHeightPx: Float,
    measureWidth: (text: String, fontSizePx: Float) -> Float,
): MangaBakedTextLayout {
    val clean = rawText.trim()
    val safeW = maxWidthPx.coerceAtLeast(8f)
    val safeH = maxHeightPx.coerceAtLeast(8f)
    if (clean.isEmpty()) {
        return MangaBakedTextLayout(fontSizePx = 12f, lineHeightPx = 14f, lines = emptyList())
    }

    val minFont = (minOf(safeW, safeH) * 0.08f).coerceIn(10f, 16f)
    val maxFont = (minOf(safeW, safeH) * 0.52f).coerceIn(minFont, 72f)

    fun layoutAt(fontSize: Float): Pair<MangaBakedTextLayout, Boolean> {
        val lineHeight = fontSize * 1.18f
        val lines = wrapMangaBakeLines(clean, safeW) { segment -> measureWidth(segment, fontSize) }
        val totalHeight = lines.size * lineHeight
        val maxLineW = lines.maxOfOrNull { measureWidth(it, fontSize) } ?: 0f
        val fits = totalHeight <= safeH + 0.5f && maxLineW <= safeW + 1f
        return MangaBakedTextLayout(fontSize, lineHeight, lines) to fits
    }

    var low = minFont
    var high = maxFont
    var bestFit: MangaBakedTextLayout? = null
    repeat(8) {
        val mid = (low + high) * 0.5f
        val (candidate, fits) = layoutAt(mid)
        if (fits) {
            bestFit = candidate
            low = mid
        } else {
            high = mid
        }
        if (high - low < 0.6f) return@repeat
    }
    bestFit?.let { return it }

    // 文本过长时线性下探至最小可读像素字号，仍超出高度则按可视行数截断并补省略号。
    var fallbackSize = (minFont - 1f).coerceAtLeast(8f)
    while (fallbackSize >= 8f) {
        val (candidate, fits) = layoutAt(fallbackSize)
        if (fits) return candidate
        fallbackSize -= 1f
    }
    val (minimal, _) = layoutAt(8f)
    val maxLines = (safeH / minimal.lineHeightPx).toInt().coerceAtLeast(1)
    if (minimal.lines.size <= maxLines) return minimal
    val clipped = minimal.lines.take(maxLines).toMutableList()
    val last = clipped.last()
    clipped[clipped.lastIndex] = if (last.length > 1) "${last.dropLast(1)}…" else "…"
    return minimal.copy(lines = clipped)
}

/** 按最大行宽切分段落为多行，优先在空白处折行并防止禁则标点落到行首。 */
private fun wrapMangaBakeLines(
    text: String,
    maxWidthPx: Float,
    measureWidth: (String) -> Float,
): List<String> {
    val result = mutableListOf<String>()
    val paragraphs = text.replace("\r\n", "\n").split('\n')
    for (paragraph in paragraphs) {
        val trimmed = paragraph.trim()
        if (trimmed.isEmpty()) continue
        var current = StringBuilder()
        var index = 0
        while (index < trimmed.length) {
            val ch = trimmed[index]
            // 拉丁/数字连续词尽量整体换行，避免单词中间断裂。
            val tokenEnd = if (ch.isLetterOrDigit() && ch.code < 0x3000) {
                var end = index + 1
                while (end < trimmed.length && trimmed[end].isLetterOrDigit() && trimmed[end].code < 0x3000) {
                    end++
                }
                end
            } else {
                index + 1
            }
            val token = trimmed.substring(index, tokenEnd)
            val candidate = if (current.isEmpty()) token.trimStart() else current.toString() + token
            if (current.isEmpty() || measureWidth(candidate) <= maxWidthPx) {
                current.clear()
                current.append(candidate)
                index = tokenEnd
            } else if (token.length == 1 && token[0] in MANGA_BAKE_NO_LINE_START && current.length >= 2) {
                // 避头尾禁则：把当前行尾字符与行首禁则标点一起带入下一行。
                val carriedChar = current[current.length - 1]
                val lineWithoutLast = current.substring(0, current.length - 1).trimEnd()
                if (lineWithoutLast.isNotEmpty()) {
                    result.add(lineWithoutLast)
                    current = StringBuilder().append(carriedChar).append(token)
                } else {
                    result.add(current.toString().trimEnd())
                    current = StringBuilder(token)
                }
                index = tokenEnd
            } else if (token.length > 1 && measureWidth(token) > maxWidthPx) {
                // 单个超长拉丁词超出整行宽度时退回逐字符切分。
                if (current.isNotEmpty()) {
                    result.add(current.toString().trimEnd())
                    current = StringBuilder()
                }
                for (c in token) {
                    val nextStr = current.toString() + c
                    if (current.isNotEmpty() && measureWidth(nextStr) > maxWidthPx) {
                        result.add(current.toString())
                        current = StringBuilder().append(c)
                    } else {
                        current.append(c)
                    }
                }
                index = tokenEnd
            } else {
                result.add(current.toString().trimEnd())
                current = StringBuilder(token.trimStart())
                index = tokenEnd
            }
        }
        if (current.isNotEmpty()) {
            result.add(current.toString().trimEnd())
        }
    }
    return result.ifEmpty { listOf(text) }
}
