package com.mrl.pixiv.common.compose.ui.manga

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import com.mrl.pixiv.common.data.manga.MangaBubbleSurfaceStyle
import com.mrl.pixiv.common.data.manga.MangaTranslatedBlock
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** 行首禁则字符集：避免换行后把句末标点或右括号单独留在下一行开头。 */
internal val MANGA_NO_LINE_START_CHARS: Set<Char> = setOf(
    '，', '。', '、', '！', '？', '；', '：', '）', '》', '」', '』', '】', '〕', '〉', '”', '’',
    '…', '—', '·', '・', 'ー', 'ぁ', 'ぃ', 'ぅ', 'ぇ', 'ぉ', 'っ', 'ゃ', 'ゅ', 'ょ',
    'ァ', 'ィ', 'ゥ', 'ェ', 'ォ', 'ッ', 'ャ', 'ュ', 'ョ',
    ',', '.', '!', '?', ';', ':', ')', ']', '}',
)

private const val WORD_JOINER = '\u2060'

/** 零装箱行首禁则字符判断（避免热路径 `Char` 装箱查 `Set<Char>`）。 */
private fun isMangaNoLineStartChar(ch: Char): Boolean = when (ch) {
    '，', '。', '、', '！', '？', '；', '：', '）', '》', '」', '』', '】', '〕', '〉', '”', '’',
    '…', '—', '·', '・', 'ー', 'ぁ', 'ぃ', 'ぅ', 'ぇ', 'ぉ', 'っ', 'ゃ', 'ゅ', 'ょ',
    'ァ', 'ィ', 'ゥ', 'ェ', 'ォ', 'ッ', 'ャ', 'ュ', 'ョ',
    ',', '.', '!', '?', ';', ':', ')', ']', '}' -> true
    else -> false
}

/**
 * 为待排版译文插入不可见词连接符，以在标准横排换行中遵守 `NO_LINE_START` 避头尾禁则。
 */
internal fun applyKinsokuNoLineStart(text: String): String {
    if (text.length < 2) return text
    var needsJoiner = false
    for (i in 1 until text.length) {
        if (isMangaNoLineStartChar(text[i])) {
            val prev = text[i - 1]
            if (!prev.isWhitespace() && prev != WORD_JOINER) {
                needsJoiner = true
                break
            }
        }
    }
    if (!needsJoiner) return text
    return buildString(text.length + 8) {
        for (i in text.indices) {
            val ch = text[i]
            if (i > 0 && isMangaNoLineStartChar(ch)) {
                val prev = text[i - 1]
                if (!prev.isWhitespace() && prev != WORD_JOINER) {
                    append(WORD_JOINER)
                }
            }
            append(ch)
        }
    }
}

/**
 * 估算待排版译文的等效全角字符权重，用于 O(1) 推算自适应字号二分初值。
 */
internal fun estimateWeightedCharCount(text: String): Float {
    var weight = 0f
    for (i in text.indices) {
        val ch = text[i]
        weight += when {
            ch == WORD_JOINER || ch == '\r' -> 0f
            ch == '\n' -> 1.5f
            ch.code < 0x80 -> 0.56f
            else -> 1.0f
        }
    }
    return weight.coerceAtLeast(1f)
}

/**
 * 根据气泡可用宽高与等效字符权重估算自适应字号初值（sp），大幅压缩后续二分次数。
 */
internal fun estimateInitialBubbleFontSp(
    maxWidthPx: Int,
    maxHeightPx: Int,
    weightedCharCount: Float,
    density: Density,
    maxCandidateSp: Float,
): Float {
    val area = maxWidthPx.toFloat() * maxHeightPx.toFloat()
    val estimatedPx = sqrt(area / (weightedCharCount * 1.28f))
    val estimatedSp = with(density) { estimatedPx.toSp().value }
    return estimatedSp.coerceIn(MIN_BINARY_FONT_SP, maxCandidateSp)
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
    for (i in blocks.indices) {
        val block = blocks[i]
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

/** 预处理的有效气泡渲染数据（避免在录制或绘制阶段重复裁剪、禁则处理和颜色转换）。 */
private class PreparedMangaBlock(
    val id: Int,
    val normLeft: Float,
    val normTop: Float,
    val normWidth: Float,
    val normHeight: Float,
    val preparedText: String,
    val weightedCharCount: Float,
    val surfaceStyle: MangaBubbleSurfaceStyle,
    val backgroundColor: Color,
    val textColor: Color,
)

private data class PageRenderSlotKey(
    val pageCacheKey: Any,
    val blocksSignature: Int,
    val blockCount: Int,
    val densityValue: Float,
    val fontScale: Float,
    val baseTextStyleHash: Int,
)

/** 单个气泡的自适应文字排版缓存条目（仅保留轻量 `TextLayoutResult`，无常驻位图内存占用）。 */
internal class CachedBubbleLayout(
    val measuredWidthPx: Int,
    val measuredHeightPx: Int,
    val textLayout: TextLayoutResult,
    val hasVisualOverflow: Boolean,
)

/** 单页气泡数组直访槽位：按索引 O(1) 访问，无 HashMap 查找与 Key 对象分配。 */
internal class PageRenderSlot(
    val key: Any,
    val entries: Array<CachedBubbleLayout?>,
)

/**
 * 作品级漫画翻译叠加层 LRU 排版缓存。
 *
 * - 跨 `LazyColumn` 滚出回收与 `HorizontalPager` 翻页保留气泡 `TextLayoutResult`，回滚/翻回零重排；
 * - 仅保存轻量矢量排版对象，不常驻大体积像素位图，按最大页槽位数量精准 LRU 淘汰非当前页；
 * - 随作品页面离开组合自动释放。
 */
@Stable
class MangaOverlayRenderCache(
    private val maxSlots: Int = DEFAULT_RENDER_CACHE_MAX_SLOTS,
) {
    private val slots = LinkedHashMap<Any, PageRenderSlot>()

    internal val slotCount: Int get() = slots.size
    internal var layoutMeasureCount: Int = 0
        private set
    internal var layerRecordCount: Int = 0
        private set
    internal var zoomSnapshotBuildCount: Int = 0
        private set

    internal fun getOrCreateSlot(key: Any, blockCount: Int): PageRenderSlot {
        val existing = slots.remove(key)
        if (existing != null && existing.entries.size == blockCount) {
            // Kotlin common 的 LinkedHashMap 无 accessOrder，手动移到尾部维护 LRU。
            slots[key] = existing
            return existing
        }
        val created = PageRenderSlot(key = key, entries = arrayOfNulls(blockCount))
        slots[key] = created
        evictIfNeeded(protectedSlot = created)
        return created
    }

    internal fun putEntry(slot: PageRenderSlot, index: Int, entry: CachedBubbleLayout) {
        val isTracked = slots[slot.key] === slot
        slot.entries[index] = entry
        if (isTracked) {
            touchSlot(slot)
        } else {
            val replaced = slots.remove(slot.key)
            if (replaced != null && replaced !== slot) {
                replaced.entries.fill(null)
            }
            slots[slot.key] = slot
        }
        layoutMeasureCount++
        evictIfNeeded(protectedSlot = slot)
    }

    internal fun recordLayerBuilt() {
        layerRecordCount++
    }

    internal fun recordZoomSnapshotBuilt() {
        zoomSnapshotBuildCount++
    }

    internal fun clear() {
        slots.values.forEach { it.entries.fill(null) }
        slots.clear()
    }

    private fun touchSlot(slot: PageRenderSlot) {
        if (slots.remove(slot.key) != null) {
            slots[slot.key] = slot
        }
    }

    private fun evictIfNeeded(protectedSlot: PageRenderSlot) {
        val safeMaxSlots = maxSlots.coerceAtLeast(1)
        if (slots.size <= safeMaxSlots) return
        val iterator = slots.entries.iterator()
        while (slots.size > safeMaxSlots && iterator.hasNext()) {
            val candidate = iterator.next().value
            if (candidate === protectedSlot) continue
            iterator.remove()
            candidate.entries.fill(null)
        }
    }
}

/** 创建随指定键（如作品 ID）生命周期管理的漫画叠加层排版缓存。 */
@Composable
fun rememberMangaOverlayRenderCache(
    key: Any? = Unit,
    maxSlots: Int = DEFAULT_RENDER_CACHE_MAX_SLOTS,
): MangaOverlayRenderCache = remember(key, maxSlots) {
    MangaOverlayRenderCache(maxSlots = maxSlots)
}

/**
 * 漫画实时交互译文叠加层（全端高性能版：`GraphicsLayer` RenderNode 主路径 + 缩放期不可变快照 + Phase Deferral）。
 *
 * - 通过 [displayRectProvider]、[peekedBlockIdsProvider]、[highlightedBlockIdProvider] 与
 *   [isTransformingProvider] 将高频变换与交互状态推迟至 Draw 阶段读取，滚动、缩放、偷看和高亮零重组；
 * - 常规展示、`PictureScreen` 滚动与 `ImagePreviewScreen` 等比平移统一将整页气泡录制到原生 `GraphicsLayer`
 *   （Android HWUI `RenderNode` / iOS & Desktop Skiko C++ `RenderNode`），每帧仅 1 次 `drawLayer` 调用，
 *   零 Kotlin 循环、零常驻像素位图内存占用，且保持 100% 矢量清晰度；
 * - 双指连续缩放动画期间自动切入单张封顶尺寸的不可变 `ImageBitmap`（Skiko `setImmutable()` 零拷贝）做 GPU 缩放，
 *   规避 60 帧连续浮点缩放引发的 Skia 字形缓存反复重光栅化；停稳后立即释放临时快照并按新倍率重录矢量层。
 */
@Composable
fun MangaTranslationOverlay(
    blocks: List<MangaTranslatedBlock>,
    displayRectProvider: (Size) -> Rect,
    peekedBlockIdsProvider: () -> Set<Int>,
    modifier: Modifier = Modifier,
    highlightedBlockIdProvider: () -> Int? = { null },
    isTransformingProvider: () -> Boolean = { false },
    renderCache: MangaOverlayRenderCache? = null,
    pageCacheKey: Any? = null,
    onBubbleTap: ((Int) -> Unit)? = null,
    onOutsideTap: (() -> Unit)? = null,
    onLongPress: (() -> Unit)? = null,
) {
    if (blocks.isEmpty()) return

    val preparedBlocks = remember(blocks) {
        buildPreparedMangaBlocks(blocks)
    }
    if (preparedBlocks.isEmpty()) return

    val textMeasurer = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    val baseTextStyle = MaterialTheme.typography.bodyMedium.copy(
        fontWeight = FontWeight.Medium,
        textAlign = TextAlign.Center,
    )
    val accentColor = MaterialTheme.colorScheme.primary
    val outlineColor = MaterialTheme.colorScheme.outline
    val overlayLayer = rememberGraphicsLayer()
    val activeRenderCache = renderCache ?: remember { MangaOverlayRenderCache() }
    val blocksSignature = remember(preparedBlocks) { computePreparedBlocksSignature(preparedBlocks) }
    val slotKey = remember(
        pageCacheKey,
        blocksSignature,
        preparedBlocks.size,
        density.density,
        density.fontScale,
        baseTextStyle,
    ) {
        PageRenderSlotKey(
            pageCacheKey = pageCacheKey ?: blocksSignature,
            blocksSignature = blocksSignature,
            blockCount = preparedBlocks.size,
            densityValue = density.density,
            fontScale = density.fontScale,
            baseTextStyleHash = baseTextStyle.hashCode(),
        )
    }
    val pageSlot = remember(activeRenderCache, slotKey, preparedBlocks.size) {
        activeRenderCache.getOrCreateSlot(slotKey, preparedBlocks.size)
    }

    val latestDisplayRectProvider by rememberUpdatedState(displayRectProvider)
    val latestOnBubbleTap by rememberUpdatedState(onBubbleTap)
    val latestOnOutsideTap by rememberUpdatedState(onOutsideTap)
    val latestOnLongPress by rememberUpdatedState(onLongPress)
    val hasTapInteraction = onBubbleTap != null
    val hasLongPressInteraction = onLongPress != null

    val gestureModifier = if (hasTapInteraction) {
        Modifier.pointerInput(blocks, hasLongPressInteraction) {
            detectTapGestures(
                onLongPress = if (hasLongPressInteraction) {
                    { latestOnLongPress?.invoke() }
                } else {
                    null
                },
                onTap = { offset ->
                    val rect = latestDisplayRectProvider(size.toSize())
                    val hitId = findTappedMangaBlockId(blocks, rect, offset)
                    if (hitId != null) {
                        latestOnBubbleTap?.invoke(hitId)
                    } else {
                        latestOnOutsideTap?.invoke()
                    }
                },
            )
        }
    } else {
        Modifier
    }

    Spacer(
        modifier = modifier
            .fillMaxSize()
            .then(gestureModifier)
            .drawWithCache {
                val strokeWidthPx = 1.5.dp.toPx()
                val highlightStrokePx = 2.5.dp.toPx()
                val scrimStrokePx = 1.dp.toPx()
                val minCornerPx = 4.dp.toPx()
                val maxCornerPx = 14.dp.toPx()
                val minPadPx = 3.dp.toPx()

                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                val peekStroke = Stroke(width = strokeWidthPx, pathEffect = dashEffect)
                val scrimStroke = Stroke(width = scrimStrokePx)
                val highlightStroke = Stroke(width = highlightStrokePx)
                val peekFillColor = accentColor.copy(alpha = 0.12f)
                val peekBorderColor = accentColor.copy(alpha = 0.85f)
                val scrimBorderColor = outlineColor.copy(alpha = 0.35f)
                val offscreenDrawScope = CanvasDrawScope()

                var recordedW = 0
                var recordedH = 0
                var recordedHasOverflow = false
                var recordedPeeked: Set<Int> = emptySet()
                var recordedHighlighted: Int? = null
                var gestureBaseW = 0f
                var gestureBaseH = 0f
                var zoomSnapshot: ImageBitmap? = null
                var zoomSnapshotPeeked: Set<Int> = emptySet()
                var zoomSnapshotHighlighted: Int? = null

                fun DrawScope.drawPageBubblesIntoScope(
                    pageWidthPx: Int,
                    pageHeightPx: Int,
                    peekedBlockIds: Set<Int>,
                    highlightedBlockId: Int?,
                    allowRemeasure: Boolean,
                ): Boolean {
                    val hasPeeked = peekedBlockIds.isNotEmpty()
                    var anyOverflow = false
                    for (i in preparedBlocks.indices) {
                        val block = preparedBlocks[i]
                        val left = block.normLeft * pageWidthPx
                        val top = block.normTop * pageHeightPx
                        val width = block.normWidth * pageWidthPx
                        val height = block.normHeight * pageHeightPx
                        if (width < 8f || height < 8f) continue

                        val corner = (min(width, height) * 0.18f).coerceIn(minCornerPx, maxCornerPx)
                        val cornerRadius = CornerRadius(corner, corner)
                        val isPeeked = hasPeeked && block.id in peekedBlockIds
                        val isHighlighted = block.id == highlightedBlockId

                        if (isPeeked) {
                            drawRoundRect(
                                color = peekFillColor,
                                topLeft = Offset(left, top),
                                size = Size(width, height),
                                cornerRadius = cornerRadius,
                            )
                            drawRoundRect(
                                color = peekBorderColor,
                                topLeft = Offset(left, top),
                                size = Size(width, height),
                                cornerRadius = cornerRadius,
                                style = peekStroke,
                            )
                            continue
                        }

                        drawRoundRect(
                            color = block.backgroundColor,
                            topLeft = Offset(left, top),
                            size = Size(width, height),
                            cornerRadius = cornerRadius,
                        )
                        if (block.surfaceStyle == MangaBubbleSurfaceStyle.TRANSLUCENT_SCRIM) {
                            drawRoundRect(
                                color = scrimBorderColor,
                                topLeft = Offset(left, top),
                                size = Size(width, height),
                                cornerRadius = cornerRadius,
                                style = scrimStroke,
                            )
                        }

                        val targetW = width.roundToInt().coerceAtLeast(1)
                        val targetH = height.roundToInt().coerceAtLeast(1)
                        var cached = pageSlot.entries[i]
                        val needsMeasure = shouldRebuildBubbleRender(
                            cached = cached,
                            targetWidthPx = targetW,
                            targetHeightPx = targetH,
                            isTransforming = !allowRemeasure,
                        )
                        if (needsMeasure) {
                            val padX = (width * 0.08f).coerceAtLeast(minPadPx)
                            val padY = (height * 0.08f).coerceAtLeast(minPadPx)
                            val availW = (width - padX * 2f).roundToInt().coerceAtLeast(1)
                            val availH = (height - padY * 2f).roundToInt().coerceAtLeast(1)
                            val textLayout = measureAdaptiveBubbleText(
                                textMeasurer = textMeasurer,
                                preparedText = block.preparedText,
                                weightedCharCount = block.weightedCharCount,
                                maxWidthPx = availW,
                                maxHeightPx = availH,
                                baseStyle = baseTextStyle.copy(color = block.textColor),
                                density = density,
                            )
                            cached = CachedBubbleLayout(
                                measuredWidthPx = targetW,
                                measuredHeightPx = targetH,
                                textLayout = textLayout,
                                hasVisualOverflow = textLayout.hasVisualOverflow,
                            )
                            activeRenderCache.putEntry(pageSlot, i, cached)
                        }

                        val layoutEntry = cached ?: continue
                        if (layoutEntry.hasVisualOverflow) {
                            anyOverflow = true
                        }
                        val textLayout = layoutEntry.textLayout
                        val textScale = min(
                            width / layoutEntry.measuredWidthPx.coerceAtLeast(1),
                            height / layoutEntry.measuredHeightPx.coerceAtLeast(1),
                        )
                        val scaledTextW = textLayout.size.width * textScale
                        val scaledTextH = textLayout.size.height * textScale
                        val textX = left + (width - scaledTextW) * 0.5f
                        val textY = top + (height - scaledTextH) * 0.5f
                        if (abs(textScale - 1f) <= 0.02f) {
                            drawText(
                                textLayoutResult = textLayout,
                                topLeft = Offset(textX, textY),
                            )
                        } else {
                            withTransform({
                                translate(left = textX, top = textY)
                                scale(scaleX = textScale, scaleY = textScale, pivot = Offset.Zero)
                            }) {
                                drawText(
                                    textLayoutResult = textLayout,
                                    topLeft = Offset.Zero,
                                )
                            }
                        }

                        if (isHighlighted) {
                            drawRoundRect(
                                color = accentColor,
                                topLeft = Offset(left, top),
                                size = Size(width, height),
                                cornerRadius = cornerRadius,
                                style = highlightStroke,
                            )
                        }
                    }
                    return anyOverflow
                }

                onDrawBehind {
                    val displayRect = displayRectProvider(size)
                    if (displayRect.width <= 2f || displayRect.height <= 2f) return@onDrawBehind

                    val peekedBlockIds = peekedBlockIdsProvider()
                    val highlightedBlockId = highlightedBlockIdProvider()
                    val isTransforming = isTransformingProvider()

                    val targetSize = clampTargetLayerSize(
                        widthPx = displayRect.width.roundToInt().coerceAtLeast(1),
                        heightPx = displayRect.height.roundToInt().coerceAtLeast(1),
                        maxSidePx = MAX_LAYER_SIDE_PX,
                    )
                    val interactiveStateChanged = peekedBlockIds != recordedPeeked ||
                        highlightedBlockId != recordedHighlighted
                    val needsRecord = recordedW == 0 ||
                        interactiveStateChanged ||
                        shouldRebuildBubbleRender(
                            measuredWidthPx = recordedW,
                            measuredHeightPx = recordedH,
                            hasVisualOverflow = recordedHasOverflow,
                            targetWidthPx = targetSize.width,
                            targetHeightPx = targetSize.height,
                            isTransforming = isTransforming,
                        )

                    if (needsRecord) {
                        recordedW = targetSize.width
                        recordedH = targetSize.height
                        recordedPeeked = peekedBlockIds
                        recordedHighlighted = highlightedBlockId
                        zoomSnapshot = null
                        var hasOverflowInLayer = false
                        overlayLayer.record(
                            density = density,
                            layoutDirection = layoutDirection,
                            size = IntSize(recordedW, recordedH),
                        ) {
                            hasOverflowInLayer = drawPageBubblesIntoScope(
                                pageWidthPx = recordedW,
                                pageHeightPx = recordedH,
                                peekedBlockIds = peekedBlockIds,
                                highlightedBlockId = highlightedBlockId,
                                allowRemeasure = !isTransforming,
                            )
                        }
                        recordedHasOverflow = hasOverflowInLayer
                        activeRenderCache.recordLayerBuilt()
                    }

                    if (!isTransforming || gestureBaseW <= 0f || gestureBaseH <= 0f) {
                        gestureBaseW = displayRect.width
                        gestureBaseH = displayRect.height
                    }

                    val scaleX = displayRect.width / recordedW.toFloat()
                    val scaleY = displayRect.height / recordedH.toFloat()
                    val gestureScaleX = displayRect.width / gestureBaseW
                    val gestureScaleY = displayRect.height / gestureBaseH
                    // 仅当本轮手势确实在改变缩放倍率时才切入临时不可变快照；放大态或微缩放态下的纯单指平移继续走矢量层。
                    val isActivelyScaling = isTransforming &&
                        (abs(gestureScaleX - 1f) > 0.015f || abs(gestureScaleY - 1f) > 0.015f)

                    if (isActivelyScaling) {
                        val snapshot = zoomSnapshot?.takeIf {
                            zoomSnapshotPeeked == peekedBlockIds &&
                                zoomSnapshotHighlighted == highlightedBlockId
                        } ?: run {
                            val snapSize = clampTargetLayerSize(
                                widthPx = recordedW,
                                heightPx = recordedH,
                                maxSidePx = MAX_ZOOM_SNAPSHOT_SIDE_PX,
                            )
                            val bitmap = ImageBitmap(
                                width = snapSize.width,
                                height = snapSize.height,
                                config = ImageBitmapConfig.Argb8888,
                            )
                            val bitmapCanvas = Canvas(bitmap)
                            offscreenDrawScope.draw(
                                density = density,
                                layoutDirection = layoutDirection,
                                canvas = bitmapCanvas,
                                size = Size(snapSize.width.toFloat(), snapSize.height.toFloat()),
                            ) {
                                val sx = snapSize.width.toFloat() / recordedW.toFloat()
                                val sy = snapSize.height.toFloat() / recordedH.toFloat()
                                if (abs(sx - 1f) > 0.002f || abs(sy - 1f) > 0.002f) {
                                    withTransform({ scale(sx, sy, Offset.Zero) }) {
                                        drawLayer(overlayLayer)
                                    }
                                } else {
                                    drawLayer(overlayLayer)
                                }
                            }
                            bitmap.markImmutableForOverlay()
                            zoomSnapshot = bitmap
                            zoomSnapshotPeeked = peekedBlockIds
                            zoomSnapshotHighlighted = highlightedBlockId
                            activeRenderCache.recordZoomSnapshotBuilt()
                            bitmap
                        }

                        drawImage(
                            image = snapshot,
                            dstOffset = IntOffset(
                                x = displayRect.left.roundToInt(),
                                y = displayRect.top.roundToInt(),
                            ),
                            dstSize = IntSize(
                                width = displayRect.width.roundToInt().coerceAtLeast(1),
                                height = displayRect.height.roundToInt().coerceAtLeast(1),
                            ),
                            filterQuality = FilterQuality.Medium,
                        )
                        return@onDrawBehind
                    }

                    if (!isTransforming && zoomSnapshot != null) {
                        zoomSnapshot = null
                    }

                    val isIdentityTransform = abs(displayRect.left) <= 0.5f &&
                        abs(displayRect.top) <= 0.5f &&
                        abs(scaleX - 1f) <= 0.002f &&
                        abs(scaleY - 1f) <= 0.002f
                    if (isIdentityTransform) {
                        drawLayer(overlayLayer)
                    } else {
                        withTransform({
                            translate(left = displayRect.left, top = displayRect.top)
                            if (abs(scaleX - 1f) > 0.002f || abs(scaleY - 1f) > 0.002f) {
                                scale(scaleX = scaleX, scaleY = scaleY, pivot = Offset.Zero)
                            }
                        }) {
                            drawLayer(overlayLayer)
                        }
                    }
                }
            },
    )
}

/** 将目标图层/快照尺寸等比封顶在 [maxSidePx] 内，防止极高倍率放大或超长图超出纹理上限。 */
private fun clampTargetLayerSize(widthPx: Int, heightPx: Int, maxSidePx: Int): IntSize {
    val maxDim = max(widthPx, heightPx)
    if (maxDim <= maxSidePx) return IntSize(widthPx.coerceAtLeast(1), heightPx.coerceAtLeast(1))
    val factor = maxSidePx.toFloat() / maxDim.toFloat()
    return IntSize(
        width = (widthPx * factor).roundToInt().coerceAtLeast(1),
        height = (heightPx * factor).roundToInt().coerceAtLeast(1),
    )
}

/**
 * 判断气泡/页面渲染缓存是否需要重建：
 * - 尚未缓存：必须构建；
 * - 处于连续缩放/手势动画中：复用已有缓存零重排；
 * - 静止态下若与缓存像素尺寸接近（±3px 或 0.8x..1.25x 且未溢出）：继续复用避免无意义重建；
 * - 静止态下倍率偏离较大（或曾被省略号截断且放大 > 8%）：按当前清晰像素重排并重录。
 */
internal fun shouldRebuildBubbleRender(
    cached: CachedBubbleLayout?,
    targetWidthPx: Int,
    targetHeightPx: Int,
    isTransforming: Boolean,
): Boolean {
    if (cached == null) return true
    return shouldRebuildBubbleRender(
        measuredWidthPx = cached.measuredWidthPx,
        measuredHeightPx = cached.measuredHeightPx,
        hasVisualOverflow = cached.hasVisualOverflow,
        targetWidthPx = targetWidthPx,
        targetHeightPx = targetHeightPx,
        isTransforming = isTransforming,
    )
}

internal fun shouldRebuildBubbleRender(
    measuredWidthPx: Int,
    measuredHeightPx: Int,
    hasVisualOverflow: Boolean,
    targetWidthPx: Int,
    targetHeightPx: Int,
    isTransforming: Boolean,
): Boolean {
    if (isTransforming) return false

    val widthDiff = abs(targetWidthPx - measuredWidthPx)
    val heightDiff = abs(targetHeightPx - measuredHeightPx)
    if (widthDiff <= 3 && heightDiff <= 3) return false

    val widthRatio = targetWidthPx.toFloat() / measuredWidthPx.coerceAtLeast(1)
    val heightRatio = targetHeightPx.toFloat() / measuredHeightPx.coerceAtLeast(1)
    val maxRatio = max(widthRatio, heightRatio)
    val minRatio = min(widthRatio, heightRatio)

    if (hasVisualOverflow && maxRatio > 1.08f) return true
    return maxRatio > 1.25f || minRatio < 0.80f
}

private fun buildPreparedMangaBlocks(blocks: List<MangaTranslatedBlock>): List<PreparedMangaBlock> {
    val result = ArrayList<PreparedMangaBlock>(blocks.size)
    for (i in blocks.indices) {
        val block = blocks[i]
        val norm = block.rect ?: continue
        if (!norm.isValid) continue
        val preparedText = applyKinsokuNoLineStart(block.translatedText.trim())
        result.add(
            PreparedMangaBlock(
                id = block.id,
                normLeft = norm.left,
                normTop = norm.top,
                normWidth = norm.width,
                normHeight = norm.height,
                preparedText = preparedText,
                weightedCharCount = estimateWeightedCharCount(preparedText),
                surfaceStyle = block.surfaceStyle,
                backgroundColor = Color(block.backgroundArgb),
                textColor = Color(block.textArgb),
            )
        )
    }
    return result
}

private fun computePreparedBlocksSignature(blocks: List<PreparedMangaBlock>): Int {
    var hash = 17
    for (i in blocks.indices) {
        val b = blocks[i]
        hash = 31 * hash + b.id
        hash = 31 * hash + b.preparedText.hashCode()
        hash = 31 * hash + b.normLeft.toBits()
        hash = 31 * hash + b.normTop.toBits()
        hash = 31 * hash + b.normWidth.toBits()
        hash = 31 * hash + b.normHeight.toBits()
        hash = 31 * hash + b.surfaceStyle.ordinal
        hash = 31 * hash + b.backgroundColor.hashCode()
        hash = 31 * hash + b.textColor.hashCode()
    }
    return hash
}

/**
 * 面积估算初值 + 窄区间二分的气泡自适应横排排版算法。
 *
 * 先按可用面积和等效字符权重定位初始字号，再在收敛区间内做少量二分，
 * 将单气泡 `TextMeasurer.measure` 调用从 7–12 次压缩到 2–4 次。
 */
private fun measureAdaptiveBubbleText(
    textMeasurer: TextMeasurer,
    preparedText: String,
    weightedCharCount: Float,
    maxWidthPx: Int,
    maxHeightPx: Int,
    baseStyle: TextStyle,
    density: Density,
): TextLayoutResult {
    val constraints = Constraints(maxWidth = maxWidthPx, maxHeight = maxHeightPx)
    val maxCandidateSp = with(density) { (min(maxWidthPx, maxHeightPx) * 0.55f).toSp().value }
        .coerceIn(MIN_BINARY_FONT_SP, MAX_BINARY_FONT_SP)

    fun measureAt(fontSizeSp: Float): TextLayoutResult {
        val style = baseStyle.copy(
            fontSize = fontSizeSp.sp,
            lineHeight = (fontSizeSp * 1.18f).sp,
        )
        return textMeasurer.measure(
            text = preparedText,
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

    val initialSp = estimateInitialBubbleFontSp(
        maxWidthPx = maxWidthPx,
        maxHeightPx = maxHeightPx,
        weightedCharCount = weightedCharCount,
        density = density,
        maxCandidateSp = maxCandidateSp,
    )
    val initialLayout = measureAt(initialSp)

    var low: Float
    var high: Float
    var bestFit: TextLayoutResult? = null

    if (fits(initialLayout)) {
        bestFit = initialLayout
        if (maxCandidateSp - initialSp < FONT_CONVERGENCE_EPSILON_SP) {
            return initialLayout
        }
        low = initialSp
        val probeHigh = min(maxCandidateSp, initialSp * 1.45f)
        high = if (probeHigh < maxCandidateSp - FONT_CONVERGENCE_EPSILON_SP) {
            val probeLayout = measureAt(probeHigh)
            if (fits(probeLayout)) {
                bestFit = probeLayout
                low = probeHigh
                maxCandidateSp
            } else {
                probeHigh
            }
        } else {
            maxCandidateSp
        }
    } else {
        high = initialSp
        if (initialSp <= MIN_BINARY_FONT_SP + FONT_CONVERGENCE_EPSILON_SP) {
            return measureFallbackBubbleText(::measureAt, ::fits)
        }
        val minLayout = measureAt(MIN_BINARY_FONT_SP)
        if (!fits(minLayout)) {
            return measureFallbackBubbleText(::measureAt, ::fits)
        }
        bestFit = minLayout
        low = MIN_BINARY_FONT_SP
    }

    repeat(4) {
        if (high - low < FONT_CONVERGENCE_EPSILON_SP) return@repeat
        val mid = (low + high) * 0.5f
        val layout = measureAt(mid)
        if (fits(layout)) {
            bestFit = layout
            low = mid
        } else {
            high = mid
        }
    }

    return bestFit ?: measureFallbackBubbleText(::measureAt, ::fits)
}

/** 若字数过多在 8.5sp 仍溢出，在 [6.5sp, 8.5sp) 区间快速二分找最大可用兜底字号，否则以 6.5sp 省略号截断。 */
private inline fun measureFallbackBubbleText(
    measureAt: (Float) -> TextLayoutResult,
    fits: (TextLayoutResult) -> Boolean,
): TextLayoutResult {
    var low = MIN_FALLBACK_FONT_SP
    var high = MIN_BINARY_FONT_SP
    var bestFit: TextLayoutResult? = null
    repeat(3) {
        if (high - low < 0.45f) return@repeat
        val mid = (low + high) * 0.5f
        val layout = measureAt(mid)
        if (fits(layout)) {
            bestFit = layout
            low = mid
        } else {
            high = mid
        }
    }
    bestFit?.let { return it }
    return measureAt(MIN_FALLBACK_FONT_SP)
}

private const val MAX_BINARY_FONT_SP = 24f
private const val MIN_BINARY_FONT_SP = 8.5f
private const val MIN_FALLBACK_FONT_SP = 6.5f
private const val FONT_CONVERGENCE_EPSILON_SP = 0.5f
private const val MAX_LAYER_SIDE_PX = 8192
private const val MAX_ZOOM_SNAPSHOT_SIDE_PX = 1024
private const val DEFAULT_RENDER_CACHE_MAX_SLOTS = 32
