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
