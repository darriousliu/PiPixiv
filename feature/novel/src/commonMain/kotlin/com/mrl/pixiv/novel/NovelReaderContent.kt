package com.mrl.pixiv.novel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastMedium
import com.mrl.pixiv.common.compose.theme.groupContainer
import com.mrl.pixiv.common.compose.ui.CommentEntryGroup
import com.mrl.pixiv.common.compose.ui.TagItem
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.compose.ui.image.UserAvatar
import com.mrl.pixiv.common.compose.ui.novel.novelCaptionToAnnotatedString
import com.mrl.pixiv.common.kts.HSpacer
import com.mrl.pixiv.common.kts.spaceBy
import com.mrl.pixiv.common.repository.viewmodel.bookmark.isBookmark
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.convertUtcStringToLocalDateTime
import com.mrl.pixiv.common.util.throttleClick
import com.mrl.pixiv.strings.bookmarked
import com.mrl.pixiv.strings.cover
import com.mrl.pixiv.strings.word_count
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

private const val KEY_COVER = "cover"
private const val KEY_TITLE = "title"
private const val KEY_SERIES_TITLE = "series_title"
private const val KEY_AUTHOR = "author"
private const val KEY_STATS = "stats"
private const val KEY_CREATE_DATE = "create_date"
private const val KEY_TAGS = "tags"
private const val KEY_CAPTION = "caption"
private const val KEY_VIEW_COMMENTS = "view_comments"
private const val KEY_DIVIDER = "divider"
private const val KEY_TRANSLATION_WAITING = "translation_waiting"
private const val KEY_TRANSLATION_STREAMING_LOADING = "translation_streaming_loading"
private const val KEY_SPACER_END = "spacer_end"

private val novelReaderMaxColumnWidth = 680.dp

// 正文列宽到上限后保持不变。两侧留白相差的 1 像素放在末端，列宽不随视口宽度的奇偶来回变化。
private fun Density.novelReaderColumnWidthPx(viewportWidthPx: Int): Int =
    minOf(viewportWidthPx, novelReaderMaxColumnWidth.roundToPx()).coerceAtLeast(0)

internal fun Density.novelReaderContentWidthPx(viewportWidthPx: Int): Int =
    (novelReaderColumnWidthPx(viewportWidthPx) -
        2 * novelReaderParagraphHorizontalPadding.roundToPx()).coerceAtLeast(0)

@Composable
internal fun NovelReaderContent(
    state: NovelState,
    listState: LazyListState,
    toolbarBottomPadding: Dp,
    onParagraphTextLayout: (Int, TextLayoutResult) -> Unit,
    paragraphLayoutCacheKey: ParagraphLayoutCacheKey,
    onContentWidthChanged: (Int) -> Unit,
    onTagClick: (String) -> Unit,
    onPixivImageClick: (Long) -> Unit,
    onUploadedImageClick: (String) -> Unit,
    onAuthorClick: (Long) -> Unit,
    onSeriesClick: (Long) -> Unit,
    onLinkClick: (String) -> Unit,
    onCommentClick: () -> Unit,
    modifier: Modifier = Modifier,
    onContentClick: () -> Unit = {},
) {
    val novel = state.novel ?: return
    val density = LocalDensity.current
    // 顶部使用稳定边距，避免系统栏显隐改变正文的恢复位置。
    val topContentPadding = novelReaderContentInsets().only(WindowInsetsSides.Top)
        .asPaddingValues()
    // 记录上次测得的正文宽度，避免在测量时触发再次测量。
    val lastMeasuredContentWidth = remember { intArrayOf(-1) }
    val displayedTitle = resolveNovelMetadataText(
        original = novel.title,
        translated = state.translatedTitle,
        isTranslated = state.isTranslated,
        isShowingOriginalText = state.isShowingOriginalText,
    )
    val displayedCaption = resolveNovelMetadataText(
        original = novel.caption,
        translated = state.translatedCaption,
        isTranslated = state.isTranslated,
        isShowingOriginalText = state.isShowingOriginalText,
    )
    val scrollbarState = remember(listState, state.paragraphSpans, novel.series.title, displayedCaption) {
        NovelScrollbarState(
            listState,
            novelScrollContent(state.paragraphSpans, novel.series.title != null, displayedCaption),
        )
    }
    // [jump:页码] 跳到对应分页的第一段，翻译过程中按正在显示的段落计算。
    val scope = rememberCoroutineScope()
    val displayedSpans by rememberUpdatedState(
        (state.translationPresentation as? NovelTranslationPresentation.Streaming)?.spans
            ?: state.paragraphSpans
    )
    val paragraphStartIndex =
        paragraphStartItemIndex(novel.series.title != null, novel.caption.isNotEmpty())
    val onPageJump: (Int) -> Unit = remember(scope, listState, paragraphStartIndex) {
        { page ->
            scope.launch {
                listState.scrollToItem(
                    paragraphStartIndex + paragraphIndexForMarkerPage(displayedSpans, page)
                )
            }
        }
    }
    val isBookmarked = novel.isBookmark
    val totalBookmarks = (novel.totalBookmarks + when {
        isBookmarked && !novel.isBookmarked -> 1L
        !isBookmarked && novel.isBookmarked -> -1L
        else -> 0L
    }).coerceAtLeast(0L)

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val columnWidthPx = density.novelReaderColumnWidthPx(constraints.maxWidth)
        val startInsetPx = (constraints.maxWidth - columnWidthPx).coerceAtLeast(0) / 2
        val endInsetPx = (constraints.maxWidth - columnWidthPx - startInsetPx).coerceAtLeast(0)
        val startInset = with(density) { startInsetPx.toDp() }
        val endInset = with(density) { endInsetPx.toDp() }
        LazyColumn(
            modifier = Modifier.fillMaxSize().layout { measurable, constraints ->
                val contentWidth = density.novelReaderContentWidthPx(constraints.maxWidth)
                if (lastMeasuredContentWidth[0] != contentWidth) {
                    lastMeasuredContentWidth[0] = contentWidth
                    // 在换行前用旧布局和滚动位置记录字符锚点，避免段落偏移被归入下一段。
                    onContentWidthChanged(contentWidth)
                }
                val placeable = measurable.measure(constraints)
                layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
            },
            state = listState,
            contentPadding = PaddingValues(
                start = startInset,
                top = topContentPadding.calculateTopPadding(),
                end = endInset,
                bottom = toolbarBottomPadding + novelReaderToolbarHeight,
            ),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 封面图
            item(key = KEY_COVER) {
                val isWidthAtLeastMedium = currentPaneLayoutInfo().sizeClass.isWidthAtLeastMedium
                AsyncImage(
                    model = ImageRequest.Builder(LocalPlatformContext.current)
                        .data(novel.imageUrls.medium)
                        .build(),
                    contentDescription = stringResource(RStrings.cover),
                    modifier = Modifier
                        .padding(top = TopAppBarDefaults.TopAppBarExpandedHeight + 8.dp)
                        .fillMaxWidth(if (isWidthAtLeastMedium) 0.2f else 0.4f),
                    contentScale = ContentScale.FillWidth,
                    placeholder = rememberVectorPainter(Icons.Rounded.Refresh),
                    error = rememberVectorPainter(Icons.Rounded.ErrorOutline),
                )
            }

            // 标题
            item(key = KEY_TITLE) {
                SelectionContainer {
                    Text(
                        text = displayedTitle,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp)
                    )
                }
            }

            item(key = KEY_AUTHOR) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .throttleClick { onAuthorClick(novel.user.id) }
                ) {
                    UserAvatar(
                        url = novel.user.profileImageUrls.medium,
                        modifier = Modifier.size(36.dp),
                        onClick = { onAuthorClick(novel.user.id) }
                    )
                    8.HSpacer
                    SelectionContainer {
                        Text(
                            text = novel.user.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                        )
                    }
                }
            }

            // 系列标题
            val seriesId = novel.series.id?.takeIf { it > 0L }
            novel.series.title?.let { seriesTitle ->
                item(key = KEY_SERIES_TITLE) {
                    SelectionContainer {
                        Text(
                            text = seriesTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .then(
                                    if (seriesId != null) {
                                        Modifier.throttleClick {
                                            onSeriesClick(seriesId)
                                        }
                                    } else {
                                        Modifier
                                    }
                                )
                        )
                    }
                }
            }

            // 收藏数和观看数
            item(key = KEY_STATS) {
                SelectionContainer {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = stringResource(RStrings.bookmarked),
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        4.HSpacer
                        Text(
                            text = totalBookmarks.toString(),
                            style = MaterialTheme.typography.bodyMedium
                        )

                        16.HSpacer

                        Icon(
                            Icons.Rounded.Visibility,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        4.HSpacer
                        Text(
                            text = novel.totalView.toString(),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        16.HSpacer
                        Icon(
                            Icons.Rounded.TextFields,
                            contentDescription = stringResource(RStrings.word_count),
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        4.HSpacer
                        Text(
                            text = novel.textLength.toString(),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }

            // 创建时间
            item(key = KEY_CREATE_DATE) {
                SelectionContainer {
                    Text(
                        text = convertUtcStringToLocalDateTime(novel.createDate),
                        modifier = Modifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // 标签
            item(key = KEY_TAGS) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, top = 16.dp, end = 16.dp),
                    horizontalArrangement = 5f.spaceBy,
                    verticalArrangement = 5f.spaceBy,
                ) {
                    novel.tags.forEach { tag ->
                        TagItem(
                            tag = tag,
                            onClick = {
                                onTagClick(tag.name)
                            }
                        )
                    }
                }
            }

            // Caption卡片(如果有内容)
            if (displayedCaption.isNotEmpty()) {
                item(key = KEY_CAPTION) {
                    val linkColor = MaterialTheme.colorScheme.primary
                    val caption = remember(displayedCaption, linkColor, onLinkClick) {
                        novelCaptionToAnnotatedString(
                            html = displayedCaption,
                            linkColor = linkColor,
                            onLinkClick = onLinkClick,
                        )
                    }
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.groupContainer),
                        shape = MaterialTheme.shapes.large,
                    ) {
                        SelectionContainer {
                            Text(
                                text = caption,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = state.fontSize.sp,
                                    lineHeight = novelReaderLineHeight(state.fontSize, state.lineSpacingSp)
                                ),
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                }
            }

            item(key = KEY_VIEW_COMMENTS) {
                CommentEntryGroup(
                    count = novel.totalComments?.toLong(),
                    onClick = onCommentClick,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            // 正文分隔线
            item(key = KEY_DIVIDER) {
                HorizontalDivider(
                    modifier = Modifier.padding(
                        start = 16.dp,
                        end = 16.dp,
                        bottom = 16.dp
                    )
                )
            }

            when (val presentation = state.translationPresentation) {
                NovelTranslationPresentation.Idle -> {
                    items(
                        count = state.paragraphSpans.size,
                        // 两个段落内容相同，hashcode也一样，这样就会导致列表状态异常，所以这里直接用index作为key
                        key = { it },
                    ) { index ->
                        key(paragraphLayoutCacheKey) {
                            NovelParagraph(
                                paragraphIndex = index,
                                fontSize = state.fontSize,
                                lineSpacingSp = state.lineSpacingSp,
                                span = state.paragraphSpans[index],
                                onParagraphTextLayout = onParagraphTextLayout,
                                onContentClick = onContentClick,
                                onPixivImageClick = onPixivImageClick,
                                onUploadedImageClick = onUploadedImageClick,
                                onLinkClick = onLinkClick,
                                onPageJump = onPageJump,
                            )
                        }
                    }

                    item(key = KEY_SPACER_END) {
                        Spacer(Modifier.height(FloatingToolbarDefaults.ScreenOffset))
                    }
                }

                NovelTranslationPresentation.Waiting -> {
                    item(key = KEY_TRANSLATION_WAITING) {
                        NovelTranslationLoading(
                            centered = true,
                            modifier = Modifier.fillParentMaxHeight(),
                        )
                    }
                }

                is NovelTranslationPresentation.Streaming -> {
                    items(
                        count = presentation.spans.size,
                        key = { it },
                    ) { index ->
                        NovelParagraph(
                            paragraphIndex = index,
                            fontSize = state.fontSize,
                            lineSpacingSp = state.lineSpacingSp,
                            span = presentation.spans[index],
                            onParagraphTextLayout = { _, _ -> },
                            onContentClick = onContentClick,
                            onPixivImageClick = onPixivImageClick,
                            onUploadedImageClick = onUploadedImageClick,
                            onLinkClick = onLinkClick,
                            onPageJump = onPageJump,
                        )
                    }

                    item(key = KEY_TRANSLATION_STREAMING_LOADING) {
                        NovelTranslationLoading(centered = false)
                    }
                }
            }
        }

        if (!state.isTranslating) {
            VerticalScrollbar(
                state = scrollbarState,
                modifier = Modifier.align(Alignment.CenterEnd)
                    .padding(topContentPadding),
            )
        }
    }
}

internal fun resolveNovelMetadataText(
    original: String,
    translated: String,
    isTranslated: Boolean,
    isShowingOriginalText: Boolean,
): String = translated.takeIf {
    isTranslated && !isShowingOriginalText && it.isNotBlank()
} ?: original
