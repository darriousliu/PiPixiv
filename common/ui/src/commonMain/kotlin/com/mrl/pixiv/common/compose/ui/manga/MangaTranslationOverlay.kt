package com.mrl.pixiv.common.compose.ui.manga

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mrl.pixiv.common.data.manga.MangaBubbleSurfaceStyle
import com.mrl.pixiv.common.data.manga.MangaTranslatedBlock
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** 行首禁则字符集：避免换行后把句末标点或右括号单独留在下一行开头。 */
internal val MANGA_NO_LINE_START_CHARS: Set<Char> = setOf(
    '，', '。', '、', '！', '？', '；', '：', '）', '》', '」', '』', '】', '〕', '〉', '”', '’',
    '…', '—', '·', '・', 'ー', 'ぁ', 'ぃ', 'ぅ', 'ぇ', 'ぉ', 'っ', 'ゃ', 'ゅ', 'ょ',
    'ァ', 'ィ', 'ゥ', 'ェ', 'ォ', 'ッ', 'ャ', 'ュ', 'ョ',
    ',', '.', '!', '?', ';', ':', ')', ']', '}',
)

private const val WORD_JOINER = '\u2060'

/**
 * 为待排版译文插入不可见词连接符，以在标准横排换行中遵守 `NO_LINE_START` 避头尾禁则。
 */
internal fun applyKinsokuNoLineStart(text: String): String {
    if (text.length < 2) return text
    return buildString(text.length + 8) {
        text.forEachIndexed { index, ch ->
            if (index > 0 && ch in MANGA_NO_LINE_START_CHARS) {
                val prev = text[index - 1]
                if (!prev.isWhitespace() && prev != WORD_JOINER) {
                    append(WORD_JOINER)
                }
            }
            append(ch)
        }
    }
}

/**
 * 在 [displayRect] 坐标空间内查找点击命中的译文气泡 ID（若重叠则返回面积最小的块）。
 */
fun findTappedMangaBlockId(
    blocks: List<MangaTranslatedBlock>,
    displayRect: Rect,
    tapOffset: Offset,
): Int? {
    if (displayRect.width <= 1f || displayRect.height <= 1f) return null
    var bestId: Int? = null
    var bestArea = Float.MAX_VALUE
    for (block in blocks) {
        val rect = block.rect ?: continue
        if (!rect.isValid) continue
        val left = displayRect.left + rect.left * displayRect.width
        val top = displayRect.top + rect.top * displayRect.height
        val right = displayRect.left + rect.right * displayRect.width
        val bottom = displayRect.top + rect.bottom * displayRect.height
        if (tapOffset.x in left..right && tapOffset.y in top..bottom) {
            val area = (right - left) * (bottom - top)
            if (area < bestArea) {
                bestArea = area
                bestId = block.id
            }
        }
    }
    return bestId
}

private data class BubbleLayoutCacheKey(
    val blockId: Int,
    val text: String,
    val widthBucket: Int,
    val heightBucket: Int,
    val textArgb: Int,
)

/**
 * 漫画实时交互译文叠加层（首期统一横排自适应排版）。
 *
 * - 通过 [displayRectProvider] 在绘制阶段读取图片实际显示矩形（如 `ZoomableState.contentDisplayRectF`），
 *   双指缩放和平移期间不触发额外重组；
 * - [peekedBlockIds] 中的气泡渲染为半透明虚线框，方便用户轻点气泡偷看原文画面；
 * - 在 `ImagePreviewScreen` 中建议将 [onBubbleTap] 留空并交由 `CoilZoomAsyncImage.onTap` 统一命中检测，
 *   避免拦截缩放手势；在 `PictureScreen` 中可传入 [onBubbleTap] 与 [onOutsideTap] 直接交互。
 */
@Composable
fun MangaTranslationOverlay(
    blocks: List<MangaTranslatedBlock>,
    displayRectProvider: () -> Rect,
    peekedBlockIds: Set<Int>,
    modifier: Modifier = Modifier,
    highlightedBlockId: Int? = null,
    onBubbleTap: ((Int) -> Unit)? = null,
    onOutsideTap: (() -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
) {
    if (blocks.isEmpty()) return

    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val baseTextStyle = MaterialTheme.typography.bodyMedium.copy(
        fontWeight = FontWeight.Medium,
        textAlign = TextAlign.Center,
    )
    val accentColor = MaterialTheme.colorScheme.primary
    val outlineColor = MaterialTheme.colorScheme.outline
    val layoutCache = remember(blocks, baseTextStyle, density) {
        LinkedHashMap<BubbleLayoutCacheKey, TextLayoutResult>(blocks.size * 2)
    }

    val gestureModifier = if (onBubbleTap != null) {
        Modifier.pointerInput(blocks, onBubbleTap, onOutsideTap, onLongPress) {
            detectTapGestures(
                onLongPress = onLongPress?.let { handler -> { handler() } },
                onTap = { offset ->
                    val hitId = findTappedMangaBlockId(blocks, displayRectProvider(), offset)
                    if (hitId != null) {
                        onBubbleTap(hitId)
                    } else {
                        onOutsideTap?.invoke()
                    }
                },
            )
        }
    } else {
        Modifier
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .then(gestureModifier),
    ) {
        val displayRect = displayRectProvider()
        if (displayRect.width <= 2f || displayRect.height <= 2f) return@Canvas

        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
        val strokeWidthPx = 1.5.dp.toPx()
        val highlightStrokePx = 2.5.dp.toPx()
        val minCornerPx = 4.dp.toPx()
        val maxCornerPx = 14.dp.toPx()
        val minPadPx = 3.dp.toPx()

        for (block in blocks) {
            val norm = block.rect ?: continue
            if (!norm.isValid) continue

            val left = displayRect.left + norm.left * displayRect.width
            val top = displayRect.top + norm.top * displayRect.height
            val width = norm.width * displayRect.width
            val height = norm.height * displayRect.height
            if (width < 8f || height < 8f) continue

            // 视口裁剪：完全滚出画布的框跳过测量与绘制。
            if (left + width < 0f || left > size.width || top + height < 0f || top > size.height) {
                continue
            }

            val corner = (min(width, height) * 0.18f).coerceIn(minCornerPx, maxCornerPx)
            val cornerRadius = CornerRadius(corner, corner)
            val isPeeked = block.id in peekedBlockIds
            val isHighlighted = block.id == highlightedBlockId

            if (isPeeked) {
                drawRoundRect(
                    color = accentColor.copy(alpha = 0.12f),
                    topLeft = Offset(left, top),
                    size = Size(width, height),
                    cornerRadius = cornerRadius,
                )
                drawRoundRect(
                    color = accentColor.copy(alpha = 0.85f),
                    topLeft = Offset(left, top),
                    size = Size(width, height),
                    cornerRadius = cornerRadius,
                    style = Stroke(width = strokeWidthPx, pathEffect = dashEffect),
                )
                continue
            }

            drawRoundRect(
                color = Color(block.backgroundArgb),
                topLeft = Offset(left, top),
                size = Size(width, height),
                cornerRadius = cornerRadius,
            )

            if (block.surfaceStyle == MangaBubbleSurfaceStyle.TRANSLUCENT_SCRIM) {
                drawRoundRect(
                    color = outlineColor.copy(alpha = 0.35f),
                    topLeft = Offset(left, top),
                    size = Size(width, height),
                    cornerRadius = cornerRadius,
                    style = Stroke(width = 1.dp.toPx()),
                )
            }

            if (isHighlighted) {
                drawRoundRect(
                    color = accentColor,
                    topLeft = Offset(left, top),
                    size = Size(width, height),
                    cornerRadius = cornerRadius,
                    style = Stroke(width = highlightStrokePx),
                )
            }

            val padX = (width * 0.08f).coerceAtLeast(minPadPx)
            val padY = (height * 0.08f).coerceAtLeast(minPadPx)
            val availW = (width - padX * 2f).roundToInt().coerceAtLeast(1)
            val availH = (height - padY * 2f).roundToInt().coerceAtLeast(1)

            // 按 6px 分桶缓存排版结果，保证双指连续缩放平滑且避免频繁重复测量。
            val cacheKey = BubbleLayoutCacheKey(
                blockId = block.id,
                text = block.translatedText,
                widthBucket = (availW / 6).coerceAtLeast(1),
                heightBucket = (availH / 6).coerceAtLeast(1),
                textArgb = block.textArgb,
            )
            val textLayout = layoutCache.getOrPut(cacheKey) {
                if (layoutCache.size > 192) layoutCache.clear()
                measureAdaptiveBubbleText(
                    textMeasurer = textMeasurer,
                    rawText = block.translatedText,
                    maxWidthPx = availW,
                    maxHeightPx = availH,
                    baseStyle = baseTextStyle.copy(color = Color(block.textArgb)),
                    density = density,
                )
            }

            val textX = left + (width - textLayout.size.width) * 0.5f
            val textY = top + (height - textLayout.size.height) * 0.5f
            drawText(
                textLayoutResult = textLayout,
                topLeft = Offset(textX, textY),
            )
        }
    }
}

/**
 * 二分字号 + 线性缩小兜底的气泡自适应横排排版算法。
 */
private fun measureAdaptiveBubbleText(
    textMeasurer: TextMeasurer,
    rawText: String,
    maxWidthPx: Int,
    maxHeightPx: Int,
    baseStyle: TextStyle,
    density: Density,
): TextLayoutResult {
    val prepared = applyKinsokuNoLineStart(rawText.trim())
    val constraints = Constraints(maxWidth = maxWidthPx, maxHeight = maxHeightPx)

    val maxCandidateSp = with(density) { (min(maxWidthPx, maxHeightPx) * 0.55f).toSp().value }
        .coerceIn(MIN_BINARY_FONT_SP, MAX_BINARY_FONT_SP)

    fun measureAt(fontSizeSp: Float): TextLayoutResult {
        val style = baseStyle.copy(
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * 1.18f).sp,
        )
        return textMeasurer.measure(
            text = prepared,
            style = style,
            overflow = TextOverflow.Ellipsis,
            softWrap = true,
            constraints = constraints,
        )
    }

    fun fits(layout: TextLayoutResult): Boolean =
        !layout.hasVisualOverflow &&
            layout.size.width <= maxWidthPx &&
            layout.size.height <= maxHeightPx

    var low = MIN_BINARY_FONT_SP
    var high = maxCandidateSp
    var bestFit: TextLayoutResult? = null

    repeat(7) {
        val mid = (low + high) * 0.5f
        val layout = measureAt(mid)
        if (fits(layout)) {
            bestFit = layout
            low = mid
        } else {
            high = mid
        }
        if (abs(high - low) < 0.4f) return@repeat
    }

    bestFit?.let { return it }

    // 线性兜底：若字数过多在 8sp 仍溢出，逐步缩放到 6.5sp 再以省略号安全截断。
    var fallbackSp = MIN_BINARY_FONT_SP - 0.5f
    while (fallbackSp >= MIN_FALLBACK_FONT_SP) {
        val layout = measureAt(fallbackSp)
        if (fits(layout)) return layout
        fallbackSp -= 0.5f
    }
    return measureAt(MIN_FALLBACK_FONT_SP)
}

private const val MAX_BINARY_FONT_SP = 24f
private const val MIN_BINARY_FONT_SP = 8.5f
private const val MIN_FALLBACK_FONT_SP = 6.5f
