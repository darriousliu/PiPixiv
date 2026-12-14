package com.mrl.pixiv.common.repository.manga

import com.mrl.pixiv.common.data.manga.MangaNormalizedRect
import com.mrl.pixiv.common.data.manga.MangaReadingDirection
import com.mrl.pixiv.common.util.PlatformImageCodec
import com.mrl.pixiv.common.util.RgbaImage
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** 所有坐标均已映射回整张原图。 */
data class MangaPageDetection(
    val blocks: List<LocalDetectedTextBlock>,
    val isLongStrip: Boolean,
    val isSpread: Boolean,
)

/** 超长条漫（Webtoon）单张竖向切片的像素范围定义。 */
data class MangaVerticalSlice(
    val index: Int,
    val topPx: Int,
    val heightPx: Int,
    val imageHeightPx: Int,
) {
    val bottomPx: Int get() = (topPx + heightPx).coerceAtMost(imageHeightPx)
}

/**
 * 阶段 3 超长条漫本地重叠切片与坐标合并工具。
 *
 * 按设计方案对高宽比超过 3.0 的竖向长图按 `sliceHeight ≈ 1.5 * width`、`overlap = 15%` 切分，
 * 在本地检测与 OCR 完成后把每片 `0..1` 坐标映射回整页 `0..1` 坐标系并按 IoU + 包含度去重合并，
 * 零在线 VLM 倍增费用。
 */
object MangaLongStripSlicer {
    const val DEFAULT_SLICE_ASPECT_FACTOR = 1.5f
    const val DEFAULT_OVERLAP_FRACTION = 0.15f
    const val DEFAULT_DEDUP_IOU_THRESHOLD = 0.45f
    private const val CONTAINMENT_DEDUP_THRESHOLD = 0.72f
    private const val MIN_BLOCK_SIDE = 0.008f
    private const val MAX_WATERMARK_Y_MARGIN = 0.03f
    private val PURE_PAGE_NUMBER_REGEX = Regex("""^\s*[-—~·•]?\s*\d{1,4}\s*[-—~·•]?\s*$""")
    private val URL_OR_HANDLE_REGEX = Regex("""^(https?://|www\.|@[A-Za-z0-9_.\-]{2,}).*$""", RegexOption.IGNORE_CASE)

    /** 计算超长条图的重叠切片方案；普通比例图片返回整页单切片。 */
    fun computeLongStripSlices(
        imageWidth: Int,
        imageHeight: Int,
        sliceAspectFactor: Float = DEFAULT_SLICE_ASPECT_FACTOR,
        overlapFraction: Float = DEFAULT_OVERLAP_FRACTION,
    ): List<MangaVerticalSlice> {
        require(imageWidth > 0 && imageHeight > 0) {
            "Invalid image dimensions for slicing: ${imageWidth}x${imageHeight}"
        }
        val sliceHeight = (imageWidth * sliceAspectFactor).roundToInt().coerceAtLeast(1)
        if (imageHeight <= sliceHeight) {
            return listOf(
                MangaVerticalSlice(
                    index = 0,
                    topPx = 0,
                    heightPx = imageHeight,
                    imageHeightPx = imageHeight,
                )
            )
        }
        val clampedOverlap = overlapFraction.coerceIn(0.05f, 0.40f)
        val step = (sliceHeight * (1f - clampedOverlap)).roundToInt().coerceAtLeast(1)

        val slices = mutableListOf<MangaVerticalSlice>()
        var top = 0
        var index = 0
        while (top < imageHeight) {
            val remaining = imageHeight - top
            val height = min(sliceHeight, remaining)
            // 末片若过短则向上回退贴底，保证末片气泡不被截成窄条。
            val adjustedTop = if (height < sliceHeight && top > 0) {
                (imageHeight - sliceHeight).coerceAtLeast(0)
            } else {
                top
            }
            val adjustedHeight = (imageHeight - adjustedTop).coerceAtMost(sliceHeight)
            if (slices.lastOrNull()?.topPx != adjustedTop) {
                slices += MangaVerticalSlice(
                    index = index++,
                    topPx = adjustedTop,
                    heightPx = adjustedHeight,
                    imageHeightPx = imageHeight,
                )
            }
            if (adjustedTop + adjustedHeight >= imageHeight) break
            top += step
        }
        return slices
    }

    /** 将单个切片内部的 `0..1` 检测结果映射回整页 `0..1` 坐标系。 */
    fun mapSliceBlocksToFullPage(
        slice: MangaVerticalSlice,
        sliceBlocks: List<LocalDetectedTextBlock>,
    ): List<LocalDetectedTextBlock> {
        if (sliceBlocks.isEmpty() || slice.imageHeightPx <= 0) return emptyList()
        val fullH = slice.imageHeightPx.toFloat()
        val topOffset = slice.topPx.toFloat()
        val sliceH = slice.heightPx.toFloat()
        return sliceBlocks.mapNotNull { block ->
            val r = block.rect
            if (!r.isValid) return@mapNotNull null
            val mappedTop = ((topOffset + r.top * sliceH) / fullH).coerceIn(0f, 1f)
            val mappedBottom = ((topOffset + r.bottom * sliceH) / fullH).coerceIn(0f, 1f)
            val mappedRect = MangaNormalizedRect(
                left = r.left.coerceIn(0f, 1f),
                top = mappedTop,
                right = r.right.coerceIn(0f, 1f),
                bottom = mappedBottom,
            )
            if (!mappedRect.isValid) return@mapNotNull null
            block.copy(rect = mappedRect)
        }
    }

    /**
     * 对跨重叠接缝重复检出的文本框按 IoU 与包含度去重合并，优先保留高置信度且文字更完整的候选框。
     */
    fun mergeOverlappingDetectedBlocks(
        blocks: List<LocalDetectedTextBlock>,
        iouThreshold: Float = DEFAULT_DEDUP_IOU_THRESHOLD,
    ): List<LocalDetectedTextBlock> {
        if (blocks.size <= 1) return blocks
        val ranked = blocks.sortedWith(
            compareByDescending<LocalDetectedTextBlock> { it.recognizedText.length > 0 }
                .thenByDescending { it.confidence }
                .thenByDescending { it.recognizedText.length }
                .thenByDescending { it.rect.area },
        )
        val kept = mutableListOf<LocalDetectedTextBlock>()
        for (candidate in ranked) {
            val duplicate = kept.any { existing ->
                val iou = computeRectIoU(existing.rect, candidate.rect)
                val containment = computeRectContainment(existing.rect, candidate.rect)
                iou >= iouThreshold || containment >= CONTAINMENT_DEDUP_THRESHOLD
            }
            if (!duplicate) {
                kept += candidate
            }
        }
        return kept
    }

    /** 滤除极小噪点、纯页码、以及页边角落水印/链接，随后按阅读方向排好顺序。 */
    fun filterAndSortDetectedBlocks(
        blocks: List<LocalDetectedTextBlock>,
        readingDirection: MangaReadingDirection,
        requireNonEmptyText: Boolean,
        isSpread: Boolean = false,
    ): List<LocalDetectedTextBlock> {
        val filtered = blocks.filter { block ->
            val r = block.rect
            if (!r.isValid) return@filter false
            if (r.width < MIN_BLOCK_SIDE && r.height < MIN_BLOCK_SIDE) return@filter false
            val text = block.recognizedText.trim()
            if (requireNonEmptyText && text.isEmpty()) return@filter false
            if (text.isNotEmpty()) {
                if (PURE_PAGE_NUMBER_REGEX.matches(text) && (r.top < 0.08f || r.bottom > 0.92f)) {
                    return@filter false
                }
                if (URL_OR_HANDLE_REGEX.matches(text) &&
                    (r.top < MAX_WATERMARK_Y_MARGIN || r.bottom > 1f - MAX_WATERMARK_Y_MARGIN)
                ) {
                    return@filter false
                }
            }
            true
        }
        if (filtered.size <= 1) return filtered
        val raw = filtered.mapIndexed { idx, block ->
            RawMangaBlock(
                sourceText = idx.toString(),
                translatedText = block.recognizedText.ifBlank { "[$idx]" },
                rect = block.rect,
            )
        }
        val ordered = ComicBubbleSurfaceAnalyzer.sortRawBlocks(raw, readingDirection, isSpread)
        return ordered.mapNotNull { item ->
            item.sourceText.toIntOrNull()?.let { filtered.getOrNull(it) }
        }
    }

    /**
     * 对常规页或超长条图统一执行本地检测与 OCR：
     * - 常规页直接单次调用 [ocrEngine]；
     * - 高宽比超过 [MangaVlmTranslationService.LONG_STRIP_ASPECT_THRESHOLD] 的长条图自动按重叠切片裁剪并去重合并。
     *
     * - 接近书本跨页比例且中央有连续白色书缝时，两侧分别识别，最后只发一次文字请求。
     */
    suspend fun detectAndRecognizePage(
        imageBytes: ByteArray,
        imageCodec: PlatformImageCodec,
        ocrEngine: LocalMangaOcrEngine,
        readingDirection: MangaReadingDirection,
        recognitionLanguages: List<String> = LocalMangaOcrEngine.DEFAULT_RECOGNITION_LANGUAGES,
        requireNonEmptyText: Boolean = true,
    ): MangaPageDetection {
        val dims = imageCodec.readDimensions(imageBytes)
            ?: throw IllegalArgumentException("Unable to decode manga image dimensions.")
        val isLongStrip = dims.heightToWidthRatio > MangaVlmTranslationService.LONG_STRIP_ASPECT_THRESHOLD
        val spread = if (dims.width >= 800 && dims.width.toFloat() / dims.height in 1.25f..1.65f) {
            imageCodec.decodeDownsampledRgba(imageBytes, maxLongSide = 2560).takeIf { hasCenterGutter(it) }
        } else {
            null
        }
        val rawDetected = if (spread != null) {
            val middle = spread.width / 2
            val blocks = mutableListOf<LocalDetectedTextBlock>()
            for ((start, end) in listOf(0 to middle, middle to spread.width)) {
                currentCoroutineContext().ensureActive()
                val half = cropColumns(spread, start, end)
                val detected = ocrEngine.detectAndRecognize(imageCodec.encodePng(half), recognitionLanguages)
                for (block in detected) {
                    if (!block.rect.isValid) continue
                    val rect = block.rect.copy(
                        left = (start + block.rect.left * half.width) / spread.width,
                        right = (start + block.rect.right * half.width) / spread.width,
                    )
                    blocks += block.copy(rect = rect)
                }
            }
            blocks
        } else if (!isLongStrip) {
            ocrEngine.detectAndRecognize(imageBytes, recognitionLanguages)
        } else {
            val slices = computeLongStripSlices(dims.width, dims.height)
            val allMapped = mutableListOf<LocalDetectedTextBlock>()
            for (slice in slices) {
                currentCoroutineContext().ensureActive()
                val sliceBytes = imageCodec.cropVerticalSlice(
                    imageBytes = imageBytes,
                    topPx = slice.topPx,
                    sliceHeightPx = slice.heightPx,
                )
                val sliceBlocks = ocrEngine.detectAndRecognize(
                    imageBytes = sliceBytes,
                    recognitionLanguages = recognitionLanguages,
                )
                allMapped += mapSliceBlocksToFullPage(slice, sliceBlocks)
            }
            mergeOverlappingDetectedBlocks(allMapped)
        }
        val sorted = filterAndSortDetectedBlocks(
            blocks = rawDetected,
            readingDirection = readingDirection,
            requireNonEmptyText = requireNonEmptyText,
            isSpread = spread != null,
        )
        return MangaPageDetection(sorted, isLongStrip, spread != null)
    }

    internal fun hasCenterGutter(image: RgbaImage): Boolean {
        val mid = image.width / 2
        val radius = (image.width / 160).coerceAtLeast(1)
        var whiteRows = 0
        for (y in 0 until image.height) {
            val clear = (mid - radius..mid + radius).all { x ->
                val pixel = image.pixelAt(x, y)
                (pixel ushr 16 and 255) >= 235 && (pixel ushr 8 and 255) >= 235 && (pixel and 255) >= 235
            }
            if (clear) whiteRows++
        }
        return whiteRows >= image.height * 0.98f
    }

    private fun cropColumns(image: RgbaImage, start: Int, end: Int): RgbaImage {
        val width = end - start
        val pixels = IntArray(width * image.height)
        for (y in 0 until image.height) {
            val offset = y * image.width
            image.argbPixels.copyInto(pixels, y * width, offset + start, offset + end)
        }
        return RgbaImage(width, image.height, pixels)
    }

    internal fun computeRectIoU(a: MangaNormalizedRect, b: MangaNormalizedRect): Float {
        val interW = (min(a.right, b.right) - max(a.left, b.left)).coerceAtLeast(0f)
        val interH = (min(a.bottom, b.bottom) - max(a.top, b.top)).coerceAtLeast(0f)
        val inter = interW * interH
        if (inter <= 0f) return 0f
        val union = a.area + b.area - inter
        return if (union > 0f) inter / union else 0f
    }

    private fun computeRectContainment(a: MangaNormalizedRect, b: MangaNormalizedRect): Float {
        val interW = (min(a.right, b.right) - max(a.left, b.left)).coerceAtLeast(0f)
        val interH = (min(a.bottom, b.bottom) - max(a.top, b.top)).coerceAtLeast(0f)
        val inter = interW * interH
        if (inter <= 0f) return 0f
        val minArea = min(a.area, b.area)
        return if (minArea > 0f) inter / minArea else 0f
    }
}
