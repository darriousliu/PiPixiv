package com.mrl.pixiv.novel

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.ParagraphStyle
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastMedium
import com.mrl.pixiv.common.repository.NovelTranslationFailureKind
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.ai_translation_error_content_filtered
import com.mrl.pixiv.strings.ai_translation_in_progress
import com.mrl.pixiv.strings.ai_translation_interrupted_cached
import com.mrl.pixiv.strings.ai_translation_interrupted_translated
import com.mrl.pixiv.strings.ai_translation_resume
import com.mrl.pixiv.strings.novel_mixed_offline_divider
import com.mrl.pixiv.strings.novel_refusal_complete_with_offline
import com.mrl.pixiv.strings.novel_refusal_switch_model_retranslate
import com.mrl.pixiv.strings.novel_save_embedded_image
import com.mrl.pixiv.strings.page_index
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

// 中文正文的基础行高比例，用户设置的行距在此基础上增减。
private const val NOVEL_READER_LINE_HEIGHT_RATIO = 1.75f

internal val novelReaderParagraphHorizontalPadding = 16.dp

internal fun novelReaderLineHeight(fontSize: Int, lineSpacingSp: Int): TextUnit =
    (fontSize * NOVEL_READER_LINE_HEIGHT_RATIO + lineSpacingSp)
        .coerceAtLeast(fontSize.toFloat()).sp

/** 判断一行文本是否需要首行缩进：自动跳过空白行、已有全角/半角缩进及常见对话引号开头。 */
internal fun shouldIndentNovelLine(line: String): Boolean {
    if (line.isBlank()) return false
    val first = line[0]
    return first != '\u3000' &&
        first != ' ' &&
        first != '\t' &&
        first != '「' &&
        first != '『' &&
        first != '“' &&
        first != '”' &&
        first != '"' &&
        first != '（' &&
        first != '(' &&
        first != '《' &&
        first != '【'
}

@Composable
internal fun NovelTranslationStatus(
    centered: Boolean,
    modifier: Modifier = Modifier,
    interrupted: NovelTranslationPresentation.Interrupted? = null,
    onResume: () -> Unit = {},
    onSwitchModelRetranslate: (() -> Unit)? = null,
    onCompleteRemainingOffline: (() -> Unit)? = null,
    statusText: String? = null,
) {
    val isContentFiltered = interrupted?.failureKind == NovelTranslationFailureKind.CONTENT_FILTERED
    val progress = statusText ?: interrupted?.let {
        when {
            it.prefixChunks > 0 ->
                stringResource(RStrings.ai_translation_interrupted_translated, it.prefixChunks, it.totalChunks)

            it.draftChunks > 0 ->
                stringResource(RStrings.ai_translation_interrupted_cached, it.draftChunks, it.totalChunks)

            isContentFiltered ->
                stringResource(RStrings.ai_translation_error_content_filtered)

            else ->
                stringResource(RStrings.ai_translation_interrupted_cached, it.draftChunks, it.totalChunks)
        }
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                when {
                    centered -> Modifier.heightIn(min = 240.dp)
                    statusText != null -> Modifier
                    else -> Modifier.padding(vertical = 24.dp)
                }
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        if (progress == null) {
            CircularWavyProgressIndicator(modifier = Modifier.size(32.dp))
            Text(
                text = stringResource(RStrings.ai_translation_in_progress),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (isContentFiltered && (onSwitchModelRetranslate != null || onCompleteRemainingOffline != null)) {
            Text(
                text = progress,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            FlowRow(
                modifier = Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (onCompleteRemainingOffline != null) {
                    FilledTonalButton(onClick = onCompleteRemainingOffline) {
                        Text(text = stringResource(RStrings.novel_refusal_complete_with_offline))
                    }
                }
                if (onSwitchModelRetranslate != null) {
                    TextButton(onClick = onSwitchModelRetranslate) {
                        Text(text = stringResource(RStrings.novel_refusal_switch_model_retranslate))
                    }
                }
            }
        } else {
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

/** 混合译文中 AI 与离线衔接边界的轻量提示条。 */
@Composable
internal fun NovelMixedTranslationDivider(
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = novelReaderParagraphHorizontalPadding, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.outlineVariant,
        )
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
            Text(
                text = stringResource(RStrings.novel_mixed_offline_divider),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.outlineVariant,
        )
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
    val boldText: Boolean = false,
    val firstLineIndent: Boolean = false,
    val justifiedText: Boolean = false,
)

@Composable
internal fun rememberNovelParagraphStyleConfig(
    fontSize: Int,
    lineSpacingSp: Int,
    boldText: Boolean = false,
    firstLineIndent: Boolean = false,
    justifiedText: Boolean = false,
): NovelParagraphStyleConfig {
    val density = LocalDensity.current
    val baseBody = MaterialTheme.typography.bodyLarge
    val linkColor = MaterialTheme.colorScheme.primary
    val contentColor = LocalContentColor.current
    val isWidthAtLeastMedium = currentPaneLayoutInfo().sizeClass.isWidthAtLeastMedium
    return remember(
        fontSize,
        lineSpacingSp,
        boldText,
        firstLineIndent,
        justifiedText,
        density,
        baseBody,
        linkColor,
        contentColor,
        isWidthAtLeastMedium,
    ) {
        // 粗体正文使用 Medium，使 [b:] 粗体强调与章节标题仍可清晰区分。
        val bodyWeight = if (boldText) FontWeight.Medium else baseBody.fontWeight
        val bodyStyle = baseBody.copy(
            fontSize = fontSize.sp,
            lineHeight = novelReaderLineHeight(fontSize, lineSpacingSp),
            fontWeight = bodyWeight,
            textAlign = if (justifiedText) TextAlign.Justify else TextAlign.Start,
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
                boldText = boldText,
                firstLineIndent = firstLineIndent,
                justifiedText = justifiedText,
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
    onSaveUploadedImage: ((String) -> Unit)? = null,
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
            NovelParagraphImageData(
                url = url,
                contentDescription = span.token,
                onClick = { onPixivImageClick(span.illustId) },
                onSaveClick = null,
            )
        }

        is NovelSpanData.UploadedImage ->
            NovelParagraphImageData(
                url = span.url,
                contentDescription = span.url,
                onClick = { onUploadedImageClick(span.previewUrl) },
                onSaveClick = onSaveUploadedImage?.let { save -> { save(span.previewUrl) } },
            )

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
    val applyFirstLineIndent = kind == NovelParagraphKind.Body && styleConfig.firstLineIndent
    val emphasisBoldWeight = if (kind == NovelParagraphKind.Body && styleConfig.boldText) {
        FontWeight.ExtraBold
    } else {
        FontWeight.Bold
    }
    val pageLabels = if (marks.isEmpty()) {
        emptyMap()
    } else {
        marks.filterIsInstance<NovelTextMark.PageJump>()
            .associate { it.page to stringResource(RStrings.page_index, it.page) }
    }
    val richText = remember(
        value,
        marks,
        linkColor,
        pageLabels,
        onLinkClick,
        onPageJump,
        applyFirstLineIndent,
        emphasisBoldWeight,
    ) {
        buildNovelRichText(
            value = value,
            marks = marks,
            linkColor = linkColor,
            pageLabels = pageLabels,
            onLinkClick = onLinkClick,
            onPageJump = onPageJump,
            firstLineIndent = applyFirstLineIndent,
            boldMarkWeight = emphasisBoldWeight,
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
    val onSaveClick: (() -> Unit)?,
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
        } else if (image.onSaveClick != null) {
            // 浮在图片角落的快捷保存按钮沿用中性容器底色，不抢占画面。
            FilledTonalIconButton(
                onClick = image.onSaveClick,
                shapes = IconButtonDefaults.shapes(),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = stringResource(RStrings.novel_save_embedded_image),
                )
            }
        }
    }
}

// 注音和傍点的字号是正文的一半
private const val ANNOTATION_FONT_SCALE = 0.5f

// 汉字字形顶部到基线的距离约为字号的 0.88 倍，注音和傍点画在这之上。
private const val GLYPH_ASCENT_RATIO = 0.88f

private val FirstLineIndentParagraphStyle = ParagraphStyle(
    textIndent = TextIndent(firstLine = 2.em),
)

private val PlainParagraphStyle = ParagraphStyle(
    textIndent = TextIndent.None,
)

/** [annotations] 只有注音和傍点，位置已换算到 [text] 上。 */
internal class NovelRichText(
    val text: AnnotatedString,
    val annotations: List<NovelTextMark>,
    val displayOffset: (Int) -> Int,
)

internal fun buildNovelRichText(
    value: String,
    marks: List<NovelTextMark>,
    linkColor: Color,
    pageLabels: Map<Int, String>,
    onLinkClick: (String) -> Unit,
    onPageJump: (Int) -> Unit,
    firstLineIndent: Boolean = false,
    boldMarkWeight: FontWeight = FontWeight.Bold,
): NovelRichText {
    // 页码跳转在段落文字里只占页码，显示时换成「第 N 页」，后面标记的位置随之后移。
    val jumps = marks.filterIsInstance<NovelTextMark.PageJump>().sortedBy { it.start }
    fun labelOf(jump: NovelTextMark.PageJump): String =
        pageLabels[jump.page] ?: value.substring(jump.start, jump.end)

    fun jumpDisplayOffset(offset: Int): Int {
        var shift = 0
        for (jump in jumps) {
            if (jump.end > offset) break
            shift += labelOf(jump).length - (jump.end - jump.start)
        }
        return offset + shift
    }

    val expandedText = buildString(value.length + jumps.size * 4) {
        var cursor = 0
        jumps.forEach { jump ->
            append(value, cursor, jump.start)
            append(labelOf(jump))
            cursor = jump.end
        }
        append(value, cursor, value.length)
    }

    // 开启首行缩进时，在替换 [jump:N] 后的显示文本上划分 ParagraphStyle：
    // Compose 的 ParagraphStyle 边界本身会强制换段，因此仅在「后接非空行」的换行处切分并省略该单个 '\n'，
    // 连续空行、行首空行与行尾换行均保留原始 '\n'，避免产生多余空行或合并连续空行，
    // 同时维护精确的显示位置偏移映射，保证注音、傍点、链接和流式揭示位置零错位。
    val omittedNewlines = ArrayList<Int>()
    val paragraphRanges = ArrayList<Triple<Int, Int, Boolean>>()
    val renderedText = if (!firstLineIndent) {
        expandedText
    } else {
        buildString(expandedText.length) {
            var segmentStart = 0
            var segmentIndent = shouldIndentNovelLine(
                expandedText.substring(
                    0,
                    expandedText.indexOf('\n').let { if (it == -1) expandedText.length else it },
                )
            )
            var cursor = 0
            val totalLength = expandedText.length
            while (cursor <= totalLength) {
                val nlIndex = expandedText.indexOf('\n', cursor)
                if (nlIndex == -1) {
                    append(expandedText, cursor, totalLength)
                    paragraphRanges.add(Triple(segmentStart, length, segmentIndent))
                    break
                }
                append(expandedText, cursor, nlIndex)
                val nextLineStart = nlIndex + 1
                val nextNl = expandedText.indexOf('\n', nextLineStart)
                val nextLineEnd = if (nextNl == -1) totalLength else nextNl
                if (nextLineEnd > nextLineStart) {
                    // 下一行非空：在此处结束当前段落并省略这个 '\n'，由 ParagraphStyle 边界承接换行。
                    paragraphRanges.add(Triple(segmentStart, length, segmentIndent))
                    omittedNewlines.add(nlIndex)
                    segmentStart = length
                    segmentIndent = shouldIndentNovelLine(
                        expandedText.substring(nextLineStart, nextLineEnd),
                    )
                } else {
                    // 下一行为空行或位于文末：保留该 '\n' 以精确保持空行数。
                    append('\n')
                }
                cursor = nextLineStart
            }
        }
    }

    fun displayOffset(rawOffset: Int): Int {
        val afterJump = jumpDisplayOffset(rawOffset)
        if (omittedNewlines.isEmpty()) return afterJump
        // 二分统计 afterJump 之前被省略的换行符个数。
        var low = 0
        var high = omittedNewlines.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (omittedNewlines[mid] < afterJump) low = mid + 1 else high = mid
        }
        return (afterJump - low).coerceIn(0, renderedText.length)
    }

    val linkStyle = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)
    val annotations = mutableListOf<NovelTextMark>()
    val text = buildAnnotatedString {
        append(renderedText)

        if (firstLineIndent && paragraphRanges.isNotEmpty()) {
            paragraphRanges.forEach { (start, end, indent) ->
                addStyle(
                    style = if (indent) FirstLineIndentParagraphStyle else PlainParagraphStyle,
                    start = start,
                    end = end,
                )
            }
        }

        marks.forEach { mark ->
            val start = displayOffset(mark.start)
            val end = displayOffset(mark.end)
            if (start > end) return@forEach
            when (mark) {
                is NovelTextMark.Bold -> addStyle(SpanStyle(fontWeight = boldMarkWeight), start, end)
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
