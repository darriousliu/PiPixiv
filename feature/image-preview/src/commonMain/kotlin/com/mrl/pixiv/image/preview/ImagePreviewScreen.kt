package com.mrl.pixiv.image.preview

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SelectableDropdownMenuItem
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.github.panpf.zoomimage.CoilZoomAsyncImage
import com.github.panpf.zoomimage.CoilZoomState
import com.github.panpf.zoomimage.zoom.ContinuousTransformType
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastExpanded
import com.mrl.pixiv.common.compose.navigationSharedImage
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.ui.manga.MangaBatchConfirmDialog
import com.mrl.pixiv.common.compose.ui.manga.MangaBatchProgressBanner
import com.mrl.pixiv.common.compose.ui.manga.MangaLongStripDialog
import com.mrl.pixiv.common.compose.ui.manga.MangaOverlayRenderCache
import com.mrl.pixiv.common.compose.ui.manga.MangaReadingDirectionSaver
import com.mrl.pixiv.common.compose.ui.manga.MangaTranslationListContent
import com.mrl.pixiv.common.compose.ui.manga.MangaTranslationOptionsContent
import com.mrl.pixiv.common.compose.ui.manga.MangaTranslationOverlay
import com.mrl.pixiv.common.compose.ui.manga.MangaViewMode
import com.mrl.pixiv.common.compose.ui.manga.MangaViewModeSaver
import com.mrl.pixiv.common.compose.ui.manga.findTappedMangaBlockId
import com.mrl.pixiv.common.compose.ui.manga.rememberMangaOverlayRenderCache
import com.mrl.pixiv.common.compose.ui.manga.resolveMangaTranslationErrorText
import com.mrl.pixiv.common.data.manga.MangaDisplayHint
import com.mrl.pixiv.common.data.manga.MangaReadingDirection
import com.mrl.pixiv.common.data.manga.resolveInitialMangaReadingDirection
import com.mrl.pixiv.common.data.setting.BrowsingSettings
import com.mrl.pixiv.common.data.setting.PreviewImageQuality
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
import com.mrl.pixiv.common.router.ImagePreviewPageQualityUrls
import com.mrl.pixiv.common.router.PictureImageKey
import com.mrl.pixiv.common.util.Platform
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.ToastUtil
import com.mrl.pixiv.common.util.isDesktop
import com.mrl.pixiv.common.util.platform
import com.mrl.pixiv.common.util.selectSaveFile
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.export_failed
import com.mrl.pixiv.strings.fullscreen_switch_image_quality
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
import com.mrl.pixiv.strings.preview_image_quality_high
import com.mrl.pixiv.strings.preview_image_quality_medium
import com.mrl.pixiv.strings.preview_image_quality_original
import com.mrl.pixiv.strings.show_original_text
import com.mrl.pixiv.strings.show_translated_text
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitDialogSettings
import io.github.vinceglb.filekit.dialogs.compose.rememberFileSaverLauncher
import io.github.vinceglb.filekit.write
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.mp.KoinPlatform

internal const val IMAGE_PREVIEW_QUALITY_BUTTON_TAG = "image_preview_quality_button"
internal const val IMAGE_PREVIEW_PAGE_INDICATOR_TAG = "image_preview_page_indicator"
private const val MANGA_PREFETCH_SETTLE_DEBOUNCE_MS = 250L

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
    browsingSettings: BrowsingSettings = BrowsingSettings(),
    qualityVariants: List<ImagePreviewPageQualityUrls> = emptyList(),
    initialPlaceholderUrl: String? = null,
) {
    ImagePreviewScreenContent(
        imageUrls = imageUrls,
        initialIndex = initialIndex,
        onBack = onBack,
        modifier = modifier,
        sharedImage = sharedImage,
        previewContext = previewContext,
        onOpenAiSettings = onOpenAiSettings,
        browsingSettings = browsingSettings,
        qualityVariants = qualityVariants,
        initialPlaceholderUrl = initialPlaceholderUrl,
    )
}

@Composable
internal fun ImagePreviewScreenContent(
    imageUrls: List<String>,
    initialIndex: Int,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    sharedImage: PictureImageKey? = null,
    previewContext: ImagePreviewContext? = null,
    onOpenAiSettings: (() -> Unit)? = null,
    browsingSettings: BrowsingSettings = BrowsingSettings(),
    qualityVariants: List<ImagePreviewPageQualityUrls> = emptyList(),
    initialPlaceholderUrl: String? = null,
    isDesktop: Boolean = platform.isDesktop(),
    wheelThrottleMs: Long = DEFAULT_WHEEL_PAGE_THROTTLE_MS,
    clockMillis: (() -> Long)? = null,
) {
    if (imageUrls.isEmpty()) {
        LaunchedEffect(Unit) {
            onBack()
        }
        return
    }

    val safeInitialIndex = initialIndex.coerceIn(0, imageUrls.lastIndex)
    // 会话级临时画质选择：仅作用于本次全屏预览，不写回全局浏览设置。
    var sessionQualityName by rememberSaveable {
        mutableStateOf(browsingSettings.fullscreenImageQuality.name)
    }
    val sessionQuality = PreviewImageQuality.entries.firstOrNull { it.name == sessionQualityName }
        ?: browsingSettings.fullscreenImageQuality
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
            browsingSettings = browsingSettings,
            qualityVariants = qualityVariants,
            initialPlaceholderUrl = initialPlaceholderUrl,
            sessionQuality = sessionQuality,
            onSelectSessionQuality = { sessionQualityName = it.name },
            onBack = onBack,
            modifier = modifier,
            isDesktop = isDesktop,
            wheelThrottleMs = wheelThrottleMs,
            clockMillis = clockMillis,
        )
        return
    }

    ArtworkMangaImagePreview(
        imageUrls = imageUrls,
        safeInitialIndex = safeInitialIndex,
        sharedImage = sharedImage,
        previewContext = previewContext,
        coordinator = coordinator,
        browsingSettings = browsingSettings,
        qualityVariants = qualityVariants,
        initialPlaceholderUrl = initialPlaceholderUrl,
        sessionQuality = sessionQuality,
        onSelectSessionQuality = { sessionQualityName = it.name },
        onBack = onBack,
        onOpenAiSettings = onOpenAiSettings,
        modifier = modifier,
        isDesktop = isDesktop,
        wheelThrottleMs = wheelThrottleMs,
        clockMillis = clockMillis,
    )
}

internal fun resolveEffectivePreviewUrl(
    page: Int,
    imageUrls: List<String>,
    qualityVariants: List<ImagePreviewPageQualityUrls>,
    sessionQuality: PreviewImageQuality,
): String {
    val fallback = imageUrls[page]
    return qualityVariants.getOrNull(page)?.urlFor(sessionQuality, fallback) ?: fallback
}

@Composable
private fun PlainImagePreviewContent(
    imageUrls: List<String>,
    safeInitialIndex: Int,
    sharedImage: PictureImageKey?,
    browsingSettings: BrowsingSettings,
    qualityVariants: List<ImagePreviewPageQualityUrls>,
    initialPlaceholderUrl: String?,
    sessionQuality: PreviewImageQuality,
    onSelectSessionQuality: (PreviewImageQuality) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    isDesktop: Boolean = platform.isDesktop(),
    wheelThrottleMs: Long = DEFAULT_WHEEL_PAGE_THROTTLE_MS,
    clockMillis: (() -> Long)? = null,
) {
    val platformContext = LocalPlatformContext.current
    val pagerState = rememberPagerState(
        initialPage = safeInitialIndex,
        pageCount = { imageUrls.size },
    )
    var showControls by remember { mutableStateOf(true) }
    var showQualityMenu by remember { mutableStateOf(false) }
    val loadedUrlByPage = remember { mutableStateMapOf<Int, String>() }

    val currentPageQualities = remember(qualityVariants, pagerState.currentPage) {
        qualityVariants.getOrNull(pagerState.currentPage)?.availableQualities().orEmpty()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        val pagerHostContent: @Composable (Int, CoilZoomState, (Offset) -> Unit) -> Unit =
            { page, zoomState, onCanvasTap ->
                val effectiveUrl = resolveEffectivePreviewUrl(
                    page = page,
                    imageUrls = imageUrls,
                    qualityVariants = qualityVariants,
                    sessionQuality = sessionQuality,
                )
                val previousLoadedUrl = loadedUrlByPage[page]
                val placeholderCacheKey = previousLoadedUrl?.takeIf { it != effectiveUrl }
                    ?: initialPlaceholderUrl?.takeIf { page == safeInitialIndex && it != effectiveUrl }
                val request = remember(platformContext, effectiveUrl, placeholderCacheKey) {
                    ImageRequest.Builder(platformContext)
                        .data(effectiveUrl)
                        .placeholderMemoryCacheKey(placeholderCacheKey)
                        .build()
                }
                var loadState by remember(effectiveUrl) { mutableStateOf(ImageLoadState.Loading) }
                var hasActivePlaceholder by remember(effectiveUrl) { mutableStateOf(false) }
                val transitionKey = sharedImage?.takeIf {
                    page == safeInitialIndex && page == pagerState.currentPage
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    CoilZoomAsyncImage(
                        model = request,
                        contentDescription = null,
                        modifier = Modifier
                            .navigationSharedImage(transitionKey)
                            .fillMaxSize(),
                        contentScale = ContentScale.Fit,
                        zoomState = zoomState,
                        onLoading = { state ->
                            loadState = ImageLoadState.Loading
                            hasActivePlaceholder = state.painter != null
                        },
                        onSuccess = {
                            loadState = ImageLoadState.Loaded
                            hasActivePlaceholder = false
                            loadedUrlByPage[page] = effectiveUrl
                        },
                        onError = {
                            loadState = ImageLoadState.Failed
                            hasActivePlaceholder = false
                        },
                        onTap = onCanvasTap,
                    )
                    when (loadState) {
                        ImageLoadState.Loading -> if (!hasActivePlaceholder) {
                            ContainedLoadingIndicator(modifier = Modifier.align(Alignment.Center))
                        }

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

        ImagePreviewPagerHost(
            pagerState = pagerState,
            pageCount = imageUrls.size,
            browsingSettings = browsingSettings,
            isOverlayOpen = showQualityMenu,
            onToggleControls = { showControls = !showControls },
            isDesktop = isDesktop,
            wheelThrottleMs = wheelThrottleMs,
            clockMillis = clockMillis,
            pageKey = { page -> "$page:${imageUrls[page]}" },
            pageContent = pagerHostContent,
        )

        AnimatedVisibility(
            visible = showControls || showQualityMenu,
            modifier = Modifier.align(Alignment.TopCenter),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            ImagePreviewTopBar(
                currentPage = pagerState.currentPage + 1,
                pageCount = imageUrls.size,
                onBack = onBack,
                trailingActions = if (currentPageQualities.size > 1) {
                    { compactQualityButton ->
                        ImagePreviewQualityMenuButton(
                            availableQualities = currentPageQualities,
                            selectedQuality = sessionQuality,
                            expanded = showQualityMenu,
                            onExpandedChange = { showQualityMenu = it },
                            onSelectQuality = onSelectSessionQuality,
                            compact = compactQualityButton,
                        )
                    }
                } else {
                    null
                },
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
    browsingSettings: BrowsingSettings,
    qualityVariants: List<ImagePreviewPageQualityUrls>,
    initialPlaceholderUrl: String?,
    sessionQuality: PreviewImageQuality,
    onSelectSessionQuality: (PreviewImageQuality) -> Unit,
    onBack: () -> Unit,
    onOpenAiSettings: (() -> Unit)?,
    modifier: Modifier = Modifier,
    isDesktop: Boolean = platform.isDesktop(),
    wheelThrottleMs: Long = DEFAULT_WHEEL_PAGE_THROTTLE_MS,
    clockMillis: (() -> Long)? = null,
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
    // 漫画翻译缓存键、预译/批量估算与烘焙导出始终对齐原图 URL，避免切换全屏显示画质导致修订错位。
    val canonicalOriginalUrlsByIndex = remember(pageIndices, imageUrls, qualityVariants) {
        pageIndices.mapIndexed { pos, artworkPageIdx ->
            val original = qualityVariants.getOrNull(pos)?.original?.takeIf { it.isNotBlank() }
            artworkPageIdx to (original ?: imageUrls[pos])
        }.toMap()
    }
    val displayUrlsByIndex = remember(pageIndices, imageUrls, qualityVariants, sessionQuality) {
        pageIndices.mapIndexed { pos, artworkPageIdx ->
            artworkPageIdx to resolveEffectivePreviewUrl(
                page = pos,
                imageUrls = imageUrls,
                qualityVariants = qualityVariants,
                sessionQuality = sessionQuality,
            )
        }.toMap()
    }
    val fallbackCacheUrlsByIndex = remember(
        mangaSettings.detailUseOriginalImage,
        canonicalOriginalUrlsByIndex,
        displayUrlsByIndex,
    ) {
        if (mangaSettings.detailUseOriginalImage) {
            emptyMap()
        } else {
            displayUrlsByIndex.filter { (pageIdx, url) ->
                url.isNotBlank() && url != canonicalOriginalUrlsByIndex[pageIdx]
            }
        }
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
        pageCount = { imageUrls.size },
    )
    val currentArtworkPageIndex = pageIndices.getOrElse(pagerState.currentPage) { pagerState.currentPage }
    val settledArtworkPageIndex = pageIndices.getOrElse(pagerState.settledPage) { pagerState.settledPage }
    val currentPageKey = MangaPageTaskKey(previewContext.illustId, currentArtworkPageIndex, targetLanguage)
    val currentPageState by remember(allPageStatesState, currentPageKey) {
        computedStateOf { allPageStatesState.value[currentPageKey] ?: MangaPageTranslationState.Idle }
    }

    var viewMode by rememberSaveable(previewContext.illustId, stateSaver = MangaViewModeSaver) {
        mutableStateOf(MangaViewMode.OVERLAY)
    }
    var readingDirection by rememberSaveable(
        previewContext.illustId,
        previewContext.illustBookStyle,
        stateSaver = MangaReadingDirectionSaver,
    ) {
        mutableStateOf(resolveInitialMangaReadingDirection(previewContext.illustBookStyle))
    }
    var showControls by remember { mutableStateOf(true) }
    var showQualityMenu by remember { mutableStateOf(false) }
    var showListPanel by rememberSaveable(previewContext.illustId) { mutableStateOf(false) }
    var showOptionsSheet by rememberSaveable(previewContext.illustId) { mutableStateOf(false) }
    var highlightedBlockId by remember(currentArtworkPageIndex) { mutableStateOf<Int?>(null) }
    val peekedBlocksByPage = remember(previewContext.illustId) {
        mutableStateMapOf<Int, Set<Int>>()
    }
    val loadedUrlByPage = remember(previewContext.illustId) { mutableStateMapOf<Int, String>() }
    var estimatedPrefetchRequests by remember { mutableIntStateOf(0) }
    var pendingBatchEstimate by remember(previewContext.illustId, aiConfig, mangaMode) {
        mutableStateOf<MangaBatchEstimate?>(null)
    }
    var isExportingPng by remember(previewContext.illustId) { mutableStateOf(false) }
    var pendingExportPageIndex by remember(previewContext.illustId) { mutableStateOf<Int?>(null) }

    // 预加载本地已有漫画译文缓存，并清理配置或本地识别就绪后已失效的旧失败状态。
    LaunchedEffect(
        previewContext.illustId,
        canonicalOriginalUrlsByIndex,
        targetLanguage,
        aiConfig,
        isLocalOcrAvailable,
    ) {
        coordinator.preloadCachedPages(
            illustId = previewContext.illustId,
            pageImageUrls = canonicalOriginalUrlsByIndex,
            targetLanguage = targetLanguage,
            config = aiConfig,
        )
    }

    // 翻页彻底停稳后且开启预译时，经短暂防抖再自动预译后续未缓存页，避免快速连续翻页取消/重启动画时触发中间页预译。
    LaunchedEffect(
        settledArtworkPageIndex,
        pagerState.isScrollInProgress,
        mangaSettings.prefetchEnabled,
        mangaMode,
        mangaSettings.safePrefetchPageCount,
        targetLanguage,
        aiConfig,
        readingDirection,
        fallbackCacheUrlsByIndex,
    ) {
        if (
            !pagerState.isScrollInProgress &&
            mangaSettings.prefetchEnabled &&
            mangaMode != null &&
            imageUrls.size > 1
        ) {
            delay(MANGA_PREFETCH_SETTLE_DEBOUNCE_MS)
            coordinator.prefetchNextPages(
                illustId = previewContext.illustId,
                pageImageUrls = canonicalOriginalUrlsByIndex,
                fallbackCacheUrls = fallbackCacheUrlsByIndex,
                currentPageIndex = settledArtworkPageIndex,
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
                pageImageUrls = canonicalOriginalUrlsByIndex,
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
        val url = canonicalOriginalUrlsByIndex[currentArtworkPageIndex] ?: return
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
            fallbackCacheUrl = fallbackCacheUrlsByIndex[currentArtworkPageIndex],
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
        val imageUrl = canonicalOriginalUrlsByIndex[pageIdx] ?: return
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
                pageImageUrls = canonicalOriginalUrlsByIndex,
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
    val showBottomList = !useSidePanel && showListPanel && currentTranslated != null
    val longStripConfirmation = currentPageState as? MangaPageTranslationState.LongStripConfirmation
    val isOverlayOpen = showQualityMenu ||
        showOptionsSheet ||
        showBottomList ||
        pendingBatchEstimate != null ||
        longStripConfirmation != null
    val isTranslatingOrBatchRunning = currentPageState is MangaPageTranslationState.Translating ||
        currentBatchTask?.isRunning == true
    val currentPageQualities = remember(qualityVariants, pagerState.currentPage) {
        qualityVariants.getOrNull(pagerState.currentPage)?.availableQualities().orEmpty()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                val mangaPageContent: @Composable (Int, CoilZoomState, (Offset) -> Unit) -> Unit =
                    { page, zoomState, onCanvasTap ->
                        val artworkPageIdx = pageIndices.getOrElse(page) { page }
                        val pageKey = MangaPageTaskKey(previewContext.illustId, artworkPageIdx, targetLanguage)
                        val transitionKey = sharedImage?.takeIf {
                            page == safeInitialIndex && page == pagerState.currentPage
                        }
                        val effectiveUrl = resolveEffectivePreviewUrl(
                            page = page,
                            imageUrls = imageUrls,
                            qualityVariants = qualityVariants,
                            sessionQuality = sessionQuality,
                        )
                        val previousLoadedUrl = loadedUrlByPage[page]
                        val placeholderCacheKey = previousLoadedUrl?.takeIf { it != effectiveUrl }
                            ?: initialPlaceholderUrl?.takeIf { page == safeInitialIndex && it != effectiveUrl }
                        MangaPreviewPageItem(
                            imageUrl = effectiveUrl,
                            placeholderCacheKey = placeholderCacheKey,
                            zoomState = zoomState,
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
                            onImageLoaded = { loadedUrlByPage[page] = effectiveUrl },
                            onOutsideTap = onCanvasTap,
                        )
                    }

                ImagePreviewPagerHost(
                    pagerState = pagerState,
                    pageCount = imageUrls.size,
                    browsingSettings = browsingSettings,
                    isOverlayOpen = isOverlayOpen,
                    onToggleControls = { showControls = !showControls },
                    isDesktop = isDesktop,
                    wheelThrottleMs = wheelThrottleMs,
                    clockMillis = clockMillis,
                    pageKey = { page -> pageIndices.getOrElse(page) { page } },
                    pageContent = mangaPageContent,
                )

                androidx.compose.animation.AnimatedVisibility(
                    visible = showControls || isOverlayOpen || isTranslatingOrBatchRunning,
                    modifier = Modifier.align(Alignment.TopCenter),
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    ImagePreviewTopBar(
                        currentPage = pagerState.currentPage + 1,
                        pageCount = imageUrls.size,
                        onBack = onBack,
                        hasDenseTrailingActions = true,
                        trailingActions = { compactQualityButton ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(if (compactQualityButton) 4.dp else 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (currentPageQualities.size > 1) {
                                    ImagePreviewQualityMenuButton(
                                        availableQualities = currentPageQualities,
                                        selectedQuality = sessionQuality,
                                        expanded = showQualityMenu,
                                        onExpandedChange = { showQualityMenu = it },
                                        onSelectQuality = onSelectSessionQuality,
                                        compact = compactQualityButton,
                                    )
                                }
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
                                    compact = compactQualityButton,
                                )
                            }
                        },
                    )
                }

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
        if (showBottomList) {
            val bottomTranslated = requireNotNull(currentTranslated)
            ModalBottomSheet(
                onDismissRequest = { showListPanel = false },
                sheetState = rememberBottomSheetState(
                    initialValue = SheetValue.Hidden,
                    enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
                ),
            ) {
                MangaTranslationListContent(
                    payload = bottomTranslated.payload,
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
                        mangaSettings.copy(prefetchEnabled = enabled),
                    )
                    if (!enabled) {
                        coordinator.cancelPrefetchTasks()
                    }
                },
                onChangePrefetchCount = { count ->
                    SettingRepository.setMangaTranslationSettings(
                        mangaSettings.copy(prefetchPageCount = count),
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
                        mangaSettings.copy(preferredMode = mode),
                    )
                    if (mode != mangaSettings.preferredMode) {
                        coordinator.cancelPrefetchTasks()
                    }
                },
                onToggleSomAnchors = { enabled ->
                    SettingRepository.setMangaTranslationSettings(
                        mangaSettings.copy(useLocalSomAnchors = enabled),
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
                    !canonicalOriginalUrlsByIndex[currentArtworkPageIndex].isNullOrBlank(),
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
                    pageImageUrls = canonicalOriginalUrlsByIndex,
                    fallbackCacheUrls = fallbackCacheUrlsByIndex,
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

/** 顶栏唯一的画质切换下拉菜单按钮，点击可在中等 / 高 / 原图之间临时切换；窄屏漫画顶栏下收敛为紧凑图标按钮避免挤压操作区。 */
@Composable
internal fun ImagePreviewQualityMenuButton(
    availableQualities: List<PreviewImageQuality>,
    selectedQuality: PreviewImageQuality,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSelectQuality: (PreviewImageQuality) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val activeQuality = if (selectedQuality in availableQualities) {
        selectedQuality
    } else {
        availableQualities.lastOrNull() ?: selectedQuality
    }
    val switchDesc = stringResource(RStrings.fullscreen_switch_image_quality)
    val activeQualityLabel = previewImageQualityLabel(activeQuality)

    Box(modifier = modifier) {
        if (compact) {
            FilledTonalIconButton(
                onClick = { onExpandedChange(true) },
                modifier = Modifier.testTag(IMAGE_PREVIEW_QUALITY_BUTTON_TAG),
                shapes = IconButtonDefaults.shapes(),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Photo,
                    contentDescription = "$switchDesc: $activeQualityLabel",
                )
            }
        } else {
            Surface(
                onClick = { onExpandedChange(true) },
                modifier = Modifier
                    .defaultMinSize(minHeight = 40.dp)
                    .semantics { contentDescription = "$switchDesc: $activeQualityLabel" }
                    .testTag(IMAGE_PREVIEW_QUALITY_BUTTON_TAG),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ) {
                Row(
                    modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = activeQualityLabel,
                        maxLines = 1,
                        softWrap = false,
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        DropdownMenuPopup(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
        ) {
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                availableQualities.forEachIndexed { index, quality ->
                    val isSelected = quality == activeQuality
                    SelectableDropdownMenuItem(
                        selected = isSelected,
                        onClick = {
                            onSelectQuality(quality)
                            onExpandedChange(false)
                        },
                        text = { Text(text = previewImageQualityLabel(quality)) },
                        shapes = MenuDefaults.itemShape(index, availableQualities.size),
                        trailingContent = if (isSelected) {
                            { Icon(imageVector = Icons.Rounded.Check, contentDescription = null) }
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun previewImageQualityLabel(quality: PreviewImageQuality): String = when (quality) {
    PreviewImageQuality.MEDIUM -> stringResource(RStrings.preview_image_quality_medium)
    PreviewImageQuality.HIGH -> stringResource(RStrings.preview_image_quality_high)
    PreviewImageQuality.ORIGINAL -> stringResource(RStrings.preview_image_quality_original)
}

@Composable
internal fun ImagePreviewMangaActions(
    pageState: MangaPageTranslationState,
    isShowingTranslation: Boolean,
    showListPanel: Boolean,
    onTranslateOrToggle: () -> Unit,
    onToggleListPanel: () -> Unit,
    onOpenOptions: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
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
        },
    )

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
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
    hasDenseTrailingActions: Boolean = false,
    trailingActions: (@Composable (compactQualityButton: Boolean) -> Unit)? = null,
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            .padding(8.dp),
    ) {
        // 漫画预览顶栏右侧最多含 4 个操作按钮，较窄屏下将画质入口收敛为图标并在极窄屏把页码折行，确保所有按钮保持完整触控宽度。
        val compactQualityButton = hasDenseTrailingActions && maxWidth < 460.dp
        val wrapPageIndicator = hasDenseTrailingActions && pageCount > 1 && maxWidth < 380.dp

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                if (pageCount > 1 && !wrapPageIndicator) {
                    ImagePreviewPageIndicator(currentPage = currentPage, pageCount = pageCount)
                }
                Spacer(modifier = Modifier.weight(1f))
                trailingActions?.invoke(compactQualityButton)
            }
            if (wrapPageIndicator) {
                ImagePreviewPageIndicator(
                    currentPage = currentPage,
                    pageCount = pageCount,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun ImagePreviewPageIndicator(
    currentPage: Int,
    pageCount: Int,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Text(
            text = "$currentPage/$pageCount",
            modifier = Modifier
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .testTag(IMAGE_PREVIEW_PAGE_INDICATOR_TAG),
            maxLines = 1,
            softWrap = false,
            style = MaterialTheme.typography.labelLarge.tabularNumbers,
        )
    }
}

/**
 * 全屏看图单页组件：将单页翻译状态订阅与图片加载态隔离在页内，避免翻页或后台预译牵连其他页重组。
 */
@Composable
private fun MangaPreviewPageItem(
    imageUrl: String,
    placeholderCacheKey: String?,
    zoomState: CoilZoomState,
    pageKey: MangaPageTaskKey,
    allPageStatesState: State<Map<MangaPageTaskKey, MangaPageTranslationState>>,
    readingDirection: MangaReadingDirection,
    viewMode: MangaViewMode,
    transitionKey: PictureImageKey?,
    overlayRenderCache: MangaOverlayRenderCache,
    peekedBlockIdsProvider: () -> Set<Int>,
    highlightedBlockIdProvider: () -> Int?,
    onTogglePeekBlock: (Int) -> Unit,
    onImageLoaded: () -> Unit,
    onOutsideTap: (Offset) -> Unit,
    modifier: Modifier = Modifier,
) {
    val platformContext = LocalPlatformContext.current
    val request = remember(platformContext, imageUrl, placeholderCacheKey) {
        ImageRequest.Builder(platformContext)
            .data(imageUrl)
            .placeholderMemoryCacheKey(placeholderCacheKey)
            .build()
    }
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
    var loadState by remember(imageUrl) { mutableStateOf(ImageLoadState.Loading) }
    var hasActivePlaceholder by remember(imageUrl) { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        CoilZoomAsyncImage(
            model = request,
            contentDescription = null,
            modifier = Modifier
                .navigationSharedImage(transitionKey)
                .fillMaxSize(),
            contentScale = ContentScale.Fit,
            zoomState = zoomState,
            onLoading = { state ->
                loadState = ImageLoadState.Loading
                hasActivePlaceholder = state.painter != null
            },
            onSuccess = {
                loadState = ImageLoadState.Loaded
                hasActivePlaceholder = false
                onImageLoaded()
            },
            onError = {
                loadState = ImageLoadState.Failed
                hasActivePlaceholder = false
            },
            onTap = { tapOffset ->
                if (showOverlay && orderedBlocks.isNotEmpty()) {
                    val hitId = findTappedMangaBlockId(
                        blocks = orderedBlocks,
                        displayRect = zoomState.zoomable.contentDisplayRectF,
                        tapOffset = tapOffset,
                    )
                    if (hitId != null) {
                        onTogglePeekBlock(hitId)
                        return@CoilZoomAsyncImage
                    }
                }
                onOutsideTap(tapOffset)
            },
        )

        if (showOverlay && (loadState == ImageLoadState.Loaded || hasActivePlaceholder)) {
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
            ImageLoadState.Loading -> if (!hasActivePlaceholder) {
                ContainedLoadingIndicator(modifier = Modifier.align(Alignment.Center))
            }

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
