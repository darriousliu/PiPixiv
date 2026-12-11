package com.mrl.pixiv.novel

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.theme.groupContainer
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.compose.ui.image.UserAvatar
import com.mrl.pixiv.common.data.novel.SeriesNovel
import com.mrl.pixiv.common.data.translation.NovelOfflineComposition
import com.mrl.pixiv.common.kts.HSpacer
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.throttleClick
import com.mrl.pixiv.strings.chapter_next
import com.mrl.pixiv.strings.chapter_previous
import com.mrl.pixiv.strings.novel_reader_chapter_unavailable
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
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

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
    listModel: NovelReaderListModel,
    scrollbarState: NovelScrollbarState,
    toolbarBottomPadding: Dp,
    onParagraphTextLayout: (Int, TextLayoutResult) -> Unit,
    paragraphLayoutCacheKey: ParagraphLayoutCacheKey,
    onContentWidthChanged: (Int) -> Unit,
    onPixivImageClick: (Long) -> Unit,
    onUploadedImageClick: (String) -> Unit,
    onSaveUploadedImage: (String) -> Unit,
    onAuthorClick: (Long) -> Unit,
    onLinkClick: (String) -> Unit,
    onResumeTranslation: () -> Unit,
    onNavigateToChapter: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onSwitchModelRetranslate: (() -> Unit)? = null,
    onCompleteRemainingOffline: (() -> Unit)? = null,
    streamingSlicesFlow: StateFlow<List<NovelStreamingSlice>> = EmptyStreamingSlicesFlow,
    onStreamingCompletedAnchor: (NovelStreamingCompletionAnchor) -> Unit = {},
    onContentClick: () -> Unit = {},
    onUserScrollStart: () -> Unit = {},
    onUserScrollDelta: (Float) -> Unit = {},
    onBeforePageJump: () -> Unit = {},
    scrollbarInteractionSource: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    val novel = state.novel ?: return
    val density = LocalDensity.current
    val styleConfig = rememberNovelParagraphStyleConfig(
        fontSize = state.fontSize,
        lineSpacingSp = state.lineSpacingSp,
        boldText = state.boldText,
        firstLineIndent = state.firstLineIndent,
        justifiedText = state.justifiedText,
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
    val originalTitleSubtitle = novel.title.takeIf { displayedTitle != it }
    val scope = rememberCoroutineScope()
    val paragraphStartIndex = listModel.paragraphStartIndex
    val revealController = remember(novel.id) { NovelTranslationRevealController() }
    val latestCommittedSlices = remember(novel.id) { StreamingSlicesRef() }
    // 仅在 LazyColumn 的切片分支内读取，避免每 50ms 重组外层阅读器与卷首头。
    var displayedStreamingSlices by remember(novel.id) {
        mutableStateOf<List<NovelStreamingSlice>>(emptyList())
    }
    val latestParagraphSpans by rememberUpdatedState(state.paragraphSpans)
    val latestOnStreamingCompletedAnchor by rememberUpdatedState(onStreamingCompletedAnchor)
    val latestParagraphStartIndex by rememberUpdatedState(paragraphStartIndex)
    val latestOnUserScrollStart by rememberUpdatedState(onUserScrollStart)
    val latestOnUserScrollDelta by rememberUpdatedState(onUserScrollDelta)
    val latestOnBeforePageJump by rememberUpdatedState(onBeforePageJump)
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
    // 仅识别用户手指/滚轮主动输入（NestedScrollSource.UserInput），不把恢复进度、流式贴底、跳转等程序滚动误判为用户滑动。
    val readerNestedScrollConnection = remember(followController) {
        object : NestedScrollConnection {
            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source == NestedScrollSource.UserInput && abs(available.y) > 0.5f) {
                    latestOnUserScrollStart()
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source == NestedScrollSource.UserInput) {
                    if (abs(consumed.y) > 0.5f) {
                        latestOnUserScrollStart()
                        latestOnUserScrollDelta(consumed.y)
                    }
                    if (latestIsStreamingActive) {
                        when {
                            consumed.y > 0f -> followController.onUserScrollDelta(consumed.y)
                            consumed.y < 0f || available.y < 0f ->
                                followController.onUserScrollDelta(minOf(consumed.y, available.y))
                        }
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
            latestOnBeforePageJump()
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
    val columnModifier = Modifier.widthIn(max = novelReaderMaxColumnWidth)
    val noOpParagraphTextLayout: (Int, TextLayoutResult) -> Unit = remember { { _, _ -> } }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(readerNestedScrollConnection)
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
            // 极简书名卷首头（独立 String 键项，与正文索引解耦，保证首屏直接呈现正文且保留滑回顶部清空本篇进度语义）。
            val interrupted = state.translationPresentation as? NovelTranslationPresentation.Interrupted
            item(
                key = NovelReaderListModel.KEY_TITLE_HEADER,
                contentType = NovelReaderListModel.KEY_TITLE_HEADER,
            ) {
                NovelBookTitleHeader(
                    title = displayedTitle,
                    originalTitleSubtitle = originalTitleSubtitle,
                    authorName = novel.user.name,
                    authorAvatarUrl = novel.user.profileImageUrls.medium,
                    interrupted = interrupted.takeIf { !state.showsTranslationSlices },
                    onAuthorClick = { onAuthorClick(novel.user.id) },
                    onContentClick = onContentClick,
                    onResumeTranslation = onResumeTranslation,
                    modifier = columnModifier,
                    onSwitchModelRetranslate = onSwitchModelRetranslate,
                    onCompleteRemainingOffline = onCompleteRemainingOffline,
                )
            }

            when {
                shouldTrackNovelReadingProgress(state) -> {
                    items(
                        count = state.paragraphSpans.size,
                        // 两个段落内容相同，hashcode也一样，这样就会导致列表状态异常，所以这里直接用index作为key
                        key = { it },
                        contentType = { state.paragraphSpans[it].lazyContentType() },
                    ) { index ->
                        val showMixedDivider = state.activeDisplaySource == NovelDisplaySource.OFFLINE &&
                            state.offlineComposition == NovelOfflineComposition.MIXED &&
                            state.mixedBoundarySpanIndex == index
                        key(paragraphLayoutCacheKey) {
                            if (showMixedDivider) {
                                Column(modifier = columnModifier) {
                                    NovelMixedTranslationDivider()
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
                                        modifier = Modifier.fillMaxWidth(),
                                        styleConfig = styleConfig,
                                        selectable = true,
                                        revealState = revealController.completedStateFor(index),
                                        onSaveUploadedImage = onSaveUploadedImage,
                                    )
                                }
                            } else {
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
                                    onSaveUploadedImage = onSaveUploadedImage,
                                )
                            }
                        }
                    }

                    if (listModel.hasChapterFooter) {
                        item(
                            key = NovelReaderListModel.KEY_CHAPTER_FOOTER,
                            contentType = NovelReaderListModel.KEY_CHAPTER_FOOTER,
                        ) {
                            NovelChapterFooterCards(
                                prevNovel = state.prevNovel,
                                nextNovel = state.nextNovel,
                                onChapterClick = onNavigateToChapter,
                                modifier = columnModifier.padding(
                                    start = 16.dp,
                                    top = 24.dp,
                                    end = 16.dp,
                                    bottom = 8.dp,
                                ),
                            )
                        }
                    }

                    item(
                        key = NovelReaderListModel.KEY_SPACER_END,
                        contentType = NovelReaderListModel.KEY_SPACER_END,
                    ) {
                        Spacer(Modifier.height(FloatingToolbarDefaults.ScreenOffset))
                    }
                }

                !state.showsTranslationSlices -> {
                    item(
                        key = NovelReaderListModel.KEY_TRANSLATION_WAITING,
                        contentType = NovelReaderListModel.KEY_TRANSLATION_WAITING,
                    ) {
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
                            onSaveUploadedImage = onSaveUploadedImage,
                        )
                    }

                    item(
                        key = NovelReaderListModel.KEY_TRANSLATION_STREAMING_STATUS,
                        contentType = NovelReaderListModel.KEY_TRANSLATION_STREAMING_STATUS,
                    ) {
                        NovelTranslationStatus(
                            centered = false,
                            modifier = columnModifier,
                            interrupted = interrupted,
                            onResume = onResumeTranslation,
                            onSwitchModelRetranslate = onSwitchModelRetranslate,
                            onCompleteRemainingOffline = onCompleteRemainingOffline,
                        )
                    }
                }
            }
        }

        if (shouldTrackNovelReadingProgress(state)) {
            VerticalScrollbar(
                state = scrollbarState,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(
                        top = topContentPadding.calculateTopPadding(),
                        bottom = toolbarBottomPadding,
                    ),
                interactionSource = scrollbarInteractionSource,
            )
        }
    }
}

/** 极简卷首头（方案 A）：仅展示篇名（译文态可附原文副标题）、作者与细分割线，使首屏主体直接进入正文。 */
@Composable
private fun NovelBookTitleHeader(
    title: String,
    originalTitleSubtitle: String?,
    authorName: String,
    authorAvatarUrl: String,
    interrupted: NovelTranslationPresentation.Interrupted?,
    onAuthorClick: () -> Unit,
    onContentClick: () -> Unit,
    onResumeTranslation: () -> Unit,
    modifier: Modifier = Modifier,
    onSwitchModelRetranslate: (() -> Unit)? = null,
    onCompleteRemainingOffline: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                interactionSource = null,
                indication = null,
                onClick = onContentClick,
            )
            .padding(
                start = 16.dp,
                top = TopAppBarDefaults.TopAppBarExpandedHeight + 8.dp,
                end = 16.dp,
                bottom = 12.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                if (originalTitleSubtitle != null) {
                    Text(
                        text = originalTitleSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .throttleClick(onClick = onAuthorClick)
                .padding(vertical = 2.dp),
        ) {
            UserAvatar(
                url = authorAvatarUrl,
                modifier = Modifier.size(24.dp),
                onClick = onAuthorClick,
            )
            8.HSpacer
            Text(
                text = authorName,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        HorizontalDivider(
            modifier = Modifier.padding(top = 4.dp),
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        if (interrupted != null) {
            NovelTranslationStatus(
                centered = false,
                interrupted = interrupted,
                onResume = onResumeTranslation,
                onSwitchModelRetranslate = onSwitchModelRetranslate,
                onCompleteRemainingOffline = onCompleteRemainingOffline,
            )
        }
    }
}

/** 文末连载导航卡（G-05）：在正文结尾展示上一话 / 下一话双卡。 */
@Composable
internal fun NovelChapterFooterCards(
    prevNovel: SeriesNovel?,
    nextNovel: SeriesNovel?,
    onChapterClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (prevNovel == null && nextNovel == null) return
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (prevNovel != null) {
            ChapterNavigationCard(
                directionLabel = stringResource(RStrings.chapter_previous),
                chapter = prevNovel,
                isNext = false,
                onClick = { onChapterClick(prevNovel.id) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
        }
        if (nextNovel != null) {
            ChapterNavigationCard(
                directionLabel = stringResource(RStrings.chapter_next),
                chapter = nextNovel,
                isNext = true,
                onClick = { onChapterClick(nextNovel.id) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun ChapterNavigationCard(
    directionLabel: String,
    chapter: SeriesNovel,
    isNext: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val enabled = chapter.viewable
    val subtitle = chapter.title?.takeIf { it.isNotBlank() }
        ?: chapter.viewableMessage?.takeIf { it.isNotBlank() }
        ?: stringResource(RStrings.novel_reader_chapter_unavailable)

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.groupContainer,
        modifier = modifier.alpha(if (enabled) 1f else 0.5f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = if (isNext) Alignment.End else Alignment.Start,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (!isNext) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    text = directionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (isNext) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

internal fun resolveNovelMetadataText(
    original: String,
    translated: String,
    isTranslated: Boolean,
    isShowingOriginalText: Boolean,
): String {
    return if (isTranslated && !isShowingOriginalText && translated.isNotBlank()) {
        translated
    } else {
        original
    }
}

private suspend fun scrollToItemSafely(
    listState: LazyListState,
    index: Int,
): Boolean = try {
    listState.scrollToItem(index)
    true
} catch (cancelled: CancellationException) {
    if (!currentCoroutineContext().isActive) throw cancelled
    false
}

private suspend fun scrollBySafely(
    listState: LazyListState,
    deltaPx: Float,
): Float = try {
    listState.scrollBy(deltaPx)
} catch (cancelled: CancellationException) {
    if (!currentCoroutineContext().isActive) throw cancelled
    0f
}
