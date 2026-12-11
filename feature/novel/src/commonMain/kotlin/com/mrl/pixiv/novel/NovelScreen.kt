package com.mrl.pixiv.novel

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.material.icons.rounded.unfilled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import co.touchlab.kermit.Logger
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.rememberThrottleClick
import com.mrl.pixiv.common.compose.theme.LocalAppDarkTheme
import com.mrl.pixiv.common.compose.theme.NovelReaderThemeScope
import com.mrl.pixiv.common.compose.ui.BlockSurface
import com.mrl.pixiv.common.compose.ui.BookmarkIcon
import com.mrl.pixiv.common.compose.ui.NovelBottomBookmarkSheet
import com.mrl.pixiv.common.compose.ui.novel.NovelMetadataBottomSheet
import com.mrl.pixiv.common.compose.ui.novel.NovelReadLaterListItem
import com.mrl.pixiv.common.compose.ui.novel.NovelReaderAppearanceControls
import com.mrl.pixiv.common.compose.ui.rememberPixivLinkHandler
import com.mrl.pixiv.common.data.setting.NovelReaderTheme
import com.mrl.pixiv.common.data.translation.NovelOfflineComposition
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
import com.mrl.pixiv.common.util.SystemBarAppearanceEffect
import com.mrl.pixiv.common.util.platform
import com.mrl.pixiv.common.viewmodel.asState
import com.mrl.pixiv.strings.ai_translation_setting
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.cancel
import com.mrl.pixiv.strings.confirm
import com.mrl.pixiv.strings.delete_translation
import com.mrl.pixiv.strings.export_txt_button
import com.mrl.pixiv.strings.hide_novel
import com.mrl.pixiv.strings.more
import com.mrl.pixiv.strings.novel_collection
import com.mrl.pixiv.strings.novel_hidden
import com.mrl.pixiv.strings.novel_marker
import com.mrl.pixiv.strings.novel_marker_page
import com.mrl.pixiv.strings.novel_offline_overwrite_mixed_body
import com.mrl.pixiv.strings.novel_offline_overwrite_mixed_title
import com.mrl.pixiv.strings.novel_story_bible_title
import com.mrl.pixiv.strings.novel_translation_source_ai
import com.mrl.pixiv.strings.novel_translation_source_mixed
import com.mrl.pixiv.strings.novel_translation_source_offline
import com.mrl.pixiv.strings.novel_translation_source_original
import com.mrl.pixiv.strings.novel_work_information
import com.mrl.pixiv.strings.offline_translate_novel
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

private const val NEXT_CHAPTER_PRELOAD_THRESHOLD = 0.60f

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
    val state = viewModel.asState()
    val appColorScheme = MaterialTheme.colorScheme
    val appDarkTheme = LocalAppDarkTheme.current

    NovelReaderThemeScope(theme = state.theme) {
        NovelReaderScaffoldContent(
            novelId = novelId,
            state = state,
            appColorScheme = appColorScheme,
            appDarkTheme = appDarkTheme,
            translationTargetLanguage = translationTargetLanguage,
            viewModel = viewModel,
            navigationManager = navigationManager,
            modifier = modifier,
        )
    }
}

@Composable
private fun NovelReaderScaffoldContent(
    novelId: Long,
    state: NovelState,
    appColorScheme: androidx.compose.material3.ColorScheme,
    appDarkTheme: Boolean,
    translationTargetLanguage: String?,
    viewModel: NovelViewModel,
    navigationManager: NavigationManager,
    modifier: Modifier = Modifier,
) {
    val paneInfo = currentPaneLayoutInfo()
    val density = LocalDensity.current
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
    val jumpBackController = remember(chapterStateKey) { NovelJumpBackController(chromeScope) }
    DisposableEffect(jumpBackController) {
        onDispose { jumpBackController.dispose() }
    }
    val scrollbarInteractionSource = remember(chapterStateKey) { MutableInteractionSource() }
    val motionScheme = MaterialTheme.motionScheme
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
    val chapters = remember(state.paragraphSpans) {
        extractNovelChapters(state.paragraphSpans)
    }
    val listModel = remember(state.paragraphs.size, state.prevNovel, state.nextNovel) {
        NovelReaderListModel(
            paragraphCount = state.paragraphs.size,
            hasChapterFooter = state.prevNovel != null || state.nextNovel != null,
        )
    }
    val scrollbarState = remember(listState, listModel, state.paragraphSpans) {
        NovelScrollbarState(
            listState = listState,
            content = novelScrollContent(listModel, state.paragraphSpans),
        )
    }
    var showBookmarkBottomSheet by remember { mutableStateOf(false) }
    var showMetadataBottomSheet by remember(state.novel?.id) { mutableStateOf(false) }
    var showTypographyBottomSheet by remember { mutableStateOf(false) }
    var showTocSheet by remember { mutableStateOf(false) }
    var tocOpenSeriesTab by remember { mutableStateOf(false) }
    var showStoryBibleSheet by remember { mutableStateOf(false) }
    var showOverwriteMixedDialog by remember { mutableStateOf(false) }
    val fallbackLanguageTag = LocalLocale.current.toLanguageTag()

    LaunchedEffect(state.loading, state.novel?.id, fallbackLanguageTag) {
        if (!state.loading && state.novel != null) {
            viewModel.dispatch(NovelIntent.SyncTranslationAvailability(fallbackLanguageTag))
        }
    }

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

    val isResumed = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value
        .isAtLeast(Lifecycle.State.RESUMED)
    val chromePaused =
        state.showBottomSheet || showMetadataBottomSheet || showBookmarkBottomSheet ||
            showTypographyBottomSheet || showTocSheet || showStoryBibleSheet || !isResumed
    LaunchedEffect(chromeController, chromePaused) {
        chromeController.setPaused(chromePaused)
    }
    val showBar = chromeController.mode == NovelReaderChromeMode.Toolbar
    val tracksParagraphProgress = shouldTrackNovelReadingProgress(state)
    val readingProgressFraction = remember(
        state.novel?.id,
        state.paragraphs,
        listModel,
        tracksParagraphProgress,
        listState,
        paragraphLayoutCacheKey,
    ) {
        derivedStateOf {
            if (!tracksParagraphProgress) return@derivedStateOf 0f
            buildBottomReadingProgressFraction(
                listState = listState,
                listModel = listModel,
                paragraphLayouts = paragraphLayouts,
                paragraphs = state.paragraphs,
                cumulativeParagraphLengths = cumulativeParagraphLengths,
            )
        }
    }
    val readingProgressPercent by remember(readingProgressFraction) {
        derivedStateOf { readingProgressPercent(readingProgressFraction.value) }
    }
    val currentVisibleParagraphIndex by remember(listState, listModel) {
        computedStateOf {
            val firstParagraphItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { itemInfo ->
                listModel.isParagraphListIndex(itemInfo.index)
            }
            firstParagraphItem?.let { listModel.listIndexToParagraph(it.index) } ?: 0
        }
    }
    val currentMarkerPage by remember(currentVisibleParagraphIndex, markerPages) {
        computedStateOf {
            markerPages.getOrElse(currentVisibleParagraphIndex) { 1 }
        }
    }
    val activeChapterIndex by remember(chapters, currentVisibleParagraphIndex) {
        computedStateOf {
            activeNovelChapterIndex(chapters, currentVisibleParagraphIndex)
        }
    }
    val displayedNovelTitle = state.novel?.let { novel ->
        resolveNovelMetadataText(
            original = novel.title,
            translated = state.translatedTitle,
            isTranslated = state.isTranslated,
            isShowingOriginalText = state.isShowingOriginalText,
        )
    }.orEmpty()
    val displayedCaption = state.novel?.let { novel ->
        resolveNovelMetadataText(
            original = novel.caption,
            translated = state.translatedCaption,
            isTranslated = state.isTranslated,
            isShowingOriginalText = state.isShowingOriginalText,
        )
    }.orEmpty()
    val activeDisplayHeaderTitle = activeChapterIndex?.let { chapters.getOrNull(it)?.title }
        ?: displayedNovelTitle

    // 阅读进度达到 60% 且存在下一话时后台静默预载（G-16）。
    LaunchedEffect(state.novel?.id, state.nextNovelId, tracksParagraphProgress) {
        if (!tracksParagraphProgress || state.nextNovelId == null) return@LaunchedEffect
        snapshotFlow { readingProgressFraction.value >= NEXT_CHAPTER_PRELOAD_THRESHOLD }
            .distinctUntilChanged()
            .filter { it }
            .collect {
                viewModel.dispatch(NovelIntent.PreloadNextChapter)
            }
    }

    // 仅在非分栏时接管系统状态栏显隐与亮暗图标，退出时还原为当前应用实时深浅色（G-06）。
    if (!paneInfo.isSplit) {
        StatusBarVisibilityEffect(hidden = state.novel != null && !isNovelBlocked && !showBar)
        val lightSystemBarsOverride: Boolean? = if (isNovelBlocked || state.theme == NovelReaderTheme.SYSTEM) {
            null
        } else {
            !state.readerSettings.isDarkSurface(appDarkTheme)
        }
        SystemBarAppearanceEffect(
            lightSystemBars = lightSystemBarsOverride,
            appDarkTheme = appDarkTheme,
        )
    }

    val latestState = rememberUpdatedState(state)
    val latestListModel = rememberUpdatedState(listModel)
    val latestParagraphLayouts = rememberUpdatedState(paragraphLayouts)
    val captureJumpOrigin: () -> NovelJumpBackAnchor = {
        val currentState = latestState.value
        val model = latestListModel.value
        val currentProgress = if (shouldTrackNovelReadingProgress(currentState)) {
            buildVisibleReadingProgress(
                listState = listState,
                listModel = model,
                paragraphLayouts = latestParagraphLayouts.value,
                paragraphs = currentState.paragraphs,
            )
        } else {
            null
        }
        NovelJumpBackAnchor(
            progress = currentProgress,
            listItemIndex = listState.firstVisibleItemIndex,
            scrollOffset = listState.firstVisibleItemScrollOffset,
            progressPercent = readingProgressPercent,
        )
    }

    // 右侧滚动条开始拖动时只记录一次跳前锚点（G-15）。
    LaunchedEffect(scrollbarInteractionSource, jumpBackController) {
        scrollbarInteractionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start && shouldTrackNovelReadingProgress(latestState.value)) {
                jumpBackController.recordJump(captureJumpOrigin())
            }
        }
    }

    val saveReadingProgress = remember(listState, viewModel, state.novel?.id) {
        val chapterId = state.novel?.id
        {
            val currentState = latestState.value
            val novel = currentState.novel ?: return@remember
            val model = latestListModel.value
            if (novel.id != chapterId || !shouldTrackNovelReadingProgress(currentState) ||
                currentState.paragraphs.isEmpty() || resizeReadingAnchor != null ||
                streamingCompletionAnchor != null ||
                (currentState.restoreProgress != null &&
                        viewModel.handledRestoreVersion != currentState.restoreVersion)
            ) {
                return@remember
            }
            val firstVisibleItemIndex = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.index
                ?: return@remember
            if (!model.isParagraphListIndex(firstVisibleItemIndex)) {
                viewModel.clearProgress(novelId = novel.id)
                return@remember
            }
            val progress = buildVisibleReadingProgress(
                listState = listState,
                listModel = model,
                paragraphLayouts = latestParagraphLayouts.value,
                paragraphs = currentState.paragraphs,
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

    suspend fun scrollToReadingProgress(progress: NovelReadingProgress) {
        val model = latestListModel.value
        val targetItemIndex = model.paragraphToListIndex(progress.paragraphIndex)
        listState.scrollToItem(targetItemIndex, 0)
        val layout = withTimeoutOrNull(500L.milliseconds) {
            while (latestParagraphLayouts.value[progress.paragraphIndex] == null) {
                delay(16.milliseconds)
            }
            latestParagraphLayouts.value[progress.paragraphIndex]
        } ?: return
        val maxOffset = layout.layoutInput.text.length
        val targetCharIndex = progress.charIndex.coerceIn(0, maxOffset)
        val lineIndex = layout.getLineForOffset(targetCharIndex)
        val lineTop = layout.getLineTop(lineIndex)
        val beforeContentPaddingCompensation =
            (-listState.layoutInfo.viewportStartOffset).coerceAtLeast(0)
        val offset = (lineTop + beforeContentPaddingCompensation).toInt().coerceAtLeast(0)
        listState.scrollToItem(targetItemIndex, offset)
    }

    LaunchedEffect(state.restoreVersion, state.novel?.id, tracksParagraphProgress, state.paragraphs) {
        if (viewModel.handledRestoreVersion == state.restoreVersion) return@LaunchedEffect
        if (!tracksParagraphProgress) return@LaunchedEffect
        if (state.novel == null) return@LaunchedEffect
        val resolvedProgress = state.restoreProgress ?: run {
            viewModel.handledRestoreVersion = state.restoreVersion
            return@LaunchedEffect
        }
        if (state.paragraphs.isEmpty()) return@LaunchedEffect

        try {
            Logger.d(tag = "NovelScreen") {
                "Restore: paragraphStartIndex=${listModel.paragraphStartIndex}, paragraphIndex=${resolvedProgress.paragraphIndex}"
            }
            scrollToReadingProgress(resolvedProgress)
        } finally {
            withFrameNanos { }
            viewModel.handledRestoreVersion = state.restoreVersion
        }
    }

    // 窗口缩放或排版参数变更前已捕获旧位置字符锚点，重排后恢复到对应行。
    LaunchedEffect(paragraphLayoutCacheKey) {
        val anchor = resizeReadingAnchor ?: return@LaunchedEffect
        if (state.novel == null) return@LaunchedEffect
        delay(80.milliseconds)
        if (listState.isScrollInProgress || !shouldTrackNovelReadingProgress(latestState.value)) {
            resizeReadingAnchor = null
            return@LaunchedEffect
        }
        val anchorItemIndex = listModel.paragraphToListIndex(anchor.paragraphIndex)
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
                val maxOffset = layout.layoutInput.text.length
                val line = layout.getLineForOffset(anchor.charIndex.coerceIn(0, maxOffset))
                val padding = (-listState.layoutInfo.viewportStartOffset).coerceAtLeast(0)
                listState.scrollToItem(
                    index = anchorItemIndex,
                    scrollOffset = (layout.getLineTop(line) + padding).toInt().coerceAtLeast(0),
                )
            }
        }
        withFrameNanos { }
        resizeReadingAnchor = null
        saveReadingProgress()
    }

    // 流式切片列表切回正式块级正文时，把用户当前阅读的行对齐回视口原位。
    LaunchedEffect(streamingCompletionAnchor, paragraphLayoutCacheKey) {
        val anchor = streamingCompletionAnchor ?: return@LaunchedEffect
        if (state.novel == null) return@LaunchedEffect
        if (!tracksParagraphProgress || !state.isTranslated || state.paragraphs.isEmpty()) {
            streamingCompletionAnchor = null
            return@LaunchedEffect
        }
        val targetSpanIndex = anchor.sourceSpanIndex.coerceIn(0, state.paragraphs.lastIndex)
        val targetItemIndex = listModel.paragraphToListIndex(targetSpanIndex)
        listState.scrollToItem(targetItemIndex, 0)
        val layout = withTimeoutOrNull(500.milliseconds) {
            while (paragraphLayouts[targetSpanIndex] == null) {
                delay(16.milliseconds)
            }
            paragraphLayouts[targetSpanIndex]
        }
        if (layout != null) {
            val maxOffset = layout.layoutInput.text.length
            val safeChar = anchor.sourceCharStart.coerceIn(0, maxOffset)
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
            paragraphLayouts.clear()
            listState.scrollToItem(listModel.paragraphStartIndex, 0)
        } else if (shouldRestoreNovelTranslationListAnchor(anchorToRestore != null, state)) {
            val anchor = checkNotNull(anchorToRestore)
            val resolvedItemIndex = resolveNovelTranslationListAnchorItemIndex(
                requestedItemIndex = anchor.itemIndex,
                paragraphStartItemIndex = listModel.paragraphStartIndex,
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
                forceRefresh = state.hasAiTranslation && state.activeDisplaySource == NovelDisplaySource.AI,
            )
        )
    }
    val requestOfflineTranslation: (Boolean, Boolean) -> Unit = request@{ forceRefresh, completeRemaining ->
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
            NovelIntent.TranslateNovelOffline(
                fallbackLanguageTag = fallbackLanguageTag,
                forceRefresh = forceRefresh,
                completeRemainingWithOffline = completeRemaining,
            )
        )
    }
    val triggerPureOfflineTranslation: () -> Unit = {
        if (state.hasOfflineTranslation && state.offlineComposition == NovelOfflineComposition.MIXED) {
            showOverwriteMixedDialog = true
        } else {
            requestOfflineTranslation(state.hasOfflineTranslation, false)
        }
    }

    val navigateToChapter: (Long) -> Unit = { targetChapterId ->
        chromeController.onInteraction()
        jumpBackController.dismiss()
        saveReadingProgress()
        viewModel.dispatch(NovelIntent.NavigateToChapter(targetChapterId))
    }

    val topBarInsets = if (platform is Platform.Android) {
        novelReaderContentInsets()
    } else {
        TopAppBarDefaults.windowInsets
    }
    val screenModifier = modifier
        .fillMaxSize()
        .then(if (state.keepScreenOn && !isNovelBlocked) Modifier.keepScreenOn() else Modifier)

    Scaffold(
        modifier = screenModifier,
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
                val seriesId = state.novel.series.id?.takeIf { it > 0L }
                val hasTableOfContents = seriesId != null || chapters.isNotEmpty()
                val toolbarBottomPadding = paddingValues.novelReaderToolbarBottomPadding()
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
                        NovelReaderContent(
                            state = state,
                            listState = listState,
                            listModel = listModel,
                            scrollbarState = scrollbarState,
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
                                            listModel = listModel,
                                            paragraphLayouts = paragraphLayouts,
                                            paragraphs = state.paragraphs,
                                        )
                                    }
                                    readerContentWidthPx = width
                                }
                            },
                            onContentClick = chromeController::onToggleRequest,
                            onUserScrollStart = chromeController::onUserDragStart,
                            onUserScrollDelta = jumpBackController::onUserScrollDelta,
                            onBeforePageJump = {
                                if (tracksParagraphProgress) {
                                    jumpBackController.recordJump(captureJumpOrigin())
                                }
                            },
                            onResumeTranslation = requestTranslation,
                            onSwitchModelRetranslate = navigationManager::navigateToAiTranslationSettingScreen,
                            onCompleteRemainingOffline = if (state.isOfflineTranslatorAvailable) {
                                { requestOfflineTranslation(true, true) }
                            } else {
                                null
                            },
                            streamingSlicesFlow = viewModel.streamingSlices,
                            onStreamingCompletedAnchor = { streamingCompletionAnchor = it },
                            onPixivImageClick = { illustId ->
                                navigationManager.navigateToSinglePictureScreen(illustId)
                            },
                            onUploadedImageClick = { url ->
                                navigationManager.navigateToImagePreviewScreen(
                                    imageUrls = listOf(url),
                                    initialIndex = 0,
                                )
                            },
                            onSaveUploadedImage = { url ->
                                viewModel.dispatch(NovelIntent.SaveUploadedImage(url))
                            },
                            onAuthorClick = { userId ->
                                navigationManager.navigateToProfileDetailScreen(userId)
                            },
                            onLinkClick = onLinkClick,
                            onNavigateToChapter = navigateToChapter,
                            scrollbarInteractionSource = scrollbarInteractionSource,
                        )

                        // 沉浸阅读顶部/底部状态栏（开启 G-26 且隐藏控制栏时展示，并取代居中百分比胶囊）。
                        if (state.showImmersiveStatusBar && !showBar) {
                            NovelImmersiveHeaderBar(
                                title = activeDisplayHeaderTitle,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .background(MaterialTheme.colorScheme.surface)
                                    .windowInsetsPadding(topBarInsets.only(WindowInsetsSides.Top)),
                            )
                            NovelImmersiveFooterBar(
                                progressPercent = readingProgressPercent,
                                tracksParagraphProgress = tracksParagraphProgress,
                                onClick = chromeController::onToggleRequest,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .background(MaterialTheme.colorScheme.surface)
                                    .padding(bottom = paddingValues.calculateBottomPadding()),
                            )
                        }

                        // 跳转返回悬浮胶囊（G-15）：位于底栏或页脚上方。
                        val jumpPillBottomOffset = when {
                            showBar -> toolbarBottomPadding + novelReaderToolbarHeight + 8.dp
                            state.showImmersiveStatusBar -> paddingValues.calculateBottomPadding() + 40.dp
                            else -> toolbarBottomPadding + 52.dp
                        }
                        NovelJumpBackPill(
                            anchor = jumpBackController.anchor,
                            onJumpBack = {
                                val origin = jumpBackController.consumeAnchor() ?: return@NovelJumpBackPill
                                scrollScope.launch {
                                    if (origin.progress != null) {
                                        scrollToReadingProgress(origin.progress)
                                    } else {
                                        listState.scrollToItem(origin.listItemIndex, origin.scrollOffset)
                                    }
                                    saveReadingProgress()
                                }
                            },
                            onDismiss = jumpBackController::dismiss,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = jumpPillBottomOffset),
                        )

                        val actions = novelReaderToolbarActions(
                            prevNovelId = state.prevNovelId,
                            nextNovelId = state.nextNovelId,
                            hasTableOfContents = hasTableOfContents,
                        )
                        NovelReaderBottomBar(
                            chrome = resolveNovelReaderBottomChrome(
                                mode = chromeController.mode,
                                tracksParagraphProgress = tracksParagraphProgress,
                                showImmersiveStatusBar = state.showImmersiveStatusBar,
                            ),
                            actions = actions,
                            progressFraction = readingProgressFraction.value,
                            progressPercent = readingProgressPercent,
                            tracksParagraphProgress = tracksParagraphProgress,
                            onProgressSeekCommit = { fraction ->
                                if (tracksParagraphProgress) {
                                    jumpBackController.recordJump(captureJumpOrigin())
                                    scrollScope.launch {
                                        scrollbarState.scrollToFraction(fraction)
                                        saveReadingProgress()
                                    }
                                }
                            },
                            onPreviousChapter = {
                                state.prevNovelId?.let(navigateToChapter)
                            },
                            onNextChapter = {
                                state.nextNovelId?.let(navigateToChapter)
                            },
                            onTableOfContentsClick = {
                                saveReadingProgress()
                                tocOpenSeriesTab = false
                                showTocSheet = true
                            },
                            onToggleDayNightClick = {
                                viewModel.dispatch(NovelIntent.ToggleDayNightTheme(appDarkTheme))
                            },
                            onTypographyClick = {
                                showTypographyBottomSheet = true
                            },
                            onCommentClick = {
                                saveReadingProgress()
                                navigationManager.navigateToCommentScreen(
                                    state.novel.id,
                                    CommentType.NOVEL,
                                )
                            },
                            onInteraction = chromeController::onInteraction,
                            onCapsuleClick = chromeController::onToggleRequest,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = toolbarBottomPadding),
                        )
                    }

                    if (!state.showImmersiveStatusBar || showBar || isNovelBlocked) {
                        Spacer(
                            modifier = Modifier
                                .fillMaxWidth()
                                .windowInsetsTopHeight(topBarInsets)
                                .background(MaterialTheme.colorScheme.surface),
                        )
                    }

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
                            title = {
                                if (!isNovelBlocked && activeDisplayHeaderTitle.isNotBlank()) {
                                    Text(
                                        text = activeDisplayHeaderTitle,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            },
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
                                    NovelTranslationTopBarButton(
                                        isTranslationRequestRunning = state.isTranslationRequestRunning,
                                        isTranslated = state.isTranslated,
                                        isShowingOriginalText = state.isShowingOriginalText,
                                        onCancelTranslation = {
                                            chromeController.onInteraction()
                                            viewModel.dispatch(NovelIntent.CancelTranslation)
                                        },
                                        onToggleOrTranslate = {
                                            chromeController.onInteraction()
                                            if (state.isTranslated) {
                                                viewModel.dispatch(NovelIntent.ToggleDisplayOriginalText)
                                            } else {
                                                requestTranslation()
                                            }
                                        },
                                        activeDisplaySource = state.activeDisplaySource,
                                        hasAiTranslation = state.hasAiTranslation,
                                        hasOfflineTranslation = state.hasOfflineTranslation,
                                        offlineComposition = state.offlineComposition,
                                        onSelectDisplaySource = { source ->
                                            chromeController.onInteraction()
                                            viewModel.dispatch(
                                                NovelIntent.SelectTranslationSource(
                                                    source = source,
                                                    fallbackLanguageTag = fallbackLanguageTag,
                                                )
                                            )
                                        },
                                    )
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
            onSeriesClick = {
                saveReadingProgress()
                tocOpenSeriesTab = true
                showTocSheet = true
            },
            navigationManager = navigationManager,
            onBeforeCommentClick = { saveReadingProgress() },
            translatedTitle = displayedNovelTitle.takeIf { state.isTranslated && !state.isShowingOriginalText },
            translatedCaption = displayedCaption.takeIf { state.isTranslated && !state.isShowingOriginalText },
        )
    }

    if (showTocSheet && state.novel != null && !isNovelBlocked) {
        NovelTocSheet(
            chapters = chapters,
            activeChapterIndex = activeChapterIndex,
            seriesId = state.novel.series.id?.takeIf { it > 0L },
            currentNovelId = state.novel.id,
            markerPage = state.markerPage,
            onDismissRequest = { showTocSheet = false },
            onInNovelChapterClick = { anchor ->
                if (tracksParagraphProgress) {
                    jumpBackController.recordJump(captureJumpOrigin())
                }
                scrollScope.launch {
                    listState.scrollToItem(listModel.paragraphToListIndex(anchor.paragraphIndex), 0)
                    saveReadingProgress()
                }
            },
            onSeriesChapterClick = navigateToChapter,
            onAuthorClick = navigationManager::navigateToProfileDetailScreen,
            onJumpToMarkerPage = { page ->
                if (tracksParagraphProgress) {
                    jumpBackController.recordJump(captureJumpOrigin())
                }
                scrollScope.launch {
                    val targetParagraph = paragraphIndexForMarkerPage(state.paragraphSpans, page)
                    listState.scrollToItem(listModel.paragraphToListIndex(targetParagraph), 0)
                    saveReadingProgress()
                }
            },
            initialShowSeriesTab = tocOpenSeriesTab,
        )
    }

    if (showTypographyBottomSheet && !isNovelBlocked) {
        ModalBottomSheet(
            onDismissRequest = { showTypographyBottomSheet = false },
            sheetState = rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            ),
        ) {
            NovelReaderAppearanceControls(
                settings = state.readerSettings,
                onSettingsChange = { updated ->
                    saveReadingProgress()
                    viewModel.dispatch(NovelIntent.UpdateReaderSettings(updated))
                },
                onResetDefaults = {
                    saveReadingProgress()
                    viewModel.dispatch(NovelIntent.ResetTypographySettings)
                },
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                appColorScheme = appColorScheme,
            )
        }
    }

    if (showStoryBibleSheet && state.novel != null && !isNovelBlocked) {
        val novel = state.novel
        val storyBibleFlow = remember(novel.id, novel.series.id, fallbackLanguageTag) {
            viewModel.observeStoryBible(novel, fallbackLanguageTag)
        }
        val storyBible by storyBibleFlow.collectAsState(initial = null)
        NovelStoryBibleSheet(
            storyBible = storyBible,
            onDismissRequest = { showStoryBibleSheet = false },
            onUpsertTerm = { source, target, category ->
                viewModel.upsertStoryBibleTerm(novel, fallbackLanguageTag, source, target, category)
            },
            onDeleteTerm = { source ->
                viewModel.deleteStoryBibleTerm(novel, fallbackLanguageTag, source)
            },
            onClearAll = {
                viewModel.clearStoryBible(novel, fallbackLanguageTag)
            },
        )
    }

    // 作品更多操作底栏（排版外观已拆入底栏 Dock 独立排版面板，此处聚焦本篇、翻译与屏蔽操作）。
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
                onExport = { viewModel.dispatch(NovelIntent.ExportToTxt) },
                onShare = { viewModel.dispatch(NovelIntent.ShareNovel) },
                onDeleteTranslation = {
                    viewModel.dispatch(NovelIntent.DeleteNovelTranslation(fallbackLanguageTag))
                },
                onRegenerateTranslation = {
                    viewModel.dispatch(NovelIntent.ToggleBottomSheet)
                    if (state.activeDisplaySource == NovelDisplaySource.OFFLINE) {
                        triggerPureOfflineTranslation()
                    } else {
                        requestTranslation()
                    }
                },
                onOfflineTranslate = {
                    viewModel.dispatch(NovelIntent.ToggleBottomSheet)
                    triggerPureOfflineTranslation()
                },
                onSelectDisplaySource = { source ->
                    viewModel.dispatch(NovelIntent.ToggleBottomSheet)
                    viewModel.dispatch(
                        NovelIntent.SelectTranslationSource(
                            source = source,
                            fallbackLanguageTag = fallbackLanguageTag,
                        )
                    )
                },
                onOpenStoryBible = {
                    viewModel.dispatch(NovelIntent.ToggleBottomSheet)
                    showStoryBibleSheet = true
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
    if (showOverwriteMixedDialog) {
        AlertDialog(
            onDismissRequest = { showOverwriteMixedDialog = false },
            title = { Text(text = stringResource(RStrings.novel_offline_overwrite_mixed_title)) },
            text = { Text(text = stringResource(RStrings.novel_offline_overwrite_mixed_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showOverwriteMixedDialog = false
                        requestOfflineTranslation(true, false)
                    },
                ) {
                    Text(text = stringResource(RStrings.confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showOverwriteMixedDialog = false }) {
                    Text(text = stringResource(RStrings.cancel))
                }
            },
        )
    }
}

/**
 * 阅读页顶栏翻译按钮：
 * - 翻译进行中：显示取消按钮；
 * - 未翻译或已切回原文：普通未选中状态；
 * - 仅有一种译文：单击一键在原文 / 译文之间切换；
 * - 同时拥有 AI 与离线/混合译文：单击展开菜单在原文 / AI 译文 / 离线（或混合）译文间显式切换。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NovelTranslationTopBarButton(
    isTranslationRequestRunning: Boolean,
    isTranslated: Boolean,
    isShowingOriginalText: Boolean,
    onCancelTranslation: () -> Unit,
    onToggleOrTranslate: () -> Unit,
    modifier: Modifier = Modifier,
    activeDisplaySource: NovelDisplaySource = NovelDisplaySource.ORIGINAL,
    hasAiTranslation: Boolean = false,
    hasOfflineTranslation: Boolean = false,
    offlineComposition: NovelOfflineComposition? = null,
    onSelectDisplaySource: ((NovelDisplaySource) -> Unit)? = null,
) {
    if (isTranslationRequestRunning) {
        IconButton(
            onClick = onCancelTranslation,
            modifier = modifier,
            shapes = IconButtonDefaults.shapes(),
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(RStrings.cancel),
            )
        }
    } else {
        val showSourceMenu = hasAiTranslation && hasOfflineTranslation && onSelectDisplaySource != null
        var menuExpanded by remember { mutableStateOf(false) }
        val isShowingTranslation = isTranslated && !isShowingOriginalText
        Box(modifier = modifier) {
            IconToggleButton(
                checked = isShowingTranslation,
                onCheckedChange = {
                    if (showSourceMenu) {
                        menuExpanded = true
                    } else {
                        onToggleOrTranslate()
                    }
                },
                shapes = IconButtonDefaults.toggleableShapes(),
                colors = IconButtonDefaults.iconToggleButtonColors(
                    contentColor = LocalContentColor.current,
                    checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Translate,
                    contentDescription = stringResource(
                        when {
                            !isTranslated -> RStrings.translate_novel
                            isShowingOriginalText -> RStrings.show_translated_text
                            else -> RStrings.show_original_text
                        }
                    ),
                )
            }
            if (showSourceMenu) {
                val offlineLabel = if (offlineComposition == NovelOfflineComposition.MIXED) {
                    stringResource(RStrings.novel_translation_source_mixed)
                } else {
                    stringResource(RStrings.novel_translation_source_offline)
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    val options = listOf(
                        NovelDisplaySource.AI to stringResource(RStrings.novel_translation_source_ai),
                        NovelDisplaySource.OFFLINE to offlineLabel,
                        NovelDisplaySource.ORIGINAL to stringResource(RStrings.novel_translation_source_original),
                    )
                    options.forEach { (source, label) ->
                        DropdownMenuItem(
                            text = { Text(text = label) },
                            trailingIcon = if (activeDisplaySource == source) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                    )
                                }
                            } else {
                                null
                            },
                            onClick = {
                                menuExpanded = false
                                onSelectDisplaySource(source)
                            },
                        )
                    }
                }
            }
        }
    }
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
    onExport: () -> Unit,
    onShare: () -> Unit,
    onDeleteTranslation: () -> Unit,
    onRegenerateTranslation: () -> Unit,
    onOpenStoryBible: () -> Unit,
    onAiSetting: () -> Unit,
    isNovelBlocked: Boolean,
    onBlockNovel: () -> Unit,
    modifier: Modifier = Modifier,
    onOfflineTranslate: (() -> Unit)? = null,
    onSelectDisplaySource: ((NovelDisplaySource) -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val colors = sheetSegmentColors()

        // 1. 本篇操作组（稍后读、Pixiv 云端书签、分享链接、导出 TXT）
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            val articleCount = if (state.novel == null) 3 else 4
            var articleIndex = 0

            state.novel?.let { novel ->
                NovelReadLaterListItem(
                    novel = novel,
                    shapes = ListItemDefaults.segmentedShapes(articleIndex++, articleCount),
                    modifier = Modifier.fillMaxWidth(),
                    colors = colors,
                )
            }

            SegmentedListItem(
                onClick = rememberThrottleClick(onClick = onToggleMarker),
                enabled = !state.markerUpdating && shouldTrackNovelReadingProgress(state),
                shapes = ListItemDefaults.segmentedShapes(articleIndex++, articleCount),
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

            SegmentedListItem(
                onClick = rememberThrottleClick(onClick = onShare),
                shapes = ListItemDefaults.segmentedShapes(articleIndex++, articleCount),
                content = { Text(text = stringResource(RStrings.share_link)) },
                modifier = Modifier.fillMaxWidth(),
                leadingContent = {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = stringResource(RStrings.share_link)
                    )
                },
                colors = colors,
            )

            SegmentedListItem(
                onClick = rememberThrottleClick(onClick = onExport),
                shapes = ListItemDefaults.segmentedShapes(articleIndex, articleCount),
                content = { Text(text = stringResource(RStrings.export_txt_button)) },
                modifier = Modifier.fillMaxWidth(),
                leadingContent = {
                    Icon(
                        imageVector = Icons.Rounded.FileDownload,
                        contentDescription = stringResource(RStrings.export_txt_button)
                    )
                },
                colors = colors,
            )
        }

        // 2. 翻译来源切换与翻译操作组（术语表、离线翻译、重新翻译、AI 翻译设置、删除翻译[标红]）
        val showSourceSwitcher = onSelectDisplaySource != null &&
            !state.isTranslationRequestRunning &&
            (state.hasAiTranslation || state.hasOfflineTranslation)
        if (showSourceSwitcher) {
            val offlineLabel = if (state.offlineComposition == NovelOfflineComposition.MIXED) {
                stringResource(RStrings.novel_translation_source_mixed)
            } else {
                stringResource(RStrings.novel_translation_source_offline)
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterChip(
                    selected = state.activeDisplaySource == NovelDisplaySource.ORIGINAL,
                    onClick = { onSelectDisplaySource(NovelDisplaySource.ORIGINAL) },
                    label = { Text(text = stringResource(RStrings.novel_translation_source_original)) },
                )
                if (state.hasAiTranslation) {
                    FilterChip(
                        selected = state.activeDisplaySource == NovelDisplaySource.AI,
                        onClick = { onSelectDisplaySource(NovelDisplaySource.AI) },
                        label = { Text(text = stringResource(RStrings.novel_translation_source_ai)) },
                    )
                }
                if (state.hasOfflineTranslation) {
                    FilterChip(
                        selected = state.activeDisplaySource == NovelDisplaySource.OFFLINE,
                        onClick = { onSelectDisplaySource(NovelDisplaySource.OFFLINE) },
                        label = { Text(text = offlineLabel) },
                    )
                }
            }
        }

        val showOfflineTranslateAction = onOfflineTranslate != null &&
            state.isOfflineTranslatorAvailable &&
            !state.isTranslationRequestRunning
        val showTranslationActions = state.isTranslated && !state.isTranslationRequestRunning
        val showDeleteTranslation =
            showTranslationActions || state.translationPresentation is NovelTranslationPresentation.Interrupted
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            val translationCount = 2 +
                (if (showOfflineTranslateAction) 1 else 0) +
                (if (showTranslationActions) 1 else 0) +
                (if (showDeleteTranslation) 1 else 0)
            var translationItemIndex = 0

            if (showOfflineTranslateAction) {
                SegmentedListItem(
                    onClick = rememberThrottleClick(onClick = onOfflineTranslate),
                    shapes = ListItemDefaults.segmentedShapes(translationItemIndex++, translationCount),
                    content = { Text(text = stringResource(RStrings.offline_translate_novel)) },
                    modifier = Modifier.fillMaxWidth(),
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Rounded.Translate,
                            contentDescription = stringResource(RStrings.offline_translate_novel),
                        )
                    },
                    colors = colors,
                )
            }

            SegmentedListItem(
                onClick = rememberThrottleClick(onClick = onOpenStoryBible),
                shapes = ListItemDefaults.segmentedShapes(translationItemIndex++, translationCount),
                content = { Text(text = stringResource(RStrings.novel_story_bible_title)) },
                modifier = Modifier.fillMaxWidth(),
                leadingContent = {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = stringResource(RStrings.novel_story_bible_title)
                    )
                },
                colors = colors,
            )

            if (showTranslationActions) {
                SegmentedListItem(
                    onClick = rememberThrottleClick(onClick = onRegenerateTranslation),
                    shapes = ListItemDefaults.segmentedShapes(translationItemIndex++, translationCount),
                    content = {
                        Text(text = stringResource(RStrings.regenerate_translation))
                    },
                    modifier = Modifier.fillMaxWidth(),
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(RStrings.regenerate_translation)
                        )
                    },
                    colors = colors,
                )
            }

            SegmentedListItem(
                onClick = rememberThrottleClick(onClick = onAiSetting),
                shapes = ListItemDefaults.segmentedShapes(translationItemIndex++, translationCount),
                content = { Text(text = stringResource(RStrings.ai_translation_setting)) },
                modifier = Modifier.fillMaxWidth(),
                leadingContent = {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = stringResource(RStrings.ai_translation_setting)
                    )
                },
                colors = colors,
            )

            if (showDeleteTranslation) {
                val destructiveColors = ListItemDefaults.segmentedColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.error,
                    leadingContentColor = MaterialTheme.colorScheme.error,
                )
                SegmentedListItem(
                    onClick = rememberThrottleClick(onClick = onDeleteTranslation),
                    shapes = ListItemDefaults.segmentedShapes(translationItemIndex, translationCount),
                    content = {
                        Text(
                            text = stringResource(RStrings.delete_translation),
                            color = MaterialTheme.colorScheme.error,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = stringResource(RStrings.delete_translation),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    },
                    colors = destructiveColors,
                )
            }
        }

        // 3. 屏蔽操作组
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
            modifier = Modifier.fillMaxWidth(),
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
