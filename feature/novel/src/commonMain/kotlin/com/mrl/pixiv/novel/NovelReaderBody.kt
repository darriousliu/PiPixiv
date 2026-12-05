package com.mrl.pixiv.novel

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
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
import org.jetbrains.compose.resources.stringResource

// 中文正文的基础行高比例，用户设置的行距在此基础上增减。
private const val NOVEL_READER_LINE_HEIGHT_RATIO = 1.75f

internal val novelReaderParagraphHorizontalPadding = 16.dp

internal fun novelReaderLineHeight(fontSize: Int, lineSpacingSp: Int): TextUnit =
    (fontSize * NOVEL_READER_LINE_HEIGHT_RATIO + lineSpacingSp)
        .coerceAtLeast(fontSize.toFloat()).sp

@Composable
internal fun NovelTranslationLoading(
    centered: Boolean,
    modifier: Modifier = Modifier,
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
        CircularWavyProgressIndicator(modifier = Modifier.size(32.dp))
        Text(
            text = stringResource(RStrings.ai_translation_in_progress),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
) {
    val paragraphModifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = novelReaderParagraphHorizontalPadding)
    val onTextLayout = { layoutResult: TextLayoutResult ->
        onParagraphTextLayout(paragraphIndex, layoutResult)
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
        val isWidthAtLeastMedium = currentPaneLayoutInfo().sizeClass.isWidthAtLeastMedium
        Box(modifier = paragraphModifier, contentAlignment = Alignment.TopCenter) {
            // 阅读进度按段落的文字布局定位，图片段落也回报一个不可见字符的布局。
            HiddenParagraphText(onTextLayout = onTextLayout)
            NovelParagraphImage(
                image = image,
                // 平板与桌面上图片居中，占正文列宽的 75%
                widthFraction = if (isWidthAtLeastMedium) 0.75f else 1f,
            )
        }
        return
    }

    val linkColor = MaterialTheme.colorScheme.primary
    val textStyle = MaterialTheme.typography.bodyLarge.copy(
        fontSize = fontSize.sp,
        lineHeight = novelReaderLineHeight(fontSize, lineSpacingSp)
    )
    val annotatedText = remember(span, linkColor, onLinkClick) {
        buildParagraphText(span = span, linkColor = linkColor, onLinkClick = onLinkClick)
    }
    val textModifier = paragraphModifier.combinedClickable(
        interactionSource = null,
        indication = null,
        onClick = onContentClick
    )

    val paragraphContent: @Composable () -> Unit = {
        if (annotatedText.text.isBlank()) {
            HiddenParagraphText(onTextLayout = onTextLayout, modifier = textModifier)
        } else {
            Text(
                text = annotatedText,
                style = textStyle,
                onTextLayout = onTextLayout,
                modifier = textModifier,
            )
        }
    }

    if (span is NovelSpanData.Text || span is NovelSpanData.JumpUri) {
        SelectionContainer(content = paragraphContent)
    } else {
        paragraphContent()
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

private fun buildParagraphText(
    span: NovelSpanData,
    linkColor: Color,
    onLinkClick: (String) -> Unit,
): AnnotatedString = buildAnnotatedString {
    when (span) {
        is NovelSpanData.Text -> append(span.value)
        is NovelSpanData.JumpUri -> {
            val start = length
            append(span.value)
            addStyle(
                style = SpanStyle(
                    color = linkColor,
                    textDecoration = TextDecoration.Underline
                ),
                start = start,
                end = length
            )
            addLink(
                url = LinkAnnotation.Url(span.url) { onLinkClick(span.url) },
                start = start,
                end = length
            )
        }

        // 没有图片地址时显示原始标记
        is NovelSpanData.PixivImage -> append(span.token)
        is NovelSpanData.UploadedImage -> append(span.url)
        NovelSpanData.NewPage -> append("\n")
    }
}
