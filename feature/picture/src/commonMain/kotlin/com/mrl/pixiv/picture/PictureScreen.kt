package com.mrl.pixiv.picture

import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HideImage
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorPosition
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.paging.compose.collectAsLazyPagingItems
import coil3.PlatformContext
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.mrl.pixiv.common.compose.IllustGridDefaults
import com.mrl.pixiv.common.compose.IllustGridSpacing
import com.mrl.pixiv.common.compose.layout.ResizableSplitLayout
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastExpanded
import com.mrl.pixiv.common.compose.layout.rememberSplitPaneState
import com.mrl.pixiv.common.compose.navigationSharedImage
import com.mrl.pixiv.common.compose.theme.groupInset
import com.mrl.pixiv.common.compose.ui.BlockSurface
import com.mrl.pixiv.common.compose.ui.CommentEntryGroup
import com.mrl.pixiv.common.compose.ui.IllustBottomBookmarkSheet
import com.mrl.pixiv.common.compose.ui.ListTrailingMeta
import com.mrl.pixiv.common.compose.ui.SectionHeader
import com.mrl.pixiv.common.compose.ui.illust.SquareIllustItem
import com.mrl.pixiv.common.compose.ui.manga.MangaBatchConfirmDialog
import com.mrl.pixiv.common.compose.ui.manga.MangaLongStripDialog
import com.mrl.pixiv.common.compose.ui.manga.MangaOverlayRenderCache
import com.mrl.pixiv.common.compose.ui.manga.MangaPageStatusPill
import com.mrl.pixiv.common.compose.ui.manga.MangaTranslationListContent
import com.mrl.pixiv.common.compose.ui.manga.MangaTranslationOptionsContent
import com.mrl.pixiv.common.compose.ui.manga.MangaTranslationOverlay
import com.mrl.pixiv.common.compose.ui.manga.MangaViewMode
import com.mrl.pixiv.common.compose.ui.manga.rememberMangaOverlayRenderCache
import com.mrl.pixiv.common.compose.ui.manga.resolveMangaTranslationErrorText
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.Restrict
import com.mrl.pixiv.common.data.Type
import com.mrl.pixiv.common.data.manga.MangaDisplayHint
import com.mrl.pixiv.common.data.manga.MangaReadingDirection
import com.mrl.pixiv.common.data.manga.resolveInitialMangaReadingDirection
import com.mrl.pixiv.common.data.search.SearchType
import com.mrl.pixiv.common.data.setting.PreviewImageQuality
import com.mrl.pixiv.common.repository.BlockingRepositoryV2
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
import com.mrl.pixiv.common.repository.requireUserPreferenceValue
import com.mrl.pixiv.common.repository.resolveNovelTranslationTargetLanguage
import com.mrl.pixiv.common.repository.viewmodel.bookmark.BookmarkState
import com.mrl.pixiv.common.repository.viewmodel.bookmark.isBookmark
import com.mrl.pixiv.common.repository.viewmodel.bookmark.isPrivateBookmark
import com.mrl.pixiv.common.repository.viewmodel.follow.FollowState
import com.mrl.pixiv.common.repository.viewmodel.follow.isFollowing
import com.mrl.pixiv.common.router.CommentType
import com.mrl.pixiv.common.router.Destination
import com.mrl.pixiv.common.router.ImagePreviewContext
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.PictureCoverSource
import com.mrl.pixiv.common.router.PictureImageKey
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.Platform
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.ShareUtil
import com.mrl.pixiv.common.util.ToastUtil
import com.mrl.pixiv.common.util.adaptiveFileSize1
import com.mrl.pixiv.common.util.conditionally
import com.mrl.pixiv.common.util.copyToClipboard
import com.mrl.pixiv.common.util.isDesktop
import com.mrl.pixiv.common.util.platform
import com.mrl.pixiv.common.util.selectSaveFile
import com.mrl.pixiv.common.util.throttleClick
import com.mrl.pixiv.common.viewmodel.asState
import com.mrl.pixiv.manga.MangaSeriesContextCard
import com.mrl.pixiv.picture.components.UgoiraPlayer
import com.mrl.pixiv.picture.components.rememberArtworkPagePlaceholder
import com.mrl.pixiv.strings.cancel_user_blocked
import com.mrl.pixiv.strings.copy_link
import com.mrl.pixiv.strings.download
import com.mrl.pixiv.strings.download_with_size
import com.mrl.pixiv.strings.export_failed
import com.mrl.pixiv.strings.hide_illust
import com.mrl.pixiv.strings.illust_hidden
import com.mrl.pixiv.strings.manga_batch_all_cached
import com.mrl.pixiv.strings.manga_batch_completed
import com.mrl.pixiv.strings.manga_batch_completed_with_failures
import com.mrl.pixiv.strings.manga_export_failed
import com.mrl.pixiv.strings.manga_export_no_overlay
import com.mrl.pixiv.strings.manga_export_success
import com.mrl.pixiv.strings.manga_no_text_detected
import com.mrl.pixiv.strings.manga_view_list
import com.mrl.pixiv.strings.related_artworks
import com.mrl.pixiv.strings.save_as
import com.mrl.pixiv.strings.share
import com.mrl.pixiv.strings.show_illust
import com.mrl.pixiv.strings.user_blocked
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitDialogSettings
import io.github.vinceglb.filekit.dialogs.compose.rememberFileSaverLauncher
import io.github.vinceglb.filekit.write
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import org.koin.mp.KoinPlatform
import kotlin.time.Duration.Companion.seconds

@Composable
fun PictureDeeplinkScreen(
    modifier: Modifier = Modifier,
    illustId: Long,
    pictureViewModel: PictureViewModel = koinViewModel(key = "picture-$illustId") {
        parametersOf(null, illustId)
    },
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val state = pictureViewModel.asState()
    val illust = state.illust
    if (illust != null) {
        PictureScreen(
            illust = illust,
            onBack = navigationManager::popBackStack,
            pictureIndex = 0,
            modifier = modifier,
            pictureViewModel = pictureViewModel,
        )
    } else {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            CircularWavyProgressIndicator()
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            pictureViewModel.addHistory()
        }
    }
}

private const val KEY_UGOIRA = "ugoira"
private const val KEY_ILLUST_AUTHOR = "illust_author"
private const val KEY_VIEW_COMMENTS = "view_comments"
private const val KEY_ILLUST_RELATED_TITLE = "illust_related_title"

@Composable
internal fun rememberPictureViewModel(illust: Illust): PictureViewModel =
    koinViewModel(key = "picture-${illust.id}") { parametersOf(illust, null) }

/** 仅漫画类型（`Type.Manga`）支持漫画翻译，普通插图与动图不展示翻译入口。 */
internal fun Illust.supportsMangaTranslation(): Boolean = type == Type.Manga

/** 仅为支持漫画翻译的作品生成全屏预览上下文，非漫画作品返回 null 以使用纯图片预览。 */
internal fun Illust.toImagePreviewContext(pageIndices: List<Int>): ImagePreviewContext? =
    if (supportsMangaTranslation()) {
        ImagePreviewContext(
            illustId = id,
            title = title,
            tags = tags.orEmpty().map { it.name },
            illustBookStyle = illustBookStyle,
            pageIndices = pageIndices,
        )
    } else {
        null
    }

@Composable
internal fun PictureScreen(
    illust: Illust,
    onBack: () -> Unit,
    pictureIndex: Int,
    modifier: Modifier = Modifier,
    cover: PictureCoverSource? = null,
    previewEntryId: String? = null,
    isActivePage: () -> Boolean = { true },
    pictureViewModel: PictureViewModel = rememberPictureViewModel(illust),
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val relatedIllusts = pictureViewModel.relatedIllusts.collectAsLazyPagingItems()
    val navToPictureScreen = navigationManager::navigateToPictureScreen
    val dispatch = pictureViewModel::dispatch
    val navToSearchResultScreen = navigationManager::navigateToSearchResultScreen
    val popBackToHomeScreen = navigationManager::popBackToMainScreen
    val navToUserDetailScreen = navigationManager::navigateToProfileDetailScreen
    val state = pictureViewModel.asState()
    val paneLayoutInfo = currentPaneLayoutInfo()
    // Keep both image and details panes usable; medium widths need the single-column layout.
    val useTwoPaneLayout = paneLayoutInfo.sizeClass.isWidthAtLeastExpanded
    val relatedLayoutParams = IllustGridDefaults.relatedLayoutParameters(
        if (useTwoPaneLayout) paneLayoutInfo.copy(isSplit = true) else paneLayoutInfo,
    )
    val density = LocalDensity.current
    val detailMargin = if (paneLayoutInfo.size.width >= 600.dp) 24.dp else 12.dp
    val relatedCardGap = IllustGridSpacing.cardGap(paneLayoutInfo.size.width)
    val userSpanCount = artworkAuthorColumnCount(
        paneWidth = paneLayoutInfo.size.width,
        edgePadding = detailMargin,
    )
    val relatedSpanCount = with(relatedLayoutParams.gridCells) {
        with(density) {
            density.calculateCrossAxisCellSizes(
                (paneLayoutInfo.size.width - detailMargin * 2).roundToPx(),
                relatedCardGap.roundToPx(),
            ).size
        }
    }
    val relatedRowCount = if (relatedIllusts.itemCount % relatedSpanCount == 0) {
        relatedIllusts.itemCount / relatedSpanCount
    } else {
        relatedIllusts.itemCount / relatedSpanCount + 1
    }

    val lazyListState = rememberLazyListState()
    val pictureSplitState = rememberSplitPaneState(key = illust.id, initialFraction = 0.5f)
    val rightListState = rememberLazyListState()
    val currPageState = remember(lazyListState, illust.pageCount) {
        computedStateOf {
            minOf(
                lazyListState.firstVisibleItemIndex,
                (illust.pageCount - 1).coerceAtLeast(0),
            )
        }
    }
    val isBarVisible by remember(lazyListState, illust.pageCount) {
        computedStateOf { lazyListState.firstVisibleItemIndex <= illust.pageCount }
    }

    val isBookmarked = illust.isBookmark
    val userPreference by requireUserPreferenceFlow.collectAsStateWithLifecycle { this }
    val browsingSettings = userPreference.browsingSettings
    val aiConfig = userPreference.aiTranslationConfig
    val mangaSettings = userPreference.mangaTranslationSettings
    val mangaTargetLanguage = resolveNovelTranslationTargetLanguage(
        appLanguage = userPreference.appLanguage,
        currentLocaleTag = LocalLocale.current.toLanguageTag(),
    )
    val platformContext = LocalPlatformContext.current
    val supportsMangaTranslation = illust.supportsMangaTranslation()
    val mangaCoordinator = remember(supportsMangaTranslation) {
        if (supportsMangaTranslation) {
            runCatching { KoinPlatform.getKoin().getOrNull<MangaTranslationCoordinator>() }.getOrNull()
        } else {
            null
        }
    }
    val mangaImageBaker = remember(supportsMangaTranslation) {
        if (supportsMangaTranslation) {
            runCatching { KoinPlatform.getKoin().getOrNull<MangaImageBaker>() }.getOrNull()
        } else {
            null
        }
    }
    val isLocalOcrAvailable = mangaCoordinator?.let {
        it.localOcrAvailability.collectAsState(it.isLocalOcrAvailable).value
    } ?: false
    val mangaMode = mangaSettings.availableMode(isLocalOcrAvailable)
    val mangaStatesState = mangaCoordinator?.pageStates?.collectAsState()
    val batchTasksState = mangaCoordinator?.batchTasks?.collectAsState()
    val overlayRenderCache = rememberMangaOverlayRenderCache(illust.id)
    val loadedPageAspectRatios = remember(illust.id) { HashMap<Int, Float>() }
    var mangaViewMode by rememberSaveable(illust.id) { mutableStateOf(MangaViewMode.OVERLAY) }
    var mangaReadingDirection by rememberSaveable(illust.id, illust.illustBookStyle) {
        mutableStateOf(resolveInitialMangaReadingDirection(illust.illustBookStyle))
    }
    var mangaListPageIndex by rememberSaveable(illust.id) { mutableStateOf<Int?>(null) }
    var showMangaOptionsSheet by rememberSaveable(illust.id) { mutableStateOf(false) }
    val peekedMangaBlocks = remember(illust.id) { mutableStateMapOf<Int, Set<Int>>() }
    var estimatedPrefetchRequests by remember { mutableIntStateOf(0) }
    var pendingMangaBatchEstimate by remember(illust.id, aiConfig, mangaMode) {
        mutableStateOf<MangaBatchEstimate?>(null)
    }
    var isExportingMangaPng by remember(illust.id) { mutableStateOf(false) }
    var pendingExportMangaPageIndex by remember(illust.id) { mutableStateOf<Int?>(null) }
    var arePreviewControlsVisible by remember { mutableStateOf(true) }
    var previewControlsInteractionVersion by remember { mutableIntStateOf(0) }
    val onBookmarkClick = { restrict: Restrict, tags: List<String>? ->
        if (isBookmarked) {
            BookmarkState.deleteBookmarkIllust(illust.id)
        } else {
            BookmarkState.bookmarkIllust(illust.id, restrict, tags)
        }
    }
    val isFollowed = illust.user.isFollowing
    val isIllustBlocked = BlockingRepositoryV2.collectIllustBlockAsState(illustId = illust.id)
    val isUserBlocked = BlockingRepositoryV2.collectUserBlockAsState(userId = illust.user.id)
    val isAnyBlocked = isIllustBlocked || isUserBlocked
    val errorImage = rememberVectorPainter(Icons.Rounded.ErrorOutline)

    var showAdvancedBookmark by rememberSaveable { mutableStateOf(false) }
    var showDownloadPicker by rememberSaveable(illust.id) { mutableStateOf(false) }
    var showBottomMenu by rememberSaveable(illust.id) { mutableStateOf(false) }
    val bottomSheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var contextMenuImageIndex by remember { mutableStateOf<Int?>(null) }
    var contextMenuOffset by remember { mutableStateOf(Offset.Zero) }
    val showPreviewControls = !browsingSettings.autoHidePreviewControls ||
            !isBarVisible ||
            showBottomMenu ||
            arePreviewControlsVisible

    fun revealPreviewControls() {
        if (browsingSettings.autoHidePreviewControls) {
            arePreviewControlsVisible = true
            previewControlsInteractionVersion++
        }
    }

    fun openBottomMenu() {
        if (!isAnyBlocked) showBottomMenu = true
    }

    fun dismissBottomMenu() {
        if (!showBottomMenu) return
        showBottomMenu = false
        revealPreviewControls()
    }

    LaunchedEffect(
        browsingSettings.autoHidePreviewControls,
        isBarVisible,
        arePreviewControlsVisible,
        previewControlsInteractionVersion,
        showBottomMenu,
        isAnyBlocked,
    ) {
        if (showBottomMenu) {
            if (isAnyBlocked) dismissBottomMenu()
            return@LaunchedEffect
        }
        if (!browsingSettings.autoHidePreviewControls) {
            arePreviewControlsVisible = true
            return@LaunchedEffect
        }
        if (!isBarVisible) {
            arePreviewControlsVisible = true
            return@LaunchedEffect
        }
        if (arePreviewControlsVisible) {
            // 仅在启用自动隐藏且控件可见时监听页码变化重置倒计时，避免 PictureScreen 顶层因滚动跨页全量重组。
            snapshotFlow { currPageState.value }.collectLatest {
                delay(PREVIEW_CONTROLS_HIDE_DELAY_MS)
                arePreviewControlsVisible = false
            }
        }
    }
    val getOriginalUrl: (Int) -> String? = { index ->
        if (illust.pageCount > 1) {
            illust.metaPages?.getOrNull(index)?.imageUrls?.original
        } else {
            illust.metaSinglePage.originalImageURL
        }
    }
    val getPreviewUrl: (Int) -> String? = { index ->
        val imageUrls = if (illust.pageCount > 1) {
            illust.metaPages?.getOrNull(index)?.imageUrls
        } else {
            illust.imageUrls
        }
        val originalUrl = getOriginalUrl(index)

        when (browsingSettings.previewImageQuality) {
            PreviewImageQuality.MEDIUM -> listOf(
                imageUrls?.medium,
                imageUrls?.large,
                originalUrl,
            )

            PreviewImageQuality.HIGH -> listOf(
                imageUrls?.large,
                imageUrls?.medium,
                originalUrl,
            )

            PreviewImageQuality.ORIGINAL -> listOf(
                originalUrl,
                imageUrls?.large,
                imageUrls?.medium,
            )
        }.firstOrNull { !it.isNullOrBlank() }
    }
    val openOriginalPreview: (Int, PictureImageKey?) -> Unit =
        openOriginalPreview@{ index, sharedImage ->
            if (browsingSettings.autoHidePreviewControls && !arePreviewControlsVisible) {
                revealPreviewControls()
                return@openOriginalPreview
            }
            if (!browsingSettings.tapImageToOpenFullResolutionPreview) return@openOriginalPreview
            val selectedUrl = getOriginalUrl(index) ?: return@openOriginalPreview
            val indexedUrls = (0 until illust.pageCount.coerceAtLeast(1))
                .mapNotNull { pageIdx -> getOriginalUrl(pageIdx)?.let { pageIdx to it } }
            val imageUrls = indexedUrls.map { it.second }
            if (imageUrls.isNotEmpty()) {
                navigationManager.navigateToImagePreviewScreen(
                    imageUrls = imageUrls,
                    initialIndex = imageUrls.indexOf(selectedUrl).coerceAtLeast(0),
                    sharedImage = sharedImage,
                    context = illust.toImagePreviewContext(indexedUrls.map { it.first }),
                )
            }
        }
    val pageOriginalUrlsByIndex = remember(illust.id, illust.pageCount, illust.metaPages, illust.metaSinglePage) {
        (0 until illust.pageCount.coerceAtLeast(1))
            .mapNotNull { idx -> getOriginalUrl(idx)?.let { idx to it } }
            .toMap()
    }
    val mangaWorkContext = remember(illust.id, illust.title, illust.tags) {
        MangaPageWorkContext(
            illustId = illust.id,
            title = illust.title,
            tags = illust.tags.orEmpty().map { it.name },
        )
    }

    LaunchedEffect(
        illust.id,
        illust.type,
        pageOriginalUrlsByIndex,
        mangaTargetLanguage,
        aiConfig,
        isLocalOcrAvailable,
        mangaCoordinator,
    ) {
        if (supportsMangaTranslation && mangaCoordinator != null && pageOriginalUrlsByIndex.isNotEmpty()) {
            mangaCoordinator.preloadCachedPages(
                illustId = illust.id,
                pageImageUrls = pageOriginalUrlsByIndex,
                targetLanguage = mangaTargetLanguage,
                config = aiConfig,
            )
        }
    }

    // 仅在选项面板展开且为多页作品时估算预译请求数，避免正常滚动或后台预译反复重启协程。
    if (supportsMangaTranslation && showMangaOptionsSheet && mangaCoordinator != null && pageOriginalUrlsByIndex.size > 1) {
        LaunchedEffect(
            currPageState.value,
            mangaSettings.safePrefetchPageCount,
            mangaStatesState?.value,
            mangaTargetLanguage,
            aiConfig,
        ) {
            estimatedPrefetchRequests = mangaCoordinator.estimatePrefetchPlan(
                illustId = illust.id,
                pageImageUrls = pageOriginalUrlsByIndex,
                currentPageIndex = currPageState.value,
                prefetchCount = mangaSettings.safePrefetchPageCount,
                targetLanguage = mangaTargetLanguage,
                config = aiConfig,
            ).estimatedRequestCount
        }
    }

    val latestIsActivePage by rememberUpdatedState(isActivePage)

    // 仅消费一次性在线翻译完成事件，避免滚动回看、切全屏或返回页面时重复弹无文字提示或强行展开列表面板。
    LaunchedEffect(mangaCoordinator, illust.id, mangaTargetLanguage) {
        mangaCoordinator?.completionEvents?.collect { event ->
            if (!latestIsActivePage()) return@collect
            if (event.illustId != illust.id || event.targetLanguage != mangaTargetLanguage) return@collect
            if (event.pageIndex != currPageState.value) return@collect
            if (event.isEmpty) {
                ToastUtil.safeShortToast(RStrings.manga_no_text_detected)
            }
            if (event.displayHint == MangaDisplayHint.LIST_PANEL) {
                mangaViewMode = MangaViewMode.LIST
                mangaListPageIndex = event.pageIndex
            }
        }
    }

    LaunchedEffect(mangaCoordinator, illust.id) {
        mangaCoordinator?.batchEvents?.collect { event ->
            if (event.illustId != illust.id) return@collect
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

    // 仅消费一次性失败事件，避免从 AI 设置页返回或滑回当前页时重放旧错误提示。
    LaunchedEffect(mangaCoordinator, illust.id, mangaTargetLanguage) {
        mangaCoordinator?.failureEvents?.collect { event ->
            if (!latestIsActivePage()) return@collect
            if (event.illustId != illust.id || event.targetLanguage != mangaTargetLanguage) return@collect
            if (event.isFromBatch && event.pageIndex != currPageState.value) return@collect
            val failureText = resolveMangaTranslationErrorText(event.kind, event.message)
            if (failureText.isNotBlank()) {
                ToastUtil.safeShortToast(failureText)
            }
        }
    }

    fun triggerTranslatePage(
        pageIndex: Int,
        forceRefresh: Boolean = false,
        allowLongStripListOnly: Boolean = false,
    ) {
        if (!supportsMangaTranslation) return
        val coordinator = mangaCoordinator ?: return
        val imageUrl = getOriginalUrl(pageIndex) ?: getPreviewUrl(pageIndex) ?: return
        if (mangaMode == null) {
            showMangaOptionsSheet = true
            return
        }
        coordinator.translatePage(
            illustId = illust.id,
            pageIndex = pageIndex,
            imageUrl = imageUrl,
            fallbackCacheUrl = getPreviewUrl(pageIndex),
            targetLanguage = mangaTargetLanguage,
            config = aiConfig,
            readingDirection = mangaReadingDirection,
            workContext = mangaWorkContext,
            forceRefresh = forceRefresh,
            allowLongStripListOnly = allowLongStripListOnly,
            preferredMode = mangaMode,
            useLocalSomAnchors = mangaSettings.useLocalSomAnchors,
        )
    }
    // Mobile keeps FileKit's Compose ActivityResult integration; desktop borrows
    // a native Tao parent for the lifetime of each file dialog.
    var pendingMobileSaveAsUrl by remember { mutableStateOf<String?>(null) }
    val mobileSaveAsLauncher = if (platform !is Platform.Desktop) {
        rememberFileSaverLauncher(dialogSettings = FileKitDialogSettings.createDefault()) { file ->
            val url = pendingMobileSaveAsUrl
            pendingMobileSaveAsUrl = null
            if (file != null && url != null) pictureViewModel.saveAsImage(url, file)
        }
    } else {
        null
    }
    val coroutineScope = rememberCoroutineScope()

    fun writeBakedMangaPngToFile(pageIdx: Int, file: PlatformFile) {
        val baker = mangaImageBaker ?: return
        val imageUrl = getOriginalUrl(pageIdx)?.takeIf { it.isNotBlank() } ?: return
        val key = MangaPageTaskKey(illust.id, pageIdx, mangaTargetLanguage)
        val translated = mangaStatesState?.value?.get(key) as? MangaPageTranslationState.Translated ?: return
        val blocks = ComicBubbleSurfaceAnalyzer.reorderBlocks(translated.payload, mangaReadingDirection)
        if (blocks.none { it.rect?.isValid == true && it.translatedText.isNotBlank() }) {
            ToastUtil.safeShortToast(RStrings.manga_export_no_overlay)
            return
        }
        isExportingMangaPng = true
        coroutineScope.launch {
            try {
                val pngBytes = baker.bakePageToPng(
                    illustId = illust.id,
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
                isExportingMangaPng = false
            }
        }
    }

    val mobileExportMangaPngLauncher = if (platform !is Platform.Desktop) {
        rememberFileSaverLauncher(dialogSettings = FileKitDialogSettings.createDefault()) { file ->
            val pageIdx = pendingExportMangaPageIndex
            pendingExportMangaPageIndex = null
            if (file != null && pageIdx != null) {
                writeBakedMangaPngToFile(pageIdx, file)
            }
        }
    } else {
        null
    }

    fun requestExportCurrentMangaPng() {
        if (isExportingMangaPng || mangaImageBaker == null) return
        val pageIdx = currPageState.value
        val key = MangaPageTaskKey(illust.id, pageIdx, mangaTargetLanguage)
        val translated = mangaStatesState?.value?.get(key) as? MangaPageTranslationState.Translated
        val hasBakeableBlocks = translated?.payload?.blocks?.any {
            it.rect?.isValid == true && it.translatedText.isNotBlank()
        } == true
        if (!hasBakeableBlocks) {
            ToastUtil.safeShortToast(RStrings.manga_export_no_overlay)
            return
        }
        val suggestedName = "${illust.id}_p${pageIdx}_translated"
        if (mobileExportMangaPngLauncher != null) {
            pendingExportMangaPageIndex = pageIdx
            mobileExportMangaPngLauncher.launch(suggestedName = suggestedName, defaultExtension = "png")
            return
        }
        coroutineScope.launch {
            val file = selectSaveFile(suggestedName, "png", RStrings.export_failed)
            if (file != null) {
                writeBakedMangaPngToFile(pageIdx, file)
            }
        }
    }

    fun requestTranslateFullManga() {
        if (!supportsMangaTranslation || mangaMode == null) return
        val coordinator = mangaCoordinator ?: return
        coroutineScope.launch {
            val estimate = coordinator.estimateFullMangaPlan(
                illustId = illust.id,
                pageImageUrls = pageOriginalUrlsByIndex,
                targetLanguage = mangaTargetLanguage,
                config = aiConfig,
                preferredMode = mangaMode,
            )
            if (estimate.uncachedPageIndices.isEmpty()) {
                ToastUtil.safeShortToast(RStrings.manga_batch_all_cached)
            } else {
                pendingMangaBatchEstimate = estimate
            }
        }
    }
    val downloadPages = remember(illust.metaPages, illust.pageCount) {
        if (illust.pageCount < 2) {
            emptyList()
        } else {
            illust.metaPages.orEmpty().take(illust.pageCount).mapIndexedNotNull { index, page ->
                val urls = page.imageUrls ?: return@mapIndexedNotNull null
                if (urls.original.isBlank()) return@mapIndexedNotNull null
                ArtworkDownloadPage(
                    index = index,
                    thumbnailUrl = urls.preferredThumbnailUrl,
                )
            }
        }
    }
    val artworkActions: @Composable () -> Unit = {
        val currentPageMangaState by remember(mangaStatesState, currPageState, illust.id, mangaTargetLanguage) {
            computedStateOf {
                val key = MangaPageTaskKey(illust.id, currPageState.value, mangaTargetLanguage)
                mangaStatesState?.value?.get(key) ?: MangaPageTranslationState.Idle
            }
        }
        ArtworkActionToolbar(
            isBookmarked = isBookmarked,
            isPrivateBookmark = illust.isPrivateBookmark,
            canDownload = !state.loading && when {
                illust.type == Type.Ugoira -> true
                illust.pageCount > 1 -> downloadPages.isNotEmpty()
                else -> !getOriginalUrl(0).isNullOrBlank()
            },
            onDownload = throttleClick {
                when {
                    illust.type == Type.Ugoira -> pictureViewModel.downloadUgoiraAsGIF()
                    illust.pageCount > 1 -> showDownloadPicker = true
                    else -> pictureViewModel.downloadOriginalPages(illust.id, listOf(0))
                }
            },
            onBookmark = throttleClick {
                val restrict = if (requireUserPreferenceValue.defaultPrivateBookmark) {
                    Restrict.PRIVATE
                } else {
                    Restrict.PUBLIC
                }
                onBookmarkClick(restrict, null)
            },
            onEditBookmark = { showAdvancedBookmark = true },
            onShare = throttleClick {
                coroutineScope.launch {
                    ShareUtil.shareText(
                        "${illust.title} | ${illust.user.name} #pixiv https://www.pixiv.net/artworks/${illust.id}",
                    )
                }
            },
            modifier = Modifier.navigationBarsPadding(),
            canTranslate = supportsMangaTranslation && mangaCoordinator != null,
            isTranslating = currentPageMangaState is MangaPageTranslationState.Translating,
            hasTranslation = currentPageMangaState is MangaPageTranslationState.Translated,
            onTranslate = throttleClick {
                when (currentPageMangaState) {
                    is MangaPageTranslationState.Translating -> Unit
                    is MangaPageTranslationState.Translated,
                    is MangaPageTranslationState.Failed,
                    -> showMangaOptionsSheet = true
                    else -> triggerTranslatePage(currPageState.value)
                }
            },
        )
    }
    fun saveAsImage(url: String) {
        val [fileName, extension] = extractFileNameAndExtension(url)
        if (mobileSaveAsLauncher != null) {
            pendingMobileSaveAsUrl = url
            mobileSaveAsLauncher.launch(suggestedName = fileName, defaultExtension = extension)
            return
        }
        coroutineScope.launch {
            val file = selectSaveFile(fileName, extension, RStrings.export_failed)
            if (file != null) pictureViewModel.saveAsImage(url, file)
        }
    }

    fun LazyListScope.illustImageItems() {
        if (illust.type == Type.Ugoira) {
            item(key = KEY_UGOIRA) {
                UgoiraPlayer(
                    initialImage = illust.imageUrls.medium,
                    images = state.ugoiraState.ugoiraImages,
                    loading = state.ugoiraState.loading,
                    playUgoira = state.ugoiraState.isPlaying,
                    loadingUgoira = { dispatch(PictureAction.DownloadUgoira(illust.id)) },
                    downloadUgoira = pictureViewModel::getUgoiraInfo,
                    onToggleUgoira = pictureViewModel::toggleUgoiraPlayState,
                )
            }
        } else {
            items(
                count = illust.pageCount,
                key = { "${illust.id}_$it" },
                contentType = { "illust_image" },
            ) { index ->
                if (illust.pageCount > 1 && illust.metaPages?.getOrNull(index) == null) return@items
                val source = cover?.takeIf { index == 0 && it.key.illustId == illust.id }
                val sharedImage = source?.key?.takeIf { isActivePage() } ?: previewEntryId?.let { entryId ->
                    PictureImageKey(entryId, "picture:$pictureIndex", illust.id, page = index)
                }
                val url = getPreviewUrl(index)
                val initialAspectRatio = if (source != null && illust.width > 0 && illust.height > 0) {
                    illust.width.toFloat() / illust.height
                } else {
                    null
                }
                PictureIllustPageItem(
                    illustId = illust.id,
                    pageIndex = index,
                    pageCount = illust.pageCount,
                    imageUrl = url,
                    thumbnailUrl = source?.thumbnailUrl?.takeIf { it == illust.imageUrls.medium },
                    initialAspectRatio = initialAspectRatio,
                    sharedImage = sharedImage,
                    platformContext = platformContext,
                    errorImage = errorImage,
                    mangaTargetLanguage = mangaTargetLanguage,
                    mangaStatesState = mangaStatesState,
                    mangaReadingDirection = mangaReadingDirection,
                    mangaViewMode = mangaViewMode,
                    overlayRenderCache = overlayRenderCache,
                    loadedPageAspectRatios = loadedPageAspectRatios,
                    peekedBlockIdsProvider = { peekedMangaBlocks[index].orEmpty() },
                    onTogglePeekBlock = { blockId ->
                        val currentPeeked = peekedMangaBlocks[index].orEmpty()
                        peekedMangaBlocks[index] = if (blockId in currentPeeked) {
                            currentPeeked - blockId
                        } else {
                            currentPeeked + blockId
                        }
                    },
                    onOpenPreview = { openOriginalPreview(index, sharedImage) },
                    onLongPress = { dispatch(PictureAction.GetPictureInfo(index)) },
                    onOpenListPanel = { mangaListPageIndex = index },
                    onRightClick = if (platform.isDesktop()) {
                        { offset ->
                            contextMenuImageIndex = index
                            contextMenuOffset = offset
                        }
                    } else {
                        null
                    },
                    desktopContextMenu = if (platform.isDesktop()) {
                        {
                            ImageContextMenuDropdown(
                                expanded = contextMenuImageIndex == index,
                                offset = contextMenuOffset,
                                originalUrl = getOriginalUrl(index),
                                onDismiss = { contextMenuImageIndex = null },
                                onDownload = { originalUrl ->
                                    pictureViewModel.downloadIllust(illust.id, index, originalUrl)
                                },
                                onSaveAs = ::saveAsImage,
                                onCopyLink = { originalUrl ->
                                    coroutineScope.launch { copyToClipboard(originalUrl) }
                                },
                            )
                        }
                    } else {
                        null
                    },
                )
            }
        }
    }

    fun LazyListScope.illustDetailItems(
        margin: Dp,
        cardGap: Dp,
        currentUserSpanCount: Int,
        currentRelatedSpanCount: Int,
        currentRelatedRowCount: Int,
    ) {
        val inset = Modifier.padding(horizontal = margin)
        artworkInfoItems(
            illust = illust,
            inset = inset,
            onSearch = { tag ->
                navToSearchResultScreen(tag.name, false, SearchType.ILLUST)
                dispatch(PictureAction.AddSearchHistory(tag.name))
            },
        ) { modifier ->
            MangaSeriesContextCard(
                illust = illust,
                onSeriesClick = navigationManager::navigateToMangaSeriesScreen,
                onEpisodeClick = navigationManager::navigateToSinglePictureScreen,
                modifier = modifier,
            )
        }
        item(key = KEY_ILLUST_AUTHOR) {
            val works = state.userIllusts.take(currentUserSpanCount)
            ArtworkAuthorGroup(
                columns = currentUserSpanCount,
                workCount = works.size,
                modifier = inset.padding(top = 12.dp),
                author = {
                    UserFollowInfo(
                        illust = illust,
                        navToUserDetailScreen = navToUserDetailScreen,
                        isFollowed = isFollowed,
                    )
                },
            ) { index, cell ->
                DetailWorkItem(
                    work = works[index],
                    onOpen = { source -> navToPictureScreen(works, index, source) },
                    sharedElementSlot = "picture:$pictureIndex:other-works:$index",
                    modifier = cell,
                    shape = RectangleShape,
                )
            }
        }
        item(key = KEY_VIEW_COMMENTS) {
            CommentEntryGroup(
                count = illust.totalComments?.toLong(),
                onClick = { navigationManager.navigateToCommentScreen(illust.id, CommentType.ILLUST) },
                modifier = inset.padding(top = 12.dp),
            )
        }
        item(key = KEY_ILLUST_RELATED_TITLE) {
            SectionHeader(
                text = stringResource(RStrings.related_artworks),
                modifier = inset.padding(start = 4.dp, top = 12.dp),
            )
        }
        items(
            count = currentRelatedRowCount,
            key = { index -> "${illust.id}_related_${index}" },
            contentType = { "related_illusts" },
        ) { rowIndex ->
            val firstIndex = rowIndex * currentRelatedSpanCount
            val count = (relatedIllusts.itemCount - firstIndex).coerceIn(0, currentRelatedSpanCount)
            ArtworkWorkRow(
                columns = currentRelatedSpanCount,
                itemCount = count,
                spacing = cardGap,
                modifier = inset.padding(bottom = cardGap),
            ) { column, cell ->
                val index = firstIndex + column
                val work = relatedIllusts[index]
                if (work == null) {
                    Spacer(cell)
                } else {
                    DetailWorkItem(
                        work = work,
                        onOpen = { source -> navToPictureScreen(relatedIllusts.itemSnapshotList.items, index, source) },
                        sharedElementSlot = "picture:$pictureIndex:related:$index",
                        modifier = cell,
                        showLabel = true,
                        shouldShowTip = index == 0,
                    )
                }
            }
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            if (!useTwoPaneLayout || isAnyBlocked) {
                CapturedAnimatedVisibility(
                    visible = isAnyBlocked || showPreviewControls,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    PictureTopBar(
                        illust = illust,
                        currPageState = currPageState,
                        isBarVisible = isBarVisible,
                        isBlocked = isAnyBlocked,
                        onBack = onBack,
                        popBackToHomeScreen = popBackToHomeScreen,
                        onMore = ::openBottomMenu,
                    )
                }
            }
        },
    ) { innerPadding ->
        if (isAnyBlocked) {
            BlockSurface(
                modifier = Modifier.fillMaxSize(),
                icon = {
                    Icon(
                        imageVector = if (isIllustBlocked) Icons.Rounded.HideImage else Icons.Rounded.PersonOff,
                        contentDescription = null,
                        modifier = Modifier.size(100.dp),
                    )
                },
                title = {
                    Text(
                        text = stringResource(if (isIllustBlocked) RStrings.illust_hidden else RStrings.user_blocked),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                },
                button = {
                    Button(
                        onClick = if (isIllustBlocked) {
                            pictureViewModel::removeBlockIllust
                        } else {
                            pictureViewModel::removeBlockUser
                        }
                    ) {
                        Text(
                            text = stringResource(if (isIllustBlocked) RStrings.show_illust else RStrings.cancel_user_blocked)
                        )
                    }
                }
            )
        } else if (useTwoPaneLayout) {
            ResizableSplitLayout(
                state = pictureSplitState,
                minSourceWidth = 320.dp,
                minDetailWidth = 360.dp,
                source = {
                    // Left pane: image list with PictureTopBar overlaid
                    Box(modifier = Modifier.fillMaxSize()) {
                        LazyColumn(
                            state = lazyListState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = innerPadding.calculateBottomPadding() + 16.dp),
                        ) {
                            illustImageItems()
                        }
                        CapturedAnimatedVisibility(
                            visible = showPreviewControls,
                            enter = fadeIn(),
                            exit = fadeOut(),
                        ) {
                            PictureTopBar(
                                illust = illust,
                                currPageState = currPageState,
                                isBarVisible = isBarVisible,
                                isBlocked = isAnyBlocked,
                                onBack = onBack,
                                popBackToHomeScreen = popBackToHomeScreen,
                                onMore = ::openBottomMenu,
                            )
                        }
                    }
                },
                detail = {
                    // Right pane: details and related works
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val rightPaneWidth = maxWidth
                        val rightMargin = 16.dp
                        val rightCardGap = IllustGridSpacing.cardGap(rightPaneWidth)
                        val rightRelatedSpanCount = with(relatedLayoutParams.gridCells) {
                            with(density) {
                                calculateCrossAxisCellSizes(
                                    (rightPaneWidth - rightMargin * 2).roundToPx(),
                                    rightCardGap.roundToPx(),
                                ).size
                            }
                        }
                        val rightUserSpanCount = artworkAuthorColumnCount(rightPaneWidth, rightMargin)
                        val rightRelatedRowCount =
                            if (relatedIllusts.itemCount % rightRelatedSpanCount == 0) {
                                relatedIllusts.itemCount / rightRelatedSpanCount
                            } else {
                                relatedIllusts.itemCount / rightRelatedSpanCount + 1
                            }
                        ArtworkDetailList(state = rightListState, toolbar = artworkActions) {
                            illustDetailItems(
                                margin = rightMargin,
                                cardGap = rightCardGap,
                                currentUserSpanCount = rightUserSpanCount,
                                currentRelatedSpanCount = rightRelatedSpanCount,
                                currentRelatedRowCount = rightRelatedRowCount,
                            )
                        }
                    }
                },
            )
        } else {
            ArtworkDetailList(state = lazyListState, toolbar = artworkActions) {
                illustImageItems()
                illustDetailItems(
                    margin = detailMargin,
                    cardGap = relatedCardGap,
                    currentUserSpanCount = userSpanCount,
                    currentRelatedSpanCount = relatedSpanCount,
                    currentRelatedRowCount = relatedRowCount,
                )
            }
        }
        if (state.bottomSheetState != null) {
            BottomMenu(
                onDismissRequest = {
                    pictureViewModel.closeBottomSheet()
                },
                downloadSize = state.bottomSheetState.downloadSize.adaptiveFileSize1(),
                onDownload = {
                    // 下载原始图片
                    if (illust.type == Type.Ugoira) {
                        pictureViewModel.downloadUgoiraAsGIF()
                    } else {
                        pictureViewModel.downloadIllust(
                            illust.id,
                            state.bottomSheetState.index,
                            state.bottomSheetState.downloadUrl
                        )
                    }
                },
                onShare = {
                    pictureViewModel.shareImage(
                        state.bottomSheetState.index,
                        state.bottomSheetState.downloadUrl,
                        illust
                    )
                }
            )
        }
        if (state.loading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .throttleClick {},
            ) {
                LoadingIndicator(
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }
    }

    if (showBottomMenu && !isAnyBlocked) {
        ModalBottomSheet(onDismissRequest = ::dismissBottomMenu) {
            ArtworkMoreSheetContent(
                isIllustBlocked = isIllustBlocked,
                onToggleBlock = {
                    if (isIllustBlocked) pictureViewModel.removeBlockIllust() else pictureViewModel.blockIllust()
                    dismissBottomMenu()
                },
            ) {
                UserFollowInfo(
                    illust = illust,
                    navToUserDetailScreen = navToUserDetailScreen,
                    isFollowed = isFollowed,
                    avatarPlaceholderColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
            }
        }
    }

    if (showDownloadPicker && !isAnyBlocked && isActivePage()) {
        ArtworkDownloadPagePicker(
            pages = downloadPages,
            onDismissRequest = { showDownloadPicker = false },
            onDownload = { pageIndices ->
                if (showDownloadPicker) {
                    showDownloadPicker = false
                    pictureViewModel.downloadOriginalPages(illust.id, pageIndices)
                }
            },
        )
    }

    if (showAdvancedBookmark) {
        IllustBottomBookmarkSheet(
            hideBottomSheet = { showAdvancedBookmark = false },
            illust = illust,
            bottomSheetState = bottomSheetState,
            onBookmarkClick = { restrict, tags, isEdit ->
                if (isEdit || !isBookmarked) {
                    BookmarkState.bookmarkIllust(illust.id, restrict, tags)
                } else {
                    BookmarkState.deleteBookmarkIllust(illust.id)
                }
            },
        )
    }

    val activeListPage = mangaListPageIndex
    if (supportsMangaTranslation && activeListPage != null) {
        val listKey = MangaPageTaskKey(illust.id, activeListPage, mangaTargetLanguage)
        val listTranslated = mangaStatesState?.value?.get(listKey) as? MangaPageTranslationState.Translated
        if (listTranslated != null) {
            val orderedBlocks = remember(listTranslated.payload, mangaReadingDirection) {
                ComicBubbleSurfaceAnalyzer.reorderBlocks(listTranslated.payload, mangaReadingDirection)
            }
            ModalBottomSheet(
                onDismissRequest = { mangaListPageIndex = null },
                sheetState = rememberBottomSheetState(
                    initialValue = SheetValue.Hidden,
                    enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
                ),
            ) {
                MangaTranslationListContent(
                    payload = listTranslated.payload,
                    orderedBlocks = orderedBlocks,
                    readingDirection = mangaReadingDirection,
                    onToggleReadingDirection = {
                        mangaReadingDirection = if (mangaReadingDirection == MangaReadingDirection.RTL) {
                            MangaReadingDirection.LTR
                        } else {
                            MangaReadingDirection.RTL
                        }
                    },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }
        }
    }

    if (supportsMangaTranslation && showMangaOptionsSheet) {
        val currPage = currPageState.value
        val currentMangaKey = MangaPageTaskKey(illust.id, currPage, mangaTargetLanguage)
        val currentMangaState = mangaStatesState?.value?.get(currentMangaKey) ?: MangaPageTranslationState.Idle
        val currentMangaTranslated = currentMangaState as? MangaPageTranslationState.Translated
        val currentMangaBatchTask = batchTasksState?.value?.get(illust.id)
        val hasBakeableMangaBlocksForCurrent = remember(currentMangaTranslated?.payload?.blocks) {
            currentMangaTranslated?.payload?.blocks?.any {
                it.rect?.isValid == true && it.translatedText.isNotBlank()
            } == true
        }
        ModalBottomSheet(
            onDismissRequest = { showMangaOptionsSheet = false },
            sheetState = rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            ),
        ) {
            MangaTranslationOptionsContent(
                viewMode = mangaViewMode,
                overlayAvailable = currentMangaTranslated?.payload?.displayHint == MangaDisplayHint.OVERLAY,
                readingDirection = mangaReadingDirection,
                settings = mangaSettings,
                estimatedPrefetchRequests = estimatedPrefetchRequests,
                serviceLabel = aiConfig.mangaServiceLabel,
                hasTranslation = currentMangaTranslated != null,
                canTranslatePage = currentMangaState !is MangaPageTranslationState.Translating,
                onSelectViewMode = { selected ->
                    mangaViewMode = selected
                    if (selected == MangaViewMode.LIST && currentMangaTranslated != null) {
                        showMangaOptionsSheet = false
                        mangaListPageIndex = currPage
                    }
                },
                onSelectReadingDirection = { direction ->
                    mangaReadingDirection = direction
                },
                onTogglePrefetch = { enabled ->
                    SettingRepository.setMangaTranslationSettings(
                        mangaSettings.copy(prefetchEnabled = enabled)
                    )
                    if (!enabled) {
                        mangaCoordinator?.cancelPrefetchTasks()
                    }
                },
                onChangePrefetchCount = { count ->
                    SettingRepository.setMangaTranslationSettings(
                        mangaSettings.copy(prefetchPageCount = count)
                    )
                },
                onTranslatePage = {
                    showMangaOptionsSheet = false
                    triggerTranslatePage(currPage, forceRefresh = currentMangaTranslated != null)
                },
                modifier = Modifier.align(Alignment.CenterHorizontally),
                showPrefetchControls = illust.pageCount > 1,
                onOpenAiSettings = {
                    showMangaOptionsSheet = false
                    navigationManager.navigate(Destination.AiTranslationSetting)
                },
                isLocalOcrAvailable = isLocalOcrAvailable,
                onSelectPreferredMode = { mode ->
                    SettingRepository.setMangaTranslationSettings(
                        mangaSettings.copy(preferredMode = mode)
                    )
                    if (mode != mangaSettings.preferredMode) {
                        mangaCoordinator?.cancelPrefetchTasks()
                    }
                },
                onToggleSomAnchors = { enabled ->
                    SettingRepository.setMangaTranslationSettings(
                        mangaSettings.copy(useLocalSomAnchors = enabled)
                    )
                },
                batchTask = currentMangaBatchTask,
                canTranslateAllPages = supportsMangaTranslation && illust.pageCount > 1 && mangaCoordinator != null,
                onRequestTranslateAllPages = {
                    showMangaOptionsSheet = false
                    requestTranslateFullManga()
                },
                onCancelBatchTranslation = {
                    mangaCoordinator?.cancelBatchTranslation(illust.id)
                },
                canExportTranslatedPng = hasBakeableMangaBlocksForCurrent && mangaImageBaker != null &&
                        !getOriginalUrl(currPage).isNullOrBlank(),
                isExportingPng = isExportingMangaPng,
                onExportTranslatedPng = {
                    showMangaOptionsSheet = false
                    requestExportCurrentMangaPng()
                },
            )
        }
    }

    val batchEstimate = pendingMangaBatchEstimate
    if (supportsMangaTranslation && batchEstimate != null) {
        MangaBatchConfirmDialog(
            estimate = batchEstimate,
            serviceLabel = aiConfig.mangaServiceLabel,
            onConfirm = {
                pendingMangaBatchEstimate = null
                val fallbackUrls = (0 until illust.pageCount).mapNotNull { idx ->
                    getPreviewUrl(idx)?.let { idx to it }
                }.toMap()
                val started = mangaCoordinator?.startFullMangaTranslation(
                    illustId = illust.id,
                    title = illust.title,
                    pageImageUrls = pageOriginalUrlsByIndex,
                    fallbackCacheUrls = fallbackUrls,
                    targetLanguage = mangaTargetLanguage,
                    config = aiConfig,
                    readingDirection = mangaReadingDirection,
                    workContext = mangaWorkContext,
                    preferredMode = batchEstimate.mode,
                    useLocalSomAnchors = mangaSettings.useLocalSomAnchors,
                ) == true
                if (!started) {
                    triggerTranslatePage(currPageState.value)
                }
            },
            onDismiss = { pendingMangaBatchEstimate = null },
        )
    }

    if (supportsMangaTranslation && mangaCoordinator != null && mangaStatesState != null) {
        PictureMangaLongStripDialogHost(
            illustId = illust.id,
            targetLanguage = mangaTargetLanguage,
            currPageState = currPageState,
            mangaStatesState = mangaStatesState,
            isActivePage = isActivePage,
            onConfirmListOnly = { pageIndex, key, forceRefresh ->
                mangaCoordinator.dismissLongStripConfirmation(key)
                triggerTranslatePage(
                    pageIndex,
                    forceRefresh = forceRefresh,
                    allowLongStripListOnly = true,
                )
            },
            onDismiss = { key ->
                mangaCoordinator.dismissLongStripConfirmation(key)
            },
        )
    }
}

@Composable
internal fun ArtworkDetailList(
    state: LazyListState,
    toolbar: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: LazyListScope.() -> Unit,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0),
        bottomBar = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) { toolbar() } },
    ) { innerPadding ->
        // 浮层实测高度已包含导航栏和工具栏底边距，末项只再加 16 dp。
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = innerPadding.calculateBottomPadding() + 16.dp),
            content = content,
        )
    }
}

private fun Modifier.onRightClickDetect(
    index: Int,
    onRightClick: (index: Int, offset: Offset) -> Unit
): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                onRightClick(index, event.changes.firstOrNull()?.position ?: Offset.Zero)
            }
        }
    }
}

@Composable
private fun ImageContextMenuDropdown(
    expanded: Boolean,
    offset: Offset,
    originalUrl: String?,
    onDismiss: () -> Unit,
    onDownload: (url: String) -> Unit,
    onSaveAs: (url: String) -> Unit,
    onCopyLink: (url: String) -> Unit,
) {
    val density = LocalDensity.current
    DropdownMenuPopup(
        expanded = expanded,
        onDismissRequest = onDismiss,
        popupPositionProvider = MenuDefaults.rememberDropdownMenuPopupPositionProvider(
            dropdownMenuAnchorPosition = MenuAnchorPosition.Below,
            offset = with(density) { DpOffset(offset.x.toDp(), offset.y.toDp()) },
        ),
    ) {
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
            DropdownMenuItem(
                text = { Text(stringResource(RStrings.download)) },
                leadingIcon = { Icon(Icons.Rounded.Download, contentDescription = null) },
                shape = MenuDefaults.itemShape(0, 3).shape,
                onClick = {
                    onDismiss()
                    originalUrl?.let(onDownload)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(RStrings.save_as)) },
                leadingIcon = { Icon(Icons.Rounded.Save, contentDescription = null) },
                shape = MenuDefaults.itemShape(1, 3).shape,
                onClick = {
                    onDismiss()
                    originalUrl?.let(onSaveAs)
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(RStrings.copy_link)) },
                leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                shape = MenuDefaults.itemShape(2, 3).shape,
                onClick = {
                    onDismiss()
                    originalUrl?.let(onCopyLink)
                },
            )
        }
    }
}

private fun extractFileNameAndExtension(url: String): Pair<String, String> {
    val lastSegment = url.substringAfterLast("/").ifEmpty { url }
    val dotIndex = lastSegment.lastIndexOf('.')
    return if (dotIndex > 0) {
        lastSegment.substring(0, dotIndex) to lastSegment.substring(dotIndex + 1)
    } else {
        lastSegment to "jpg"
    }
}

private val PREVIEW_CONTROLS_HIDE_DELAY_MS = 3.seconds

@Composable
internal expect fun rememberClickWithPermission(onClick: () -> Unit): () -> Unit

@Composable
private fun sheetSegmentColors() =
    ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)

@Composable
private fun BottomMenu(
    onDismissRequest: () -> Unit,
    downloadSize: String,
    onDownload: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bottomSheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = bottomSheetState,
    ) {
        ImageActionSheetContent(
            downloadSize = downloadSize,
            onDownload = throttleClick(onClick = onDownload),
            onShare = rememberClickWithPermission(onShare),
        )
    }
}

@Composable
private fun ImageActionSheetContent(
    downloadSize: String,
    onDownload: () -> Unit,
    onShare: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        BoxWithConstraints {
            val showSizeInTitle = maxWidth < 240.dp * LocalDensity.current.fontScale
            SegmentedListItem(
                onClick = onDownload,
                shapes = ListItemDefaults.segmentedShapes(0, 2),
                colors = sheetSegmentColors(),
                leadingContent = { Icon(Icons.Rounded.Download, contentDescription = null) },
                trailingContent = if (showSizeInTitle) null else {
                    { ListTrailingMeta(downloadSize) }
                },
            ) {
                Text(
                    if (showSizeInTitle) stringResource(RStrings.download_with_size, downloadSize)
                    else stringResource(RStrings.download)
                )
            }
        }
        SegmentedListItem(
            onClick = onShare,
            shapes = ListItemDefaults.segmentedShapes(1, 2),
            colors = sheetSegmentColors(),
            leadingContent = { Icon(Icons.Rounded.Share, contentDescription = null) },
        ) {
            Text(stringResource(RStrings.share))
        }
    }
}

@Composable
private fun DetailWorkItem(
    work: Illust,
    onOpen: (PictureCoverSource?) -> Unit,
    sharedElementSlot: String,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.medium,
    showLabel: Boolean = false,
    shouldShowTip: Boolean = false,
) {
    val isBookmarked = work.isBookmark
    SquareIllustItem(
        illust = work,
        isBookmarked = isBookmarked,
        onBookmarkClick = { restrict, tags, isEdit ->
            if (isEdit || !isBookmarked) {
                BookmarkState.bookmarkIllust(work.id, restrict, tags)
            } else {
                BookmarkState.deleteBookmarkIllust(work.id)
            }
        },
        navToPictureScreen = onOpen,
        sharedElementSlot = sharedElementSlot,
        modifier = modifier,
        shape = shape,
        showLabel = showLabel,
        shouldShowTip = shouldShowTip,
    )
}

@Composable
private fun UserFollowInfo(
    illust: Illust,
    navToUserDetailScreen: (Long) -> Unit,
    isFollowed: Boolean,
    modifier: Modifier = Modifier,
    avatarPlaceholderColor: Color = MaterialTheme.colorScheme.groupInset,
) {
    val user = illust.user
    val hasValidUser = user.id > 0
    ArtworkAuthor(
        user = user,
        isFollowed = isFollowed,
        isUpdating = FollowState.isUpdating(user.id),
        onOpen = { if (hasValidUser) navToUserDetailScreen(user.id) },
        onFollow = {
            if (!hasValidUser) return@ArtworkAuthor
            if (isFollowed) FollowState.unFollowUser(user.id) else FollowState.followUser(user.id)
        },
        modifier = modifier,
        avatarPlaceholderColor = avatarPlaceholderColor,
    )
}

@Composable
private fun PictureTopBar(
    illust: Illust,
    currPageState: State<Int>,
    isBarVisible: Boolean,
    isBlocked: Boolean,
    onBack: () -> Unit,
    popBackToHomeScreen: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ArtworkTopBar(
        currentPage = currPageState.value + 1,
        pageCount = illust.pageCount,
        showPage = isBarVisible,
        isBlocked = isBlocked,
        onBack = onBack,
        onHome = popBackToHomeScreen,
        onMore = onMore,
        modifier = modifier,
    )
}

/**
 * 作品详情页单张漫画/插画页条目：
 * - 将单页翻译状态订阅隔离在本页内部，避免跨页滚动或后台预译引发整屏重组；
 * - 等真实图片加载成功后再渲染译文叠加层并记住真实宽高比，彻底消除占位图双倍排版与 `onSizeChanged` 反向写入。
 */
@Composable
private fun PictureIllustPageItem(
    illustId: Long,
    pageIndex: Int,
    pageCount: Int,
    imageUrl: String?,
    thumbnailUrl: String?,
    initialAspectRatio: Float?,
    sharedImage: PictureImageKey?,
    platformContext: PlatformContext,
    errorImage: Painter,
    mangaTargetLanguage: String,
    mangaStatesState: State<Map<MangaPageTaskKey, MangaPageTranslationState>>?,
    mangaReadingDirection: MangaReadingDirection,
    mangaViewMode: MangaViewMode,
    overlayRenderCache: MangaOverlayRenderCache,
    loadedPageAspectRatios: MutableMap<Int, Float>,
    peekedBlockIdsProvider: () -> Set<Int>,
    onTogglePeekBlock: (Int) -> Unit,
    onOpenPreview: () -> Unit,
    onLongPress: () -> Unit,
    onOpenListPanel: () -> Unit,
    modifier: Modifier = Modifier,
    onRightClick: ((Offset) -> Unit)? = null,
    desktopContextMenu: (@Composable () -> Unit)? = null,
) {
    val placeholder = rememberArtworkPagePlaceholder(pageIndex + 1, pageCount)
    val request = remember(platformContext, imageUrl, thumbnailUrl) {
        ImageRequest.Builder(platformContext)
            .data(imageUrl)
            .placeholderMemoryCacheKey(thumbnailUrl)
            .build()
    }
    val pageMangaKey = remember(illustId, pageIndex, mangaTargetLanguage) {
        MangaPageTaskKey(illustId, pageIndex, mangaTargetLanguage)
    }
    val pageMangaState by remember(mangaStatesState, pageMangaKey) {
        computedStateOf { mangaStatesState?.value?.get(pageMangaKey) }
    }
    val pageTranslated = pageMangaState as? MangaPageTranslationState.Translated
    val pageOrderedBlocks = remember(pageTranslated?.payload, mangaReadingDirection) {
        pageTranslated?.let {
            ComicBubbleSurfaceAnalyzer.reorderBlocks(it.payload, mangaReadingDirection)
        }.orEmpty()
    }
    val showPageOverlay = pageTranslated != null &&
        pageTranslated.payload.displayHint == MangaDisplayHint.OVERLAY &&
        mangaViewMode == MangaViewMode.OVERLAY

    var isImageLoaded by remember(request) { mutableStateOf(false) }
    var resolvedAspectRatio by remember(request) { mutableStateOf(loadedPageAspectRatios[pageIndex]) }

    val effectiveAspectRatio = initialAspectRatio ?: resolvedAspectRatio?.takeIf { it > 0f }

    Box(modifier = modifier) {
        AsyncImage(
            model = request,
            contentDescription = null,
            modifier = Modifier
                .navigationSharedImage(sharedImage)
                .fillMaxWidth()
                .conditionally(effectiveAspectRatio != null) {
                    aspectRatio(requireNotNull(effectiveAspectRatio))
                }
                .throttleClick(
                    onClick = onOpenPreview,
                    onLongClick = onLongPress,
                )
                .conditionally(onRightClick != null) {
                    onRightClickDetect(pageIndex) { _, offset ->
                        onRightClick?.invoke(offset)
                    }
                },
            contentScale = ContentScale.FillWidth,
            placeholder = placeholder,
            error = errorImage,
            onLoading = { isImageLoaded = false },
            onError = { isImageLoaded = false },
            onSuccess = { success ->
                val image = success.result.image
                if (image.width > 0 && image.height > 0) {
                    val ratio = image.width.toFloat() / image.height.toFloat()
                    loadedPageAspectRatios[pageIndex] = ratio
                    resolvedAspectRatio = ratio
                    isImageLoaded = true
                } else {
                    isImageLoaded = false
                }
            },
        )
        if (showPageOverlay && isImageLoaded) {
            MangaTranslationOverlay(
                blocks = pageOrderedBlocks,
                displayRectProvider = { canvasSize -> Rect(Offset.Zero, canvasSize) },
                peekedBlockIdsProvider = peekedBlockIdsProvider,
                modifier = Modifier.matchParentSize(),
                renderCache = overlayRenderCache,
                pageCacheKey = pageMangaKey,
                onBubbleTap = onTogglePeekBlock,
                onOutsideTap = onOpenPreview,
                onLongPress = onLongPress,
            )
        }
        when {
            pageMangaState is MangaPageTranslationState.Translating -> {
                MangaPageStatusPill(
                    isTranslating = true,
                    label = "",
                    onClick = {},
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp),
                )
            }

            pageTranslated != null &&
                (pageTranslated.payload.displayHint == MangaDisplayHint.LIST_PANEL ||
                    mangaViewMode == MangaViewMode.LIST) -> {
                MangaPageStatusPill(
                    isTranslating = false,
                    label = stringResource(RStrings.manga_view_list),
                    onClick = onOpenListPanel,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp),
                )
            }
        }
        desktopContextMenu?.invoke()
    }
}

/** 将超长条漫确认弹窗的当前页状态订阅隔离在独立作用域，避免翻页时触发外层 `PictureScreen` 重组。 */
@Composable
private fun PictureMangaLongStripDialogHost(
    illustId: Long,
    targetLanguage: String,
    currPageState: State<Int>,
    mangaStatesState: State<Map<MangaPageTaskKey, MangaPageTranslationState>>,
    isActivePage: () -> Boolean,
    onConfirmListOnly: (pageIndex: Int, key: MangaPageTaskKey, forceRefresh: Boolean) -> Unit,
    onDismiss: (key: MangaPageTaskKey) -> Unit,
) {
    val activeConfirmation by remember(illustId, targetLanguage, currPageState, mangaStatesState) {
        computedStateOf {
            val page = currPageState.value
            val key = MangaPageTaskKey(illustId, page, targetLanguage)
            val state = mangaStatesState.value[key] as? MangaPageTranslationState.LongStripConfirmation
            if (state != null) Triple(page, key, state) else null
        }
    }
    val confirmation = activeConfirmation
    if (confirmation != null && isActivePage()) {
        val (pageIndex, key, state) = confirmation
        MangaLongStripDialog(
            onConfirmListOnly = {
                onConfirmListOnly(pageIndex, key, state.forceRefresh)
            },
            onDismiss = {
                onDismiss(key)
            },
        )
    }
}

@Composable
private fun ArtworkMoreSheetContent(
    isIllustBlocked: Boolean,
    onToggleBlock: () -> Unit,
    author: @Composable () -> Unit,
) {
    val shapes = ListItemDefaults.segmentedShapes(0, 1)
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = shapes.shape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Box(Modifier.padding(16.dp)) { author() }
        }
        SegmentedListItem(
            onClick = throttleClick(onClick = onToggleBlock),
            shapes = shapes,
            colors = sheetSegmentColors(),
            leadingContent = {
                Icon(
                    imageVector = if (isIllustBlocked) Icons.Rounded.Image else Icons.Rounded.HideImage,
                    contentDescription = null,
                )
            },
        ) {
            Text(stringResource(if (isIllustBlocked) RStrings.show_illust else RStrings.hide_illust))
        }
    }
}
