package com.mrl.pixiv.novel

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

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
private const val KEY_TRANSLATION_STREAMING_STATUS = "translation_streaming_status"
private const val KEY_SPACER_END = "spacer_end"

private const val CONTENT_TYPE_TEXT = 1
private const val CONTENT_TYPE_CHAPTER = 2
private const val CONTENT_TYPE_PIXIV_IMAGE = 3
private const val CONTENT_TYPE_UPLOADED_IMAGE = 4
private const val CONTENT_TYPE_NEW_PAGE = 5

// 手指滑动或惯性滚动期间放宽流式 UI 提交间隔，避免高频排版抢占滚动帧预算；停手即刻补齐。
private val SCROLLING_STREAM_COMMIT_INTERVAL = 140.milliseconds

private val EmptyStreamingSlicesFlow: StateFlow<List<NovelStreamingSlice>> =
    MutableStateFlow(emptyList())

private val novelReaderMaxColumnWidth = 680.dp

private class StreamingSlicesRef {
    var value: List<NovelStreamingSlice> = emptyList()
}

private fun NovelSpanData.lazyContentType(): Int = when (this) {
    is NovelSpanData.Text -> CONTENT_TYPE_TEXT
    is NovelSpanData.Chapter -> CONTENT_TYPE_CHAPTER
    is NovelSpanData.PixivImage -> CONTENT_TYPE_PIXIV_IMAGE
    is NovelSpanData.UploadedImage -> CONTENT_TYPE_UPLOADED_IMAGE
    NovelSpanData.NewPage -> CONTENT_TYPE_NEW_PAGE
}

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
    onResumeTranslation: () -> Unit,
    modifier: Modifier = Modifier,
    streamingSlicesFlow: StateFlow<List<NovelStreamingSlice>> = EmptyStreamingSlicesFlow,
    onStreamingCompletedAnchor: (NovelStreamingCompletionAnchor) -> Unit = {},
    onContentClick: () -> Unit = {},
) {
    val novel = state.novel ?: return
    val density = LocalDensity.current
    val isWidthAtLeastMedium = currentPaneLayoutInfo().sizeClass.isWidthAtLeastMedium
    val styleConfig = rememberNovelParagraphStyleConfig(
        fontSize = state.fontSize,
        lineSpacingSp = state.lineSpacingSp,
    )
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
    val paragraphStartIndex =
        paragraphStartItemIndex(novel.series.title != null, novel.caption.isNotEmpty())
    val revealController = remember(novel.id) { NovelTranslationRevealController() }
    val latestCommittedSlices = remember(novel.id) { StreamingSlicesRef() }
    // 仅在 LazyColumn 的切片分支内读取，避免每 50ms 重组外层阅读器与元数据项。
    var displayedStreamingSlices by remember(novel.id) {
        mutableStateOf<List<NovelStreamingSlice>>(emptyList())
    }
    val latestParagraphSpans by rememberUpdatedState(state.paragraphSpans)
    val latestOnStreamingCompletedAnchor by rememberUpdatedState(onStreamingCompletedAnchor)
    val latestParagraphStartIndex by rememberUpdatedState(paragraphStartIndex)
    val isStreamingActive = state.showsTranslationSlices && state.isTranslationRequestRunning
    val latestIsStreamingActive by rememberUpdatedState(isStreamingActive)
    val pauseThresholdPx = with(density) { 4.dp.toPx() }
    val resumeThresholdPx = with(density) { 24.dp.roundToPx() }
    val followController = remember(novel.id, pauseThresholdPx, resumeThresholdPx) {
        NovelStreamingFollowController(
            enabled = state.stickToBottomDuringTranslation,
            pauseThresholdPx = pauseThresholdPx,
            resumeThresholdPx = resumeThresholdPx,
        )
    }
    var isUserDragging by remember(listState) { mutableStateOf(false) }

    LaunchedEffect(listState) {
        var activeDrags = 0
        listState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is DragInteraction.Start -> {
                    activeDrags++
                    isUserDragging = true
                }

                is DragInteraction.Stop, is DragInteraction.Cancel -> {
                    activeDrags = (activeDrags - 1).coerceAtLeast(0)
                    isUserDragging = activeDrags > 0
                }
            }
        }
    }
    LaunchedEffect(state.stickToBottomDuringTranslation) {
        followController.updateEnabled(state.stickToBottomDuringTranslation)
    }
    LaunchedEffect(novel.id, isStreamingActive) {
        if (isStreamingActive) {
            followController.resetForNewStream()
        }
    }
    // 用户上滑暂停跟随后，监听其滑回底部的状态并在抵底或静止落入底部阈值时自动恢复跟随。
    LaunchedEffect(
        novel.id,
        isStreamingActive,
        followController.enabled,
        followController.pausedByUser,
    ) {
        if (!isStreamingActive || !followController.enabled || !followController.pausedByUser) {
            return@LaunchedEffect
        }
        snapshotFlow {
            val layoutInfo = listState.layoutInfo
            Triple(
                listState.canScrollForward,
                layoutInfo.distanceToBottomPx(),
                listState.isScrollInProgress,
            )
        }
            .distinctUntilChanged()
            .collect { (canScrollForward, distanceToBottomPx, isScrollInProgress) ->
                followController.onViewportPositionChanged(
                    canScrollForward = canScrollForward,
                    distanceToBottomPx = distanceToBottomPx,
                    isScrollInProgress = isScrollInProgress,
                )
            }
    }
    val isActivelyFollowing = isStreamingActive && followController.shouldFollow
    LaunchedEffect(novel.id, isActivelyFollowing) {
        if (!isActivelyFollowing) return@LaunchedEffect
        var stuckDistance = -1
        var stuckTotalItems = -1
        while (true) {
            snapshotFlow {
                val layoutInfo = listState.layoutInfo
                val distance = layoutInfo.distanceToBottomPx()
                val totalItems = layoutInfo.totalItemsCount
                val ready = !isUserDragging &&
                    !listState.isScrollInProgress &&
                    totalItems > 0 &&
                    listState.canScrollForward &&
                    distance > 0
                ready && (distance != stuckDistance || totalItems != stuckTotalItems)
            }.first { it }
            stuckDistance = -1
            stuckTotalItems = -1

            var lastFrameNanos = 0L
            while (followController.shouldFollow && !isUserDragging) {
                val layoutInfo = listState.layoutInfo
                val totalItems = layoutInfo.totalItemsCount
                if (totalItems == 0 || !listState.canScrollForward) break
                val distance = layoutInfo.distanceToBottomPx()
                if (distance <= 0) break

                val viewportHeight = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset)
                    .coerceAtLeast(1)
                if (distance == Int.MAX_VALUE || distance > viewportHeight) {
                    // 底部超出当前一屏（如中途开启开关或并发分片整块到达），先定位到末尾项再平滑贴底。
                    if (!scrollToItemSafely(listState, totalItems - 1)) break
                    lastFrameNanos = 0L
                    withFrameNanos { }
                    continue
                }

                val dtSeconds = withFrameNanos { frameNanos ->
                    val dt = if (lastFrameNanos == 0L) {
                        STREAMING_FOLLOW_DEFAULT_FRAME_DT_SECONDS
                    } else {
                        ((frameNanos - lastFrameNanos) / 1_000_000_000f)
                            .coerceIn(0f, STREAMING_FOLLOW_MAX_FRAME_DT_SECONDS)
                    }
                    lastFrameNanos = frameNanos
                    dt
                }
                if (!followController.shouldFollow || isUserDragging || listState.isScrollInProgress) {
                    break
                }
                val latestLayoutInfo = listState.layoutInfo
                val latestDistance = latestLayoutInfo.distanceToBottomPx()
                if (latestDistance <= 0 || !listState.canScrollForward) break
                if (latestDistance == Int.MAX_VALUE || latestDistance > viewportHeight) {
                    continue
                }
                val step = computeStreamingFollowStepPx(
                    distanceToBottomPx = latestDistance,
                    dtSeconds = dtSeconds,
                )
                val consumed = scrollBySafely(listState, step)
                if (consumed <= 0.5f) {
                    if (!isUserDragging && !listState.isScrollInProgress) {
                        stuckDistance = latestDistance
                        stuckTotalItems = latestLayoutInfo.totalItemsCount
                    }
                    break
                }
            }
        }
    }
    val followNestedScrollConnection = remember(followController) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (latestIsStreamingActive && source == NestedScrollSource.UserInput) {
                    when {
                        consumed.y > 0f -> followController.onUserScrollDelta(consumed.y)
                        consumed.y < 0f || available.y < 0f ->
                            followController.onUserScrollDelta(minOf(consumed.y, available.y))
                    }
                }
                return Offset.Zero
            }
        }
    }

    LaunchedEffect(revealController) {
        revealController.runAnimationLoop()
    }
    LaunchedEffect(
        novel.id,
        state.showsTranslationSlices,
        state.isTranslationRequestRunning,
        state.isTranslated,
        state.isShowingOriginalText,
        streamingSlicesFlow,
    ) {
        when {
            state.isTranslationRequestRunning && !state.showsTranslationSlices -> {
                revealController.reset()
                latestCommittedSlices.value = emptyList()
                displayedStreamingSlices = emptyList()
            }

            state.showsTranslationSlices && state.isTranslationRequestRunning -> {
                var pendingSlices: List<NovelStreamingSlice>? = null
                var lastCommitMark = TimeSource.Monotonic.markNow()

                fun commit(slices: List<NovelStreamingSlice>) {
                    pendingSlices = null
                    lastCommitMark = TimeSource.Monotonic.markNow()
                    revealController.syncStreamingSlices(slices)
                    latestCommittedSlices.value = slices
                    displayedStreamingSlices = slices
                }

                // 兼容预览/测试直接通过 presentation.spans 传入流式数据的路径。
                val presentation = state.translationPresentation as NovelTranslationPresentation.Streaming
                if (streamingSlicesFlow.value.isEmpty() && presentation.spans.isNotEmpty()) {
                    commit(splitNovelSpansForStreaming(presentation.spans))
                }

                launch {
                    streamingSlicesFlow
                        .dropWhile { it.isEmpty() && presentation.spans.isNotEmpty() }
                        .collect { slices ->
                            val isFirst = latestCommittedSlices.value.isEmpty()
                            val scrolling = listState.isScrollInProgress
                            if (isFirst ||
                                slices.isEmpty() ||
                                !scrolling ||
                                lastCommitMark.elapsedNow() >= SCROLLING_STREAM_COMMIT_INTERVAL
                            ) {
                                commit(slices)
                            } else {
                                pendingSlices = slices
                            }
                        }
                }
                launch {
                    // 滚动停止后立即提交暂存的最新流式切片，保证内容完整不延迟。
                    snapshotFlow { listState.isScrollInProgress }
                        .distinctUntilChanged()
                        .filter { !it }
                        .collect {
                            pendingSlices?.let(::commit)
                        }
                }
            }

            state.showsTranslationSlices -> {
                val slices = streamingSlicesFlow.value
                revealController.syncStreamingSlices(slices)
                latestCommittedSlices.value = slices
                displayedStreamingSlices = slices
            }

            else -> {
                if (state.isTranslated && !state.isShowingOriginalText) {
                    val previousSlices = latestCommittedSlices.value
                    if (previousSlices.isNotEmpty()) {
                        resolveStreamingCompletionAnchor(
                            firstVisibleItemIndex = listState.firstVisibleItemIndex,
                            firstVisibleItemScrollOffset = listState.firstVisibleItemScrollOffset,
                            paragraphStartIndex = latestParagraphStartIndex,
                            streamingSlices = previousSlices,
                        )?.let { anchor ->
                            latestOnStreamingCompletedAnchor(anchor)
                        }
                    }
                    revealController.syncCompletedSpans(latestParagraphSpans)
                } else {
                    revealController.reset()
                }
                latestCommittedSlices.value = emptyList()
                displayedStreamingSlices = emptyList()
            }
        }
    }

    val onPageJump: (Int) -> Unit = remember(scope, listState, paragraphStartIndex, followController) {
        { page ->
            followController.pauseByUserAction()
            scope.launch {
                val activeSpans = latestCommittedSlices.value
                    .takeIf { it.isNotEmpty() }
                    ?.map { it.span }
                    ?: latestParagraphSpans
                listState.scrollToItem(
                    paragraphStartIndex + paragraphIndexForMarkerPage(activeSpans, page)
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
    val columnModifier = Modifier.widthIn(max = novelReaderMaxColumnWidth)
    val noOpParagraphTextLayout: (Int, TextLayoutResult) -> Unit = remember { { _, _ -> } }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(followNestedScrollConnection)
                .layout { measurable, constraints ->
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
                top = topContentPadding.calculateTopPadding(),
                bottom = toolbarBottomPadding + novelReaderToolbarHeight,
            ),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 封面图
            item(key = KEY_COVER, contentType = KEY_COVER) {
                Box(
                    modifier = columnModifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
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
            }

            // 标题
            item(key = KEY_TITLE, contentType = KEY_TITLE) {
                SelectionContainer {
                    Text(
                        text = displayedTitle,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = columnModifier.padding(start = 16.dp, top = 16.dp, end = 16.dp)
                    )
                }
            }

            item(key = KEY_AUTHOR, contentType = KEY_AUTHOR) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = columnModifier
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
                item(key = KEY_SERIES_TITLE, contentType = KEY_SERIES_TITLE) {
                    SelectionContainer {
                        Text(
                            text = seriesTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.Center,
                            modifier = columnModifier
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
            item(key = KEY_STATS, contentType = KEY_STATS) {
                SelectionContainer {
                    Row(
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = columnModifier.padding(horizontal = 16.dp)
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
            item(key = KEY_CREATE_DATE, contentType = KEY_CREATE_DATE) {
                SelectionContainer {
                    Text(
                        text = convertUtcStringToLocalDateTime(novel.createDate),
                        modifier = columnModifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // 标签
            item(key = KEY_TAGS, contentType = KEY_TAGS) {
                FlowRow(
                    modifier = columnModifier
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
                item(key = KEY_CAPTION, contentType = KEY_CAPTION) {
                    val linkColor = styleConfig.linkColor
                    val caption = remember(displayedCaption, linkColor, onLinkClick) {
                        novelCaptionToAnnotatedString(
                            html = displayedCaption,
                            linkColor = linkColor,
                            onLinkClick = onLinkClick,
                        )
                    }
                    Card(
                        modifier = columnModifier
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

            item(key = KEY_VIEW_COMMENTS, contentType = KEY_VIEW_COMMENTS) {
                CommentEntryGroup(
                    count = novel.totalComments?.toLong(),
                    onClick = onCommentClick,
                    modifier = columnModifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }

            val interrupted = state.translationPresentation as? NovelTranslationPresentation.Interrupted
            // 正文分隔线和无连续前缀的提示共用一项，保留正文段落的列表索引。
            item(key = KEY_DIVIDER, contentType = KEY_DIVIDER) {
                HorizontalDivider(
                    modifier = columnModifier.padding(
                        start = 16.dp,
                        end = 16.dp,
                        bottom = 16.dp
                    )
                )
                if (interrupted != null && !state.showsTranslationSlices) {
                    NovelTranslationStatus(
                        centered = false,
                        modifier = columnModifier,
                        interrupted = interrupted,
                        onResume = onResumeTranslation,
                    )
                }
            }

            when {
                shouldTrackNovelReadingProgress(state) -> {
                    items(
                        count = state.paragraphSpans.size,
                        // 两个段落内容相同，hashcode也一样，这样就会导致列表状态异常，所以这里直接用index作为key
                        key = { it },
                        contentType = { state.paragraphSpans[it].lazyContentType() },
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
                                modifier = columnModifier,
                                styleConfig = styleConfig,
                                selectable = true,
                                revealState = revealController.completedStateFor(index),
                            )
                        }
                    }

                    item(key = KEY_SPACER_END, contentType = KEY_SPACER_END) {
                        Spacer(Modifier.height(FloatingToolbarDefaults.ScreenOffset))
                    }
                }

                !state.showsTranslationSlices -> {
                    item(key = KEY_TRANSLATION_WAITING, contentType = KEY_TRANSLATION_WAITING) {
                        NovelTranslationStatus(
                            centered = true,
                            modifier = columnModifier.fillParentMaxHeight(),
                        )
                    }
                }

                else -> {
                    val slices = displayedStreamingSlices
                    items(
                        count = slices.size,
                        key = { it },
                        contentType = { slices[it].span.lazyContentType() },
                    ) { index ->
                        NovelParagraph(
                            paragraphIndex = index,
                            fontSize = state.fontSize,
                            lineSpacingSp = state.lineSpacingSp,
                            span = slices[index].span,
                            onParagraphTextLayout = noOpParagraphTextLayout,
                            onContentClick = onContentClick,
                            onPixivImageClick = onPixivImageClick,
                            onUploadedImageClick = onUploadedImageClick,
                            onLinkClick = onLinkClick,
                            onPageJump = onPageJump,
                            modifier = columnModifier,
                            styleConfig = styleConfig,
                            // 流式输出期间关闭逐段 SelectionContainer，减少大量选中手势节点分配。
                            selectable = false,
                            revealState = revealController.streamingStateFor(index),
                        )
                    }

                    item(
                        key = KEY_TRANSLATION_STREAMING_STATUS,
                        contentType = KEY_TRANSLATION_STREAMING_STATUS,
                    ) {
                        NovelTranslationStatus(
                            centered = false,
                            modifier = columnModifier,
                            interrupted = interrupted,
                            onResume = onResumeTranslation,
                        )
                    }
                }
            }
        }

        if (shouldTrackNovelReadingProgress(state)) {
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

private suspend fun scrollBySafely(listState: LazyListState, deltaPx: Float): Float {
    return try {
        listState.scrollBy(deltaPx)
    } catch (cancelled: CancellationException) {
        if (!currentCoroutineContext().isActive) throw cancelled
        0f
    }
}

private suspend fun scrollToItemSafely(listState: LazyListState, index: Int): Boolean {
    return try {
        listState.scrollToItem(index)
        true
    } catch (cancelled: CancellationException) {
        if (!currentCoroutineContext().isActive) throw cancelled
        false
    }
}
