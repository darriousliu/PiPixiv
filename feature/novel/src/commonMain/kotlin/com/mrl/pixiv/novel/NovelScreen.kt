package com.mrl.pixiv.novel

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.HideImage
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.unfilled.Info
import androidx.compose.material3.Button
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import co.touchlab.kermit.Logger
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.rememberThrottleClick
import com.mrl.pixiv.common.compose.ui.BlockSurface
import com.mrl.pixiv.common.compose.ui.BookmarkIcon
import com.mrl.pixiv.common.compose.ui.NovelBottomBookmarkSheet
import com.mrl.pixiv.common.compose.ui.novel.NovelMetadataBottomSheet
import com.mrl.pixiv.common.compose.ui.novel.NovelReadLaterListItem
import com.mrl.pixiv.common.compose.ui.rememberPixivLinkHandler
import com.mrl.pixiv.common.data.search.SearchType
import com.mrl.pixiv.common.repository.BlockingRepositoryV2
import com.mrl.pixiv.common.repository.NovelReadingProgress
import com.mrl.pixiv.common.repository.viewmodel.bookmark.BookmarkState
import com.mrl.pixiv.common.repository.viewmodel.bookmark.isBookmark
import com.mrl.pixiv.common.repository.viewmodel.bookmark.isPrivateBookmark
import com.mrl.pixiv.common.router.CommentType
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.Platform
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.StatusBarVisibilityEffect
import com.mrl.pixiv.common.util.platform
import com.mrl.pixiv.common.viewmodel.asState
import com.mrl.pixiv.novel.series.NovelSeriesSheet
import com.mrl.pixiv.strings.ai_translation_setting
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.cancel
import com.mrl.pixiv.strings.delete_translation
import com.mrl.pixiv.strings.export_txt_button
import com.mrl.pixiv.strings.font_size_value
import com.mrl.pixiv.strings.hide_novel
import com.mrl.pixiv.strings.line_spacing_value
import com.mrl.pixiv.strings.more
import com.mrl.pixiv.strings.novel_collection
import com.mrl.pixiv.strings.novel_hidden
import com.mrl.pixiv.strings.novel_marker
import com.mrl.pixiv.strings.novel_marker_page
import com.mrl.pixiv.strings.novel_table_of_contents
import com.mrl.pixiv.strings.novel_translation_stick_to_bottom
import com.mrl.pixiv.strings.novel_translation_stick_to_bottom_desc
import com.mrl.pixiv.strings.novel_work_information
import com.mrl.pixiv.strings.regenerate_translation
import com.mrl.pixiv.strings.share_link
import com.mrl.pixiv.strings.show_novel
import com.mrl.pixiv.strings.show_original_text
import com.mrl.pixiv.strings.show_translated_text
import com.mrl.pixiv.strings.translate_novel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

internal data class NovelTranslationListAnchor(
    val novelId: Long,
    val itemIndex: Int,
    val scrollOffset: Int,
)

internal fun shouldRestoreNovelTranslationListAnchor(
    hasTranslationAnchor: Boolean,
    state: NovelState,
): Boolean = hasTranslationAnchor && shouldTrackNovelReadingProgress(state) && !state.isTranslated

internal fun resolveNovelTranslationListAnchorItemIndex(
    requestedItemIndex: Int,
    paragraphStartItemIndex: Int,
    paragraphCount: Int,
): Int = requestedItemIndex.coerceIn(
    minimumValue = 0,
    maximumValue = paragraphStartItemIndex + paragraphCount.coerceAtLeast(0),
)

@Composable
fun NovelScreen(
    novelId: Long,
    modifier: Modifier = Modifier,
    markerPage: Int? = null,
    translationTargetLanguage: String? = null,
    viewModel: NovelViewModel = koinViewModel {
        parametersOf(novelId, markerPage ?: 0)
    },
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val paneInfo = currentPaneLayoutInfo()
    val density = LocalDensity.current
    val state = viewModel.asState()
    val subscribedTranslationKey by viewModel.subscribedTranslationKey.collectAsState()
    subscribedTranslationKey?.let { translationKey ->
        LifecycleStartEffect(viewModel, translationKey) {
            val viewing = viewModel.viewingTranslation(translationKey)
            onStopOrDispose { viewing.close() }
        }
    }
    val chapterStateKey = novelChapterStateKey(
        entryNovelId = novelId,
        loadedNovelId = state.novel?.id,
    )
    val isNovelBlocked = BlockingRepositoryV2.collectNovelBlockAsState(chapterStateKey)
    val listState = key(chapterStateKey) {
        rememberLazyListState()
    }
    val scrollScope = rememberCoroutineScope()
    val chromeScope = rememberCoroutineScope()
    val chromeController = remember(chapterStateKey) { NovelReaderChromeController(chromeScope) }
    DisposableEffect(chromeController) {
        onDispose { chromeController.dispose() }
    }
    val motionScheme = MaterialTheme.motionScheme
    val canScrollBack by remember(listState) { computedStateOf { listState.canScrollBackward } }
    val isListScrolled by remember(listState) {
        computedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
        }
    }
    var readerContentWidthPx by remember {
        mutableIntStateOf(with(density) {
            novelReaderContentWidthPx(paneInfo.size.width.roundToPx())
        })
    }
    var resizeReadingAnchor by remember(chapterStateKey) {
        mutableStateOf<NovelReadingProgress?>(null)
    }
    var streamingCompletionAnchor by remember(chapterStateKey) {
        mutableStateOf<NovelStreamingCompletionAnchor?>(null)
    }
    val paragraphLayoutCacheKey = state.paragraphLayoutCacheKey(
        contentWidthPx = readerContentWidthPx,
        density = density.density,
        fontScale = density.fontScale,
    )
    val paragraphLayouts = remember(paragraphLayoutCacheKey) {
        mutableStateMapOf<Int, TextLayoutResult>()
    }
    val cumulativeParagraphLengths = remember(state.paragraphs) {
        buildCumulativeParagraphLengths(state.paragraphs)
    }
    val markerPages = remember(state.paragraphSpans) {
        markerPagesForSpans(state.paragraphSpans)
    }
    var showBookmarkBottomSheet by remember { mutableStateOf(false) }
    var showMetadataBottomSheet by remember(state.novel?.id) { mutableStateOf(false) }
    // 章节目录弹层对应的系列；为空时不显示。
    var seriesSheetId by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(state.loading, state.novel?.id, translationTargetLanguage) {
        if (!state.loading &&
            state.novel?.id == novelId &&
            !translationTargetLanguage.isNullOrBlank()
        ) {
            viewModel.dispatch(
                NovelIntent.ApplyTranslation(translationTargetLanguage)
            )
        }
    }

    // 首个可见项的整数键表示已滚动到正文。
    val isContentVisible by remember(listState) {
        computedStateOf {
            listState.layoutInfo.visibleItemsInfo.firstOrNull()?.key is Int
        }
    }
    LaunchedEffect(chromeController, listState) {
        snapshotFlow { isContentVisible }
            .distinctUntilChanged()
            .collect { chromeController.onContentBoundaryChanged(it) }
    }
    val isResumed = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value
        .isAtLeast(Lifecycle.State.RESUMED)
    val chromePaused =
        state.showBottomSheet || showMetadataBottomSheet || showBookmarkBottomSheet ||
            seriesSheetId != null || !isResumed
    LaunchedEffect(chromeController, chromePaused) {
        chromeController.setPaused(chromePaused)
    }
    val showBar = chromeController.mode == NovelReaderChromeMode.Toolbar
    val tracksParagraphProgress = shouldTrackNovelReadingProgress(state)
    val readingProgressFraction = remember(
        state.novel?.id,
        state.paragraphs,
        tracksParagraphProgress,
        listState,
        paragraphLayoutCacheKey,
    ) {
        derivedStateOf {
            if (!tracksParagraphProgress) return@derivedStateOf 0f
            val novel = state.novel ?: return@derivedStateOf 0f
            val paragraphStartIndex =
                paragraphStartItemIndex(novel.series.title != null, novel.caption.isNotEmpty())
            buildBottomReadingProgressFraction(
                listState = listState,
                paragraphStartIndex = paragraphStartIndex,
                paragraphCount = state.paragraphs.size,
                paragraphLayouts = paragraphLayouts,
                paragraphs = state.paragraphs,
                cumulativeParagraphLengths = cumulativeParagraphLengths,
            )
        }
    }
    val readingProgressPercent by remember(readingProgressFraction) {
        derivedStateOf { readingProgressPercent(readingProgressFraction.value) }
    }
    val currentMarkerPage by remember(state.novel?.id, state.paragraphSpans, listState) {
        computedStateOf {
            val novel = state.novel ?: return@computedStateOf 1
            val paragraphStartIndex =
                paragraphStartItemIndex(novel.series.title != null, novel.caption.isNotEmpty())
            val paragraphItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { itemInfo ->
                itemInfo.index in paragraphStartIndex until
                        (paragraphStartIndex + state.paragraphSpans.size)
            }
            val paragraphIndex = paragraphItem
                ?.let { it.index - paragraphStartIndex }
                ?: 0
            markerPages.getOrElse(paragraphIndex) { 1 }
        }
    }

    if (!paneInfo.isSplit) {
        StatusBarVisibilityEffect(hidden = state.novel != null && !isNovelBlocked && !showBar)
    }

    val latestState = rememberUpdatedState(state)
    val latestParagraphLayouts = rememberUpdatedState(paragraphLayouts)
    val saveReadingProgress = remember(listState, viewModel, state.novel?.id) {
        val chapterId = state.novel?.id
        {
            val currentState = latestState.value
            val novel = currentState.novel ?: return@remember
            if (novel.id != chapterId || !shouldTrackNovelReadingProgress(currentState) ||
                currentState.paragraphs.isEmpty() || resizeReadingAnchor != null ||
                streamingCompletionAnchor != null ||
                (currentState.restoreProgress != null &&
                        viewModel.handledRestoreVersion != currentState.restoreVersion)
            ) {
                return@remember
            }
            val paragraphStartIndex =
                paragraphStartItemIndex(novel.series.title != null, novel.caption.isNotEmpty())
            val firstVisibleItemIndex = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.index
                ?: return@remember
            val contentRange =
                paragraphStartIndex until (paragraphStartIndex + currentState.paragraphs.size)
            if (firstVisibleItemIndex !in contentRange) {
                viewModel.clearProgress(novelId = novel.id)
                return@remember
            }
            val progress = buildVisibleReadingProgress(
                listState = listState,
                paragraphStartIndex = paragraphStartIndex,
                paragraphCount = currentState.paragraphs.size,
                paragraphLayouts = latestParagraphLayouts.value,
                paragraphs = currentState.paragraphs
            ) ?: return@remember
            viewModel.saveProgress(novelId = novel.id, progress = progress)
        }
    }

    LaunchedEffect(state.novel?.id, listState) {
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .drop(1)
            .filter { !it }
            .collect {
                if (resizeReadingAnchor == null) {
                    saveReadingProgress()
                }
            }
    }

    val onLinkClick = rememberPixivLinkHandler(navigationManager, beforeNavigate = saveReadingProgress)

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { saveReadingProgress() }
    DisposableEffect(saveReadingProgress) {
        onDispose { saveReadingProgress() }
    }

    LaunchedEffect(state.restoreVersion, state.novel?.id, tracksParagraphProgress, state.paragraphs) {
        if (viewModel.handledRestoreVersion == state.restoreVersion) return@LaunchedEffect
        if (!tracksParagraphProgress) return@LaunchedEffect
        val novel = state.novel ?: return@LaunchedEffect
        val resolvedProgress = state.restoreProgress ?: run {
            // 这一版没有可恢复的进度，也算处理完。否则第一次保存写入 restoreProgress 后，
            // 之后的保存都会被当成恢复未完成而跳过，重建时退回第一次停下的位置。
            viewModel.handledRestoreVersion = state.restoreVersion
            return@LaunchedEffect
        }
        if (state.paragraphs.isEmpty()) return@LaunchedEffect
        val paragraphStartIndex =
            paragraphStartItemIndex(novel.series.title != null, novel.caption.isNotEmpty())

        try {
            val targetItemIndex = paragraphStartIndex + resolvedProgress.paragraphIndex
            Logger.d(tag = "NovelScreen") { "Restore: paragraphStartIndex=$paragraphStartIndex, targetItemIndex=$targetItemIndex" }

            // 先滚动到目标段落；布局缓存已按正文和排版参数隔离，只会包含当前布局结果。
            listState.scrollToItem(targetItemIndex, 0)

            // 等待目标段落的布局完成。包含图片标记的段落可能没有文本布局，这里做超时兜底。
            val layout = withTimeoutOrNull(500L.milliseconds) {
                while (latestParagraphLayouts.value[resolvedProgress.paragraphIndex] == null) {
                    delay(16.milliseconds)
                }
                latestParagraphLayouts.value[resolvedProgress.paragraphIndex]
            } ?: run {
                Logger.d(tag = "NovelScreen") {
                    "Restore: paragraphIndex=${resolvedProgress.paragraphIndex} has no text layout, keep item-top restore."
                }
                return@LaunchedEffect
            }

            val targetParagraph = state.paragraphs[resolvedProgress.paragraphIndex]
            val targetCharIndex = resolvedProgress.charIndex.coerceIn(0, targetParagraph.length)

            // 根据字符位置计算所在行数
            val lineIndex = layout.getLineForOffset(targetCharIndex)

            // 获取该行顶部的Y坐标
            val lineTop = layout.getLineTop(lineIndex)

            // 补偿LazyColumn的内边距（如果有的话）
            val beforeContentPaddingCompensation =
                (-listState.layoutInfo.viewportStartOffset).coerceAtLeast(0)

            // 计算最终偏移量：将该行的顶部与视口顶部对齐
            val offset = (lineTop + beforeContentPaddingCompensation).toInt().coerceAtLeast(0)

            Logger.d(tag = "NovelScreen") {
                "Restore: paragraphIndex=${resolvedProgress.paragraphIndex}, " +
                        "charIndex=$targetCharIndex, lineIndex=$lineIndex, " +
                        "lineTop=$lineTop, offset=$offset"
            }

            // 执行滚动，将目标行的顶部与视口顶部对齐
            listState.scrollToItem(targetItemIndex, offset)
        } finally {
            // 等待滚动后的最后一帧，避免将恢复过程中的临时位置保存为阅读进度。
            withFrameNanos { }
            viewModel.handledRestoreVersion = state.restoreVersion
        }
    }

    // A drag keeps the character that was visible before reflow; it never reapplies the saved bookmark.
    LaunchedEffect(paragraphLayoutCacheKey) {
        val anchor = resizeReadingAnchor ?: return@LaunchedEffect
        val novel = state.novel ?: return@LaunchedEffect
        delay(80.milliseconds)
        if (listState.isScrollInProgress || !shouldTrackNovelReadingProgress(latestState.value)) {
            resizeReadingAnchor = null
            return@LaunchedEffect
        }
        val anchorItemIndex = paragraphStartItemIndex(
            novel.series.title != null,
            novel.caption.isNotEmpty()
        ) + anchor.paragraphIndex
        // 换行后长段落变矮，列表沿用的像素偏移可能越过锚点段落；段落离开组合就不会回报新布局，先滚回段首。
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == anchorItemIndex }) {
            listState.scrollToItem(anchorItemIndex)
        }
        val layout = withTimeoutOrNull(500.milliseconds) {
            while (paragraphLayouts[anchor.paragraphIndex] == null) {
                delay(16.milliseconds)
            }
            paragraphLayouts[anchor.paragraphIndex]
        }
        if (layout != null) {
            val paragraph = state.paragraphs.getOrNull(anchor.paragraphIndex)
            if (paragraph != null && paragraph.hashCode() == anchor.paragraphHash) {
                val line = layout.getLineForOffset(anchor.charIndex.coerceIn(0, paragraph.length))
                val padding = (-listState.layoutInfo.viewportStartOffset).coerceAtLeast(0)
                listState.scrollToItem(
                    index = anchorItemIndex,
                    scrollOffset = (layout.getLineTop(line) + padding).toInt().coerceAtLeast(0),
                )
            }
        }
        // Keep the resize marker through the scroll-idle observer's next frame.
        withFrameNanos { }
        resizeReadingAnchor = null
        // 拖动分隔条不会触发滚动停止事件，换行后立即记下当前位置，重建时不会退回拖动前的进度。
        saveReadingProgress()
    }

    // 流式切片列表切回正式块级正文时，把用户当前阅读的行对齐回视口原位。
    LaunchedEffect(streamingCompletionAnchor, paragraphLayoutCacheKey) {
        val anchor = streamingCompletionAnchor ?: return@LaunchedEffect
        val novel = state.novel ?: return@LaunchedEffect
        if (!tracksParagraphProgress || !state.isTranslated || state.paragraphs.isEmpty()) {
            streamingCompletionAnchor = null
            return@LaunchedEffect
        }
        val paragraphStartIndex = paragraphStartItemIndex(
            novel.series.title != null,
            novel.caption.isNotEmpty(),
        )
        val targetSpanIndex = anchor.sourceSpanIndex.coerceIn(0, state.paragraphs.lastIndex)
        val targetItemIndex = paragraphStartIndex + targetSpanIndex
        listState.scrollToItem(targetItemIndex, 0)
        val layout = withTimeoutOrNull(500.milliseconds) {
            while (paragraphLayouts[targetSpanIndex] == null) {
                delay(16.milliseconds)
            }
            paragraphLayouts[targetSpanIndex]
        }
        if (layout != null) {
            val paragraph = state.paragraphs[targetSpanIndex]
            val safeChar = anchor.sourceCharStart.coerceIn(0, paragraph.length)
            val line = layout.getLineForOffset(safeChar)
            val padding = (-listState.layoutInfo.viewportStartOffset).coerceAtLeast(0)
            val targetOffset = (layout.getLineTop(line) + anchor.extraScrollOffsetPx + padding)
                .toInt()
                .coerceAtLeast(0)
            listState.scrollToItem(index = targetItemIndex, scrollOffset = targetOffset)
        }
        withFrameNanos { }
        streamingCompletionAnchor = null
    }

    LaunchedEffect(state.novel?.id, state.showsTranslationSlices, tracksParagraphProgress) {
        val novel = state.novel ?: return@LaunchedEffect
        val previouslyShowedSlices = viewModel.streamingTranslationNovelId == novel.id
        val anchorToRestore = viewModel.translationListAnchor?.takeIf { it.novelId == novel.id }
        viewModel.streamingTranslationNovelId = novel.id.takeIf { state.showsTranslationSlices }
        if (!previouslyShowedSlices && !tracksParagraphProgress) {
            val paragraphStartIndex =
                paragraphStartItemIndex(novel.series.title != null, novel.caption.isNotEmpty())
            paragraphLayouts.clear()
            listState.scrollToItem(paragraphStartIndex, 0)
        } else if (shouldRestoreNovelTranslationListAnchor(anchorToRestore != null, state)) {
            val anchor = checkNotNull(anchorToRestore)
            val paragraphStartIndex = paragraphStartItemIndex(
                novel.series.title != null,
                novel.caption.isNotEmpty(),
            )
            val resolvedItemIndex = resolveNovelTranslationListAnchorItemIndex(
                requestedItemIndex = anchor.itemIndex,
                paragraphStartItemIndex = paragraphStartIndex,
                paragraphCount = state.paragraphSpans.size,
            )
            listState.scrollToItem(
                index = resolvedItemIndex,
                scrollOffset = if (resolvedItemIndex == anchor.itemIndex) anchor.scrollOffset else 0,
            )
        }

        if (tracksParagraphProgress) {
            viewModel.translationListAnchor = null
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.addHistory()
        }
    }

    val fallbackLanguageTag = LocalLocale.current.toLanguageTag()
    val requestTranslation: () -> Unit = request@{
        val novel = state.novel ?: return@request
        if (tracksParagraphProgress) {
            viewModel.translationListAnchor = NovelTranslationListAnchor(
                novelId = novel.id,
                itemIndex = listState.firstVisibleItemIndex,
                scrollOffset = listState.firstVisibleItemScrollOffset,
            )
            saveReadingProgress()
        }
        viewModel.dispatch(
            NovelIntent.TranslateNovel(
                fallbackLanguageTag = fallbackLanguageTag,
                forceRefresh = state.isTranslated,
            )
        )
    }

    val topBarInsets = if (platform is Platform.Android) {
        novelReaderContentInsets()
    } else {
        TopAppBarDefaults.windowInsets
    }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = novelReaderScaffoldInsets(),
    ) { paddingValues ->
        when {
            state.loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues),
                    contentAlignment = Alignment.Center
                ) {
                    CircularWavyProgressIndicator()
                }
            }

            state.novel != null -> {
                Box(
                    modifier = Modifier.novelReaderViewportPadding(paddingValues),
                ) {
                    if (isNovelBlocked) {
                        BlockSurface(
                            modifier = Modifier.fillMaxSize()
                                .padding(bottom = paddingValues.calculateBottomPadding()),
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.HideImage,
                                    contentDescription = null,
                                    modifier = Modifier.size(100.dp),
                                )
                            },
                            title = {
                                Text(
                                    text = stringResource(RStrings.novel_hidden),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            },
                            button = {
                                Button(
                                    onClick = viewModel::removeBlockNovel
                                ) {
                                    Text(text = stringResource(RStrings.show_novel))
                                }
                            }
                        )
                    } else {
                        val toolbarBottomPadding = paddingValues.novelReaderToolbarBottomPadding()
                        NovelReaderContent(
                            state = state,
                            listState = listState,
                            toolbarBottomPadding = toolbarBottomPadding,
                            onParagraphTextLayout = { paragraphIndex, layout ->
                                // 换行后只接收与当前缓存宽度相符的布局，旧布局用于记录字符锚点。
                                if (layout.layoutInput.constraints.maxWidth == paragraphLayoutCacheKey.contentWidthPx) {
                                    paragraphLayouts[paragraphIndex] = layout
                                }
                            },
                            paragraphLayoutCacheKey = paragraphLayoutCacheKey,
                            onContentWidthChanged = { width ->
                                if (width != readerContentWidthPx) {
                                    if (resizeReadingAnchor == null && tracksParagraphProgress) {
                                        resizeReadingAnchor = buildVisibleReadingProgress(
                                            listState = listState,
                                            paragraphStartIndex = paragraphStartItemIndex(
                                                state.novel.series.title != null,
                                                state.novel.caption.isNotEmpty(),
                                            ),
                                            paragraphCount = state.paragraphs.size,
                                            paragraphLayouts = paragraphLayouts,
                                            paragraphs = state.paragraphs,
                                        )
                                    }
                                    readerContentWidthPx = width
                                }
                            },
                            onContentClick = chromeController::onToggleRequest,
                            onResumeTranslation = requestTranslation,
                            streamingSlicesFlow = viewModel.streamingSlices,
                            onStreamingCompletedAnchor = { streamingCompletionAnchor = it },
                            onTagClick = { tag ->
                                navigationManager.navigateToSearchResultScreen(
                                    searchWord = tag,
                                    searchType = SearchType.NOVEL
                                )
                            },
                            onPixivImageClick = { illustId ->
                                navigationManager.navigateToSinglePictureScreen(illustId)
                            },
                            onUploadedImageClick = { url ->
                                navigationManager.navigateToImagePreviewScreen(
                                    imageUrls = listOf(url),
                                    initialIndex = 0,
                                )
                            },
                            onAuthorClick = { userId ->
                                navigationManager.navigateToProfileDetailScreen(userId)
                            },
                            onSeriesClick = { seriesId ->
                                saveReadingProgress()
                                seriesSheetId = seriesId
                            },
                            onLinkClick = onLinkClick,
                            onCommentClick = {
                                saveReadingProgress()
                                navigationManager.navigateToCommentScreen(
                                    state.novel.id,
                                    CommentType.NOVEL
                                )
                            }
                        )
                        val actions = novelReaderToolbarActions(
                            prevNovelId = state.prevNovelId,
                            nextNovelId = state.nextNovelId,
                            canScrollBack = canScrollBack,
                            isTranslationRequestRunning = state.isTranslationRequestRunning,
                        )
                        NovelReaderBottomBar(
                            chrome = resolveNovelReaderBottomChrome(
                                mode = chromeController.mode,
                                actions = actions,
                                tracksParagraphProgress = tracksParagraphProgress,
                            ),
                            actions = actions,
                            progressPercent = readingProgressPercent,
                            onPreviousChapter = {
                                state.prevNovelId?.let { chapterId ->
                                    chromeController.onInteraction()
                                    saveReadingProgress()
                                    viewModel.dispatch(NovelIntent.NavigateToChapter(chapterId))
                                }
                            },
                            onScrollToTop = {
                                chromeController.onInteraction()
                                scrollScope.launch { listState.animateScrollToItem(0) }
                            },
                            onNextChapter = {
                                state.nextNovelId?.let { chapterId ->
                                    chromeController.onInteraction()
                                    saveReadingProgress()
                                    viewModel.dispatch(NovelIntent.NavigateToChapter(chapterId))
                                }
                            },
                            onCapsuleClick = chromeController::onToggleRequest,
                            modifier = Modifier.align(Alignment.BottomCenter)
                                .padding(bottom = toolbarBottomPadding),
                        )
                    }
                    Spacer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsTopHeight(topBarInsets)
                            .background(MaterialTheme.colorScheme.surface),
                    )
                    AnimatedVisibility(
                        visible = showBar,
                        enter = slideInVertically(motionScheme.fastSpatialSpec()) { -it } +
                            fadeIn(motionScheme.fastEffectsSpec()),
                        exit = slideOutVertically(motionScheme.fastSpatialSpec()) { -it } +
                            fadeOut(motionScheme.fastEffectsSpec()),
                    ) {
                        val defaultTopBarColors = TopAppBarDefaults.topAppBarColors()
                        val colors = if (isListScrolled) {
                            defaultTopBarColors.copy(
                                containerColor = defaultTopBarColors.scrolledContainerColor,
                            )
                        } else {
                            defaultTopBarColors
                        }
                        TopAppBar(
                            title = {},
                            navigationIcon = {
                                IconButton(
                                    onClick = {
                                        chromeController.onInteraction()
                                        navigationManager.popBackStack()
                                    },
                                    shapes = IconButtonDefaults.shapes(),
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = stringResource(RStrings.back)
                                    )
                                }
                            },
                            actions = {
                                if (!isNovelBlocked) {
                                    if (state.isTranslationRequestRunning) {
                                        IconButton(
                                            onClick = {
                                                chromeController.onInteraction()
                                                viewModel.dispatch(NovelIntent.CancelTranslation)
                                            },
                                            shapes = IconButtonDefaults.shapes(),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = stringResource(RStrings.cancel)
                                            )
                                        }
                                    } else if (!state.isTranslated) {
                                        IconButton(
                                            onClick = {
                                                chromeController.onInteraction()
                                                requestTranslation()
                                            },
                                            shapes = IconButtonDefaults.shapes(),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Translate,
                                                contentDescription = stringResource(
                                                    RStrings.translate_novel
                                                )
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            chromeController.onInteraction()
                                            viewModel.dispatch(NovelIntent.ToggleBookmark)
                                        },
                                        onLongClick = { showBookmarkBottomSheet = true }
                                    ) {
                                        val isBookmark = state.novel.isBookmark
                                        BookmarkIcon(
                                            isBookmarked = isBookmark,
                                            isPrivate = state.novel.isPrivateBookmark,
                                            bookmarkedImageVector = Icons.Rounded.Favorite,
                                            unbookmarkedImageVector = Icons.Rounded.FavoriteBorder,
                                            tint = LocalContentColor.current,
                                            contentDescription = stringResource(RStrings.novel_collection),
                                        )
                                    }
                                    state.novel.series.id?.takeIf { it > 0L }?.let { seriesId ->
                                        IconButton(
                                            onClick = {
                                                chromeController.onInteraction()
                                                saveReadingProgress()
                                                seriesSheetId = seriesId
                                            },
                                            shapes = IconButtonDefaults.shapes(),
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.List,
                                                contentDescription = stringResource(
                                                    RStrings.novel_table_of_contents
                                                ),
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { showMetadataBottomSheet = true },
                                        shapes = IconButtonDefaults.shapes(),
                                    ) {
                                        Icon(
                                            Icons.Rounded.Info,
                                            contentDescription = stringResource(
                                                RStrings.novel_work_information
                                            )
                                        )
                                    }
                                    IconButton(
                                        onClick = { viewModel.dispatch(NovelIntent.ToggleBottomSheet) },
                                        shapes = IconButtonDefaults.shapes(),
                                    ) {
                                        Icon(
                                            Icons.Rounded.MoreVert,
                                            contentDescription = stringResource(RStrings.more)
                                        )
                                    }
                                }
                            },
                            windowInsets = topBarInsets.only(WindowInsetsSides.Top),
                            colors = colors,
                        )
                    }
                }
            }
        }
    }

    if (showBookmarkBottomSheet && state.novel != null) {
        val bottomSheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        NovelBottomBookmarkSheet(
            hideBottomSheet = { showBookmarkBottomSheet = false },
            novel = state.novel,
            bottomSheetState = bottomSheetState,
            onBookmarkClick = { restrict, tags, isEdit ->
                if (isEdit || !state.novel.isBookmark) {
                    BookmarkState.bookmarkNovel(state.novel.id, restrict, tags)
                } else {
                    BookmarkState.deleteBookmarkNovel(state.novel.id)
                }
            }
        )
    }

    if (showMetadataBottomSheet && state.novel != null && !isNovelBlocked) {
        NovelMetadataBottomSheet(
            novel = state.novel,
            onDismissRequest = { showMetadataBottomSheet = false },
            onSeriesClick = { seriesId ->
                saveReadingProgress()
                seriesSheetId = seriesId
            },
            navigationManager = navigationManager,
            onBeforeCommentClick = { saveReadingProgress() },
        )
    }

    val seriesSheet = seriesSheetId
    if (seriesSheet != null && state.novel != null && !isNovelBlocked) {
        NovelSeriesSheet(
            seriesId = seriesSheet,
            currentNovelId = state.novel.id,
            onDismissRequest = { seriesSheetId = null },
            onChapterClick = { chapterId ->
                // 进度已在打开目录时保存；这里在本页切换章节，不新开阅读页。
                viewModel.dispatch(NovelIntent.NavigateToChapter(chapterId))
            },
            onAuthorClick = navigationManager::navigateToProfileDetailScreen,
        )
    }

    // BottomSheet
    if (state.showBottomSheet) {
        ModalBottomSheet(
            onDismissRequest = { viewModel.dispatch(NovelIntent.ToggleBottomSheet) },
            sheetState = rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            )
        ) {
            NovelBottomSheetContent(
                state = state,
                currentMarkerPage = currentMarkerPage,
                onToggleMarker = {
                    viewModel.dispatch(NovelIntent.ToggleMarker(currentMarkerPage))
                },
                onFontSizeChange = {
                    saveReadingProgress()
                    viewModel.dispatch(NovelIntent.UpdateFontSize(it))
                },
                onLineSpacingChange = {
                    saveReadingProgress()
                    viewModel.dispatch(NovelIntent.UpdateLineSpacing(it))
                },
                onExport = { viewModel.dispatch(NovelIntent.ExportToTxt) },
                onShare = { viewModel.dispatch(NovelIntent.ShareNovel) },
                onToggleDisplayedText = {
                    viewModel.dispatch(NovelIntent.ToggleDisplayOriginalText)
                },
                onDeleteTranslation = {
                    viewModel.dispatch(NovelIntent.DeleteNovelTranslation(fallbackLanguageTag))
                },
                onRegenerateTranslation = {
                    viewModel.dispatch(NovelIntent.ToggleBottomSheet)
                    requestTranslation()
                },
                onStickToBottomDuringTranslationChange = {
                    viewModel.dispatch(NovelIntent.UpdateStickToBottomDuringTranslation(it))
                },
                onAiSetting = {
                    viewModel.dispatch(NovelIntent.ToggleBottomSheet)
                    navigationManager.navigateToAiTranslationSettingScreen()
                },
                isNovelBlocked = isNovelBlocked,
                onBlockNovel = {
                    if (isNovelBlocked) {
                        viewModel.removeBlockNovel()
                    } else {
                        viewModel.blockNovel()
                    }
                    viewModel.dispatch(NovelIntent.ToggleBottomSheet)
                },
            )
        }
    }
}

/**
 * 以外部状态为唯一数据源的分档滑块：每次重组将 [value] 同步到 [SliderState]，
 * 拖动时仅通过 [onValueChange] 上报，由调用方更新状态后再回写。
 */
@Composable
private fun SteppedSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
) {
    val sliderState = remember(steps, valueRange) {
        SliderState(value = value, steps = steps, trackRange = valueRange)
    }
    sliderState.value = value
    Slider(state = sliderState, onValueChange = onValueChange)
}

@Composable
private fun sheetSegmentColors() =
    ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NovelBottomSheetContent(
    state: NovelState,
    currentMarkerPage: Int,
    onToggleMarker: () -> Unit,
    onFontSizeChange: (Int) -> Unit,
    onLineSpacingChange: (Int) -> Unit,
    onExport: () -> Unit,
    onShare: () -> Unit,
    onToggleDisplayedText: () -> Unit,
    onDeleteTranslation: () -> Unit,
    onRegenerateTranslation: () -> Unit,
    onStickToBottomDuringTranslationChange: (Boolean) -> Unit,
    onAiSetting: () -> Unit,
    isNovelBlocked: Boolean,
    onBlockNovel: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val colors = sheetSegmentColors()

        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            // 字号调整
            SegmentedListItem(
                supportingContent = {
                    SteppedSlider(
                        value = state.fontSize.toFloat(),
                        onValueChange = { onFontSizeChange(it.roundToInt()) },
                        valueRange = 10f..32f,
                        steps = 21
                    )
                },
                shapes = ListItemDefaults.segmentedShapes(0, 2),
                colors = colors
            ) {
                Text(
                    text = stringResource(RStrings.font_size_value, state.fontSize),
                    style = MaterialTheme.typography.titleMedium
                )
            }

            // 行间距调整
            SegmentedListItem(
                supportingContent = {
                    SteppedSlider(
                        value = state.lineSpacingSp.toFloat(),
                        onValueChange = { onLineSpacingChange(it.roundToInt()) },
                        valueRange = -10f..10f,
                        steps = 19
                    )
                },
                shapes = ListItemDefaults.segmentedShapes(1, 2),
                colors = colors
            ) {
                Text(
                    text = stringResource(
                        RStrings.line_spacing_value,
                        (if (state.lineSpacingSp >= 0) "+" else "") + state.lineSpacingSp.toString()
                    ),
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            val articleCount = if (state.novel == null) 3 else 4

            SegmentedListItem(
                onClick = rememberThrottleClick(onClick = onToggleMarker),
                enabled = !state.markerUpdating && shouldTrackNovelReadingProgress(state),
                shapes = ListItemDefaults.segmentedShapes(0, articleCount),
                content = {
                    Column {
                        Text(text = stringResource(RStrings.novel_marker))
                        state.markerPage?.let { page ->
                            Text(
                                text = stringResource(RStrings.novel_marker_page, page),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                leadingContent = {
                    if (state.markerUpdating) {
                        LoadingIndicator(
                            modifier = Modifier.size(24.dp),
                        )
                    } else {
                        Icon(
                            imageVector = if (state.markerPage == currentMarkerPage) {
                                Icons.Rounded.Bookmark
                            } else {
                                Icons.Rounded.BookmarkBorder
                            },
                            contentDescription = null,
                        )
                    }
                },
                colors = colors,
            )

            state.novel?.let { novel ->
                NovelReadLaterListItem(
                    novel = novel,
                    shapes = ListItemDefaults.segmentedShapes(1, articleCount),
                    modifier = Modifier.fillMaxWidth(),
                    colors = colors,
                )
            }

            // 导出按钮
            SegmentedListItem(
                onClick = rememberThrottleClick(onClick = onExport),
                shapes = ListItemDefaults.segmentedShapes(articleCount - 2, articleCount),
                content = { Text(text = stringResource(RStrings.export_txt_button)) },
                modifier = Modifier
                    .fillMaxWidth(),
                leadingContent = {
                    Icon(
                        imageVector = Icons.Rounded.FileDownload,
                        contentDescription = stringResource(RStrings.export_txt_button)
                    )
                },
                colors = colors,
            )

            // 分享按钮
            SegmentedListItem(
                onClick = rememberThrottleClick(onClick = onShare),
                shapes = ListItemDefaults.segmentedShapes(articleCount - 1, articleCount),
                content = { Text(text = stringResource(RStrings.share_link)) },
                modifier = Modifier
                    .fillMaxWidth(),
                leadingContent = {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = stringResource(RStrings.share_link)
                    )
                },
                colors = colors,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            val showTranslationActions = state.isTranslated && !state.isTranslationRequestRunning
            val showDeleteTranslation =
                showTranslationActions || state.translationPresentation is NovelTranslationPresentation.Interrupted
            val translationCount = 2 +
                (if (showTranslationActions) 2 else 0) +
                (if (showDeleteTranslation) 1 else 0)
            var translationItemIndex = 0

            if (showTranslationActions) {
                SegmentedListItem(
                    onClick = rememberThrottleClick(onClick = onRegenerateTranslation),
                    shapes = ListItemDefaults.segmentedShapes(translationItemIndex++, translationCount),
                    content = {
                        Text(text = stringResource(RStrings.regenerate_translation))
                    },
                    modifier = Modifier
                        .fillMaxWidth(),
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(RStrings.regenerate_translation)
                        )
                    },
                    colors = colors,
                )

                SegmentedListItem(
                    onClick = rememberThrottleClick(onClick = onToggleDisplayedText),
                    shapes = ListItemDefaults.segmentedShapes(translationItemIndex++, translationCount),
                    content = {
                        Text(
                            text = stringResource(
                                if (state.isShowingOriginalText) {
                                    RStrings.show_translated_text
                                } else {
                                    RStrings.show_original_text
                                }
                            )
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth(),
                    leadingContent = {
                        Icon(
                            imageVector = if (state.isShowingOriginalText) {
                                Icons.Rounded.Translate
                            } else {
                                Icons.Rounded.Visibility
                            },
                            contentDescription = stringResource(
                                if (state.isShowingOriginalText) {
                                    RStrings.show_translated_text
                                } else {
                                    RStrings.show_original_text
                                }
                            )
                        )
                    },
                    colors = colors,
                )
            }
            if (showDeleteTranslation) {
                SegmentedListItem(
                    onClick = rememberThrottleClick(onClick = onDeleteTranslation),
                    shapes = ListItemDefaults.segmentedShapes(translationItemIndex++, translationCount),
                    content = {
                        Text(text = stringResource(RStrings.delete_translation))
                    },
                    modifier = Modifier
                        .fillMaxWidth(),
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = stringResource(RStrings.delete_translation)
                        )
                    },
                    colors = colors,
                )
            }

            SegmentedListItem(
                onClick = {
                    onStickToBottomDuringTranslationChange(!state.stickToBottomDuringTranslation)
                },
                shapes = ListItemDefaults.segmentedShapes(translationItemIndex++, translationCount),
                content = {
                    Text(text = stringResource(RStrings.novel_translation_stick_to_bottom))
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        role = Role.Switch
                        toggleableState = ToggleableState(state.stickToBottomDuringTranslation)
                    },
                leadingContent = {
                    Icon(
                        imageVector = Icons.Rounded.VerticalAlignBottom,
                        contentDescription = null,
                    )
                },
                supportingContent = {
                    Text(text = stringResource(RStrings.novel_translation_stick_to_bottom_desc))
                },
                trailingContent = {
                    Switch(
                        checked = state.stickToBottomDuringTranslation,
                        onCheckedChange = null,
                    )
                },
                verticalAlignment = Alignment.CenterVertically,
                colors = colors,
            )

            SegmentedListItem(
                onClick = rememberThrottleClick(onClick = onAiSetting),
                shapes = ListItemDefaults.segmentedShapes(translationItemIndex, translationCount),
                content = { Text(text = stringResource(RStrings.ai_translation_setting)) },
                modifier = Modifier
                    .fillMaxWidth(),
                leadingContent = {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = stringResource(RStrings.ai_translation_setting)
                    )
                },
                colors = colors,
            )
        }

        SegmentedListItem(
            onClick = rememberThrottleClick(onClick = onBlockNovel),
            shapes = ListItemDefaults.segmentedShapes(0, 1),
            content = {
                Text(
                    text = stringResource(
                        if (isNovelBlocked) RStrings.show_novel else RStrings.hide_novel
                    )
                )
            },
            modifier = Modifier
                .fillMaxWidth(),
            leadingContent = {
                Icon(
                    imageVector = if (isNovelBlocked) Icons.Rounded.Image else Icons.Rounded.HideImage,
                    contentDescription = stringResource(
                        if (isNovelBlocked) RStrings.show_novel else RStrings.hide_novel
                    )
                )
            },
            colors = colors,
        )
    }
}
