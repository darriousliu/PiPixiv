package com.mrl.pixiv.image.preview

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.github.panpf.zoomimage.CoilZoomAsyncImage
import com.github.panpf.zoomimage.rememberCoilZoomState
import com.github.panpf.zoomimage.zoom.ContinuousTransformType
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastExpanded
import com.mrl.pixiv.common.compose.navigationSharedImage
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.ui.manga.MangaBatchConfirmDialog
import com.mrl.pixiv.common.compose.ui.manga.MangaBatchProgressBanner
import com.mrl.pixiv.common.compose.ui.manga.MangaLongStripDialog
import com.mrl.pixiv.common.compose.ui.manga.MangaOverlayRenderCache
import com.mrl.pixiv.common.compose.ui.manga.MangaTranslationListContent
import com.mrl.pixiv.common.compose.ui.manga.MangaTranslationOptionsContent
import com.mrl.pixiv.common.compose.ui.manga.MangaTranslationOverlay
import com.mrl.pixiv.common.compose.ui.manga.MangaViewMode
import com.mrl.pixiv.common.compose.ui.manga.findTappedMangaBlockId
import com.mrl.pixiv.common.compose.ui.manga.rememberMangaOverlayRenderCache
import com.mrl.pixiv.common.compose.ui.manga.resolveMangaTranslationErrorText
import com.mrl.pixiv.common.data.manga.MangaDisplayHint
import com.mrl.pixiv.common.data.manga.MangaReadingDirection
import com.mrl.pixiv.common.data.manga.resolveInitialMangaReadingDirection
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.SettingRepository.collectAsStateWithLifecycle
import com.mrl.pixiv.common.repository.manga.ComicBubbleSurfaceAnalyzer
import com.mrl.pixiv.common.repository.manga.MangaBatchEstimate
import com.mrl.pixiv.common.repository.manga.MangaImageBaker
import com.mrl.pixiv.common.repository.manga.MangaPageTaskKey
import com.mrl.pixiv.common.repository.manga.MangaPageTranslationState
import com.mrl.pixiv.common.repository.manga.MangaPageWorkContext
import com.mrl.pixiv.common.repository.manga.MangaTranslationCoordinator
import com.mrl.pixiv.common.repository.manga.mangaServiceLabel
import com.mrl.pixiv.common.repository.requireUserPreferenceFlow
import com.mrl.pixiv.common.repository.resolveNovelTranslationTargetLanguage
import com.mrl.pixiv.common.router.ImagePreviewContext
import com.mrl.pixiv.common.router.PictureImageKey
import com.mrl.pixiv.common.util.Platform
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.ToastUtil
import com.mrl.pixiv.common.util.platform
import com.mrl.pixiv.common.util.selectSaveFile
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.export_failed
import com.mrl.pixiv.strings.manga_batch_all_cached
import com.mrl.pixiv.strings.manga_batch_completed
import com.mrl.pixiv.strings.manga_batch_completed_with_failures
import com.mrl.pixiv.strings.manga_export_failed
import com.mrl.pixiv.strings.manga_export_no_overlay
import com.mrl.pixiv.strings.manga_export_success
import com.mrl.pixiv.strings.manga_no_text_detected
import com.mrl.pixiv.strings.manga_translate_action
import com.mrl.pixiv.strings.manga_translation_settings_title
import com.mrl.pixiv.strings.manga_view_list
import com.mrl.pixiv.strings.show_original_text
import com.mrl.pixiv.strings.show_translated_text
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitDialogSettings
import io.github.vinceglb.filekit.dialogs.compose.rememberFileSaverLauncher
import io.github.vinceglb.filekit.write
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.mp.KoinPlatform
import kotlin.math.abs

private enum class ImageLoadState { Loading, Loaded, Failed }

@Composable
fun ImagePreviewScreen(
    imageUrls: List<String>,
    initialIndex: Int,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    sharedImage: PictureImageKey? = null,
    previewContext: ImagePreviewContext? = null,
    onOpenAiSettings: (() -> Unit)? = null,
) {
    if (imageUrls.isEmpty()) {
        LaunchedEffect(Unit) {
            onBack()
        }
        return
    }

    val safeInitialIndex = initialIndex.coerceIn(0, imageUrls.lastIndex)
    val coordinator = remember(previewContext) {
        if (previewContext == null) {
            null
        } else {
            runCatching { KoinPlatform.getKoin().getOrNull<MangaTranslationCoordinator>() }.getOrNull()
        }
    }

    if (previewContext == null || coordinator == null) {
        PlainImagePreviewContent(
            imageUrls = imageUrls,
            safeInitialIndex = safeInitialIndex,
            sharedImage = sharedImage,
            onBack = onBack,
            modifier = modifier,
        )
        return
    }

    ArtworkMangaImagePreview(
        imageUrls = imageUrls,
        safeInitialIndex = safeInitialIndex,
        sharedImage = sharedImage,
        previewContext = previewContext,
        coordinator = coordinator,
        onBack = onBack,
        onOpenAiSettings = onOpenAiSettings,
        modifier = modifier,
    )
}

@Composable
private fun PlainImagePreviewContent(
    imageUrls: List<String>,
    safeInitialIndex: Int,
    sharedImage: PictureImageKey?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pagerState = rememberPagerState(
        initialPage = safeInitialIndex,
        pageCount = { imageUrls.size }
    )
    val dismissDistance = with(LocalDensity.current) { 120.dp.toPx() }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val backgroundAlpha = (1f - abs(dragOffsetY) / (dismissDistance * 3f))
                    .coerceIn(0.45f, 1f)
                drawRect(Color.Black.copy(alpha = backgroundAlpha))
            }
            .pointerInput(onBack, dismissDistance) {
                detectDragGestures(
                    onDragCancel = { dragOffsetY = 0f },
                    onDragEnd = {
                        if (abs(dragOffsetY) > dismissDistance) onBack()
                        dragOffsetY = 0f
                    },
                    onDrag = { change, dragAmount ->
                        if (abs(dragAmount.y) > abs(dragAmount.x)) {
                            change.consume()
                            dragOffsetY += dragAmount.y
                        }
                    }
                )
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { translationY = dragOffsetY }
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                key = { page -> "$page:${imageUrls[page]}" },
            ) { page ->
                var loadState by remember(imageUrls[page]) { mutableStateOf(ImageLoadState.Loading) }
                val transitionKey = sharedImage?.takeIf {
                    page == safeInitialIndex && page == pagerState.currentPage
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    CoilZoomAsyncImage(
                        model = imageUrls[page],
                        contentDescription = null,
                        modifier = Modifier
                            .navigationSharedImage(transitionKey)
                            .fillMaxSize(),
                        contentScale = ContentScale.Fit,
                        onLoading = { loadState = ImageLoadState.Loading },
                        onSuccess = { loadState = ImageLoadState.Loaded },
                        onError = { loadState = ImageLoadState.Failed },
                    )
                    when (loadState) {
                        ImageLoadState.Loading -> LoadingIndicator(modifier = Modifier.align(Alignment.Center))
                        ImageLoadState.Failed -> Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            modifier = Modifier.align(Alignment.Center),
                            tint = Color.White,
                        )
                        ImageLoadState.Loaded -> Unit
                    }
                }
            }
            ImagePreviewTopBar(
                currentPage = pagerState.currentPage + 1,
                pageCount = imageUrls.size,
                onBack = onBack,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
    }
}

@Composable
private fun ArtworkMangaImagePreview(
    imageUrls: List<String>,
    safeInitialIndex: Int,
    sharedImage: PictureImageKey?,
    previewContext: ImagePreviewContext,
    coordinator: MangaTranslationCoordinator,
    onBack: () -> Unit,
    onOpenAiSettings: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val preference by requireUserPreferenceFlow.collectAsStateWithLifecycle { this }
    val targetLanguage = resolveNovelTranslationTargetLanguage(
        appLanguage = preference.appLanguage,
        currentLocaleTag = LocalLocale.current.toLanguageTag(),
    )
    val aiConfig = preference.aiTranslationConfig
    val mangaSettings = preference.mangaTranslationSettings
    val isLocalOcrAvailable by coordinator.localOcrAvailability.collectAsState(coordinator.isLocalOcrAvailable)
    val mangaMode = mangaSettings.availableMode(isLocalOcrAvailable)
    val allPageStatesState = coordinator.pageStates.collectAsState()
    val batchTasksState = coordinator.batchTasks.collectAsState()
    val currentBatchTask by remember(batchTasksState, previewContext.illustId) {
        computedStateOf { batchTasksState.value[previewContext.illustId] }
    }
    val overlayRenderCache = rememberMangaOverlayRenderCache(previewContext.illustId)
    val mangaImageBaker = remember {
        runCatching { KoinPlatform.getKoin().getOrNull<MangaImageBaker>() }.getOrNull()
    }
    val coroutineScope = rememberCoroutineScope()

    val pageIndices = remember(previewContext.pageIndices, imageUrls.size) {
        if (previewContext.pageIndices.size == imageUrls.size) {
            previewContext.pageIndices
        } else {
            List(imageUrls.size) { it }
        }
    }
    val pageUrlsByIndex = remember(pageIndices, imageUrls) {
        pageIndices.mapIndexed { pos, artworkPageIdx -> artworkPageIdx to imageUrls[pos] }.toMap()
    }
    val workContext = remember(previewContext.illustId, previewContext.title, previewContext.tags) {
        MangaPageWorkContext(
            illustId = previewContext.illustId,
            title = previewContext.title,
            tags = previewContext.tags,
        )
    }

    val pagerState = rememberPagerState(
        initialPage = safeInitialIndex,
        pageCount = { imageUrls.size }
    )
    val currentArtworkPageIndex = pageIndices.getOrElse(pagerState.currentPage) { pagerState.currentPage }
    val currentPageKey = MangaPageTaskKey(previewContext.illustId, currentArtworkPageIndex, targetLanguage)
    val currentPageState by remember(allPageStatesState, currentPageKey) {
        computedStateOf { allPageStatesState.value[currentPageKey] ?: MangaPageTranslationState.Idle }
    }

    var viewMode by rememberSaveable(previewContext.illustId) { mutableStateOf(MangaViewMode.OVERLAY) }
    var readingDirection by rememberSaveable(previewContext.illustId, previewContext.illustBookStyle) {
        mutableStateOf(resolveInitialMangaReadingDirection(previewContext.illustBookStyle))
    }
    var showListPanel by rememberSaveable(previewContext.illustId) { mutableStateOf(false) }
    var showOptionsSheet by rememberSaveable(previewContext.illustId) { mutableStateOf(false) }
    var highlightedBlockId by remember(currentArtworkPageIndex) { mutableStateOf<Int?>(null) }
    val peekedBlocksByPage = remember(previewContext.illustId) {
        mutableStateMapOf<Int, Set<Int>>()
    }
    var estimatedPrefetchRequests by remember { mutableIntStateOf(0) }
    var pendingBatchEstimate by remember(previewContext.illustId, aiConfig, mangaMode) {
        mutableStateOf<MangaBatchEstimate?>(null)
    }
    var isExportingPng by remember(previewContext.illustId) { mutableStateOf(false) }
    var pendingExportPageIndex by remember(previewContext.illustId) { mutableStateOf<Int?>(null) }

    val dismissDistance = with(LocalDensity.current) { 120.dp.toPx() }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    // 预加载本地已有漫画译文缓存，并清理配置或本地识别就绪后已失效的旧失败状态。
    LaunchedEffect(previewContext.illustId, pageUrlsByIndex, targetLanguage, aiConfig, isLocalOcrAvailable) {
        coordinator.preloadCachedPages(
            illustId = previewContext.illustId,
            pageImageUrls = pageUrlsByIndex,
            targetLanguage = targetLanguage,
            config = aiConfig,
        )
    }

    // 翻页且开启预译时，自动预译后续未缓存页。
    LaunchedEffect(
        currentArtworkPageIndex,
        mangaSettings.prefetchEnabled,
        mangaMode,
        mangaSettings.safePrefetchPageCount,
        targetLanguage,
        aiConfig,
        readingDirection,
    ) {
        if (mangaSettings.prefetchEnabled && mangaMode != null && imageUrls.size > 1) {
            coordinator.prefetchNextPages(
                illustId = previewContext.illustId,
                pageImageUrls = pageUrlsByIndex,
                currentPageIndex = currentArtworkPageIndex,
                prefetchCount = mangaSettings.safePrefetchPageCount,
                targetLanguage = targetLanguage,
                config = aiConfig,
                readingDirection = readingDirection,
                workContext = workContext,
                preferredMode = mangaMode,
                useLocalSomAnchors = mangaSettings.useLocalSomAnchors,
            )
        }
    }

    // 仅在选项面板打开且多页时刷新预译预计请求数，避免平时翻页或后台翻译频繁重启空协程。
    if (showOptionsSheet && imageUrls.size > 1) {
        LaunchedEffect(
            currentArtworkPageIndex,
            mangaSettings.safePrefetchPageCount,
            allPageStatesState.value,
            targetLanguage,
            aiConfig,
        ) {
            estimatedPrefetchRequests = coordinator.estimatePrefetchPlan(
                illustId = previewContext.illustId,
                pageImageUrls = pageUrlsByIndex,
                currentPageIndex = currentArtworkPageIndex,
                prefetchCount = mangaSettings.safePrefetchPageCount,
                targetLanguage = targetLanguage,
                config = aiConfig,
            ).estimatedRequestCount
        }
    }

    val latestArtworkPageIndex by rememberUpdatedState(currentArtworkPageIndex)

    // 仅消费一次性在线翻译完成事件，避免翻页、进全屏或返回页面时重复弹无文字提示或强行展开列表面板。
    LaunchedEffect(coordinator, previewContext.illustId, targetLanguage) {
        coordinator.completionEvents.collect { event ->
            if (event.illustId != previewContext.illustId || event.targetLanguage != targetLanguage) return@collect
            if (event.pageIndex != latestArtworkPageIndex) return@collect
            if (event.isEmpty) {
                ToastUtil.safeShortToast(RStrings.manga_no_text_detected)
            }
            if (event.displayHint == MangaDisplayHint.LIST_PANEL) {
                viewMode = MangaViewMode.LIST
                showListPanel = true
            }
        }
    }

    // 监听整部批量翻译完成事件并给出本地化轻提示。
    LaunchedEffect(coordinator, previewContext.illustId) {
        coordinator.batchEvents.collect { event ->
            if (event.illustId != previewContext.illustId) return@collect
            if (event.failedPages == 0) {
                ToastUtil.safeShortToast(RStrings.manga_batch_completed, event.totalPages)
            } else {
                ToastUtil.safeShortToast(
                    RStrings.manga_batch_completed_with_failures,
                    event.succeededPages,
                    event.failedPages,
                )
            }
        }
    }

    // 仅消费一次性失败事件，避免从 AI 设置页返回或切回当前页时重放旧错误提示。
    LaunchedEffect(coordinator, previewContext.illustId, targetLanguage) {
        coordinator.failureEvents.collect { event ->
            if (event.illustId != previewContext.illustId || event.targetLanguage != targetLanguage) return@collect
            if (event.isFromBatch && event.pageIndex != latestArtworkPageIndex) return@collect
            val failureText = resolveMangaTranslationErrorText(event.kind, event.message)
            if (failureText.isNotBlank()) {
                ToastUtil.safeShortToast(failureText)
            }
        }
    }

    fun triggerTranslateCurrent(forceRefresh: Boolean = false, allowLongStripListOnly: Boolean = false) {
        val url = pageUrlsByIndex[currentArtworkPageIndex] ?: return
        if (mangaMode == null) {
            showOptionsSheet = true
            return
        }
        // 用户主动触发单页翻译/重译时退出原图视图，确保译文完成后直接展示。
        if (viewMode == MangaViewMode.ORIGINAL) {
            viewMode = MangaViewMode.OVERLAY
        }
        coordinator.translatePage(
            illustId = previewContext.illustId,
            pageIndex = currentArtworkPageIndex,
            imageUrl = url,
            targetLanguage = targetLanguage,
            config = aiConfig,
            readingDirection = readingDirection,
            workContext = workContext,
            forceRefresh = forceRefresh,
            allowLongStripListOnly = allowLongStripListOnly,
            preferredMode = mangaMode,
            useLocalSomAnchors = mangaSettings.useLocalSomAnchors,
        )
    }

    val currentTranslated = currentPageState as? MangaPageTranslationState.Translated
    val orderedCurrentBlocks = remember(currentTranslated?.payload, readingDirection) {
        currentTranslated?.let {
            ComicBubbleSurfaceAnalyzer.reorderBlocks(it.payload, readingDirection)
        }.orEmpty()
    }
    val overlayAvailableForCurrent = currentTranslated?.payload?.displayHint == MangaDisplayHint.OVERLAY
    val isShowingTranslation = isShowingMangaTranslation(
        isTranslated = currentTranslated != null,
        viewMode = viewMode,
        overlayAvailable = overlayAvailableForCurrent,
        showListPanel = showListPanel,
    )
    val hasBakeableBlocksForCurrent = remember(orderedCurrentBlocks) {
        orderedCurrentBlocks.any { it.rect?.isValid == true && it.translatedText.isNotBlank() }
    }

    fun writeBakedPngToFile(pageIdx: Int, file: PlatformFile) {
        val baker = mangaImageBaker ?: return
        val imageUrl = pageUrlsByIndex[pageIdx] ?: return
        val key = MangaPageTaskKey(previewContext.illustId, pageIdx, targetLanguage)
        val translated = allPageStatesState.value[key] as? MangaPageTranslationState.Translated ?: return
        val blocks = ComicBubbleSurfaceAnalyzer.reorderBlocks(translated.payload, readingDirection)
        if (blocks.none { it.rect?.isValid == true && it.translatedText.isNotBlank() }) {
            ToastUtil.safeShortToast(RStrings.manga_export_no_overlay)
            return
        }
        isExportingPng = true
        coroutineScope.launch {
            try {
                val pngBytes = baker.bakePageToPng(
                    illustId = previewContext.illustId,
                    pageIndex = pageIdx,
                    imageUrl = imageUrl,
                    blocks = blocks,
                )
                file.write(pngBytes)
                ToastUtil.safeShortToast(RStrings.manga_export_success)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ToastUtil.safeShortToast(RStrings.manga_export_failed, error.message.orEmpty())
            } finally {
                isExportingPng = false
            }
        }
    }

    val mobileExportPngLauncher = if (platform !is Platform.Desktop) {
        rememberFileSaverLauncher(dialogSettings = FileKitDialogSettings.createDefault()) { file ->
            val pageIdx = pendingExportPageIndex
            pendingExportPageIndex = null
            if (file != null && pageIdx != null) {
                writeBakedPngToFile(pageIdx, file)
            }
        }
    } else {
        null
    }

    fun requestExportTranslatedPng() {
        if (isExportingPng || mangaImageBaker == null) return
        if (!hasBakeableBlocksForCurrent) {
            ToastUtil.safeShortToast(RStrings.manga_export_no_overlay)
            return
        }
        val pageIdx = currentArtworkPageIndex
        val suggestedName = "${previewContext.illustId}_p${pageIdx}_translated"
        if (mobileExportPngLauncher != null) {
            pendingExportPageIndex = pageIdx
            mobileExportPngLauncher.launch(suggestedName = suggestedName, defaultExtension = "png")
            return
        }
        coroutineScope.launch {
            val file = selectSaveFile(suggestedName, "png", RStrings.export_failed)
            if (file != null) {
                writeBakedPngToFile(pageIdx, file)
            }
        }
    }

    fun requestTranslateFullManga() {
        if (mangaMode == null) return
        coroutineScope.launch {
            val estimate = coordinator.estimateFullMangaPlan(
                illustId = previewContext.illustId,
                pageImageUrls = pageUrlsByIndex,
                targetLanguage = targetLanguage,
                config = aiConfig,
                preferredMode = mangaMode,
            )
            if (estimate.uncachedPageIndices.isEmpty()) {
                ToastUtil.safeShortToast(RStrings.manga_batch_all_cached)
            } else {
                pendingBatchEstimate = estimate
            }
        }
    }

    val useSidePanel = currentPaneLayoutInfo().sizeClass.isWidthAtLeastExpanded
    val showSideList = useSidePanel && showListPanel && currentTranslated != null

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val backgroundAlpha = (1f - abs(dragOffsetY) / (dismissDistance * 3f))
                    .coerceIn(0.45f, 1f)
                drawRect(Color.Black.copy(alpha = backgroundAlpha))
            }
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .pointerInput(onBack, dismissDistance) {
                        detectDragGestures(
                            onDragCancel = { dragOffsetY = 0f },
                            onDragEnd = {
                                if (abs(dragOffsetY) > dismissDistance) onBack()
                                dragOffsetY = 0f
                            },
                            onDrag = { change, dragAmount ->
                                if (abs(dragAmount.y) > abs(dragAmount.x)) {
                                    change.consume()
                                    dragOffsetY += dragAmount.y
                                }
                            }
                        )
                    }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { translationY = dragOffsetY }
                ) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize(),
                        key = { page -> pageIndices.getOrElse(page) { page } },
                    ) { page ->
                        val artworkPageIdx = pageIndices.getOrElse(page) { page }
                        val pageKey = MangaPageTaskKey(previewContext.illustId, artworkPageIdx, targetLanguage)
                        val transitionKey = sharedImage?.takeIf {
                            page == safeInitialIndex && page == pagerState.currentPage
                        }
                        MangaPreviewPageItem(
                            imageUrl = imageUrls[page],
                            pageKey = pageKey,
                            allPageStatesState = allPageStatesState,
                            readingDirection = readingDirection,
                            viewMode = viewMode,
                            transitionKey = transitionKey,
                            overlayRenderCache = overlayRenderCache,
                            peekedBlockIdsProvider = { peekedBlocksByPage[artworkPageIdx].orEmpty() },
                            highlightedBlockIdProvider = {
                                if (page == pagerState.currentPage) highlightedBlockId else null
                            },
                            onTogglePeekBlock = { hitId ->
                                val currentPeeked = peekedBlocksByPage[artworkPageIdx].orEmpty()
                                peekedBlocksByPage[artworkPageIdx] = if (hitId in currentPeeked) {
                                    currentPeeked - hitId
                                } else {
                                    currentPeeked + hitId
                                }
                            },
                        )
                    }

                    ImagePreviewTopBar(
                        currentPage = pagerState.currentPage + 1,
                        pageCount = imageUrls.size,
                        onBack = onBack,
                        modifier = Modifier.align(Alignment.TopCenter),
                        trailingActions = {
                            ImagePreviewMangaActions(
                                pageState = currentPageState,
                                isShowingTranslation = isShowingTranslation,
                                showListPanel = showListPanel,
                                onTranslateOrToggle = {
                                    when (currentPageState) {
                                        is MangaPageTranslationState.Translating -> Unit
                                        is MangaPageTranslationState.Translated -> {
                                            if (isShowingTranslation) {
                                                viewMode = MangaViewMode.ORIGINAL
                                                showListPanel = false
                                            } else if (overlayAvailableForCurrent) {
                                                viewMode = MangaViewMode.OVERLAY
                                                showListPanel = false
                                            } else {
                                                viewMode = MangaViewMode.LIST
                                                showListPanel = true
                                            }
                                        }
                                        is MangaPageTranslationState.Failed -> showOptionsSheet = true
                                        else -> triggerTranslateCurrent()
                                    }
                                },
                                onToggleListPanel = {
                                    showListPanel = !showListPanel
                                    if (showListPanel) viewMode = MangaViewMode.LIST
                                },
                                onOpenOptions = { showOptionsSheet = true },
                            )
                        },
                    )

                    val batchTask = currentBatchTask
                    if (batchTask != null && batchTask.isRunning) {
                        MangaBatchProgressBanner(
                            batch = batchTask,
                            onStop = { coordinator.cancelBatchTranslation(previewContext.illustId) },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 16.dp),
                        )
                    }
                }
            }

            if (showSideList) {
                Surface(
                    shape = MaterialTheme.shapes.large.copy(
                        topEnd = CornerSize(0.dp),
                        bottomEnd = CornerSize(0.dp),
                    ),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 2.dp,
                    modifier = Modifier
                        .width(360.dp)
                        .fillMaxHeight()
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .navigationBarsPadding(),
                ) {
                    MangaTranslationListContent(
                        payload = requireNotNull(currentTranslated).payload,
                        orderedBlocks = orderedCurrentBlocks,
                        readingDirection = readingDirection,
                        onToggleReadingDirection = {
                            readingDirection = if (readingDirection == MangaReadingDirection.RTL) {
                                MangaReadingDirection.LTR
                            } else {
                                MangaReadingDirection.RTL
                            }
                        },
                        modifier = Modifier.padding(top = 12.dp),
                        highlightedBlockId = highlightedBlockId,
                        onBlockClick = { block ->
                            highlightedBlockId = if (highlightedBlockId == block.id) null else block.id
                        },
                        onClose = { showListPanel = false },
                    )
                }
            }
        }

        // 紧凑屏使用底部表单展示译文列表面板。
        if (!useSidePanel && showListPanel && currentTranslated != null) {
            ModalBottomSheet(
                onDismissRequest = { showListPanel = false },
                sheetState = rememberBottomSheetState(
                    initialValue = SheetValue.Hidden,
                    enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
                ),
            ) {
                MangaTranslationListContent(
                    payload = currentTranslated.payload,
                    orderedBlocks = orderedCurrentBlocks,
                    readingDirection = readingDirection,
                    onToggleReadingDirection = {
                        readingDirection = if (readingDirection == MangaReadingDirection.RTL) {
                            MangaReadingDirection.LTR
                        } else {
                            MangaReadingDirection.RTL
                        }
                    },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    highlightedBlockId = highlightedBlockId,
                    onBlockClick = { block ->
                        highlightedBlockId = if (highlightedBlockId == block.id) null else block.id
                    },
                )
            }
        }
    }

    if (showOptionsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showOptionsSheet = false },
            sheetState = rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            ),
        ) {
            MangaTranslationOptionsContent(
                viewMode = viewMode,
                overlayAvailable = overlayAvailableForCurrent,
                readingDirection = readingDirection,
                settings = mangaSettings,
                estimatedPrefetchRequests = estimatedPrefetchRequests,
                serviceLabel = aiConfig.mangaServiceLabel,
                hasTranslation = currentTranslated != null,
                canTranslatePage = currentPageState !is MangaPageTranslationState.Translating,
                onSelectViewMode = { selected ->
                    viewMode = selected
                    when (selected) {
                        MangaViewMode.LIST -> {
                            if (currentTranslated != null) {
                                showOptionsSheet = false
                                showListPanel = true
                            }
                        }
                        MangaViewMode.OVERLAY, MangaViewMode.ORIGINAL -> {
                            showListPanel = false
                        }
                    }
                },
                onSelectReadingDirection = { direction ->
                    readingDirection = direction
                },
                onTogglePrefetch = { enabled ->
                    SettingRepository.setMangaTranslationSettings(
                        mangaSettings.copy(prefetchEnabled = enabled)
                    )
                    if (!enabled) {
                        coordinator.cancelPrefetchTasks()
                    }
                },
                onChangePrefetchCount = { count ->
                    SettingRepository.setMangaTranslationSettings(
                        mangaSettings.copy(prefetchPageCount = count)
                    )
                },
                onTranslatePage = {
                    showOptionsSheet = false
                    triggerTranslateCurrent(forceRefresh = currentTranslated != null)
                },
                modifier = Modifier.align(Alignment.CenterHorizontally),
                showPrefetchControls = imageUrls.size > 1,
                onOpenAiSettings = onOpenAiSettings?.let { open ->
                    {
                        showOptionsSheet = false
                        open()
                    }
                },
                isLocalOcrAvailable = isLocalOcrAvailable,
                onSelectPreferredMode = { mode ->
                    SettingRepository.setMangaTranslationSettings(
                        mangaSettings.copy(preferredMode = mode)
                    )
                    if (mode != mangaSettings.preferredMode) {
                        coordinator.cancelPrefetchTasks()
                    }
                },
                onToggleSomAnchors = { enabled ->
                    SettingRepository.setMangaTranslationSettings(
                        mangaSettings.copy(useLocalSomAnchors = enabled)
                    )
                },
                batchTask = currentBatchTask,
                canTranslateAllPages = imageUrls.size > 1,
                onRequestTranslateAllPages = {
                    showOptionsSheet = false
                    requestTranslateFullManga()
                },
                onCancelBatchTranslation = {
                    coordinator.cancelBatchTranslation(previewContext.illustId)
                },
                canExportTranslatedPng = hasBakeableBlocksForCurrent && mangaImageBaker != null &&
                        !pageUrlsByIndex[currentArtworkPageIndex].isNullOrBlank(),
                isExportingPng = isExportingPng,
                onExportTranslatedPng = {
                    showOptionsSheet = false
                    requestExportTranslatedPng()
                },
            )
        }
    }

    val batchEstimate = pendingBatchEstimate
    if (batchEstimate != null) {
        MangaBatchConfirmDialog(
            estimate = batchEstimate,
            serviceLabel = aiConfig.mangaServiceLabel,
            onConfirm = {
                pendingBatchEstimate = null
                val started = coordinator.startFullMangaTranslation(
                    illustId = previewContext.illustId,
                    title = previewContext.title,
                    pageImageUrls = pageUrlsByIndex,
                    targetLanguage = targetLanguage,
                    config = aiConfig,
                    readingDirection = readingDirection,
                    workContext = workContext,
                    preferredMode = batchEstimate.mode,
                    useLocalSomAnchors = mangaSettings.useLocalSomAnchors,
                )
                if (!started) {
                    // 前置校验不通过时触发当前页翻译以沿用统一本地化错误提示。
                    triggerTranslateCurrent()
                }
            },
            onDismiss = { pendingBatchEstimate = null },
        )
    }

    val longStripConfirmation = currentPageState as? MangaPageTranslationState.LongStripConfirmation
    if (longStripConfirmation != null) {
        MangaLongStripDialog(
            onConfirmListOnly = {
                coordinator.dismissLongStripConfirmation(currentPageKey)
                triggerTranslateCurrent(
                    forceRefresh = longStripConfirmation.forceRefresh,
                    allowLongStripListOnly = true,
                )
            },
            onDismiss = {
                coordinator.dismissLongStripConfirmation(currentPageKey)
            },
        )
    }
}

/** 判断当前页是否处于可见的译文展示态（叠加层可见或译文列表面板已展开）。 */
internal fun isShowingMangaTranslation(
    isTranslated: Boolean,
    viewMode: MangaViewMode,
    overlayAvailable: Boolean,
    showListPanel: Boolean,
): Boolean = isTranslated && (
    (viewMode == MangaViewMode.OVERLAY && overlayAvailable) ||
        (viewMode == MangaViewMode.LIST && showListPanel)
)

@Composable
internal fun ImagePreviewMangaActions(
    pageState: MangaPageTranslationState,
    isShowingTranslation: Boolean,
    showListPanel: Boolean,
    onTranslateOrToggle: () -> Unit,
    onToggleListPanel: () -> Unit,
    onOpenOptions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val neutralColors = IconButtonDefaults.filledTonalIconButtonColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val activeColors = IconButtonDefaults.filledTonalIconButtonColors(
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    )
    val isTranslating = pageState is MangaPageTranslationState.Translating
    val isTranslated = pageState is MangaPageTranslationState.Translated
    val translateContentDescription = stringResource(
        when {
            !isTranslated -> RStrings.manga_translate_action
            isShowingTranslation -> RStrings.show_original_text
            else -> RStrings.show_translated_text
        }
    )

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isTranslated) {
            FilledTonalIconButton(
                onClick = onToggleListPanel,
                shapes = IconButtonDefaults.shapes(),
                colors = if (showListPanel) activeColors else neutralColors,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ViewList,
                    contentDescription = stringResource(RStrings.manga_view_list),
                )
            }
        }

        FilledTonalIconButton(
            onClick = onTranslateOrToggle,
            modifier = Modifier.semantics { selected = isShowingTranslation },
            enabled = !isTranslating,
            shapes = IconButtonDefaults.shapes(),
            colors = if (isShowingTranslation) activeColors else neutralColors,
        ) {
            if (isTranslating) {
                LoadingIndicator(modifier = Modifier.size(22.dp))
            } else {
                Icon(
                    imageVector = Icons.Rounded.Translate,
                    contentDescription = translateContentDescription,
                )
            }
        }

        FilledTonalIconButton(
            onClick = onOpenOptions,
            shapes = IconButtonDefaults.shapes(),
            colors = neutralColors,
        ) {
            Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = stringResource(RStrings.manga_translation_settings_title),
            )
        }
    }
}

@Composable
internal fun ImagePreviewTopBar(
    currentPage: Int,
    pageCount: Int,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    trailingActions: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // 浮在全屏图片上的控件按规范使用中性底色作为例外，避免与作品配色冲突。
        FilledTonalIconButton(
            onClick = onBack,
            shapes = IconButtonDefaults.shapes(),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(RStrings.back),
            )
        }
        if (pageCount > 1) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Text(
                    text = "$currentPage/$pageCount",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelLarge.tabularNumbers,
                )
            }
        }
        Spacer(modifier = Modifier.weight(1f))
        trailingActions?.invoke()
    }
}

/**
 * 全屏看图单页组件：将单页翻译状态订阅与图片加载态隔离在页内，避免翻页或后台预译牵连其他页重组。
 */
@Composable
private fun MangaPreviewPageItem(
    imageUrl: String,
    pageKey: MangaPageTaskKey,
    allPageStatesState: State<Map<MangaPageTaskKey, MangaPageTranslationState>>,
    readingDirection: MangaReadingDirection,
    viewMode: MangaViewMode,
    transitionKey: PictureImageKey?,
    overlayRenderCache: MangaOverlayRenderCache,
    peekedBlockIdsProvider: () -> Set<Int>,
    highlightedBlockIdProvider: () -> Int?,
    onTogglePeekBlock: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pageState by remember(allPageStatesState, pageKey) {
        computedStateOf { allPageStatesState.value[pageKey] as? MangaPageTranslationState.Translated }
    }
    val translated = pageState
    val orderedBlocks = remember(translated?.payload, readingDirection) {
        translated?.let {
            ComicBubbleSurfaceAnalyzer.reorderBlocks(it.payload, readingDirection)
        }.orEmpty()
    }
    val showOverlay = translated != null &&
        translated.payload.displayHint == MangaDisplayHint.OVERLAY &&
        viewMode == MangaViewMode.OVERLAY
    val zoomState = rememberCoilZoomState()
    var loadState by remember(imageUrl) { mutableStateOf(ImageLoadState.Loading) }

    Box(modifier = modifier.fillMaxSize()) {
        CoilZoomAsyncImage(
            model = imageUrl,
            contentDescription = null,
            modifier = Modifier
                .navigationSharedImage(transitionKey)
                .fillMaxSize(),
            contentScale = ContentScale.Fit,
            zoomState = zoomState,
            onLoading = { loadState = ImageLoadState.Loading },
            onSuccess = { loadState = ImageLoadState.Loaded },
            onError = { loadState = ImageLoadState.Failed },
            onTap = { tapOffset ->
                if (showOverlay && orderedBlocks.isNotEmpty()) {
                    val hitId = findTappedMangaBlockId(
                        blocks = orderedBlocks,
                        displayRect = zoomState.zoomable.contentDisplayRectF,
                        tapOffset = tapOffset,
                    )
                    if (hitId != null) {
                        onTogglePeekBlock(hitId)
                    }
                }
            },
        )

        if (showOverlay && loadState == ImageLoadState.Loaded) {
            MangaTranslationOverlay(
                blocks = orderedBlocks,
                displayRectProvider = { zoomState.zoomable.contentDisplayRectF },
                peekedBlockIdsProvider = peekedBlockIdsProvider,
                modifier = Modifier.fillMaxSize(),
                highlightedBlockIdProvider = highlightedBlockIdProvider,
                isTransformingProvider = {
                    zoomState.zoomable.continuousTransformType != ContinuousTransformType.NONE
                },
                renderCache = overlayRenderCache,
                pageCacheKey = pageKey,
            )
        }

        when (loadState) {
            ImageLoadState.Loading -> LoadingIndicator(modifier = Modifier.align(Alignment.Center))
            ImageLoadState.Failed -> Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                modifier = Modifier.align(Alignment.Center),
                tint = Color.White,
            )
            ImageLoadState.Loaded -> Unit
        }
    }
}
