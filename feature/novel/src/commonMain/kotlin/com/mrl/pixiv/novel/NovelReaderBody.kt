package com.mrl.pixiv.novel

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastMedium
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.ai_translation_in_progress
import com.mrl.pixiv.strings.ai_translation_interrupted_cached
import com.mrl.pixiv.strings.ai_translation_interrupted_translated
import com.mrl.pixiv.strings.ai_translation_resume
import com.mrl.pixiv.strings.page_index
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

// 中文正文的基础行高比例，用户设置的行距在此基础上增减。
private const val NOVEL_READER_LINE_HEIGHT_RATIO = 1.75f

internal val novelReaderParagraphHorizontalPadding = 16.dp

internal fun novelReaderLineHeight(fontSize: Int, lineSpacingSp: Int): TextUnit =
    (fontSize * NOVEL_READER_LINE_HEIGHT_RATIO + lineSpacingSp)
        .coerceAtLeast(fontSize.toFloat()).sp

@Composable
internal fun NovelTranslationStatus(
    centered: Boolean,
    modifier: Modifier = Modifier,
    interrupted: NovelTranslationPresentation.Interrupted? = null,
    onResume: () -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (centered) {
                    Modifier.heightIn(min = 240.dp)
                } else {
                    Modifier.padding(vertical = 24.dp)
                }
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        if (interrupted == null) {
            CircularWavyProgressIndicator(modifier = Modifier.size(32.dp))
            Text(
                text = stringResource(RStrings.ai_translation_in_progress),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            val progress = if (interrupted.prefixChunks > 0) {
                stringResource(
                    RStrings.ai_translation_interrupted_translated,
                    interrupted.prefixChunks,
                    interrupted.totalChunks,
                )
            } else {
                stringResource(
                    RStrings.ai_translation_interrupted_cached,
                    interrupted.draftChunks,
                    interrupted.totalChunks,
                )
            }
            FlowRow(
                modifier = Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = progress,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onResume) {
                    Text(text = stringResource(RStrings.ai_translation_resume))
                }
            }
        }
    }
}

/**
 * 正文段落共享的排版与主题配置，在 LazyColumn 外层解析一次并下传，避免每个列表项重复查询 CompositionLocal。
 */
internal data class NovelParagraphStyleConfig(
    val bodyStyle: TextStyle,
    val chapterStyle: TextStyle,
    val bodyAnnotationStyle: TextStyle,
    val chapterAnnotationStyle: TextStyle,
    val bodyGlyphAscentPx: Float,
    val chapterGlyphAscentPx: Float,
    val bodyTopSlopPx: Float,
    val chapterTopSlopPx: Float,
    val linkColor: Color,
    val imageWidthFraction: Float,
)

@Composable
internal fun rememberNovelParagraphStyleConfig(
    fontSize: Int,
    lineSpacingSp: Int,
): NovelParagraphStyleConfig {
    val density = LocalDensity.current
    val baseBody = MaterialTheme.typography.bodyLarge
    val linkColor = MaterialTheme.colorScheme.primary
    val contentColor = LocalContentColor.current
    val isWidthAtLeastMedium = currentPaneLayoutInfo().sizeClass.isWidthAtLeastMedium
    return remember(
        fontSize,
        lineSpacingSp,
        density,
        baseBody,
        linkColor,
        contentColor,
        isWidthAtLeastMedium,
    ) {
        val bodyStyle = baseBody.copy(
            fontSize = fontSize.sp,
            lineHeight = novelReaderLineHeight(fontSize, lineSpacingSp),
        )
        val chapterFontSize = (fontSize * NovelParagraphKind.Chapter.fontScale).roundToInt()
        val chapterStyle = baseBody.copy(
            fontSize = chapterFontSize.sp,
            lineHeight = novelReaderLineHeight(chapterFontSize, lineSpacingSp),
            fontWeight = FontWeight.Bold,
        )
        val bodyAnnotationFontSize = (fontSize * ANNOTATION_FONT_SCALE).sp
        val chapterAnnotationFontSize = (chapterFontSize * ANNOTATION_FONT_SCALE).sp
        val annotationLineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.Both,
        )
        val bodyAnnotationStyle = bodyStyle.copy(
            color = bodyStyle.color.takeOrElse { contentColor },
            fontSize = bodyAnnotationFontSize,
            lineHeight = bodyAnnotationFontSize,
            lineHeightStyle = annotationLineHeightStyle,
        )
        val chapterAnnotationStyle = chapterStyle.copy(
            color = chapterStyle.color.takeOrElse { contentColor },
            fontSize = chapterAnnotationFontSize,
            lineHeight = chapterAnnotationFontSize,
            lineHeightStyle = annotationLineHeightStyle,
        )
        with(density) {
            NovelParagraphStyleConfig(
                bodyStyle = bodyStyle,
                chapterStyle = chapterStyle,
                bodyAnnotationStyle = bodyAnnotationStyle,
                chapterAnnotationStyle = chapterAnnotationStyle,
                bodyGlyphAscentPx = fontSize.sp.toPx() * GLYPH_ASCENT_RATIO,
                chapterGlyphAscentPx = chapterFontSize.sp.toPx() * GLYPH_ASCENT_RATIO,
                bodyTopSlopPx = fontSize.sp.toPx() * ANNOTATION_FONT_SCALE,
                chapterTopSlopPx = chapterFontSize.sp.toPx() * ANNOTATION_FONT_SCALE,
                linkColor = linkColor,
                imageWidthFraction = if (isWidthAtLeastMedium) 0.75f else 1f,
            )
        }
    }
}

@Composable
internal fun NovelParagraph(
    paragraphIndex: Int,
    fontSize: Int,
    lineSpacingSp: Int,
    span: NovelSpanData,
    onParagraphTextLayout: (Int, TextLayoutResult) -> Unit,
    onContentClick: () -> Unit,
    onPixivImageClick: (Long) -> Unit,
    onUploadedImageClick: (String) -> Unit,
    onLinkClick: (String) -> Unit,
    onPageJump: (Int) -> Unit,
    modifier: Modifier = Modifier,
    styleConfig: NovelParagraphStyleConfig? = null,
    selectable: Boolean = true,
    revealState: NovelSpanRevealState? = null,
) {
    val resolvedStyleConfig = styleConfig ?: rememberNovelParagraphStyleConfig(fontSize, lineSpacingSp)
    val paragraphModifier = modifier
        .fillMaxWidth()
        .padding(horizontal = novelReaderParagraphHorizontalPadding)
    val onTextLayout: (TextLayoutResult) -> Unit = remember(onParagraphTextLayout, paragraphIndex) {
        { layoutResult -> onParagraphTextLayout(paragraphIndex, layoutResult) }
    }

    val image = when (span) {
        is NovelSpanData.PixivImage -> span.imageUrl?.takeIf { it.isNotBlank() }?.let { url ->
            NovelParagraphImageData(url, span.token) { onPixivImageClick(span.illustId) }
        }

        is NovelSpanData.UploadedImage ->
            NovelParagraphImageData(span.url, span.url) { onUploadedImageClick(span.previewUrl) }

        else -> null
    }
    if (image != null) {
        Box(
            modifier = paragraphModifier.novelImageReveal(revealState),
            contentAlignment = Alignment.TopCenter,
        ) {
            // 阅读进度按段落的文字布局定位，图片段落也回报一个不可见字符的布局。
            HiddenParagraphText(onTextLayout = onTextLayout)
            NovelParagraphImage(
                image = image,
                // 平板与桌面上图片居中，占正文列宽的 75%
                widthFraction = resolvedStyleConfig.imageWidthFraction,
            )
        }
        return
    }

    val textModifier = paragraphModifier.combinedClickable(
        interactionSource = null,
        indication = null,
        onClick = onContentClick
    )
    when (span) {
        is NovelSpanData.Text -> NovelTextParagraph(
            value = span.value,
            marks = span.marks,
            kind = NovelParagraphKind.Body,
            styleConfig = resolvedStyleConfig,
            onTextLayout = onTextLayout,
            onLinkClick = onLinkClick,
            onPageJump = onPageJump,
            modifier = textModifier,
            selectable = selectable,
            revealState = revealState,
        )

        is NovelSpanData.Chapter -> NovelTextParagraph(
            value = span.value,
            marks = span.marks,
            kind = NovelParagraphKind.Chapter,
            styleConfig = resolvedStyleConfig,
            onTextLayout = onTextLayout,
            onLinkClick = onLinkClick,
            onPageJump = onPageJump,
            modifier = textModifier,
            selectable = selectable,
            revealState = revealState,
        )

        // 没有图片地址时显示原始标记
        is NovelSpanData.PixivImage -> NovelTextParagraph(
            value = span.token,
            marks = emptyList(),
            kind = NovelParagraphKind.Body,
            styleConfig = resolvedStyleConfig,
            onTextLayout = onTextLayout,
            onLinkClick = onLinkClick,
            onPageJump = onPageJump,
            modifier = textModifier,
            selectable = selectable,
            revealState = revealState,
        )

        is NovelSpanData.UploadedImage, NovelSpanData.NewPage ->
            HiddenParagraphText(onTextLayout = onTextLayout, modifier = textModifier)
    }
}

private enum class NovelParagraphKind(val fontScale: Float) {
    Body(1f),

    // 章节标题加大加粗
    Chapter(1.25f),
}

@Composable
private fun NovelTextParagraph(
    value: String,
    marks: List<NovelTextMark>,
    kind: NovelParagraphKind,
    styleConfig: NovelParagraphStyleConfig,
    onTextLayout: (TextLayoutResult) -> Unit,
    onLinkClick: (String) -> Unit,
    onPageJump: (Int) -> Unit,
    modifier: Modifier = Modifier,
    selectable: Boolean = true,
    revealState: NovelSpanRevealState? = null,
) {
    if (value.isBlank()) {
        if (selectable) {
            SelectionContainer {
                HiddenParagraphText(onTextLayout = onTextLayout, modifier = modifier)
            }
        } else {
            HiddenParagraphText(onTextLayout = onTextLayout, modifier = modifier)
        }
        return
    }

    val textStyle = when (kind) {
        NovelParagraphKind.Body -> styleConfig.bodyStyle
        NovelParagraphKind.Chapter -> styleConfig.chapterStyle
    }
    val linkColor = styleConfig.linkColor
    val pageLabels = if (marks.isEmpty()) {
        emptyMap()
    } else {
        marks.filterIsInstance<NovelTextMark.PageJump>()
            .associate { it.page to stringResource(RStrings.page_index, it.page) }
    }
    val richText = remember(value, marks, linkColor, pageLabels, onLinkClick, onPageJump) {
        buildNovelRichText(
            value = value,
            marks = marks,
            linkColor = linkColor,
            pageLabels = pageLabels,
            onLinkClick = onLinkClick,
            onPageJump = onPageJump,
        )
    }
    val layoutHolder = remember { NovelTextLayoutHolder() }
    val topSlopPx = if (richText.annotations.isEmpty()) {
        0f
    } else {
        when (kind) {
            NovelParagraphKind.Body -> styleConfig.bodyTopSlopPx
            NovelParagraphKind.Chapter -> styleConfig.chapterTopSlopPx
        }
    }
    val revealModifier = if (revealState == null) {
        Modifier
    } else {
        Modifier.novelTextReveal(
            revealState = revealState,
            layoutHolder = layoutHolder,
            displayLength = richText.text.length,
            displayOffset = richText.displayOffset,
            topSlopPx = topSlopPx,
        )
    }
    val annotationModifier = if (richText.annotations.isEmpty()) {
        Modifier
    } else {
        val measurer = rememberTextMeasurer()
        val annotationStyle = when (kind) {
            NovelParagraphKind.Body -> styleConfig.bodyAnnotationStyle
            NovelParagraphKind.Chapter -> styleConfig.chapterAnnotationStyle
        }
        val glyphAscentPx = when (kind) {
            NovelParagraphKind.Body -> styleConfig.bodyGlyphAscentPx
            NovelParagraphKind.Chapter -> styleConfig.chapterGlyphAscentPx
        }
        val annotationCache = remember(richText, annotationStyle, glyphAscentPx) {
            PlacedAnnotationCache()
        }
        Modifier.drawWithContent {
            drawContent()
            val currentLayout = layoutHolder.result
            if (currentLayout != null &&
                currentLayout.layoutInput.text.length == richText.text.length
            ) {
                if (annotationCache.layout !== currentLayout) {
                    annotationCache.layout = currentLayout
                    annotationCache.placed = placeAnnotations(
                        layout = currentLayout,
                        annotations = richText.annotations,
                        measurer = measurer,
                        style = annotationStyle,
                        glyphAscent = glyphAscentPx,
                    )
                }
                annotationCache.placed.forEach { drawText(it.layout, topLeft = it.topLeft) }
            }
        }
    }

    val textContent: @Composable () -> Unit = {
        Text(
            text = richText.text,
            style = textStyle,
            onTextLayout = {
                layoutHolder.result = it
                onTextLayout(it)
            },
            // 揭示遮罩位于注音修饰符外层，使正文与注音/傍点共用同一柔边羽化渐变。
            modifier = modifier.then(revealModifier).then(annotationModifier),
        )
    }
    if (selectable) {
        SelectionContainer { textContent() }
    } else {
        textContent()
    }
}

@Composable
private fun HiddenParagraphText(
    onTextLayout: (TextLayoutResult) -> Unit,
    modifier: Modifier = Modifier,
) {
    Text(
        text = "\u200B",
        style = TextStyle(fontSize = 1.sp, lineHeight = 1.sp),
        color = Color.Transparent,
        onTextLayout = onTextLayout,
        modifier = modifier,
    )
}

private class NovelParagraphImageData(
    val url: String,
    val contentDescription: String,
    val onClick: () -> Unit,
)

@Composable
private fun NovelParagraphImage(
    image: NovelParagraphImageData,
    widthFraction: Float,
) {
    var painterState by remember(image.url) {
        mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty)
    }
    val loaded = painterState is AsyncImagePainter.State.Success
    Box(
        modifier = Modifier
            .fillMaxWidth(widthFraction)
            // 加载完成前不知道图片比例，先占一个 4:3 的位置。
            .then(if (loaded) Modifier else Modifier.aspectRatio(4f / 3f))
            .combinedClickable(
                interactionSource = null,
                indication = null,
                onClick = image.onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = image.url,
            contentDescription = image.contentDescription,
            contentScale = ContentScale.FillWidth,
            onState = { painterState = it },
            modifier = Modifier.fillMaxWidth(),
        )
        if (!loaded) {
            Icon(
                imageVector = if (painterState is AsyncImagePainter.State.Error) {
                    Icons.Rounded.ErrorOutline
                } else {
                    Icons.Rounded.Refresh
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// 注音和傍点的字号是正文的一半
private const val ANNOTATION_FONT_SCALE = 0.5f

// 汉字字形顶部到基线的距离约为字号的 0.88 倍，注音和傍点画在这之上。
private const val GLYPH_ASCENT_RATIO = 0.88f

/** [annotations] 只有注音和傍点，位置已换算到 [text] 上。 */
private class NovelRichText(
    val text: AnnotatedString,
    val annotations: List<NovelTextMark>,
    val displayOffset: (Int) -> Int,
)

private fun buildNovelRichText(
    value: String,
    marks: List<NovelTextMark>,
    linkColor: Color,
    pageLabels: Map<Int, String>,
    onLinkClick: (String) -> Unit,
    onPageJump: (Int) -> Unit,
): NovelRichText {
    // 页码跳转在段落文字里只占页码，显示时换成「第 N 页」，后面标记的位置随之后移。
    val jumps = marks.filterIsInstance<NovelTextMark.PageJump>().sortedBy { it.start }
    fun labelOf(jump: NovelTextMark.PageJump): String =
        pageLabels[jump.page] ?: value.substring(jump.start, jump.end)

    fun displayOffset(offset: Int): Int {
        var shift = 0
        for (jump in jumps) {
            if (jump.end > offset) break
            shift += labelOf(jump).length - (jump.end - jump.start)
        }
        return offset + shift
    }

    val linkStyle = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)
    val annotations = mutableListOf<NovelTextMark>()
    val text = buildAnnotatedString {
        var cursor = 0
        jumps.forEach { jump ->
            append(value, cursor, jump.start)
            append(labelOf(jump))
            cursor = jump.end
        }
        append(value, cursor, value.length)

        marks.forEach { mark ->
            val start = displayOffset(mark.start)
            val end = displayOffset(mark.end)
            when (mark) {
                is NovelTextMark.Bold -> addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, end)
                is NovelTextMark.Italic -> addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, end)
                is NovelTextMark.Link -> {
                    addStyle(linkStyle, start, end)
                    addLink(LinkAnnotation.Url(mark.url) { onLinkClick(mark.url) }, start, end)
                }

                is NovelTextMark.PageJump -> {
                    addStyle(linkStyle, start, end)
                    addLink(
                        LinkAnnotation.Clickable("page:${mark.page}") { onPageJump(mark.page) },
                        start,
                        end
                    )
                }

                is NovelTextMark.Ruby -> annotations += mark.copy(start = start, end = end)
                is NovelTextMark.Emphasis -> annotations += mark.copy(start = start, end = end)
            }
        }
    }
    return NovelRichText(text, annotations, ::displayOffset)
}

private class PlacedAnnotation(
    val layout: TextLayoutResult,
    val topLeft: Offset,
)

private class PlacedAnnotationCache {
    var layout: TextLayoutResult? = null
    var placed: List<PlacedAnnotation> = emptyList()
}

/** 傍点放在每个字上方，注音居中放在正文上方；注音跨行时只放在第一行那一段上。 */
private fun placeAnnotations(
    layout: TextLayoutResult,
    annotations: List<NovelTextMark>,
    measurer: TextMeasurer,
    style: TextStyle,
    glyphAscent: Float,
): List<PlacedAnnotation> {
    val text = layout.layoutInput.text.text
    val placed = mutableListOf<PlacedAnnotation>()
    fun place(label: TextLayoutResult, centerX: Float, offset: Int) {
        val glyphTop = layout.getLineBaseline(layout.getLineForOffset(offset)) - glyphAscent
        placed += PlacedAnnotation(
            layout = label,
            topLeft = Offset(centerX - label.size.width / 2f, glyphTop - label.size.height),
        )
    }

    annotations.forEach { annotation ->
        val start = annotation.start.coerceAtMost(text.length)
        val end = annotation.end.coerceAtMost(text.length)
        if (start >= end) return@forEach
        when (annotation) {
            is NovelTextMark.Emphasis -> {
                val label = measurer.measure(annotation.mark, style)
                for (offset in start until end) {
                    val char = text[offset]
                    if (char.isWhitespace() || char.isLowSurrogate()) continue
                    place(label, layout.getBoundingBox(offset).center.x, offset)
                }
            }

            is NovelTextMark.Ruby -> {
                val label = measurer.measure(annotation.reading, style)
                val line = layout.getLineForOffset(start)
                val segmentEnd = minOf(end, layout.getLineEnd(line, visibleEnd = true))
                    .coerceAtLeast(start + 1)
                val left = layout.getBoundingBox(start).left
                val right = layout.getBoundingBox(segmentEnd - 1).right
                place(label, (left + right) / 2f, start)
            }

            else -> Unit
        }
    }
    return placed
}
