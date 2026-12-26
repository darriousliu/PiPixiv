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
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.AbsoluteAlignment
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.paging.compose.collectAsLazyPagingItems
import coil3.PlatformContext
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.mrl.pixiv.common.compose.IllustGridDefaults
import com.mrl.pixiv.common.compose.IllustGridSpacing
import com.mrl.pixiv.common.compose.layout.LocalPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneRole
import com.mrl.pixiv.common.compose.layout.ResizableSplitLayout
import com.mrl.pixiv.common.compose.layout.SplitPaneState
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.rememberSplitPaneState
import com.mrl.pixiv.common.compose.layout.rememberThreePaneSplitState
import com.mrl.pixiv.common.compose.navigationSharedImage
import com.mrl.pixiv.common.compose.theme.groupInset
import com.mrl.pixiv.common.compose.ui.BlockSurface
import com.mrl.pixiv.common.compose.ui.CommentEntryGroup
import com.mrl.pixiv.common.compose.ui.IllustBottomBookmarkSheet
import com.mrl.pixiv.common.compose.ui.ListTrailingMeta
import com.mrl.pixiv.common.compose.ui.SectionHeader
import com.mrl.pixiv.common.compose.ui.illust.SquareIllustItem
import com.mrl.pixiv.common.compose.ui.manga.MangaOverlayRenderCache
import com.mrl.pixiv.common.compose.ui.manga.MangaPageStatusPill
import com.mrl.pixiv.common.compose.ui.manga.MangaTranslationOverlay
import com.mrl.pixiv.common.compose.ui.manga.MangaViewMode
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.Restrict
import com.mrl.pixiv.common.data.Type
import com.mrl.pixiv.common.data.manga.MangaDisplayHint
import com.mrl.pixiv.common.data.manga.MangaReadingDirection
import com.mrl.pixiv.common.data.search.SearchType
import com.mrl.pixiv.common.data.setting.BrowsingSettings
import com.mrl.pixiv.common.repository.BlockingRepositoryV2
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.SettingRepository.collectAsStateWithLifecycle
import com.mrl.pixiv.common.repository.manga.ComicBubbleSurfaceAnalyzer
import com.mrl.pixiv.common.repository.manga.MangaPageTaskKey
import com.mrl.pixiv.common.repository.manga.MangaPageTranslationState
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
import com.mrl.pixiv.strings.manga_view_list
import com.mrl.pixiv.strings.related_artworks
import com.mrl.pixiv.strings.save_as
import com.mrl.pixiv.strings.share
import com.mrl.pixiv.strings.show_illust
import com.mrl.pixiv.strings.user_blocked
import io.github.vinceglb.filekit.dialogs.FileKitDialogSettings
import io.github.vinceglb.filekit.dialogs.compose.rememberFileSaverLauncher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.math.roundToInt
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
internal const val KEY_ILLUST_RELATED_TITLE = "illust_related_title"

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
    val isBookmarked = illust.isBookmark
    val userPreference by requireUserPreferenceFlow.collectAsStateWithLifecycle { this }
    val browsingSettings = remember(userPreference.browsingSettings) {
        userPreference.browsingSettings.normalized()
    }
    val paneLayoutInfo = currentPaneLayoutInfo()
    // 保证画布与信息栏均具备舒适可读宽度；仅在未展开外层侧栏且宽度充足时进入三栏。
    val paneMode = resolvePicturePaneMode(
        paneLayoutInfo = paneLayoutInfo,
        preferredLayout = browsingSettings.pictureDetailLayout,
    )
    val useMultiPaneLayout = paneMode != PicturePaneMode.SINGLE
    val activeDetail = resolvePictureActiveDetail(
        paneInfo = paneLayoutInfo,
        illustId = illust.id,
        authorId = illust.user.id,
    )
    val relatedLayoutParams = IllustGridDefaults.relatedLayoutParameters(
        if (useMultiPaneLayout) paneLayoutInfo.copy(isSplit = true) else paneLayoutInfo,
    )
    val threePaneRelatedLayoutParams = IllustGridDefaults.threePaneRelatedLayoutParameters(paneLayoutInfo)

    val lazyListState = rememberLazyListState()
    val pictureSplitState = rememberSplitPaneState(key = illust.id, initialFraction = 0.5f)
    val threePaneSplitState = rememberThreePaneSplitState(
        key = "picture-three-pane",
        initialLeftFraction = browsingSettings.pictureThreePaneLeftFraction,
        initialRightFraction = browsingSettings.pictureThreePaneRightFraction,
        defaultLeftFraction = BrowsingSettings.DEFAULT_THREE_PANE_LEFT_FRACTION,
        defaultRightFraction = BrowsingSettings.DEFAULT_THREE_PANE_RIGHT_FRACTION,
    )
    LaunchedEffect(
        browsingSettings.pictureThreePaneLeftFraction,
        browsingSettings.pictureThreePaneRightFraction,
    ) {
        if (!threePaneSplitState.isDragging) {
            threePaneSplitState.syncFromPersisted(
                leftFraction = browsingSettings.pictureThreePaneLeftFraction,
                rightFraction = browsingSettings.pictureThreePaneRightFraction,
            )
        }
    }
    val rightListState = rememberLazyListState()
    val relatedGridState = rememberLazyGridState()
    val currPageState = remember(lazyListState, illust.pageCount) {
        computedStateOf {
            resolveCurrentArtworkPage(
                layoutInfo = lazyListState.layoutInfo,
                pageCount = illust.pageCount,
                canScrollBackward = lazyListState.canScrollBackward,
                canScrollForward = lazyListState.canScrollForward,
                fallbackIndex = lazyListState.firstVisibleItemIndex,
            )
        }
    }
    val isBarVisible by remember(lazyListState, illust.pageCount) {
        computedStateOf { lazyListState.firstVisibleItemIndex <= illust.pageCount }
    }
    val infoItemCount = if (illust.series?.id?.let { it > 0 } == true) 4 else 3
    val relatedRowKeyPrefix = "${illust.id}_related_"
    val twoPaneRelatedSpanCount = remember(illust.id) { mutableIntStateOf(1) }
    val mangaTargetLanguage = resolveNovelTranslationTargetLanguage(
        appLanguage = userPreference.appLanguage,
        currentLocaleTag = LocalLocale.current.toLanguageTag(),
    )
    val platformContext = LocalPlatformContext.current
    val mangaController = rememberPictureMangaController(
        illust = illust,
        currPageState = currPageState,
        previewImageQuality = browsingSettings.previewImageQuality,
        aiConfig = userPreference.aiTranslationConfig,
        mangaSettings = userPreference.mangaTranslationSettings,
        mangaTargetLanguage = mangaTargetLanguage,
        isActivePage = isActivePage,
    )
    PictureScrollSyncEffect(
        illustId = illust.id,
        pageCount = illust.pageCount,
        isUgoira = illust.type == Type.Ugoira,
        paneMode = paneMode,
        infoItemCount = infoItemCount,
        relatedRowKeyPrefix = relatedRowKeyPrefix,
        lazyListState = lazyListState,
        rightListState = rightListState,
        relatedGridState = relatedGridState,
        currPageState = currPageState,
        relatedIllusts = relatedIllusts,
        loadedPageAspectRatios = mangaController.loadedPageAspectRatios,
        twoPaneRelatedSpanCount = { twoPaneRelatedSpanCount.intValue },
    )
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
    val openImagePreview: (Int, PictureImageKey?) -> Unit =
        openImagePreview@{ index, sharedImage ->
            if (browsingSettings.autoHidePreviewControls && !arePreviewControlsVisible) {
                revealPreviewControls()
                return@openImagePreview
            }
            if (!browsingSettings.tapImageToOpenFullResolutionPreview) return@openImagePreview
            val indexedPages = (0 until illust.pageCount.coerceAtLeast(1)).mapNotNull { pageIdx ->
                val displayUrl = illust.previewImageUrl(pageIdx, browsingSettings.fullscreenImageQuality)
                    ?: return@mapNotNull null
                Triple(pageIdx, displayUrl, illust.previewQualityUrls(pageIdx))
            }
            if (indexedPages.isEmpty()) return@openImagePreview
            val targetPos = indexedPages.indexOfFirst { it.first == index }.takeIf { it >= 0 }
                ?: return@openImagePreview
            val imageUrls = indexedPages.map { it.second }
            val variants = indexedPages.map { it.third }
            val detailPreviewUrl = illust.previewImageUrl(index, browsingSettings.previewImageQuality)
            navigationManager.navigateToImagePreviewScreen(
                imageUrls = imageUrls,
                initialIndex = targetPos,
                sharedImage = sharedImage,
                context = illust.toImagePreviewContext(indexedPages.map { it.first }),
                qualityVariants = if (variants.any { it.hasMultipleQualities() }) variants else emptyList(),
                initialPlaceholderUrl = detailPreviewUrl?.takeIf { it != imageUrls[targetPos] },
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
        PictureArtworkActionToolbar(
            illust = illust,
            currPageState = currPageState,
            isBookmarked = isBookmarked,
            isLoading = state.loading,
            hasDownloadPages = downloadPages.isNotEmpty(),
            mangaController = mangaController,
            onDownloadUgoira = pictureViewModel::downloadUgoiraAsGIF,
            onOpenDownloadPicker = { showDownloadPicker = true },
            onDownloadSingleOriginal = { pictureViewModel.downloadOriginalPages(illust.id, listOf(0)) },
            onBookmarkClick = onBookmarkClick,
            onEditBookmark = { showAdvancedBookmark = true },
            onShare = {
                coroutineScope.launch {
                    ShareUtil.shareText(
                        "${illust.title} | ${illust.user.name} #pixiv https://www.pixiv.net/artworks/${illust.id}",
                    )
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
                val url = illust.previewImageUrl(index, browsingSettings.previewImageQuality)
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
                    mangaStatesState = mangaController.mangaStatesState,
                    mangaReadingDirection = mangaController.mangaReadingDirection,
                    mangaViewMode = mangaController.mangaViewMode,
                    overlayRenderCache = mangaController.overlayRenderCache,
                    loadedPageAspectRatios = mangaController.loadedPageAspectRatios,
                    peekedBlockIdsProvider = { mangaController.peekedBlockIds(index) },
                    onTogglePeekBlock = { blockId -> mangaController.togglePeekBlock(index, blockId) },
                    onOpenPreview = { openImagePreview(index, sharedImage) },
                    onLongPress = { dispatch(PictureAction.GetPictureInfo(index)) },
                    onOpenListPanel = { mangaController.openListPanel(index) },
                    onRightClick = if (platform.isDesktop()) {
                        { offset ->
                            contextMenuImageIndex = index
                            contextMenuOffset = offset
                        }
                    } else {
                        null
                    },
                    contextMenuAnchorOffset = if (contextMenuImageIndex == index) contextMenuOffset else Offset.Zero,
                    desktopContextMenu = if (platform.isDesktop()) {
                        {
                            ImageContextMenuDropdown(
                                expanded = contextMenuImageIndex == index,
                                originalUrl = illust.originalImageUrl(index),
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

    fun LazyListScope.illustInfoItems(
        margin: Dp,
        currentUserSpanCount: Int,
        compactAuthorHeader: Boolean = false,
        showAuthorWorkBookmark: Boolean = true,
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
            val isAuthorSelected = activeDetail == PictureActiveDetail.Author
            ArtworkAuthorGroup(
                columns = currentUserSpanCount,
                workCount = works.size,
                modifier = inset.padding(top = 12.dp),
                authorSelected = isAuthorSelected,
                author = {
                    UserFollowInfo(
                        illust = illust,
                        navToUserDetailScreen = navToUserDetailScreen,
                        isFollowed = isFollowed,
                        selected = isAuthorSelected,
                        compact = compactAuthorHeader,
                    )
                },
            ) { index, cell ->
                DetailWorkItem(
                    work = works[index],
                    // 传入作者完整作品列表而非展示截断子集，点击缩略图后可继续浏览更多作者作品。
                    onOpen = { source -> navToPictureScreen(state.userIllusts, index, source) },
                    sharedElementSlot = "picture:$pictureIndex:other-works:$index",
                    modifier = cell,
                    shape = RectangleShape,
                    showBookmark = showAuthorWorkBookmark,
                )
            }
        }
        item(key = KEY_VIEW_COMMENTS) {
            CommentEntryGroup(
                count = illust.totalComments?.toLong(),
                onClick = { navigationManager.navigateToCommentScreen(illust.id, CommentType.ILLUST) },
                modifier = inset
                    .padding(top = 12.dp)
                    .testTag(PICTURE_COMMENT_ENTRY_TAG),
                selected = activeDetail == PictureActiveDetail.Comments,
            )
        }
    }

    fun LazyListScope.illustRelatedItems(
        margin: Dp,
        cardGap: Dp,
        currentRelatedSpanCount: Int,
        currentRelatedRowCount: Int,
    ) {
        val inset = Modifier.padding(horizontal = margin)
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
                    Spacer(modifier = cell)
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

    fun LazyListScope.illustDetailItems(
        margin: Dp,
        cardGap: Dp,
        currentUserSpanCount: Int,
        currentRelatedSpanCount: Int,
        currentRelatedRowCount: Int,
    ) {
        illustInfoItems(
            margin = margin,
            currentUserSpanCount = currentUserSpanCount,
        )
        illustRelatedItems(
            margin = margin,
            cardGap = cardGap,
            currentRelatedSpanCount = currentRelatedSpanCount,
            currentRelatedRowCount = currentRelatedRowCount,
        )
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            if (!useMultiPaneLayout || isAnyBlocked) {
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
            PictureBlockedContent(
                isIllustBlocked = isIllustBlocked,
                onRemoveBlockIllust = pictureViewModel::removeBlockIllust,
                onRemoveBlockUser = pictureViewModel::removeBlockUser,
            )
        } else {
            when (paneMode) {
                PicturePaneMode.THREE_PANE -> {
                    PictureThreePaneContent(
                        illust = illust,
                        pictureIndex = pictureIndex,
                        threePaneSplitState = threePaneSplitState,
                        lazyListState = lazyListState,
                        infoListState = rightListState,
                        relatedGridState = relatedGridState,
                        currPageState = currPageState,
                        isBarVisible = isBarVisible,
                        isAnyBlocked = isAnyBlocked,
                        showPreviewControls = showPreviewControls,
                        innerBottomPadding = innerPadding.calculateBottomPadding(),
                        relatedIllusts = relatedIllusts,
                        relatedGridCells = threePaneRelatedLayoutParams.gridCells,
                        navToPictureScreen = navToPictureScreen,
                        onCommitThreePaneSplit = SettingRepository::setPictureThreePaneSplit,
                        onBack = onBack,
                        popBackToHomeScreen = popBackToHomeScreen,
                        onMore = ::openBottomMenu,
                        toolbar = artworkActions,
                        imageItems = { illustImageItems() },
                        infoItems = { margin, currentUserSpanCount, compactAuthorHeader ->
                            illustInfoItems(
                                margin = margin,
                                currentUserSpanCount = currentUserSpanCount,
                                compactAuthorHeader = compactAuthorHeader,
                                showAuthorWorkBookmark = false,
                            )
                        },
                    )
                }

                PicturePaneMode.TWO_PANE -> {
                    PictureTwoPaneContent(
                        illust = illust,
                        pictureSplitState = pictureSplitState,
                        lazyListState = lazyListState,
                        rightListState = rightListState,
                        currPageState = currPageState,
                        isBarVisible = isBarVisible,
                        isAnyBlocked = isAnyBlocked,
                        showPreviewControls = showPreviewControls,
                        innerBottomPadding = innerPadding.calculateBottomPadding(),
                        relatedGridCells = relatedLayoutParams.gridCells,
                        relatedItemCount = relatedIllusts.itemCount,
                        onBack = onBack,
                        popBackToHomeScreen = popBackToHomeScreen,
                        onMore = ::openBottomMenu,
                        toolbar = artworkActions,
                        onRelatedSpanCountChanged = { span ->
                            twoPaneRelatedSpanCount.intValue = span
                        },
                        relatedRowKeyPrefix = relatedRowKeyPrefix,
                        infoItemCount = infoItemCount,
                        imageItems = { illustImageItems() },
                        detailItems = { margin, cardGap, currentUserSpanCount, currentRelatedSpanCount, currentRelatedRowCount ->
                            illustDetailItems(
                                margin = margin,
                                cardGap = cardGap,
                                currentUserSpanCount = currentUserSpanCount,
                                currentRelatedSpanCount = currentRelatedSpanCount,
                                currentRelatedRowCount = currentRelatedRowCount,
                            )
                        },
                    )
                }

                PicturePaneMode.SINGLE -> {
                    PictureSinglePaneContent(
                        listState = lazyListState,
                        relatedGridCells = relatedLayoutParams.gridCells,
                        relatedItemCount = relatedIllusts.itemCount,
                        toolbar = artworkActions,
                        imageItems = { illustImageItems() },
                        detailItems = { margin, cardGap, currentUserSpanCount, currentRelatedSpanCount, currentRelatedRowCount ->
                            illustDetailItems(
                                margin = margin,
                                cardGap = cardGap,
                                currentUserSpanCount = currentUserSpanCount,
                                currentRelatedSpanCount = currentRelatedSpanCount,
                                currentRelatedRowCount = currentRelatedRowCount,
                            )
                        },
                    )
                }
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

    PictureDetailSheets(
        illust = illust,
        isBookmarked = isBookmarked,
        isFollowed = isFollowed,
        isIllustBlocked = isIllustBlocked,
        isAnyBlocked = isAnyBlocked,
        isActivePage = isActivePage,
        downloadPages = downloadPages,
        showBottomMenu = showBottomMenu,
        showDownloadPicker = showDownloadPicker,
        showAdvancedBookmark = showAdvancedBookmark,
        onDismissBottomMenu = ::dismissBottomMenu,
        onToggleBlockIllust = {
            if (isIllustBlocked) pictureViewModel.removeBlockIllust() else pictureViewModel.blockIllust()
            dismissBottomMenu()
        },
        navToUserDetailScreen = navToUserDetailScreen,
        onDismissDownloadPicker = { showDownloadPicker = false },
        onDownloadPages = { pageIndices ->
            if (showDownloadPicker) {
                showDownloadPicker = false
                pictureViewModel.downloadOriginalPages(illust.id, pageIndices)
            }
        },
        onDismissAdvancedBookmark = { showAdvancedBookmark = false },
    )

    PictureMangaDialogsHost(
        illust = illust,
        currPageState = currPageState,
        mangaController = mangaController,
        isActivePage = isActivePage,
        onOpenAiSettings = { navigationManager.navigate(Destination.AiTranslationSetting) },
        onOpenBrowsingSettings = navigationManager::navigateToBrowsingSettingScreen,
    )
}

@Composable
internal fun ArtworkDetailList(
    state: LazyListState,
    toolbar: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    safeAreaInsets: WindowInsets = WindowInsets(0),
    toolbarSafeAreaInsets: WindowInsets = WindowInsets(0),
    content: LazyListScope.() -> Unit,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(toolbarSafeAreaInsets),
                contentAlignment = Alignment.BottomCenter,
            ) {
                toolbar()
            }
        },
    ) { innerPadding ->
        // 浮层实测高度已包含导航栏和工具栏底边距，末项只再加 16dp，同时按物理边补齐顶部与挖孔安全区。
        val listContentPadding = rememberAbsoluteSafePadding(
            bottom = innerPadding.calculateBottomPadding() + 16.dp,
            insets = safeAreaInsets,
        )
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = listContentPadding,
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
    originalUrl: String?,
    onDismiss: () -> Unit,
    onDownload: (url: String) -> Unit,
    onSaveAs: (url: String) -> Unit,
    onCopyLink: (url: String) -> Unit,
) {
    DropdownMenuPopup(
        expanded = expanded,
        onDismissRequest = onDismiss,
        popupPositionProvider = MenuDefaults.rememberDropdownMenuPopupPositionProvider(
            dropdownMenuAnchorPosition = MenuAnchorPosition.Below,
            offset = DpOffset.Zero,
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
    showBookmark: Boolean = true,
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
        showBookmark = showBookmark,
        shouldShowTip = shouldShowTip,
    )
}

@Composable
private fun UserFollowInfo(
    illust: Illust,
    navToUserDetailScreen: (Long) -> Unit,
    isFollowed: Boolean,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    compact: Boolean = false,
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
        selected = selected,
        compact = compact,
        avatarPlaceholderColor = avatarPlaceholderColor,
    )
}

@Composable
internal fun PictureTopBar(
    illust: Illust,
    currPageState: State<Int>,
    isBarVisible: Boolean,
    isBlocked: Boolean,
    onBack: () -> Unit,
    popBackToHomeScreen: () -> Unit,
    onMore: () -> Unit,
    modifier: Modifier = Modifier,
    applyHorizontalCutout: Boolean = true,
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
        applyHorizontalCutout = applyHorizontalCutout,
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
    contextMenuAnchorOffset: Offset = Offset.Zero,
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
        if (desktopContextMenu != null) {
            // 使用物理左上对齐与绝对偏移锚定右键点击点，确保横图下方留白、滚动后与 RTL 下菜单均贴近指针。
            Box(
                modifier = Modifier
                    .align(AbsoluteAlignment.TopLeft)
                    .absoluteOffset {
                        IntOffset(
                            x = contextMenuAnchorOffset.x.roundToInt(),
                            y = contextMenuAnchorOffset.y.roundToInt(),
                        )
                    }
                    .size(0.dp),
            ) {
                desktopContextMenu()
            }
        }
    }
}

/** 作品详情页底部操作工具栏，独立订阅当前页漫画翻译状态以避免跨页滚动触发外层整屏重组。 */
@Composable
private fun PictureArtworkActionToolbar(
    illust: Illust,
    currPageState: State<Int>,
    isBookmarked: Boolean,
    isLoading: Boolean,
    hasDownloadPages: Boolean,
    mangaController: PictureMangaController,
    onDownloadUgoira: () -> Unit,
    onOpenDownloadPicker: () -> Unit,
    onDownloadSingleOriginal: () -> Unit,
    onBookmarkClick: (Restrict, List<String>?) -> Unit,
    onEditBookmark: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val mangaStatesState = mangaController.mangaStatesState
    val batchTasksState = mangaController.batchTasksState
    val mangaTargetLanguage = mangaController.mangaTargetLanguage
    val currentPageMangaState by remember(mangaStatesState, currPageState, illust.id, mangaTargetLanguage) {
        computedStateOf {
            val key = MangaPageTaskKey(illust.id, currPageState.value, mangaTargetLanguage)
            mangaStatesState?.value?.get(key) ?: MangaPageTranslationState.Idle
        }
    }
    val isBatchTranslating by remember(batchTasksState, illust.id) {
        computedStateOf {
            batchTasksState?.value?.get(illust.id)?.isRunning == true
        }
    }
    ArtworkActionToolbar(
        isBookmarked = isBookmarked,
        isPrivateBookmark = illust.isPrivateBookmark,
        canDownload = !isLoading && when {
            illust.type == Type.Ugoira -> true
            illust.pageCount > 1 -> hasDownloadPages
            else -> !illust.originalImageUrl(0).isNullOrBlank()
        },
        onDownload = throttleClick {
            when {
                illust.type == Type.Ugoira -> onDownloadUgoira()
                illust.pageCount > 1 -> onOpenDownloadPicker()
                else -> onDownloadSingleOriginal()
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
        onEditBookmark = onEditBookmark,
        onShare = throttleClick(onClick = onShare),
        modifier = modifier.navigationBarsPadding(),
        canTranslate = mangaController.canTranslate,
        isTranslating = currentPageMangaState is MangaPageTranslationState.Translating || isBatchTranslating,
        hasTranslation = currentPageMangaState is MangaPageTranslationState.Translated,
        // 详情页底部工具栏点击翻译一律打开选项面板，避免不同状态下时而直译单页、时而弹窗的不一致体验。
        onTranslate = throttleClick {
            mangaController.openOptionsSheet()
        },
    )
}

/** 作品或作者被屏蔽时的占位界面。 */
@Composable
private fun PictureBlockedContent(
    isIllustBlocked: Boolean,
    onRemoveBlockIllust: () -> Unit,
    onRemoveBlockUser: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BlockSurface(
        modifier = modifier.fillMaxSize(),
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
                onClick = if (isIllustBlocked) onRemoveBlockIllust else onRemoveBlockUser,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(
                    text = stringResource(if (isIllustBlocked) RStrings.show_illust else RStrings.cancel_user_blocked),
                )
            }
        },
    )
}

private val PictureSplitMinSourceWidth = 320.dp
private val PictureSplitMinDetailWidth = 360.dp

/** 作品详情信息栏的离散化网格参数，未跨越列数或边距阈值时保持结构相等以避免冗余重组。 */
internal data class PictureDetailLayoutMetrics(
    val margin: Dp,
    val cardGap: Dp,
    val userSpanCount: Int,
    val relatedSpanCount: Int,
) {
    fun relatedRowCount(itemCount: Int): Int {
        val safeSpan = relatedSpanCount.coerceAtLeast(1)
        return (itemCount + safeSpan - 1) / safeSpan
    }
}

internal fun computePictureDetailLayoutMetrics(
    paneWidth: Dp,
    relatedGridCells: GridCells,
    density: Density,
    narrowMargin: Dp,
): PictureDetailLayoutMetrics {
    val safeWidth = paneWidth.coerceAtLeast(0.dp)
    val margin = if (safeWidth >= 600.dp) 24.dp else narrowMargin
    val cardGap = IllustGridSpacing.cardGap(safeWidth)
    val userSpanCount = calculateArtworkAuthorColumnCount(
        paneWidth = safeWidth,
        edgePadding = margin,
        density = density,
    ).coerceAtLeast(1)
    val relatedSpanCount = with(relatedGridCells) {
        with(density) {
            calculateCrossAxisCellSizes(
                availableSize = (safeWidth - margin * 2).roundToPx().coerceAtLeast(0),
                spacing = cardGap.roundToPx(),
            ).size.coerceAtLeast(1)
        }
    }
    return PictureDetailLayoutMetrics(
        margin = margin,
        cardGap = cardGap,
        userSpanCount = userSpanCount,
        relatedSpanCount = relatedSpanCount,
    )
}

@Composable
private fun rememberPictureDetailLayoutMetrics(
    paneInfo: PaneLayoutInfo,
    relatedGridCells: GridCells,
    narrowMargin: Dp,
): State<PictureDetailLayoutMetrics> {
    val density = LocalDensity.current
    return remember(paneInfo, relatedGridCells, density, narrowMargin) {
        derivedStateOf {
            computePictureDetailLayoutMetrics(
                paneWidth = paneInfo.size.width,
                relatedGridCells = relatedGridCells,
                density = density,
                narrowMargin = narrowMargin,
            )
        }
    }
}

/** 单栏作品详情列表，按当前窗格宽度惰性计算作者作品与相关作品列数。 */
@Composable
private fun PictureSinglePaneContent(
    listState: LazyListState,
    relatedGridCells: GridCells,
    relatedItemCount: Int,
    toolbar: @Composable () -> Unit,
    imageItems: LazyListScope.() -> Unit,
    detailItems: LazyListScope.(
        margin: Dp,
        cardGap: Dp,
        userSpanCount: Int,
        relatedSpanCount: Int,
        relatedRowCount: Int,
    ) -> Unit,
    modifier: Modifier = Modifier,
    onRelatedSpanCountChanged: (Int) -> Unit = {},
    relatedRowKeyPrefix: String = "",
    infoItemCount: Int = 0,
) {
    val metrics by rememberPictureDetailLayoutMetrics(
        paneInfo = currentPaneLayoutInfo(),
        relatedGridCells = relatedGridCells,
        narrowMargin = 12.dp,
    )
    ArtworkDetailList(
        state = listState,
        toolbar = toolbar,
        modifier = modifier,
    ) {
        imageItems()
        detailItems(
            metrics.margin,
            metrics.cardGap,
            metrics.userSpanCount,
            metrics.relatedSpanCount,
            metrics.relatedRowCount(relatedItemCount),
        )
    }
}

/** 宽屏双栏作品详情布局：左栏展示原图列表与悬浮顶栏，右栏展示作品信息与相关推荐。 */
@Composable
internal fun PictureTwoPaneContent(
    illust: Illust,
    pictureSplitState: SplitPaneState,
    lazyListState: LazyListState,
    rightListState: LazyListState,
    currPageState: State<Int>,
    isBarVisible: Boolean,
    isAnyBlocked: Boolean,
    showPreviewControls: Boolean,
    innerBottomPadding: Dp,
    relatedGridCells: GridCells,
    relatedItemCount: Int,
    onBack: () -> Unit,
    popBackToHomeScreen: () -> Unit,
    onMore: () -> Unit,
    toolbar: @Composable () -> Unit,
    imageItems: LazyListScope.() -> Unit,
    detailItems: LazyListScope.(
        margin: Dp,
        cardGap: Dp,
        userSpanCount: Int,
        relatedSpanCount: Int,
        relatedRowCount: Int,
    ) -> Unit,
    modifier: Modifier = Modifier,
    onRelatedSpanCountChanged: (Int) -> Unit = {},
    relatedRowKeyPrefix: String = "",
    infoItemCount: Int = 0,
) {
    val outerPaneInfo = currentPaneLayoutInfo()
    val density = LocalDensity.current
    val leftPaneInfo = remember(outerPaneInfo, density, pictureSplitState) {
        outerPaneInfo.splitChild(
            pane = PaneRole.Source,
            density = density,
            minSourceWidth = PictureSplitMinSourceWidth,
            minDetailWidth = PictureSplitMinDetailWidth,
            fractionProvider = { pictureSplitState.fraction },
        )
    }
    val rightPaneInfo = remember(outerPaneInfo, density, pictureSplitState) {
        outerPaneInfo.splitChild(
            pane = PaneRole.Detail,
            density = density,
            minSourceWidth = PictureSplitMinSourceWidth,
            minDetailWidth = PictureSplitMinDetailWidth,
            fractionProvider = { pictureSplitState.fraction },
        )
    }
    val expectedWidth = outerPaneInfo.size.width
        .takeIf { it.isSpecified && it.value.isFinite() && it > 0.dp }
        ?: Dp.Unspecified

    ResizableSplitLayout(
        state = pictureSplitState,
        minSourceWidth = PictureSplitMinSourceWidth,
        minDetailWidth = PictureSplitMinDetailWidth,
        modifier = modifier,
        expectedWidth = expectedWidth,
        source = {
            CompositionLocalProvider(LocalPaneLayoutInfo provides leftPaneInfo) {
                // 左栏：图片列表与悬浮顶栏
                Box(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = lazyListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = innerBottomPadding + 16.dp),
                        content = imageItems,
                    )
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
                            onMore = onMore,
                        )
                    }
                }
            }
        },
        detail = {
            // 将右栏真实宽度与外层活跃详情分支一并向下传播，拖拽分隔条时仅跨越列数阈值才触发右栏重组。
            CompositionLocalProvider(LocalPaneLayoutInfo provides rightPaneInfo) {
                PictureTwoPaneDetailColumn(
                    rightListState = rightListState,
                    relatedGridCells = relatedGridCells,
                    relatedItemCount = relatedItemCount,
                    toolbar = toolbar,
                    onRelatedSpanCountChanged = onRelatedSpanCountChanged,
                    relatedRowKeyPrefix = relatedRowKeyPrefix,
                    infoItemCount = infoItemCount,
                    detailItems = detailItems,
                )
            }
        },
    )
}

@Composable
private fun PictureTwoPaneDetailColumn(
    rightListState: LazyListState,
    relatedGridCells: GridCells,
    relatedItemCount: Int,
    toolbar: @Composable () -> Unit,
    onRelatedSpanCountChanged: (Int) -> Unit,
    relatedRowKeyPrefix: String,
    infoItemCount: Int,
    detailItems: LazyListScope.(
        margin: Dp,
        cardGap: Dp,
        userSpanCount: Int,
        relatedSpanCount: Int,
        relatedRowCount: Int,
    ) -> Unit,
    modifier: Modifier = Modifier,
) {
    val metrics by rememberPictureDetailLayoutMetrics(
        paneInfo = currentPaneLayoutInfo(),
        relatedGridCells = relatedGridCells,
        narrowMargin = 16.dp,
    )
    // 同步当前双栏相关作品列数，并在拖拽改列数且正停留在相关区时按首个可见作品索引换算行号。
    val relatedColumnTracker = remember {
        object {
            var spanCount: Int = 0
            var rowIndex: Int = -1
            var rowOffset: Int = 0
            var rowHeight: Int = 0
        }
    }
    LaunchedEffect(rightListState, relatedRowKeyPrefix) {
        if (relatedRowKeyPrefix.isEmpty()) return@LaunchedEffect
        snapshotFlow {
            Triple(
                rightListState.firstVisibleItemIndex,
                rightListState.firstVisibleItemScrollOffset,
                metrics.relatedSpanCount,
            )
        }.collectLatest { (_, offset, currentSpan) ->
            if (relatedColumnTracker.spanCount == 0 || relatedColumnTracker.spanCount == currentSpan) {
                relatedColumnTracker.spanCount = currentSpan
                val firstVisible = rightListState.layoutInfo.visibleItemsInfo.firstOrNull()
                val key = firstVisible?.key as? String
                if (key != null && key.startsWith(relatedRowKeyPrefix)) {
                    relatedColumnTracker.rowIndex = key.removePrefix(relatedRowKeyPrefix).toIntOrNull() ?: -1
                    relatedColumnTracker.rowOffset = offset
                    relatedColumnTracker.rowHeight = firstVisible.size
                } else {
                    relatedColumnTracker.rowIndex = -1
                }
            }
        }
    }
    LaunchedEffect(metrics.relatedSpanCount) {
        onRelatedSpanCountChanged(metrics.relatedSpanCount)
        val oldSpan = relatedColumnTracker.spanCount
        if (oldSpan > 0 && oldSpan != metrics.relatedSpanCount && relatedColumnTracker.rowIndex >= 0) {
            val firstWorkIndex = relatedColumnTracker.rowIndex * oldSpan
            val newRowIndex = firstWorkIndex / metrics.relatedSpanCount.coerceAtLeast(1)
            val fraction = if (relatedColumnTracker.rowHeight > 0) {
                (relatedColumnTracker.rowOffset.toFloat() / relatedColumnTracker.rowHeight).coerceIn(0f, 1f)
            } else {
                0f
            }
            relatedColumnTracker.spanCount = metrics.relatedSpanCount
            relatedColumnTracker.rowIndex = newRowIndex
            val targetListIndex = infoItemCount + 1 + newRowIndex
            rightListState.scrollToItem(targetListIndex, 0)
            if (fraction > 0f) {
                withFrameNanos {}
                val newHeight = rightListState.layoutInfo.visibleItemsInfo
                    .firstOrNull { it.index == targetListIndex }
                    ?.size
                    ?: 0
                if (newHeight > 0) {
                    val targetOffset = (fraction * newHeight).roundToInt().coerceAtLeast(0)
                    rightListState.scrollToItem(targetListIndex, targetOffset)
                    relatedColumnTracker.rowOffset = targetOffset
                    relatedColumnTracker.rowHeight = newHeight
                }
            } else {
                relatedColumnTracker.rowOffset = 0
            }
        } else if (oldSpan != metrics.relatedSpanCount) {
            relatedColumnTracker.spanCount = metrics.relatedSpanCount
        }
    }
    val rightSafeInsets = WindowInsets.statusBars
        .only(WindowInsetsSides.Top)
        .union(WindowInsets.displayCutout.only(WindowInsetsSides.Top + WindowInsetsSides.Right))
    ArtworkDetailList(
        state = rightListState,
        toolbar = toolbar,
        modifier = modifier,
        safeAreaInsets = rightSafeInsets,
    ) {
        detailItems(
            metrics.margin,
            metrics.cardGap,
            metrics.userSpanCount,
            metrics.relatedSpanCount,
            metrics.relatedRowCount(relatedItemCount),
        )
    }
}

/** 作品详情页通用底部弹窗集合（更多菜单、分批下载选择器、高级收藏编辑）。 */
@Composable
private fun PictureDetailSheets(
    illust: Illust,
    isBookmarked: Boolean,
    isFollowed: Boolean,
    isIllustBlocked: Boolean,
    isAnyBlocked: Boolean,
    isActivePage: () -> Boolean,
    downloadPages: List<ArtworkDownloadPage>,
    showBottomMenu: Boolean,
    showDownloadPicker: Boolean,
    showAdvancedBookmark: Boolean,
    onDismissBottomMenu: () -> Unit,
    onToggleBlockIllust: () -> Unit,
    navToUserDetailScreen: (Long) -> Unit,
    onDismissDownloadPicker: () -> Unit,
    onDownloadPages: (List<Int>) -> Unit,
    onDismissAdvancedBookmark: () -> Unit,
) {
    val bottomSheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    if (showBottomMenu && !isAnyBlocked) {
        ModalBottomSheet(onDismissRequest = onDismissBottomMenu) {
            ArtworkMoreSheetContent(
                isIllustBlocked = isIllustBlocked,
                onToggleBlock = onToggleBlockIllust,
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
            onDismissRequest = onDismissDownloadPicker,
            onDownload = onDownloadPages,
        )
    }

    if (showAdvancedBookmark) {
        IllustBottomBookmarkSheet(
            hideBottomSheet = onDismissAdvancedBookmark,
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
