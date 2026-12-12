package com.mrl.pixiv.common.repository.manga

import com.mrl.pixiv.common.data.manga.MangaBubbleSurfaceStyle
import com.mrl.pixiv.common.data.manga.MangaDisplayHint
import com.mrl.pixiv.common.data.manga.MangaNormalizedRect
import com.mrl.pixiv.common.data.manga.MangaPageBlocksPayload
import com.mrl.pixiv.common.data.manga.MangaReadingDirection
import com.mrl.pixiv.common.data.manga.MangaTranslatedBlock
import com.mrl.pixiv.common.util.RgbaImage
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** VLM 或 OCR 产出的原始未分析文本块。 */
data class RawMangaBlock(
    val sourceText: String,
    val translatedText: String,
    val rect: MangaNormalizedRect?,
)

/** 气泡表面采样结果。 */
data class BubbleSurfaceSample(
    val style: MangaBubbleSurfaceStyle,
    val backgroundArgb: Int,
    val textArgb: Int,
)

/**
 * 纯 Kotlin 漫画气泡表面分析器、坐标合理性自检与阅读顺序排序器。
 *
 * 1. 对归一化坐标执行边界、退化与重叠度自检，防止定位漂移时在错误位置绘制遮罩；
 * 2. 在 640px 降采样像素图上对气泡内缩区域做主色簇聚类采样（避开气泡黑边与分镜黑框，并滤除文字笔画），
 *    纯色气泡输出完全不透明覆盖底色，复杂背景输出高可读磨砂卡片并基于 WCAG 对比度选定文字色；
 * 3. 支持按分带 + 纵列聚类的二维阅读顺序（日漫 RTL / 常规 LTR）排序。
 */
object ComicBubbleSurfaceAnalyzer {
    private const val MIN_BOX_SIDE = 0.010f
    private const val MAX_SINGLE_BOX_AREA = 0.72f
    private const val EXCESSIVE_OVERLAP_IOU = 0.65f
    private const val MAX_EXCESSIVE_OVERLAP_RATIO = 0.50f
    private const val MIN_VALID_RECT_RATIO = 0.60f

    private const val SAMPLE_GRID_PRIME = 17
    private const val COLOR_BUCKET_SHIFT = 4
    private const val DOMINANT_CLUSTER_RADIUS_SQ = 32 * 32 * 3
    private const val DOMINANT_CLUSTER_COVERAGE_THRESHOLD = 0.56
    private const val SCRIM_LIGHT_BG_ARGB: Int = 0xF2FFFFFF.toInt()
    private const val SCRIM_DARK_BG_ARGB: Int = 0xF216161A.toInt()

    /**
     * 对整页原始块执行坐标自检、气泡配色采样与阅读顺序排序。
     *
     * @param groundingReliable 探针是否判定当前模型具备可靠定位能力；为 false 时强制建议列表面板。
     */
    fun analyzePage(
        rawBlocks: List<RawMangaBlock>,
        sampledImage: RgbaImage?,
        readingDirection: MangaReadingDirection,
        groundingReliable: Boolean,
        isLongStrip: Boolean = false,
        allowLongStripOverlay: Boolean = false,
        fallbackReasonOverride: String? = null,
        isSpread: Boolean = false,
    ): MangaPageBlocksPayload {
        val cleaned = rawBlocks
            .mapNotNull { block ->
                val translated = block.translatedText.trim()
                if (translated.isEmpty()) return@mapNotNull null
                block.copy(
                    sourceText = block.sourceText.trim(),
                    translatedText = translated,
                )
            }

        if (cleaned.isEmpty()) {
            return MangaPageBlocksPayload(
                displayHint = if (isLongStrip && !allowLongStripOverlay) MangaDisplayHint.LIST_PANEL else MangaDisplayHint.OVERLAY,
                fallbackReason = fallbackReasonOverride,
                isLongStrip = isLongStrip,
                blocks = emptyList(),
            )
        }

        val sanity = checkCoordinateSanity(cleaned, allowSingleLargeBox = cleaned.size == 1)
        val useOverlay = groundingReliable && (!isLongStrip || allowLongStripOverlay) && sanity.isReliable
        val fallbackReason = fallbackReasonOverride ?: when {
            isLongStrip && !allowLongStripOverlay -> "long_strip"
            !groundingReliable -> "probe_unreliable"
            !sanity.isReliable -> sanity.reason
            else -> null
        }

        val ordered = sortRawBlocks(cleaned, readingDirection, isSpread)
        val blocks = ordered.mapIndexed { index, raw ->
            val validRect = raw.rect?.takeIf { isUsableBox(it, allowSingleLargeBox = cleaned.size == 1) }
            val surface = if (useOverlay && validRect != null && sampledImage != null) {
                sampleBubbleSurface(sampledImage, validRect)
            } else {
                BubbleSurfaceSample(
                    style = MangaBubbleSurfaceStyle.SOLID_BUBBLE,
                    backgroundArgb = MangaTranslatedBlock.DEFAULT_LIGHT_BG_ARGB,
                    textArgb = MangaTranslatedBlock.DEFAULT_DARK_TEXT_ARGB,
                )
            }
            val overlayRect = if (useOverlay && validRect != null && sampledImage != null &&
                surface.style == MangaBubbleSurfaceStyle.SOLID_BUBBLE
            ) {
                trimVerticalPadding(sampledImage, validRect, surface.backgroundArgb)
            } else {
                validRect
            }
            MangaTranslatedBlock(
                id = index + 1,
                sourceText = raw.sourceText,
                translatedText = raw.translatedText,
                rect = if (useOverlay) overlayRect else raw.rect?.takeIf { it.isValid },
                surfaceStyle = surface.style,
                backgroundArgb = surface.backgroundArgb,
                textArgb = surface.textArgb,
            )
        }

        return MangaPageBlocksPayload(
            displayHint = if (useOverlay) MangaDisplayHint.OVERLAY else MangaDisplayHint.LIST_PANEL,
            fallbackReason = fallbackReason,
            isLongStrip = isLongStrip,
            blocks = blocks,
            isSpread = isSpread,
        )
    }

    /** 竖排检测框两端的空白容易遮住椭圆气泡的边线。只收回空白行，保留笔画外的余量。 */
    private fun trimVerticalPadding(
        image: RgbaImage,
        rect: MangaNormalizedRect,
        background: Int,
    ): MangaNormalizedRect {
        val width = rect.width * image.width
        val height = rect.height * image.height
        if (width < 12f || height < 2 * width) return rect
        val left = (rect.left * image.width + width * 0.2f).toInt()
        val right = (rect.right * image.width - width * 0.2f).toInt()
        val limit = (height * 0.09f).toInt()
        fun isBackground(pixel: Int): Boolean {
            val dr = (pixel ushr 16 and 255) - (background ushr 16 and 255)
            val dg = (pixel ushr 8 and 255) - (background ushr 8 and 255)
            val db = (pixel and 255) - (background and 255)
            return dr * dr + dg * dg + db * db <= DOMINANT_CLUSTER_RADIUS_SQ
        }

        fun padding(start: Int, step: Int): Float {
            var blank = 0
            for (row in 0 until limit) {
                val y = start + row * step
                if ((left..right).any { x -> !isBackground(image.pixelAt(x, y)) }) break
                blank++
            }
            return (blank - 2).coerceAtLeast(0).toFloat() / image.height
        }

        return rect.copy(
            top = rect.top + padding((rect.top * image.height).toInt(), 1),
            bottom = rect.bottom - padding(ceil(rect.bottom * image.height).toInt() - 1, -1),
        )
    }

    fun reorderBlocks(
        payload: MangaPageBlocksPayload,
        direction: MangaReadingDirection,
    ): List<MangaTranslatedBlock> = reorderBlocks(payload.blocks, direction, payload.isSpread)

    /** 仅对已有译文块按指定阅读方向重新排序（供界面手动切换 RTL / LTR 时实时重排）。 */
    fun reorderBlocks(
        blocks: List<MangaTranslatedBlock>,
        direction: MangaReadingDirection,
        isSpread: Boolean = false,
    ): List<MangaTranslatedBlock> {
        if (blocks.size <= 1) return blocks
        val withRect = blocks.filter { block -> block.rect?.isValid == true }
        if (withRect.size < 2) return blocks
        val orderedWithRect = sortByRect(withRect, direction, isSpread) { block -> requireNotNull(block.rect) }
        val withoutRect = blocks.filter { block -> block.rect?.isValid != true }
        return (orderedWithRect + withoutRect).mapIndexed { index, block ->
            block.copy(id = index + 1)
        }
    }

    internal data class CoordinateSanityResult(
        val isReliable: Boolean,
        val reason: String? = null,
    )

    internal fun checkCoordinateSanity(
        blocks: List<RawMangaBlock>,
        allowSingleLargeBox: Boolean,
    ): CoordinateSanityResult {
        if (blocks.isEmpty()) return CoordinateSanityResult(isReliable = true)
        val validRects = blocks.mapNotNull { it.rect }.filter { isUsableBox(it, allowSingleLargeBox) }
        val minRequired = ceil(blocks.size * MIN_VALID_RECT_RATIO).toInt().coerceAtLeast(1)
        if (validRects.size < minRequired) {
            return CoordinateSanityResult(isReliable = false, reason = "invalid_or_missing_boxes")
        }
        if (validRects.size >= 2) {
            var pairs = 0
            var heavyOverlaps = 0
            for (i in validRects.indices) {
                for (j in i + 1 until validRects.size) {
                    pairs++
                    if (computeIoU(validRects[i], validRects[j]) >= EXCESSIVE_OVERLAP_IOU) {
                        heavyOverlaps++
                    }
                }
            }
            if (pairs > 0 && heavyOverlaps.toFloat() / pairs > MAX_EXCESSIVE_OVERLAP_RATIO) {
                return CoordinateSanityResult(isReliable = false, reason = "excessive_box_overlap")
            }
        }
        return CoordinateSanityResult(isReliable = true)
    }

    /**
     * 在降采样图像上对气泡内缩区域进行主色簇聚类采样：
     * - 避开外沿气泡黑边与分镜黑框；
     * - 使用质数网格避免与 2px/4px 网点或棋盘格发生混叠；
     * - 识别占比 ≥ 56% 的主导背景色簇（自动滤除 15–35% 的文字笔画），纯色气泡输出 100% 不透明覆盖底色，
     *   复杂画面背景输出高可读磨砂卡片。
     */
    internal fun sampleBubbleSurface(
        image: RgbaImage,
        rect: MangaNormalizedRect,
    ): BubbleSurfaceSample {
        val x0 = (rect.left * image.width).toInt().coerceIn(0, image.width - 1)
        val y0 = (rect.top * image.height).toInt().coerceIn(0, image.height - 1)
        val x1 = (rect.right * image.width).toInt().coerceIn(x0 + 1, image.width)
        val y1 = (rect.bottom * image.height).toInt().coerceIn(y0 + 1, image.height)

        val boxW = x1 - x0
        val boxH = y1 - y0
        val insetX = ((boxW * 0.12f).toInt().coerceIn(0, 8)).coerceAtMost((boxW - 2).coerceAtLeast(0) / 2)
        val insetY = ((boxH * 0.12f).toInt().coerceIn(0, 8)).coerceAtMost((boxH - 2).coerceAtLeast(0) / 2)
        val ix0 = x0 + insetX
        val iy0 = y0 + insetY
        val ix1 = (x1 - insetX).coerceAtLeast(ix0 + 1)
        val iy1 = (y1 - insetY).coerceAtLeast(iy0 + 1)

        val spanW = ix1 - ix0
        val spanH = iy1 - iy0
        val cols = min(spanW, SAMPLE_GRID_PRIME)
        val rows = min(spanH, SAMPLE_GRID_PRIME)
        val total = cols * rows
        if (total <= 0) {
            return BubbleSurfaceSample(
                style = MangaBubbleSurfaceStyle.SOLID_BUBBLE,
                backgroundArgb = MangaTranslatedBlock.DEFAULT_LIGHT_BG_ARGB,
                textArgb = MangaTranslatedBlock.DEFAULT_DARK_TEXT_ARGB,
            )
        }

        val reds = IntArray(total)
        val greens = IntArray(total)
        val blues = IntArray(total)
        val bucketCounts = HashMap<Int, Int>(32)
        var idx = 0
        for (r in 0 until rows) {
            val py = (iy0 + ((r + 0.5) * spanH / rows).toInt()).coerceIn(iy0, iy1 - 1)
            for (c in 0 until cols) {
                val px = (ix0 + ((c + 0.5) * spanW / cols).toInt()).coerceIn(ix0, ix1 - 1)
                val argb = image.pixelAt(px, py)
                val red = (argb ushr 16) and 0xFF
                val green = (argb ushr 8) and 0xFF
                val blue = argb and 0xFF
                reds[idx] = red
                greens[idx] = green
                blues[idx] = blue
                idx++

                val bucketKey = ((red ushr COLOR_BUCKET_SHIFT) shl 8) or
                    ((green ushr COLOR_BUCKET_SHIFT) shl 4) or
                    (blue ushr COLOR_BUCKET_SHIFT)
                bucketCounts[bucketKey] = (bucketCounts[bucketKey] ?: 0) + 1
            }
        }

        // 找出像素占比最高的量化色桶，再聚合其欧氏距离阈值内的所有近邻样本计算精确背景色。
        val dominantBucket = bucketCounts.maxByOrNull { it.value }?.key ?: 0
        val seedR = ((dominantBucket ushr 8) and 0x0F) * 16 + 8
        val seedG = ((dominantBucket ushr 4) and 0x0F) * 16 + 8
        val seedB = (dominantBucket and 0x0F) * 16 + 8

        var clusterCount = 0
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        for (i in 0 until total) {
            val dr = reds[i] - seedR
            val dg = greens[i] - seedG
            val db = blues[i] - seedB
            if (dr * dr + dg * dg + db * db <= DOMINANT_CLUSTER_RADIUS_SQ) {
                clusterCount++
                sumR += reds[i]
                sumG += greens[i]
                sumB += blues[i]
            }
        }

        val coverage = clusterCount.toDouble() / total.toDouble()
        return if (clusterCount > 0 && coverage >= DOMINANT_CLUSTER_COVERAGE_THRESHOLD) {
            val avgR = (sumR / clusterCount).toInt().coerceIn(0, 255)
            val avgG = (sumG / clusterCount).toInt().coerceIn(0, 255)
            val avgB = (sumB / clusterCount).toInt().coerceIn(0, 255)
            val bgArgb = (0xFF shl 24) or (avgR shl 16) or (avgG shl 8) or avgB
            val textArgb = pickBestContrastTextColor(avgR, avgG, avgB)
            BubbleSurfaceSample(
                style = MangaBubbleSurfaceStyle.SOLID_BUBBLE,
                backgroundArgb = bgArgb,
                textArgb = textArgb,
            )
        } else {
            // 复杂背景或极紧凑粗体字框：结合四角背景亮度与内部中位亮度判定明暗，避免粗体笔画超 50% 时误判为暗底。
            val cornerLum = averageCornerLuminance(image, x0, y0, x1, y1)
            val medLum = relativeLuminance(median(reds), median(greens), median(blues))
            val luminance = cornerLum * 0.65 + medLum * 0.35
            // 复杂画面背景：使用高不透明度磨砂卡片，避免底图日文笔画干扰中文阅读。
            if (luminance >= 0.45) {
                BubbleSurfaceSample(
                    style = MangaBubbleSurfaceStyle.TRANSLUCENT_SCRIM,
                    backgroundArgb = SCRIM_LIGHT_BG_ARGB,
                    textArgb = MangaTranslatedBlock.DEFAULT_DARK_TEXT_ARGB,
                )
            } else {
                BubbleSurfaceSample(
                    style = MangaBubbleSurfaceStyle.TRANSLUCENT_SCRIM,
                    backgroundArgb = SCRIM_DARK_BG_ARGB,
                    textArgb = MangaTranslatedBlock.DEFAULT_LIGHT_TEXT_ARGB,
                )
            }
        }
    }

    internal fun sortRawBlocks(
        blocks: List<RawMangaBlock>,
        direction: MangaReadingDirection,
        isSpread: Boolean = false,
    ): List<RawMangaBlock> {
        val withRect = blocks.filter { it.rect != null && it.rect.isValid }
        val withoutRect = blocks.filter { it.rect == null || !it.rect.isValid }
        val sortedWithRect = if (withRect.size >= 2) {
            sortByRect(withRect, direction, isSpread) { it.rect!! }
        } else {
            withRect
        }
        return sortedWithRect + withoutRect
    }

    /**
     * 基于「分镜行带 → 纵列聚类」的二维阅读顺序排序：
     * 1. 先按顶边自上而下聚类为垂直重叠的分镜行带；
     * 2. 行带内将水平重叠且上下排布的文本块归入同一纵列（列内严格自上而下，避免同框短行因中心 X 偏移而倒序）；
     * 3. 行带内各纵列再按 RTL（右→左）或 LTR（左→右）排序。
     */
    private fun <T> sortByRect(
        items: List<T>,
        direction: MangaReadingDirection,
        isSpread: Boolean,
        rectOf: (T) -> MangaNormalizedRect,
    ): List<T> {
        if (isSpread) {
            val (left, right) = items.partition { rectOf(it).centerX < 0.5f }
            val pages = if (direction == MangaReadingDirection.RTL) listOf(right, left) else listOf(left, right)
            return pages.flatMap { sortByRect(it, direction, false, rectOf) }
        }
        val byTop = items.sortedBy { rectOf(it).top }
        val bands = mutableListOf<MutableList<T>>()
        var bandBottom = 0f

        for (item in byTop) {
            val rect = rectOf(item)
            if (bands.isEmpty()) {
                bands += mutableListOf(item)
                bandBottom = rect.bottom
                continue
            }
            val currentBand = bands.last()
            val bandTop = rectOf(currentBand.first()).top
            val verticalOverlap = (min(bandBottom, rect.bottom) - max(bandTop, rect.top)).coerceAtLeast(0f)
            val minHeight = min(bandBottom - bandTop, rect.height).coerceAtLeast(0.01f)
            val sameBand = verticalOverlap / minHeight >= 0.35f ||
                rect.centerY in bandTop..bandBottom
            if (sameBand) {
                currentBand += item
                bandBottom = max(bandBottom, rect.bottom)
            } else {
                bands += mutableListOf(item)
                bandBottom = rect.bottom
            }
        }

        class ColumnGroup<E>(
            var left: Float,
            var right: Float,
            val entries: MutableList<E>,
        ) {
            val centerX: Float get() = (left + right) * 0.5f
        }

        return bands.flatMap { band ->
            val columns = mutableListOf<ColumnGroup<T>>()
            for (item in band.sortedBy { rectOf(it).top }) {
                val rect = rectOf(item)
                var bestColumn: ColumnGroup<T>? = null
                var bestOverlap = 0f
                for (col in columns) {
                    val lastRect = rectOf(col.entries.last())
                    val vOverlap = (min(lastRect.bottom, rect.bottom) - max(lastRect.top, rect.top))
                        .coerceAtLeast(0f)
                    val minH = min(lastRect.height, rect.height).coerceAtLeast(0.005f)
                    // 并排处于同一水平高度的两个气泡不应合并成同一纵列。
                    if (vOverlap / minH >= 0.5f) continue

                    val hOverlap = (min(col.right, rect.right) - max(col.left, rect.left))
                        .coerceAtLeast(0f)
                    val minW = min(col.right - col.left, rect.width).coerceAtLeast(0.005f)
                    val overlapsHorizontally = hOverlap / minW >= 0.35f || rect.centerX in col.left..col.right
                    if (overlapsHorizontally && hOverlap >= bestOverlap) {
                        bestOverlap = hOverlap
                        bestColumn = col
                    }
                }
                if (bestColumn != null) {
                    bestColumn.entries += item
                    bestColumn.left = min(bestColumn.left, rect.left)
                    bestColumn.right = max(bestColumn.right, rect.right)
                } else {
                    columns += ColumnGroup(rect.left, rect.right, mutableListOf(item))
                }
            }

            val orderedColumns = when (direction) {
                MangaReadingDirection.RTL -> columns.sortedWith(
                    compareByDescending<ColumnGroup<T>> { it.centerX }
                        .thenBy { rectOf(it.entries.first()).top }
                )

                MangaReadingDirection.LTR -> columns.sortedWith(
                    compareBy<ColumnGroup<T>> { it.centerX }
                        .thenBy { rectOf(it.entries.first()).top }
                )
            }
            orderedColumns.flatMap { it.entries }
        }
    }

    private fun isUsableBox(rect: MangaNormalizedRect, allowSingleLargeBox: Boolean): Boolean {
        if (!rect.isValid) return false
        if (rect.width < MIN_BOX_SIDE || rect.height < MIN_BOX_SIDE) return false
        if (!allowSingleLargeBox && rect.area > MAX_SINGLE_BOX_AREA) return false
        return true
    }

    private fun computeIoU(a: MangaNormalizedRect, b: MangaNormalizedRect): Float {
        val interLeft = max(a.left, b.left)
        val interTop = max(a.top, b.top)
        val interRight = min(a.right, b.right)
        val interBottom = min(a.bottom, b.bottom)
        val interArea = (interRight - interLeft).coerceAtLeast(0f) *
            (interBottom - interTop).coerceAtLeast(0f)
        if (interArea <= 0f) return 0f
        val unionArea = a.area + b.area - interArea
        return if (unionArea <= 0f) 0f else (interArea / unionArea).coerceIn(0f, 1f)
    }

    private fun median(values: IntArray): Int {
        val sorted = values.sortedArray()
        return sorted[sorted.size / 2]
    }

    private fun averageCornerLuminance(
        image: RgbaImage,
        x0: Int,
        y0: Int,
        x1: Int,
        y1: Int,
    ): Double {
        val lastX = (x1 - 1).coerceAtLeast(x0)
        val lastY = (y1 - 1).coerceAtLeast(y0)
        val corners = intArrayOf(
            image.pixelAt(x0, y0),
            image.pixelAt(lastX, y0),
            image.pixelAt(x0, lastY),
            image.pixelAt(lastX, lastY),
        )
        var sum = 0.0
        for (argb in corners) {
            sum += relativeLuminance(
                (argb ushr 16) and 0xFF,
                (argb ushr 8) and 0xFF,
                argb and 0xFF,
            )
        }
        return sum / corners.size
    }

    private fun relativeLuminance(r: Int, g: Int, b: Int): Double {
        fun linearize(channel: Int): Double {
            val c = channel / 255.0
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linearize(r) + 0.7152 * linearize(g) + 0.0722 * linearize(b)
    }

    private fun contrastRatio(l1: Double, l2: Double): Double {
        val bright = max(l1, l2)
        val dark = min(l1, l2)
        return (bright + 0.05) / (dark + 0.05)
    }

    private fun pickBestContrastTextColor(r: Int, g: Int, b: Int): Int {
        val bgLum = relativeLuminance(r, g, b)
        val darkLum = relativeLuminance(0x14, 0x14, 0x14)
        val lightLum = relativeLuminance(0xF8, 0xFA, 0xFC)
        return if (contrastRatio(bgLum, darkLum) >= contrastRatio(bgLum, lightLum)) {
            MangaTranslatedBlock.DEFAULT_DARK_TEXT_ARGB
        } else {
            MangaTranslatedBlock.DEFAULT_LIGHT_TEXT_ARGB
        }
    }
}
