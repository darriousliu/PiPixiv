package com.mrl.pixiv.novel

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.channels.Channel
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor

// 常规流式输出的最低推进速度（字符/秒），保证少量 token 到达时依然顺滑流动。
private const val MIN_REVEAL_CHARS_PER_SEC = 34f

// 追赶积压文本的时间常数（秒），模型输出越快推进越快，同时抹平网络分包抖动。
private const val CATCH_UP_TIME_SECONDS = 0.16f

// 速度平滑时间常数（秒），避免新分片到达时推进速度发生突变。
private const val VELOCITY_SMOOTH_SECONDS = 0.08f

// 单个字符穿过羽化渐变带的参考时长（秒），让不同生成速度下的淡入观感保持一致。
private const val FEATHER_DURATION_SECONDS = 0.30f
private const val MIN_FEATHER_CHARS = 8f
private const val MAX_FEATHER_CHARS = 28f

// 单次追加超过该字符数视为整块分片返回（如后续分片并发翻译完成），改用柔和整段淡入。
private const val BULK_APPEND_THRESHOLD = 180
private const val BULK_FADE_DURATION_SECONDS = 0.38f
private const val IMAGE_FADE_DURATION_SECONDS = 0.36f

// 单帧步进上限（秒），避免偶发掉帧或切后台返回后一次跳过过多内容。
private const val DEFAULT_FRAME_DT_SECONDS = 1f / 60f
private const val MAX_FRAME_DT_SECONDS = 0.05f

// 整块淡入离屏分片的最大像素高度，避免超长段落触发 GPU 纹理尺寸上限。
private const val MAX_OFFSCREEN_TILE_HEIGHT_PX = 2048f

// 渐变边缘额外留白（像素），覆盖斜体倾角与行首尾注音的外溢。
private const val HORIZONTAL_EDGE_SLOP_PX = 16f

// 5 点平滑 S 曲线等距采样点数，配合复用 MutableList 避免每帧分配 Pair。
private const val FEATHER_STOP_COUNT = 5

/**
 * 流式翻译展示用的细粒度段落切片。
 *
 * 将长 [NovelSpanData.Text] 按自然段（`\n`）拆分给 `LazyColumn` 虚拟化渲染，避免每 50ms
 * 对整篇数千字重新排版；同时记录原始 [sourceSpanIndex] 与 [sourceCharStart]，便于翻译完成
 * 切回正式正文（`Idle`）时精确衔接滚动位置与未落定动画尾迹。
 */
internal data class NovelStreamingSlice(
    val span: NovelSpanData,
    val sourceSpanIndex: Int,
    val sourceCharStart: Int,
)

/**
 * 流式完成切回 `Idle` 正文时的视口对齐锚点。
 *
 * `Streaming` 按自然段切片，`Idle` 沿用块级段落（以兼容历史阅读进度）；完成瞬间用该锚点
 * 将用户正在阅读的那一行对齐到视口原位，避免列表项数量变化导致跳页。
 */
internal data class NovelStreamingCompletionAnchor(
    val sourceSpanIndex: Int,
    val sourceCharStart: Int,
    val extraScrollOffsetPx: Int,
)

/**
 * 计算从流式切片列表切回正式块级列表时的对齐锚点。
 * 若视口在正文之前或首个切片本身已与正式首段对齐，返回 null 保持原位即可。
 */
internal fun resolveStreamingCompletionAnchor(
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    paragraphStartIndex: Int,
    streamingSlices: List<NovelStreamingSlice>,
): NovelStreamingCompletionAnchor? {
    if (streamingSlices.isEmpty() || firstVisibleItemIndex < paragraphStartIndex) return null
    val sliceIndex = (firstVisibleItemIndex - paragraphStartIndex)
        .coerceIn(0, streamingSlices.lastIndex)
    val slice = streamingSlices[sliceIndex]
    if (sliceIndex == slice.sourceSpanIndex && slice.sourceCharStart == 0) return null
    return NovelStreamingCompletionAnchor(
        sourceSpanIndex = slice.sourceSpanIndex,
        sourceCharStart = slice.sourceCharStart,
        extraScrollOffsetPx = firstVisibleItemScrollOffset.coerceAtLeast(0),
    )
}

/**
 * 将解析后的块级段落按自然段切分为流式展示切片。
 *
 * 切分规则保证：
 * 1. 已输出完毕的前置自然段在后续新字到达时内容完全不变（0 重组、0 重排）；
 * 2. 段落间的连续空行（`\n\n`）以前置 `\n` 附着在下一自然段开头，行高与单段 `Text` 完全一致；
 * 3. 跨行行内标记（如 `[b:...]` / `[i:...]`）按切片区间精确裁剪保留。
 */
internal fun splitNovelSpansForStreaming(
    spans: List<NovelSpanData>,
): List<NovelStreamingSlice> {
    if (spans.isEmpty()) return emptyList()
    val result = ArrayList<NovelStreamingSlice>(spans.size * 4)
    for (sourceIndex in spans.indices) {
        val span = spans[sourceIndex]
        if (span !is NovelSpanData.Text) {
            result += NovelStreamingSlice(
                span = span,
                sourceSpanIndex = sourceIndex,
                sourceCharStart = 0,
            )
            continue
        }
        val text = span.value
        if (text.isEmpty() || '\n' !in text) {
            result += NovelStreamingSlice(
                span = span,
                sourceSpanIndex = sourceIndex,
                sourceCharStart = 0,
            )
            continue
        }

        val length = text.length
        var sliceStart = 0
        var hasContentInSlice = false
        var addedAnySlice = false
        var cursor = 0

        while (cursor < length) {
            val ch = text[cursor]
            if (ch == '\n') {
                if (hasContentInSlice) {
                    // 结束当前自然段（不含结尾分隔的这一个 '\n'）；若后续紧跟空行，
                    // 多出的 '\n' 会自然归入下一自然段开头，保持已完结段内容零变更。
                    result += NovelStreamingSlice(
                        span = NovelSpanData.Text(
                            value = text.substring(sliceStart, cursor),
                            marks = sliceMarks(span.marks, sliceStart, cursor),
                        ),
                        sourceSpanIndex = sourceIndex,
                        sourceCharStart = sliceStart,
                    )
                    addedAnySlice = true
                    sliceStart = cursor + 1
                    hasContentInSlice = false
                }
            } else {
                hasContentInSlice = true
            }
            cursor++
        }

        if (hasContentInSlice) {
            result += NovelStreamingSlice(
                span = NovelSpanData.Text(
                    value = text.substring(sliceStart, length),
                    marks = sliceMarks(span.marks, sliceStart, length),
                ),
                sourceSpanIndex = sourceIndex,
                sourceCharStart = sliceStart,
            )
        } else if (!addedAnySlice) {
            // 全为空白/换行的占位段原样保留，不丢失 span。
            result += NovelStreamingSlice(
                span = span,
                sourceSpanIndex = sourceIndex,
                sourceCharStart = 0,
            )
        }
    }
    return result
}

private fun sliceMarks(
    marks: List<NovelTextMark>,
    sliceStart: Int,
    sliceEnd: Int,
): List<NovelTextMark> {
    if (marks.isEmpty()) return emptyList()
    var result: MutableList<NovelTextMark>? = null
    for (index in marks.indices) {
        val mark = marks[index]
        if (mark.end <= sliceStart || mark.start >= sliceEnd) continue
        val start = maxOf(mark.start, sliceStart) - sliceStart
        val end = minOf(mark.end, sliceEnd) - sliceStart
        if (start >= end) continue
        val sliced = when (mark) {
            is NovelTextMark.Bold -> mark.copy(start = start, end = end)
            is NovelTextMark.Italic -> mark.copy(start = start, end = end)
            is NovelTextMark.Link -> mark.copy(start = start, end = end)
            is NovelTextMark.PageJump -> mark.copy(start = start, end = end)
            is NovelTextMark.Ruby -> mark.copy(start = start, end = end)
            is NovelTextMark.Emphasis -> mark.copy(start = start, end = end)
        }
        if (result == null) result = ArrayList(2)
        result.add(sliced)
    }
    return result ?: emptyList()
}

/**
 * 单个小说段落在流式翻译中的揭示动画状态。
 *
 * 所有动画进度字段只在对应段落的绘制阶段读取，推进动画帧时不会触发任何重组或重新排版。
 */
@Stable
internal class NovelSpanRevealState internal constructor(
    internal val isImage: Boolean,
) {
    /** 当前流式揭示光标位置（原始 span 文本字符下标，带小数以支持亚像素级推进）。 */
    var revealedHead: Float by mutableFloatStateOf(0f)
        internal set

    /** 当前羽化渐变带宽度（字符数），与 [revealedHead] 配合保证已显示字符永不回暗。 */
    var featherChars: Float by mutableFloatStateOf(MIN_FEATHER_CHARS)
        internal set

    /** 整块分片追加时的淡入起始字符下标；无整块淡入时为 [Int.MAX_VALUE]。 */
    var bulkFadeStart: Int by mutableIntStateOf(Int.MAX_VALUE)
        internal set

    /** 整块分片追加区域的当前不透明度（0f..1f）。 */
    var bulkFadeAlpha: Float by mutableFloatStateOf(1f)
        internal set

    /** 图片段落的淡入不透明度（0f..1f）。 */
    var itemAlpha: Float by mutableFloatStateOf(if (isImage) 0f else 1f)
        internal set

    internal var rawText: String = ""
    internal var textLength: Int = 0
    internal var bulkFadeElapsed: Float = 0f
    internal var itemFadeElapsed: Float = 0f
    internal var imageFadeStarted: Boolean = false

    /** 当前段落是否还有未完成的文本揭示或整块淡入动画。 */
    internal val hasPendingTextWork: Boolean
        get() = !isImage && textLength > 0 && (
            revealedHead < textLength + featherChars ||
                (bulkFadeStart < textLength && bulkFadeAlpha < 1f)
            )

    /** 当前段落是否还有未完成的图片淡入动画。 */
    internal val hasPendingImageWork: Boolean
        get() = isImage && itemAlpha < 1f

    internal fun settleImmediately() {
        revealedHead = textLength + featherChars
        bulkFadeStart = Int.MAX_VALUE
        bulkFadeAlpha = 1f
        bulkFadeElapsed = BULK_FADE_DURATION_SECONDS
        itemAlpha = 1f
        itemFadeElapsed = IMAGE_FADE_DURATION_SECONDS
        imageFadeStarted = true
    }
}

/**
 * 协调整篇小说流式翻译的揭示动画。
 *
 * - 常规流式分片：以单一连续波前依次扫过各段落切片，每个字符在柔和 S 曲线羽化带内完成淡入。
 * - 大块分片追加（后续并发分片整体到达）：保留已显示前缀不闪烁，新追加尾部柔和整段淡入。
 * - 流式结束切换至正文态：将切片维度上尚未落定的尾迹无缝映射到正式 `Idle` 段落坐标并继续收尾。
 */
@Stable
internal class NovelTranslationRevealController {
    private val states = mutableListOf<NovelSpanRevealState>()
    private val wakeSignal = Channel<Unit>(Channel.CONFLATED)

    private var lastSyncedSpans: List<NovelSpanData>? = null
    private var lastSyncedSlices: List<NovelStreamingSlice> = emptyList()
    private var smoothedVelocity: Float = MIN_REVEAL_CHARS_PER_SEC
    private var active: Boolean = false
    private var streamingObserved: Boolean = false
    private var completedPendingSettle: Boolean = false
    private var mappedToCompletedSpans: Boolean = false

    /** 当前是否处于流式翻译或其平滑收尾阶段。 */
    internal val isActive: Boolean
        get() = active

    /** 最近一次同步的流式切片列表，用于完成瞬间换算滚动对齐锚点。 */
    internal val latestStreamingSlices: List<NovelStreamingSlice>
        get() = lastSyncedSlices

    /** 获取流式切片对应的揭示状态；已切回完成态映射或未激活时返回 null。 */
    internal fun streamingStateFor(index: Int): NovelSpanRevealState? {
        if (!active || mappedToCompletedSpans) return null
        return states.getOrNull(index)
    }

    /** 获取翻译完成切回正文态后的收尾揭示状态；尚未完成映射或已落定时返回 null。 */
    internal fun completedStateFor(index: Int): NovelSpanRevealState? {
        if (!active || !mappedToCompletedSpans) return null
        return states.getOrNull(index)
    }

    /** 兼容按当前模式直接读取段落揭示状态（单测与统一入口使用）。 */
    internal fun stateFor(index: Int): NovelSpanRevealState? {
        if (!active) return null
        return states.getOrNull(index)
    }

    /** 重置所有动画状态，用于开始新翻译、取消翻译、切回原文或切换章节。 */
    internal fun reset() {
        states.clear()
        lastSyncedSpans = null
        lastSyncedSlices = emptyList()
        smoothedVelocity = MIN_REVEAL_CHARS_PER_SEC
        active = false
        streamingObserved = false
        completedPendingSettle = false
        mappedToCompletedSpans = false
    }

    /** 同步未切片的流式段落列表（兼容直接传入块级 spans 的场景与单测）。 */
    internal fun syncStreamingSpans(spans: List<NovelSpanData>) {
        active = true
        streamingObserved = true
        completedPendingSettle = false
        mappedToCompletedSpans = false
        lastSyncedSlices = emptyList()
        syncSpansInternal(spans)
    }

    /** 同步按自然段切分后的流式切片列表。 */
    internal fun syncStreamingSlices(slices: List<NovelStreamingSlice>) {
        if (lastSyncedSlices === slices && active && !mappedToCompletedSpans) return
        active = true
        streamingObserved = true
        completedPendingSettle = false
        mappedToCompletedSpans = false
        lastSyncedSlices = slices
        val spans = ArrayList<NovelSpanData>(slices.size)
        for (index in slices.indices) {
            spans.add(slices[index].span)
        }
        syncSpansInternal(spans)
    }

    /**
     * 翻译完成并切换为正文展示时调用。
     * 若本轮经历过流式输出，则沿用当前进度让剩余尾迹平滑落定；若为缓存直出则保持静默。
     */
    internal fun syncCompletedSpans(spans: List<NovelSpanData>) {
        if (!streamingObserved) {
            if (active) reset()
            return
        }
        completedPendingSettle = true
        if (lastSyncedSlices.isNotEmpty()) {
            remapSliceStatesToCompletedSpans(spans, lastSyncedSlices)
            lastSyncedSlices = emptyList()
        } else {
            syncSpansInternal(spans)
        }
        mappedToCompletedSpans = true
        if (!hasPendingAnimation()) {
            streamingObserved = false
            completedPendingSettle = false
            mappedToCompletedSpans = false
            active = false
        } else {
            wakeSignal.trySend(Unit)
        }
    }

    /** 当前是否存在尚未落定的动画帧任务。 */
    internal fun hasPendingAnimation(): Boolean {
        if (!active) return false
        for (index in states.indices) {
            val state = states[index]
            if (state.hasPendingTextWork || state.hasPendingImageWork) return true
        }
        return false
    }

    /** 在单一协程中按屏幕刷新率推进动画，无待播任务时完全挂起不占用 CPU。 */
    internal suspend fun runAnimationLoop() {
        while (true) {
            if (!hasPendingAnimation()) {
                wakeSignal.receive()
            }
            var lastFrameNanos = 0L
            while (hasPendingAnimation()) {
                withFrameNanos { frameNanos ->
                    val dtSeconds = if (lastFrameNanos == 0L) {
                        DEFAULT_FRAME_DT_SECONDS
                    } else {
                        ((frameNanos - lastFrameNanos) / 1_000_000_000f)
                            .coerceIn(0f, MAX_FRAME_DT_SECONDS)
                    }
                    lastFrameNanos = frameNanos
                    advanceFrame(dtSeconds)
                }
            }
        }
    }

    /** 推进一帧动画（可供单元测试直接以确定性时间步长驱动）。 */
    internal fun advanceFrame(dtSeconds: Float) {
        if (!active || dtSeconds <= 0f) return

        // 统计所有段落尚未被光标扫过的剩余文本量，用于自适应平滑速率。
        var totalRemainingChars = 0f
        for (index in states.indices) {
            val state = states[index]
            if (!state.isImage && state.textLength > 0) {
                totalRemainingChars += (state.textLength - state.revealedHead).coerceAtLeast(0f)
            }
        }

        val targetVelocity = (totalRemainingChars / CATCH_UP_TIME_SECONDS)
            .coerceAtLeast(MIN_REVEAL_CHARS_PER_SEC)
        val velocityLerp = 1f - exp(-dtSeconds / VELOCITY_SMOOTH_SECONDS)
        smoothedVelocity = lerp(smoothedVelocity, targetVelocity, velocityLerp)
            .coerceAtLeast(MIN_REVEAL_CHARS_PER_SEC)

        val targetFeather = (smoothedVelocity * FEATHER_DURATION_SECONDS)
            .coerceIn(MIN_FEATHER_CHARS, MAX_FEATHER_CHARS)
        val featherLerp = 1f - exp(-dtSeconds / 0.12f)

        // 顺序波前：先推进最早未抵达段尾的段落光标；已抵达段尾的段落可并行收尾自己的羽化尾迹。
        var remainingCursorBudget = smoothedVelocity * dtSeconds
        var waveBlockedByEarlierSpan = false

        for (index in states.indices) {
            val state = states[index]
            if (state.isImage) {
                if (!waveBlockedByEarlierSpan && state.itemAlpha < 1f) {
                    state.imageFadeStarted = true
                }
                if (state.imageFadeStarted && state.itemAlpha < 1f) {
                    state.itemFadeElapsed = (state.itemFadeElapsed + dtSeconds)
                        .coerceAtMost(IMAGE_FADE_DURATION_SECONDS)
                    val progress = (state.itemFadeElapsed / IMAGE_FADE_DURATION_SECONDS)
                        .coerceIn(0f, 1f)
                    state.itemAlpha = if (progress >= 1f) {
                        1f
                    } else {
                        FastOutSlowInEasing.transform(progress)
                    }
                }
                continue
            }

            // 推进大块分片追加的柔和整段淡入。
            if (state.bulkFadeStart < state.textLength && state.bulkFadeAlpha < 1f) {
                state.bulkFadeElapsed = (state.bulkFadeElapsed + dtSeconds)
                    .coerceAtMost(BULK_FADE_DURATION_SECONDS)
                val progress = (state.bulkFadeElapsed / BULK_FADE_DURATION_SECONDS)
                    .coerceIn(0f, 1f)
                if (progress >= 1f) {
                    state.bulkFadeAlpha = 1f
                    state.bulkFadeStart = Int.MAX_VALUE
                } else {
                    state.bulkFadeAlpha = FastOutSlowInEasing.transform(progress)
                }
            }

            val textLength = state.textLength
            if (textLength <= 0) continue

            val previousHead = state.revealedHead
            val previousFeather = state.featherChars
            val settleTarget = textLength + previousFeather

            if (previousHead >= settleTarget) continue

            if (previousHead >= textLength) {
                // 光标已过段尾，仅收尾最后一段羽化尾迹，不阻塞后续段落。
                val deltaHead = (smoothedVelocity * dtSeconds)
                    .coerceAtMost(settleTarget - previousHead)
                val nextHead = previousHead + deltaHead
                // 保持 revealedHead - featherChars 单调不减，避免已显示文字回暗。
                val nextFeather = lerp(previousFeather, targetFeather, featherLerp)
                    .coerceAtMost(previousFeather + deltaHead)
                    .coerceIn(MIN_FEATHER_CHARS, MAX_FEATHER_CHARS)
                state.featherChars = nextFeather
                state.revealedHead = nextHead.coerceAtMost(textLength + nextFeather)
                continue
            }

            if (waveBlockedByEarlierSpan) continue

            val distanceToEnd = textLength - previousHead
            val step = remainingCursorBudget.coerceAtMost(distanceToEnd)
            remainingCursorBudget -= step
            val nextHead = previousHead + step
            val nextFeather = lerp(previousFeather, targetFeather, featherLerp)
                .coerceAtMost(previousFeather + step)
                .coerceIn(MIN_FEATHER_CHARS, MAX_FEATHER_CHARS)
            state.featherChars = nextFeather
            state.revealedHead = nextHead

            if (nextHead < textLength) {
                waveBlockedByEarlierSpan = true
            } else if (remainingCursorBudget > 0f && index == states.lastIndex) {
                val tailStep = remainingCursorBudget
                    .coerceAtMost(textLength + nextFeather - nextHead)
                state.revealedHead = nextHead + tailStep
            }
        }

        // 若所有尾迹均已落定，重置推进速率；若流式已完成则自动退出动画态。
        if (!hasPendingAnimation()) {
            smoothedVelocity = MIN_REVEAL_CHARS_PER_SEC
            if (completedPendingSettle) {
                streamingObserved = false
                completedPendingSettle = false
                mappedToCompletedSpans = false
                active = false
            }
        }
    }

    /**
     * 将自然段切片上的未落定揭示进度无损换算回正式块级段落坐标，实现 `Streaming → Idle` 无感收尾。
     */
    private fun remapSliceStatesToCompletedSpans(
        completedSpans: List<NovelSpanData>,
        previousSlices: List<NovelStreamingSlice>,
    ) {
        val oldSliceStates = states.toList()
        states.clear()
        lastSyncedSpans = completedSpans

        for (spanIndex in completedSpans.indices) {
            val span = completedSpans[spanIndex]
            val isImage = span.isImageSpan()
            val text = span.revealText().orEmpty()
            val mapped = NovelSpanRevealState(isImage = isImage).apply {
                rawText = text
                textLength = text.length
                settleImmediately()
            }

            // 查找来自同一个 sourceSpanIndex 的切片，继承其中尚未落定的最早波前/大块淡入进度。
            var matchedSlice = false
            for (sliceIndex in previousSlices.indices) {
                val slice = previousSlices[sliceIndex]
                if (slice.sourceSpanIndex != spanIndex) continue
                matchedSlice = true
                val sliceState = oldSliceStates.getOrNull(sliceIndex) ?: continue

                if (isImage) {
                    if (sliceState.isImage && sliceState.itemAlpha < 1f) {
                        mapped.itemAlpha = sliceState.itemAlpha
                        mapped.itemFadeElapsed = sliceState.itemFadeElapsed
                        mapped.imageFadeStarted = sliceState.imageFadeStarted
                    }
                    continue
                }

                if (sliceState.bulkFadeStart < sliceState.textLength && sliceState.bulkFadeAlpha < 1f) {
                    val globalBulkStart = (slice.sourceCharStart + sliceState.bulkFadeStart)
                        .coerceIn(0, text.length)
                    if (globalBulkStart < mapped.bulkFadeStart) {
                        mapped.bulkFadeStart = globalBulkStart
                        mapped.bulkFadeAlpha = sliceState.bulkFadeAlpha
                        mapped.bulkFadeElapsed = sliceState.bulkFadeElapsed
                    }
                }

                if (sliceState.hasPendingTextWork &&
                    sliceState.revealedHead < sliceState.textLength + sliceState.featherChars
                ) {
                    val globalHead = (slice.sourceCharStart + sliceState.revealedHead)
                        .coerceIn(0f, text.length + sliceState.featherChars)
                    if (globalHead < mapped.revealedHead) {
                        mapped.revealedHead = globalHead
                        mapped.featherChars = sliceState.featherChars
                    }
                }
            }

            if (!matchedSlice && !isImage && text.isNotEmpty()) {
                // 极少数场景下完成态尾部比最后一次流式快照多出新段，柔和淡入。
                mapped.revealedHead = 0f
                mapped.featherChars = MIN_FEATHER_CHARS
                mapped.bulkFadeStart = Int.MAX_VALUE
                mapped.bulkFadeAlpha = 1f
            }

            states += mapped
        }
    }

    private fun syncSpansInternal(spans: List<NovelSpanData>) {
        if (lastSyncedSpans === spans) return
        lastSyncedSpans = spans

        // 统计本次更新的新增字符总量，区分常规流式增量与整块分片返回。
        var totalAddedChars = 0
        for (index in spans.indices) {
            val span = spans[index]
            val newText = span.revealText() ?: continue
            val previousState = states.getOrNull(index)
            val oldText = if (previousState != null && !previousState.isImage) {
                previousState.rawText
            } else {
                ""
            }
            val commonPrefix = commonPrefixLength(oldText, newText)
            if (newText.length > commonPrefix) {
                totalAddedChars += newText.length - commonPrefix
            }
        }
        val isBulkAppend = totalAddedChars > BULK_APPEND_THRESHOLD

        // 裁剪多余尾部（如块级标记闭合导致段落数量临时变化）。
        while (states.size > spans.size) {
            states.removeAt(states.lastIndex)
        }

        for (index in spans.indices) {
            val span = spans[index]
            val isImage = span.isImageSpan()
            val newText = span.revealText().orEmpty()
            val existing = states.getOrNull(index)

            if (existing == null || existing.isImage != isImage) {
                val created = NovelSpanRevealState(isImage = isImage).apply {
                    rawText = newText
                    textLength = newText.length
                    if (!isImage && newText.isNotEmpty() && isBulkAppend) {
                        bulkFadeStart = 0
                        bulkFadeAlpha = 0f
                        bulkFadeElapsed = 0f
                        revealedHead = newText.length + featherChars
                    } else if (!isImage && newText.isEmpty()) {
                        settleImmediately()
                    }
                }
                if (existing == null) {
                    states += created
                } else {
                    states[index] = created
                }
                continue
            }

            if (isImage) continue

            val oldText = existing.rawText
            if (oldText == newText) continue

            val commonPrefix = commonPrefixLength(oldText, newText)
            existing.rawText = newText
            existing.textLength = newText.length

            if (newText.isEmpty()) {
                existing.settleImmediately()
                continue
            }

            if (isBulkAppend && newText.length > commonPrefix) {
                // 保留已有公共前缀不被回暗，仅让新追加的大块内容柔和淡入。
                existing.bulkFadeStart = minOf(existing.bulkFadeStart, commonPrefix)
                existing.bulkFadeAlpha = 0f
                existing.bulkFadeElapsed = 0f
                existing.revealedHead = newText.length + existing.featherChars
            } else {
                // 流式标记闭合或文本修订时，光标不超过新长度，已显示前缀保持稳定不闪烁。
                if (existing.revealedHead > newText.length + existing.featherChars) {
                    existing.revealedHead = newText.length + existing.featherChars
                } else if (commonPrefix < oldText.length && existing.revealedHead > newText.length) {
                    existing.revealedHead = newText.length.toFloat()
                }
                if (existing.bulkFadeStart > newText.length) {
                    existing.bulkFadeStart = Int.MAX_VALUE
                    existing.bulkFadeAlpha = 1f
                }
            }
        }

        if (hasPendingAnimation()) {
            wakeSignal.trySend(Unit)
        }
    }
}

/**
 * 存放最近一次测量的 [TextLayoutResult]，避免使用 Snapshot State 在每次流式增量时触发二次重组与首帧闪烁。
 */
internal class NovelTextLayoutHolder {
    var result: TextLayoutResult? = null
}

/** 图片段落的平滑淡入修饰符，仅在绘制阶段读取不透明度。 */
internal fun Modifier.novelImageReveal(
    revealState: NovelSpanRevealState?,
): Modifier {
    if (revealState == null || !revealState.isImage) return this
    return graphicsLayer {
        alpha = revealState.itemAlpha
    }
}

/**
 * 文本段落的流式羽化淡入修饰符（基于 [Modifier.Node] 实现，支持节点复用与零热循环分配）。
 *
 * 使用逐行离屏图层 + [BlendMode.DstIn] 柔边渐变遮罩，实现真正的字形级透明度平滑流动：
 * - 不硬编码背景色，天然适配浅色/深色主题、文本选中高亮、链接下划线、注音与傍点；
 * - 离屏区域严格限定在当前正在淡入的 1~3 行（或分片平铺），超长段落也安全低开销；
 * - 所有动画值均在绘制阶段读取，零重组、零重新排版，并复用画笔与渐变色列表以消除 GC 压力。
 */
internal fun Modifier.novelTextReveal(
    revealState: NovelSpanRevealState?,
    layoutHolder: NovelTextLayoutHolder,
    displayLength: Int,
    displayOffset: (Int) -> Int,
    topSlopPx: Float,
): Modifier {
    if (revealState == null || revealState.isImage) return this
    return this then NovelTextRevealElement(
        revealState = revealState,
        layoutHolder = layoutHolder,
        displayLength = displayLength,
        displayOffset = displayOffset,
        topSlopPx = topSlopPx,
    )
}

private data class NovelTextRevealElement(
    val revealState: NovelSpanRevealState,
    val layoutHolder: NovelTextLayoutHolder,
    val displayLength: Int,
    val displayOffset: (Int) -> Int,
    val topSlopPx: Float,
) : ModifierNodeElement<NovelTextRevealNode>() {
    override fun create(): NovelTextRevealNode = NovelTextRevealNode(
        revealState = revealState,
        layoutHolder = layoutHolder,
        displayLength = displayLength,
        displayOffset = displayOffset,
        topSlopPx = topSlopPx,
    )

    override fun update(node: NovelTextRevealNode) {
        val changed = node.revealState !== revealState ||
            node.layoutHolder !== layoutHolder ||
            node.displayLength != displayLength ||
            node.displayOffset !== displayOffset ||
            node.topSlopPx != topSlopPx
        node.revealState = revealState
        node.layoutHolder = layoutHolder
        node.displayLength = displayLength
        node.displayOffset = displayOffset
        node.topSlopPx = topSlopPx
        if (changed) {
            node.invalidateDraw()
        }
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "novelTextReveal"
        properties["displayLength"] = displayLength
        properties["topSlopPx"] = topSlopPx
    }
}

private class NovelTextRevealNode(
    var revealState: NovelSpanRevealState,
    var layoutHolder: NovelTextLayoutHolder,
    var displayLength: Int,
    var displayOffset: (Int) -> Int,
    var topSlopPx: Float,
) : Modifier.Node(), DrawModifierNode {
    override val shouldAutoInvalidate: Boolean
        get() = false

    // 节点级复用绘制对象，避免 60/120fps 动画绘制热循环中频繁分配 Paint 和渐变颜色列表。
    private val layerPaint = Paint()
    private val alphaPaint = Paint()
    private val reusableFeatherColors = MutableList(FEATHER_STOP_COUNT) { Color.Black }

    override fun ContentDrawScope.draw() {
        if (displayLength <= 0) {
            drawContent()
            return
        }

        val state = revealState
        val rawLength = state.textLength
        val rawHead = state.revealedHead
        val rawFeather = state.featherChars.coerceAtLeast(1f)
        val rawBulkStart = state.bulkFadeStart
        val bulkAlpha = state.bulkFadeAlpha

        val displayHead = mapRawFloatToDisplay(rawHead, rawLength, displayLength, displayOffset)
        val displayFeather = rawFeather
        val displayBulkStart = if (rawBulkStart < rawLength) {
            displayOffset(rawBulkStart).coerceIn(0, displayLength)
        } else {
            displayLength
        }

        val hasSweep = displayHead < displayLength + displayFeather
        val hasBulkFade = displayBulkStart < displayLength && bulkAlpha < 1f

        if (!hasSweep && !hasBulkFade) {
            drawContent()
            return
        }

        val layout = layoutHolder.result
        if (layout == null || layout.layoutInput.text.length != displayLength) {
            // 布局尚未对齐的极端保护分支：未揭示前不绘制，避免出现一帧实心闪烁。
            if (hasSweep && displayHead <= 0f) return
            if (hasBulkFade && displayBulkStart == 0) {
                if (bulkAlpha > 0f) {
                    drawTiledUniformAlpha(
                        top = -topSlopPx,
                        bottom = size.height,
                        alpha = bulkAlpha,
                        alphaPaint = alphaPaint,
                    )
                }
                return
            }
            drawContent()
            return
        }

        if (hasBulkFade) {
            drawBulkFadeReveal(
                layout = layout,
                displayLength = displayLength,
                bulkStart = displayBulkStart,
                bulkAlpha = bulkAlpha,
                topSlopPx = topSlopPx,
                layerPaint = layerPaint,
                alphaPaint = alphaPaint,
            )
        } else {
            drawSweepFadeReveal(
                layout = layout,
                displayLength = displayLength,
                displayHead = displayHead,
                displayFeather = displayFeather,
                topSlopPx = topSlopPx,
                layerPaint = layerPaint,
                reusableFeatherColors = reusableFeatherColors,
            )
        }
    }
}

private fun ContentDrawScope.drawBulkFadeReveal(
    layout: TextLayoutResult,
    displayLength: Int,
    bulkStart: Int,
    bulkAlpha: Float,
    topSlopPx: Float,
    layerPaint: Paint,
    alphaPaint: Paint,
) {
    val lineCount = layout.lineCount
    if (lineCount <= 0) return

    val fullBottom = maxOf(size.height, layout.getLineBottom(lineCount - 1))
    if (bulkStart <= 0) {
        if (bulkAlpha > 0f) {
            drawTiledUniformAlpha(
                top = -topSlopPx,
                bottom = fullBottom,
                alpha = bulkAlpha,
                alphaPaint = alphaPaint,
            )
        }
        return
    }

    val safeBulkStart = bulkStart.coerceIn(0, displayLength - 1)
    val boundaryLine = layout.getLineForOffset(safeBulkStart)

    // 1. 已稳定显示的前置行，零离屏开销直接绘制。
    if (boundaryLine > 0) {
        val settledBottom = layout.getLineTop(boundaryLine)
        clipRect(
            left = -HORIZONTAL_EDGE_SLOP_PX,
            top = -topSlopPx,
            right = size.width + HORIZONTAL_EDGE_SLOP_PX,
            bottom = settledBottom,
        ) {
            this@drawBulkFadeReveal.drawContent()
        }
    }

    // 2. 边界行：若起点在行中，前段实心、后段按 bulkAlpha 淡入；否则整行归入第 3 步。
    val lineStart = layout.getLineStart(boundaryLine)
    val nextBulkLine = if (safeBulkStart > lineStart) {
        val lineTop = if (boundaryLine == 0) {
            minOf(0f, layout.getLineTop(0)) - topSlopPx
        } else {
            layout.getLineTop(boundaryLine)
        }
        val lineBottom = if (boundaryLine == lineCount - 1) {
            fullBottom
        } else {
            layout.getLineBottom(boundaryLine)
        }
        val lineRect = Rect(
            left = -HORIZONTAL_EDGE_SLOP_PX,
            top = lineTop,
            right = size.width + HORIZONTAL_EDGE_SLOP_PX,
            bottom = lineBottom,
        )
        val splitX = layout.getHorizontalPosition(safeBulkStart, usePrimaryDirection = true)
        val isRtl = layout.getParagraphDirection(lineStart.coerceIn(0, displayLength - 1)) ==
            ResolvedTextDirection.Rtl

        val canvas = drawContext.canvas
        canvas.saveLayer(lineRect, layerPaint)
        try {
            clipRect(lineRect.left, lineRect.top, lineRect.right, lineRect.bottom) {
                this@drawBulkFadeReveal.drawContent()
            }
            drawSplitAlphaMask(
                lineRect = lineRect,
                splitX = splitX,
                settledAlpha = 1f,
                trailingAlpha = bulkAlpha,
                isRtl = isRtl,
            )
        } finally {
            canvas.restore()
        }
        boundaryLine + 1
    } else {
        boundaryLine
    }

    // 3. 剩余整块淡入行，按安全高度分片离屏绘制。
    if (bulkAlpha > 0f && nextBulkLine < lineCount) {
        val bulkTop = if (nextBulkLine == 0) {
            minOf(0f, layout.getLineTop(0)) - topSlopPx
        } else {
            layout.getLineTop(nextBulkLine)
        }
        drawTiledUniformAlpha(
            top = bulkTop,
            bottom = fullBottom,
            alpha = bulkAlpha,
            alphaPaint = alphaPaint,
        )
    }
}

private fun ContentDrawScope.drawSweepFadeReveal(
    layout: TextLayoutResult,
    displayLength: Int,
    displayHead: Float,
    displayFeather: Float,
    topSlopPx: Float,
    layerPaint: Paint,
    reusableFeatherColors: MutableList<Color>,
) {
    if (displayHead <= 0f) return
    val lineCount = layout.lineCount
    if (lineCount <= 0) return

    val tailPos = displayHead - displayFeather
    val solidEndChar = floor(tailPos).toInt().coerceIn(0, displayLength)
    val visibleEndChar = ceil(displayHead).toInt().coerceIn(0, displayLength)
    if (visibleEndChar <= 0) return

    val firstFadingLine = if (solidEndChar < displayLength) {
        layout.getLineForOffset(solidEndChar)
    } else {
        lineCount
    }
    val lastFadingLine = layout.getLineForOffset((visibleEndChar - 1).coerceIn(0, displayLength - 1))
    val fullBottom = maxOf(size.height, layout.getLineBottom(lineCount - 1))

    // 1. 已完全落定的行：单次裁剪直接绘制，零离屏开销。
    if (firstFadingLine > 0) {
        val settledBottom = if (firstFadingLine < lineCount) {
            layout.getLineTop(firstFadingLine)
        } else {
            fullBottom
        }
        clipRect(
            left = -HORIZONTAL_EDGE_SLOP_PX,
            top = -topSlopPx,
            right = size.width + HORIZONTAL_EDGE_SLOP_PX,
            bottom = settledBottom,
        ) {
            this@drawSweepFadeReveal.drawContent()
        }
    }

    // 2. 羽化波前覆盖的活动行（通常仅 1~3 行）：逐行小图层施加 S 曲线柔边梯度。
    for (line in firstFadingLine..lastFadingLine) {
        val lineStart = layout.getLineStart(line)
        val lineVisibleEnd = layout.getLineEnd(line, visibleEnd = true)
        if (lineVisibleEnd <= lineStart) continue
        if (displayHead <= lineStart) continue

        val lineTop = if (line == 0) {
            minOf(0f, layout.getLineTop(0)) - topSlopPx
        } else {
            layout.getLineTop(line)
        }
        val lineBottom = if (line == lineCount - 1) {
            fullBottom
        } else {
            layout.getLineBottom(line)
        }
        val lineRect = Rect(
            left = -HORIZONTAL_EDGE_SLOP_PX,
            top = lineTop,
            right = size.width + HORIZONTAL_EDGE_SLOP_PX,
            bottom = lineBottom,
        )

        if (tailPos >= lineVisibleEnd) {
            // 该行可见字形均已位于羽化带后方，直接实心绘制。
            clipRect(lineRect.left, lineRect.top, lineRect.right, lineRect.bottom) {
                this@drawSweepFadeReveal.drawContent()
            }
            continue
        }

        val isRtl = layout.getParagraphDirection(lineStart.coerceIn(0, displayLength - 1)) ==
            ResolvedTextDirection.Rtl

        val fadeStartX: Float
        val tStart: Float
        if (tailPos <= lineStart) {
            fadeStartX = if (isRtl) layout.getLineRight(line) else layout.getLineLeft(line)
            tStart = ((displayHead - lineStart) / displayFeather).coerceIn(0f, 1f)
        } else {
            fadeStartX = charFloatToX(layout, tailPos, lineStart, lineVisibleEnd, isRtl)
            tStart = 1f
        }

        val fadeEndX: Float
        val tEnd: Float
        if (displayHead >= lineVisibleEnd) {
            fadeEndX = if (isRtl) layout.getLineLeft(line) else layout.getLineRight(line)
            tEnd = ((displayHead - lineVisibleEnd) / displayFeather).coerceIn(0f, 1f)
        } else {
            fadeEndX = charFloatToX(layout, displayHead, lineStart, lineVisibleEnd, isRtl)
            tEnd = 0f
        }

        val canvas = drawContext.canvas
        canvas.saveLayer(lineRect, layerPaint)
        try {
            clipRect(lineRect.left, lineRect.top, lineRect.right, lineRect.bottom) {
                this@drawSweepFadeReveal.drawContent()
            }
            drawLineFeatherMask(
                lineRect = lineRect,
                fadeStartX = fadeStartX,
                fadeEndX = fadeEndX,
                tStart = tStart,
                tEnd = tEnd,
                isRtl = isRtl,
                reusableFeatherColors = reusableFeatherColors,
            )
        } finally {
            canvas.restore()
        }
    }
}

private fun ContentDrawScope.drawTiledUniformAlpha(
    top: Float,
    bottom: Float,
    alpha: Float,
    alphaPaint: Paint,
) {
    if (bottom <= top || alpha <= 0f) return
    alphaPaint.alpha = alpha.coerceIn(0f, 1f)
    val canvas = drawContext.canvas
    var tileTop = top
    while (tileTop < bottom) {
        val tileBottom = (tileTop + MAX_OFFSCREEN_TILE_HEIGHT_PX).coerceAtMost(bottom)
        val tileRect = Rect(
            left = -HORIZONTAL_EDGE_SLOP_PX,
            top = tileTop,
            right = size.width + HORIZONTAL_EDGE_SLOP_PX,
            bottom = tileBottom,
        )
        canvas.saveLayer(tileRect, alphaPaint)
        try {
            clipRect(tileRect.left, tileRect.top, tileRect.right, tileRect.bottom) {
                this@drawTiledUniformAlpha.drawContent()
            }
        } finally {
            canvas.restore()
        }
        tileTop = tileBottom
    }
}

private fun ContentDrawScope.drawLineFeatherMask(
    lineRect: Rect,
    fadeStartX: Float,
    fadeEndX: Float,
    tStart: Float,
    tEnd: Float,
    isRtl: Boolean,
    reusableFeatherColors: MutableList<Color>,
) {
    val directionMatches = if (isRtl) fadeStartX >= fadeEndX else fadeStartX <= fadeEndX
    if (!directionMatches) {
        // 混排双向字符导致起止坐标反向时，退化为该行均匀过渡透明度，避免遮罩反向裁切。
        val averageAlpha = smoothstep((tStart + tEnd) * 0.5f)
        drawRect(
            color = Color.Black.copy(alpha = averageAlpha),
            topLeft = lineRect.topLeft,
            size = lineRect.size,
            blendMode = BlendMode.DstIn,
        )
        return
    }

    if (abs(fadeEndX - fadeStartX) < 1f) {
        drawSplitAlphaMask(
            lineRect = lineRect,
            splitX = fadeStartX,
            settledAlpha = smoothstep(tStart),
            trailingAlpha = smoothstep(tEnd),
            isRtl = isRtl,
        )
        return
    }

    // 5 点等距平滑 S 曲线采样，复用颜色列表避免热循环分配 Pair 数组。
    reusableFeatherColors[0] = Color.Black.copy(alpha = smoothstep(tStart))
    reusableFeatherColors[1] = Color.Black.copy(alpha = smoothstep(lerp(tStart, tEnd, 0.25f)))
    reusableFeatherColors[2] = Color.Black.copy(alpha = smoothstep(lerp(tStart, tEnd, 0.50f)))
    reusableFeatherColors[3] = Color.Black.copy(alpha = smoothstep(lerp(tStart, tEnd, 0.75f)))
    reusableFeatherColors[4] = Color.Black.copy(alpha = smoothstep(tEnd))

    val brush = Brush.linearGradient(
        colors = reusableFeatherColors,
        start = Offset(fadeStartX, 0f),
        end = Offset(fadeEndX, 0f),
        tileMode = TileMode.Clamp,
    )
    drawRect(
        brush = brush,
        topLeft = lineRect.topLeft,
        size = lineRect.size,
        blendMode = BlendMode.DstIn,
    )
}

private fun ContentDrawScope.drawSplitAlphaMask(
    lineRect: Rect,
    splitX: Float,
    settledAlpha: Float,
    trailingAlpha: Float,
    isRtl: Boolean,
) {
    val clampedSplit = splitX.coerceIn(lineRect.left, lineRect.right)
    val leftAlpha = if (isRtl) trailingAlpha else settledAlpha
    val rightAlpha = if (isRtl) settledAlpha else trailingAlpha

    if (clampedSplit > lineRect.left) {
        drawRect(
            color = Color.Black.copy(alpha = leftAlpha),
            topLeft = lineRect.topLeft,
            size = lineRect.size.copy(width = clampedSplit - lineRect.left),
            blendMode = BlendMode.DstIn,
        )
    }
    if (lineRect.right > clampedSplit) {
        drawRect(
            color = Color.Black.copy(alpha = rightAlpha),
            topLeft = Offset(clampedSplit, lineRect.top),
            size = lineRect.size.copy(width = lineRect.right - clampedSplit),
            blendMode = BlendMode.DstIn,
        )
    }
}

private fun charFloatToX(
    layout: TextLayoutResult,
    charPos: Float,
    lineStart: Int,
    lineVisibleEnd: Int,
    isRtl: Boolean,
): Float {
    val lastChar = (lineVisibleEnd - 1).coerceAtLeast(lineStart)
    val index = floor(charPos).toInt().coerceIn(lineStart, lastChar)
    val fraction = (charPos - index).coerceIn(0f, 1f)
    val box = layout.getBoundingBox(index)
    if (box.width > 0f) {
        return if (isRtl) {
            lerp(box.right, box.left, fraction)
        } else {
            lerp(box.left, box.right, fraction)
        }
    }
    return layout.getHorizontalPosition(index, usePrimaryDirection = true)
}

internal fun mapRawFloatToDisplay(
    rawPos: Float,
    rawLength: Int,
    displayLength: Int,
    displayOffset: (Int) -> Int,
): Float {
    if (rawPos <= 0f) return 0f
    if (rawLength <= 0 || displayLength <= 0) return rawPos
    if (rawPos >= rawLength) {
        // 超过原始末尾的羽化余量保持等量平移，确保完整收尾。
        return displayLength + (rawPos - rawLength)
    }
    val low = floor(rawPos).toInt().coerceIn(0, rawLength)
    val high = (low + 1).coerceAtMost(rawLength)
    val frac = (rawPos - low).coerceIn(0f, 1f)
    val displayLow = displayOffset(low).coerceIn(0, displayLength)
    val displayHigh = displayOffset(high).coerceIn(displayLow, displayLength)
    return lerp(displayLow.toFloat(), displayHigh.toFloat(), frac)
}

internal fun smoothstep(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

private fun commonPrefixLength(a: String, b: String): Int {
    val limit = minOf(a.length, b.length)
    var index = 0
    while (index < limit && a[index] == b[index]) {
        index++
    }
    return index
}

private fun NovelSpanData.revealText(): String? = when (this) {
    is NovelSpanData.Text -> value
    is NovelSpanData.Chapter -> value
    is NovelSpanData.PixivImage -> if (imageUrl.isNullOrBlank()) token else null
    is NovelSpanData.UploadedImage, NovelSpanData.NewPage -> null
}

private fun NovelSpanData.isImageSpan(): Boolean = when (this) {
    is NovelSpanData.PixivImage -> !imageUrl.isNullOrBlank()
    is NovelSpanData.UploadedImage -> true
    else -> false
}
