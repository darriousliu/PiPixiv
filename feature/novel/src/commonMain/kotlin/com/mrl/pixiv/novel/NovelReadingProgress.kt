package com.mrl.pixiv.novel

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.TextUnit
import co.touchlab.kermit.Logger
import com.mrl.pixiv.common.repository.NovelReadingProgress
import kotlin.math.roundToInt

internal fun shouldTrackNovelReadingProgress(state: NovelState): Boolean =
    !state.isTranslationRequestRunning && !state.showsTranslationSlices

// 更新下次恢复的位置，不触发当前阅读页面跳转。
internal fun NovelState.withLatestReadingProgress(
    novelId: Long,
    progress: NovelReadingProgress?,
): NovelState = if (novel?.id == novelId) copy(restoreProgress = progress) else this

internal data class ParagraphLayoutCacheKey(
    val novelId: Long?,
    val paragraphs: List<String>,
    val fontSize: Int,
    val lineHeight: TextUnit,
    val contentWidthPx: Int,
    val density: Float,
    val fontScale: Float,
    val boldText: Boolean = false,
    val firstLineIndent: Boolean = false,
    val justifiedText: Boolean = false,
)

internal fun NovelState.paragraphLayoutCacheKey(
    contentWidthPx: Int = 0,
    density: Float = 1f,
    fontScale: Float = 1f,
): ParagraphLayoutCacheKey =
    ParagraphLayoutCacheKey(
        novelId = novel?.id,
        paragraphs = paragraphs,
        fontSize = fontSize,
        lineHeight = novelReaderLineHeight(fontSize, lineSpacingSp),
        contentWidthPx = contentWidthPx,
        density = density,
        fontScale = fontScale,
        boldText = boldText,
        firstLineIndent = firstLineIndent,
        justifiedText = justifiedText,
    )

internal fun buildVisibleReadingProgress(
    listState: LazyListState,
    listModel: NovelReaderListModel,
    paragraphLayouts: Map<Int, TextLayoutResult>,
    paragraphs: List<String>
): NovelReadingProgress? {
    if (listModel.paragraphCount <= 0) return null
    val layoutInfo = listState.layoutInfo
    val firstVisibleItem = layoutInfo.visibleItemsInfo.firstOrNull() ?: return null
    if (!listModel.isParagraphListIndex(firstVisibleItem.index)) {
        return null
    }

    val textVisibleItem = layoutInfo.visibleItemsInfo.firstOrNull { itemInfo ->
        val paragraphIndex = listModel.listIndexToParagraph(itemInfo.index)
        paragraphIndex != null && paragraphLayouts[paragraphIndex] != null
    } ?: return null

    val paragraphIndex = listModel.listIndexToParagraph(textVisibleItem.index)
        ?.coerceIn(0, listModel.paragraphCount - 1)
        ?: return null
    val paragraphLayout = paragraphLayouts[paragraphIndex] ?: return null

    // 计算视口顶部相对于段落的Y坐标
    val yInParagraph = (layoutInfo.viewportStartOffset - textVisibleItem.offset)
        .coerceIn(0, textVisibleItem.size - 1)
        .toFloat()

    // 获取视口顶部对应的字符位置
    val charAtViewportTop = paragraphLayout.getOffsetForPosition(
        position = Offset(x = 0f, y = yInParagraph)
    )

    // 获取该字符所在的行号
    val lineIndex = paragraphLayout.getLineForOffset(charAtViewportTop)

    // 获取该行的第一个字符位置（行首字符）
    val lineStartChar = paragraphLayout.getLineStart(lineIndex)

    Logger.d(tag = "NovelScreen") {
        "Save: paragraphIndex=$paragraphIndex, lineIndex=$lineIndex, " +
                "lineStartChar=$lineStartChar, yInParagraph=$yInParagraph"
    }

    val paragraphHash = paragraphs[paragraphIndex].hashCode()
    return NovelReadingProgress(
        paragraphIndex = paragraphIndex,
        charIndex = lineStartChar,
        paragraphHash = paragraphHash
    )
}

internal fun buildCumulativeParagraphLengths(paragraphs: List<String>): LongArray {
    val result = LongArray(paragraphs.size + 1)
    paragraphs.forEachIndexed { index, paragraph ->
        result[index + 1] = result[index] + paragraph.length
    }
    return result
}

internal fun buildBottomReadingProgressFraction(
    listState: LazyListState,
    listModel: NovelReaderListModel,
    paragraphLayouts: Map<Int, TextLayoutResult>,
    paragraphs: List<String>,
    cumulativeParagraphLengths: LongArray,
): Float {
    if (listModel.paragraphCount <= 0 || paragraphs.isEmpty() || cumulativeParagraphLengths.size < 2) {
        return 0f
    }

    val totalTextLength = cumulativeParagraphLengths.last().coerceAtLeast(1L)
    val layoutInfo = listState.layoutInfo
    val visibleItems = layoutInfo.visibleItemsInfo
    if (visibleItems.isEmpty()) return 0f

    val paragraphStartIndex = listModel.paragraphStartIndex
    val paragraphEndIndex = listModel.paragraphEndExclusiveIndex - 1
    val viewportBottom = layoutInfo.viewportEndOffset
    val bottomParagraphItem = visibleItems.lastOrNull { itemInfo ->
        itemInfo.index in paragraphStartIndex..paragraphEndIndex &&
                itemInfo.offset < viewportBottom
    } ?: return when {
        visibleItems.last().index < paragraphStartIndex -> 0f
        visibleItems.first().index > paragraphEndIndex -> 1f
        else -> 0f
    }

    val paragraphIndex = (bottomParagraphItem.index - paragraphStartIndex)
        .coerceIn(0, listModel.paragraphCount - 1)
    val paragraphLength = paragraphs[paragraphIndex].length
    val bottomYInParagraph = viewportBottom - bottomParagraphItem.offset
    val charIndex = when {
        paragraphLength <= 0 -> 0
        bottomYInParagraph >= bottomParagraphItem.size -> paragraphLength
        else -> {
            val layout = paragraphLayouts[paragraphIndex]
            if (layout != null) {
                layout.visibleEndCharAtY(
                    y = bottomYInParagraph.toFloat(),
                    paragraphLength = paragraphLength,
                )
            } else {
                val fraction = bottomYInParagraph.toFloat() /
                        bottomParagraphItem.size.coerceAtLeast(1).toFloat()
                (paragraphLength * fraction).roundToInt().coerceIn(0, paragraphLength)
            }
        }
    }

    val textBeforeParagraph = cumulativeParagraphLengths
        .getOrElse(paragraphIndex) { 0L }
    return ((textBeforeParagraph + charIndex).toDouble() / totalTextLength)
        .toFloat()
        .coerceIn(0f, 1f)
}

private fun TextLayoutResult.visibleEndCharAtY(
    y: Float,
    paragraphLength: Int,
): Int {
    if (paragraphLength <= 0) return 0
    if (y >= size.height) return paragraphLength

    val maxY = (size.height - 1).coerceAtLeast(0).toFloat()
    val offset = getOffsetForPosition(
        position = Offset(x = 0f, y = y.coerceIn(0f, maxY))
    )
    val lineIndex = getLineForOffset(offset)
    return getLineEnd(lineIndex, visibleEnd = true).coerceIn(0, paragraphLength)
}
