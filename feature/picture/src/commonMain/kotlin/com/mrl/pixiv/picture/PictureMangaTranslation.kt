package com.mrl.pixiv.picture

import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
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
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.mrl.pixiv.common.compose.ui.manga.MangaBatchConfirmDialog
import com.mrl.pixiv.common.compose.ui.manga.MangaLongStripDialog
import com.mrl.pixiv.common.compose.ui.manga.MangaOverlayRenderCache
import com.mrl.pixiv.common.compose.ui.manga.MangaReadingDirectionSaver
import com.mrl.pixiv.common.compose.ui.manga.MangaTranslationListContent
import com.mrl.pixiv.common.compose.ui.manga.MangaTranslationOptionsContent
import com.mrl.pixiv.common.compose.ui.manga.MangaViewMode
import com.mrl.pixiv.common.compose.ui.manga.MangaViewModeSaver
import com.mrl.pixiv.common.compose.ui.manga.rememberMangaOverlayRenderCache
import com.mrl.pixiv.common.compose.ui.manga.resolveMangaTranslationErrorText
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.manga.MangaDisplayHint
import com.mrl.pixiv.common.data.manga.MangaReadingDirection
import com.mrl.pixiv.common.data.manga.MangaTranslationMode
import com.mrl.pixiv.common.data.manga.MangaTranslationSettings
import com.mrl.pixiv.common.data.manga.resolveInitialMangaReadingDirection
import com.mrl.pixiv.common.data.setting.AiTranslationConfig
import com.mrl.pixiv.common.data.setting.PreviewImageQuality
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.manga.ComicBubbleSurfaceAnalyzer
import com.mrl.pixiv.common.repository.manga.MangaBatchEstimate
import com.mrl.pixiv.common.repository.manga.MangaBatchTaskState
import com.mrl.pixiv.common.repository.manga.MangaImageBaker
import com.mrl.pixiv.common.repository.manga.MangaPageTaskKey
import com.mrl.pixiv.common.repository.manga.MangaPageTranslationState
import com.mrl.pixiv.common.repository.manga.MangaPageWorkContext
import com.mrl.pixiv.common.repository.manga.MangaTranslationCoordinator
import com.mrl.pixiv.common.repository.manga.mangaServiceLabel
import com.mrl.pixiv.common.router.ImagePreviewPageQualityUrls
import com.mrl.pixiv.common.util.Platform
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.ToastUtil
import com.mrl.pixiv.common.util.platform
import com.mrl.pixiv.common.util.selectSaveFile
import com.mrl.pixiv.strings.export_failed
import com.mrl.pixiv.strings.manga_batch_all_cached
import com.mrl.pixiv.strings.manga_batch_completed
import com.mrl.pixiv.strings.manga_batch_completed_with_failures
import com.mrl.pixiv.strings.manga_export_failed
import com.mrl.pixiv.strings.manga_export_no_overlay
import com.mrl.pixiv.strings.manga_export_success
import com.mrl.pixiv.strings.manga_no_text_detected
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitDialogSettings
import io.github.vinceglb.filekit.dialogs.compose.rememberFileSaverLauncher
import io.github.vinceglb.filekit.write
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.koin.mp.KoinPlatform

/** 获取指定页码的原图链接，单图作品读取 `metaSinglePage`，多图作品读取 `metaPages`。 */
internal fun Illust.originalImageUrl(index: Int): String? =
    if (pageCount > 1) {
        metaPages?.getOrNull(index)?.imageUrls?.original
    } else {
        metaSinglePage.originalImageURL
    }

/** 按浏览画质设置解析指定页码的预览图链接。 */
internal fun Illust.previewImageUrl(
    index: Int,
    quality: PreviewImageQuality,
): String? {
    val imageUrls = if (pageCount > 1) {
        metaPages?.getOrNull(index)?.imageUrls
    } else {
        this.imageUrls
    }
    val originalUrl = originalImageUrl(index)
    return when (quality) {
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

/** 提取指定页码的多档清晰度地址，供全屏预览顶栏临时切换画质及保留漫画翻译原图修订。 */
internal fun Illust.previewQualityUrls(index: Int): ImagePreviewPageQualityUrls {
    val urls = if (pageCount > 1) {
        metaPages?.getOrNull(index)?.imageUrls
    } else {
        this.imageUrls
    }
    return ImagePreviewPageQualityUrls(
        medium = urls?.medium.orEmpty(),
        high = urls?.large.orEmpty(),
        original = originalImageUrl(index).orEmpty(),
    )
}

/**
 * 作品详情页漫画翻译状态与交互控制器。
 *
 * 将漫画翻译协调器、缓存预载、单页/整部翻译、导出烘焙 PNG 与叠加层显示状态
 * 从 [PictureScreen] 中拆出，降低主 Composable 的复杂度与局部状态耦合。
 */
@Stable
internal class PictureMangaController(
    private val illust: Illust,
    private val currPageState: State<Int>,
    val previewImageQuality: PreviewImageQuality,
    val aiConfig: AiTranslationConfig,
    val mangaSettings: MangaTranslationSettings,
    val mangaTargetLanguage: String,
    val supportsMangaTranslation: Boolean,
    val mangaCoordinator: MangaTranslationCoordinator?,
    val mangaImageBaker: MangaImageBaker?,
    val isLocalOcrAvailable: Boolean,
    val mangaMode: MangaTranslationMode?,
    val mangaStatesState: State<Map<MangaPageTaskKey, MangaPageTranslationState>>?,
    val batchTasksState: State<Map<Long, MangaBatchTaskState>>?,
    val overlayRenderCache: MangaOverlayRenderCache,
    val loadedPageAspectRatios: MutableMap<Int, Float>,
    private val pageOriginalUrlsByIndex: Map<Int, String>,
    private val mangaWorkContext: MangaPageWorkContext,
    private val mangaViewModeState: MutableState<MangaViewMode>,
    private val mangaReadingDirectionState: MutableState<MangaReadingDirection>,
    private val mangaListPageIndexState: MutableState<Int?>,
    private val showMangaOptionsSheetState: MutableState<Boolean>,
    private val peekedMangaBlocks: SnapshotStateMap<Int, Set<Int>>,
    private val estimatedPrefetchRequestsState: MutableIntState,
    private val pendingMangaBatchEstimateState: MutableState<MangaBatchEstimate?>,
    private val isExportingMangaPngState: MutableState<Boolean>,
    private val pendingExportMangaPageIndexState: MutableState<Int?>,
    private val coroutineScope: CoroutineScope,
    private val writeBakedMangaPng: (pageIndex: Int, file: PlatformFile) -> Unit,
    private val launchMobileExportPng: ((suggestedName: String, defaultExtension: String) -> Unit)?,
) {
    var mangaViewMode: MangaViewMode by mangaViewModeState
    var mangaReadingDirection: MangaReadingDirection by mangaReadingDirectionState
    var mangaListPageIndex: Int? by mangaListPageIndexState
    var showMangaOptionsSheet: Boolean by showMangaOptionsSheetState
    val estimatedPrefetchRequests: Int by estimatedPrefetchRequestsState
    var pendingMangaBatchEstimate: MangaBatchEstimate? by pendingMangaBatchEstimateState
    val isExportingMangaPng: Boolean by isExportingMangaPngState

    val canTranslate: Boolean
        get() = supportsMangaTranslation && mangaCoordinator != null

    fun peekedBlockIds(pageIndex: Int): Set<Int> = peekedMangaBlocks[pageIndex].orEmpty()

    fun togglePeekBlock(pageIndex: Int, blockId: Int) {
        val currentPeeked = peekedMangaBlocks[pageIndex].orEmpty()
        peekedMangaBlocks[pageIndex] = if (blockId in currentPeeked) {
            currentPeeked - blockId
        } else {
            currentPeeked + blockId
        }
    }

    fun openListPanel(pageIndex: Int) {
        mangaListPageIndex = pageIndex
    }

    fun openOptionsSheet() {
        showMangaOptionsSheet = true
    }

    fun triggerTranslatePage(
        pageIndex: Int,
        forceRefresh: Boolean = false,
        allowLongStripListOnly: Boolean = false,
    ) {
        if (!supportsMangaTranslation) return
        val coordinator = mangaCoordinator ?: return
        val imageUrl = illust.originalImageUrl(pageIndex)
            ?: illust.previewImageUrl(pageIndex, previewImageQuality)
            ?: return
        val mode = mangaMode
        if (mode == null) {
            showMangaOptionsSheet = true
            return
        }
        val fallbackCacheUrl = if (mangaSettings.detailUseOriginalImage) {
            null
        } else {
            illust.previewImageUrl(pageIndex, previewImageQuality)
        }
        coordinator.translatePage(
            illustId = illust.id,
            pageIndex = pageIndex,
            imageUrl = imageUrl,
            fallbackCacheUrl = fallbackCacheUrl,
            targetLanguage = mangaTargetLanguage,
            config = aiConfig,
            readingDirection = mangaReadingDirection,
            workContext = mangaWorkContext,
            forceRefresh = forceRefresh,
            allowLongStripListOnly = allowLongStripListOnly,
            preferredMode = mode,
            useLocalSomAnchors = mangaSettings.useLocalSomAnchors,
        )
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
        val mobileLauncher = launchMobileExportPng
        if (mobileLauncher != null) {
            pendingExportMangaPageIndexState.value = pageIdx
            mobileLauncher(suggestedName, "png")
            return
        }
        coroutineScope.launch {
            val file = selectSaveFile(suggestedName, "png", RStrings.export_failed)
            if (file != null) {
                writeBakedMangaPng(pageIdx, file)
            }
        }
    }

    fun requestTranslateFullManga() {
        val mode = mangaMode
        if (!supportsMangaTranslation || mode == null) return
        val coordinator = mangaCoordinator ?: return
        coroutineScope.launch {
            val estimate = coordinator.estimateFullMangaPlan(
                illustId = illust.id,
                pageImageUrls = pageOriginalUrlsByIndex,
                targetLanguage = mangaTargetLanguage,
                config = aiConfig,
                preferredMode = mode,
            )
            if (estimate.uncachedPageIndices.isEmpty()) {
                ToastUtil.safeShortToast(RStrings.manga_batch_all_cached)
            } else {
                pendingMangaBatchEstimate = estimate
            }
        }
    }

    fun confirmBatchTranslation(estimate: MangaBatchEstimate) {
        pendingMangaBatchEstimate = null
        val fallbackUrls = if (mangaSettings.detailUseOriginalImage) {
            emptyMap()
        } else {
            (0 until illust.pageCount).mapNotNull { idx ->
                illust.previewImageUrl(idx, previewImageQuality)?.let { idx to it }
            }.toMap()
        }
        val started = mangaCoordinator?.startFullMangaTranslation(
            illustId = illust.id,
            title = illust.title,
            pageImageUrls = pageOriginalUrlsByIndex,
            fallbackCacheUrls = fallbackUrls,
            targetLanguage = mangaTargetLanguage,
            config = aiConfig,
            readingDirection = mangaReadingDirection,
            workContext = mangaWorkContext,
            preferredMode = estimate.mode,
            useLocalSomAnchors = mangaSettings.useLocalSomAnchors,
        ) == true
        if (!started) {
            triggerTranslatePage(currPageState.value)
        }
    }

    fun cancelPrefetchTasks() {
        mangaCoordinator?.cancelPrefetchTasks()
    }

    fun cancelBatchTranslation() {
        mangaCoordinator?.cancelBatchTranslation(illust.id)
    }

    fun dismissLongStripConfirmation(key: MangaPageTaskKey) {
        mangaCoordinator?.dismissLongStripConfirmation(key)
    }
}

/** 创建并维护作品详情页的漫画翻译控制器及对应副作用订阅。 */
@Composable
internal fun rememberPictureMangaController(
    illust: Illust,
    currPageState: State<Int>,
    previewImageQuality: PreviewImageQuality,
    aiConfig: AiTranslationConfig,
    mangaSettings: MangaTranslationSettings,
    mangaTargetLanguage: String,
    isActivePage: () -> Boolean,
): PictureMangaController {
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
    val mangaViewModeState = rememberSaveable(illust.id, stateSaver = MangaViewModeSaver) {
        mutableStateOf(MangaViewMode.OVERLAY)
    }
    val mangaReadingDirectionState = rememberSaveable(
        illust.id,
        illust.illustBookStyle,
        stateSaver = MangaReadingDirectionSaver,
    ) {
        mutableStateOf(resolveInitialMangaReadingDirection(illust.illustBookStyle))
    }
    val mangaListPageIndexState = rememberSaveable(illust.id) { mutableStateOf<Int?>(null) }
    val showMangaOptionsSheetState = rememberSaveable(illust.id) { mutableStateOf(false) }
    val peekedMangaBlocks = remember(illust.id) { mutableStateMapOf<Int, Set<Int>>() }
    val estimatedPrefetchRequestsState = remember { mutableIntStateOf(0) }
    val pendingMangaBatchEstimateState = remember(illust.id, aiConfig, mangaMode) {
        mutableStateOf<MangaBatchEstimate?>(null)
    }
    val isExportingMangaPngState = remember(illust.id) { mutableStateOf(false) }
    val pendingExportMangaPageIndexState = remember(illust.id) { mutableStateOf<Int?>(null) }

    val pageOriginalUrlsByIndex = remember(illust.id, illust.pageCount, illust.metaPages, illust.metaSinglePage) {
        (0 until illust.pageCount.coerceAtLeast(1))
            .mapNotNull { idx -> illust.originalImageUrl(idx)?.let { idx to it } }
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
    if (supportsMangaTranslation &&
        showMangaOptionsSheetState.value &&
        mangaCoordinator != null &&
        pageOriginalUrlsByIndex.size > 1
    ) {
        LaunchedEffect(
            currPageState.value,
            mangaSettings.safePrefetchPageCount,
            mangaStatesState?.value,
            mangaTargetLanguage,
            aiConfig,
        ) {
            estimatedPrefetchRequestsState.intValue = mangaCoordinator.estimatePrefetchPlan(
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
                mangaViewModeState.value = MangaViewMode.LIST
                mangaListPageIndexState.value = event.pageIndex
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

    val coroutineScope = rememberCoroutineScope()

    fun writeBakedMangaPngToFile(pageIdx: Int, file: PlatformFile) {
        val baker = mangaImageBaker ?: return
        val imageUrl = illust.originalImageUrl(pageIdx)?.takeIf { it.isNotBlank() } ?: return
        val key = MangaPageTaskKey(illust.id, pageIdx, mangaTargetLanguage)
        val translated = mangaStatesState?.value?.get(key) as? MangaPageTranslationState.Translated ?: return
        val blocks = ComicBubbleSurfaceAnalyzer.reorderBlocks(translated.payload, mangaReadingDirectionState.value)
        if (blocks.none { it.rect?.isValid == true && it.translatedText.isNotBlank() }) {
            ToastUtil.safeShortToast(RStrings.manga_export_no_overlay)
            return
        }
        isExportingMangaPngState.value = true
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
                isExportingMangaPngState.value = false
            }
        }
    }

    val mobileExportMangaPngLauncher = if (platform !is Platform.Desktop) {
        rememberFileSaverLauncher(dialogSettings = FileKitDialogSettings.createDefault()) { file ->
            val pageIdx = pendingExportMangaPageIndexState.value
            pendingExportMangaPageIndexState.value = null
            if (file != null && pageIdx != null) {
                writeBakedMangaPngToFile(pageIdx, file)
            }
        }
    } else {
        null
    }

    return PictureMangaController(
        illust = illust,
        currPageState = currPageState,
        previewImageQuality = previewImageQuality,
        aiConfig = aiConfig,
        mangaSettings = mangaSettings,
        mangaTargetLanguage = mangaTargetLanguage,
        supportsMangaTranslation = supportsMangaTranslation,
        mangaCoordinator = mangaCoordinator,
        mangaImageBaker = mangaImageBaker,
        isLocalOcrAvailable = isLocalOcrAvailable,
        mangaMode = mangaMode,
        mangaStatesState = mangaStatesState,
        batchTasksState = batchTasksState,
        overlayRenderCache = overlayRenderCache,
        loadedPageAspectRatios = loadedPageAspectRatios,
        pageOriginalUrlsByIndex = pageOriginalUrlsByIndex,
        mangaWorkContext = mangaWorkContext,
        mangaViewModeState = mangaViewModeState,
        mangaReadingDirectionState = mangaReadingDirectionState,
        mangaListPageIndexState = mangaListPageIndexState,
        showMangaOptionsSheetState = showMangaOptionsSheetState,
        peekedMangaBlocks = peekedMangaBlocks,
        estimatedPrefetchRequestsState = estimatedPrefetchRequestsState,
        pendingMangaBatchEstimateState = pendingMangaBatchEstimateState,
        isExportingMangaPngState = isExportingMangaPngState,
        pendingExportMangaPageIndexState = pendingExportMangaPageIndexState,
        coroutineScope = coroutineScope,
        writeBakedMangaPng = ::writeBakedMangaPngToFile,
        launchMobileExportPng = mobileExportMangaPngLauncher?.let { launcher ->
            { suggestedName, defaultExtension ->
                launcher.launch(suggestedName = suggestedName, defaultExtension = defaultExtension)
            }
        },
    )
}

/** 作品详情页漫画翻译相关的底部弹窗与确认对话框宿主。 */
@Composable
internal fun PictureMangaDialogsHost(
    illust: Illust,
    currPageState: State<Int>,
    mangaController: PictureMangaController,
    isActivePage: () -> Boolean,
    onOpenAiSettings: () -> Unit,
    onOpenBrowsingSettings: () -> Unit,
) {
    if (!mangaController.supportsMangaTranslation) return

    val activeListPage = mangaController.mangaListPageIndex
    if (activeListPage != null) {
        val listKey = MangaPageTaskKey(illust.id, activeListPage, mangaController.mangaTargetLanguage)
        val listTranslated = mangaController.mangaStatesState?.value?.get(listKey) as? MangaPageTranslationState.Translated
        if (listTranslated != null) {
            val orderedBlocks = remember(listTranslated.payload, mangaController.mangaReadingDirection) {
                ComicBubbleSurfaceAnalyzer.reorderBlocks(listTranslated.payload, mangaController.mangaReadingDirection)
            }
            ModalBottomSheet(
                onDismissRequest = { mangaController.mangaListPageIndex = null },
                sheetState = rememberBottomSheetState(
                    initialValue = SheetValue.Hidden,
                    enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
                ),
            ) {
                MangaTranslationListContent(
                    payload = listTranslated.payload,
                    orderedBlocks = orderedBlocks,
                    readingDirection = mangaController.mangaReadingDirection,
                    onToggleReadingDirection = {
                        mangaController.mangaReadingDirection =
                            if (mangaController.mangaReadingDirection == MangaReadingDirection.RTL) {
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

    if (mangaController.showMangaOptionsSheet) {
        val currPage = currPageState.value
        val currentMangaKey = MangaPageTaskKey(illust.id, currPage, mangaController.mangaTargetLanguage)
        val currentMangaState = mangaController.mangaStatesState?.value?.get(currentMangaKey)
            ?: MangaPageTranslationState.Idle
        val currentMangaTranslated = currentMangaState as? MangaPageTranslationState.Translated
        val currentMangaBatchTask = mangaController.batchTasksState?.value?.get(illust.id)
        val hasBakeableMangaBlocksForCurrent = remember(currentMangaTranslated?.payload?.blocks) {
            currentMangaTranslated?.payload?.blocks?.any {
                it.rect?.isValid == true && it.translatedText.isNotBlank()
            } == true
        }
        val mangaSettings = mangaController.mangaSettings
        ModalBottomSheet(
            onDismissRequest = { mangaController.showMangaOptionsSheet = false },
            sheetState = rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            ),
        ) {
            MangaTranslationOptionsContent(
                viewMode = mangaController.mangaViewMode,
                overlayAvailable = currentMangaTranslated?.payload?.displayHint == MangaDisplayHint.OVERLAY,
                readingDirection = mangaController.mangaReadingDirection,
                settings = mangaSettings,
                estimatedPrefetchRequests = mangaController.estimatedPrefetchRequests,
                serviceLabel = mangaController.aiConfig.mangaServiceLabel,
                hasTranslation = currentMangaTranslated != null,
                canTranslatePage = currentMangaState !is MangaPageTranslationState.Translating,
                onSelectViewMode = { selected ->
                    mangaController.mangaViewMode = selected
                    if (selected == MangaViewMode.LIST && currentMangaTranslated != null) {
                        mangaController.showMangaOptionsSheet = false
                        mangaController.mangaListPageIndex = currPage
                    }
                },
                onSelectReadingDirection = { direction ->
                    mangaController.mangaReadingDirection = direction
                },
                onTogglePrefetch = { enabled ->
                    SettingRepository.setMangaTranslationSettings(
                        mangaSettings.copy(prefetchEnabled = enabled),
                    )
                    if (!enabled) {
                        mangaController.cancelPrefetchTasks()
                    }
                },
                onChangePrefetchCount = { count ->
                    SettingRepository.setMangaTranslationSettings(
                        mangaSettings.copy(prefetchPageCount = count),
                    )
                },
                onTranslatePage = {
                    mangaController.showMangaOptionsSheet = false
                    mangaController.triggerTranslatePage(currPage, forceRefresh = currentMangaTranslated != null)
                },
                modifier = Modifier.align(Alignment.CenterHorizontally),
                showPrefetchControls = illust.pageCount > 1,
                onOpenAiSettings = {
                    mangaController.showMangaOptionsSheet = false
                    onOpenAiSettings()
                },
                isLocalOcrAvailable = mangaController.isLocalOcrAvailable,
                onSelectPreferredMode = { mode ->
                    SettingRepository.setMangaTranslationSettings(
                        mangaSettings.copy(preferredMode = mode),
                    )
                    if (mode != mangaSettings.preferredMode) {
                        mangaController.cancelPrefetchTasks()
                    }
                },
                onToggleSomAnchors = { enabled ->
                    SettingRepository.setMangaTranslationSettings(
                        mangaSettings.copy(useLocalSomAnchors = enabled),
                    )
                },
                batchTask = currentMangaBatchTask,
                canTranslateAllPages = illust.pageCount > 1 && mangaController.canTranslate,
                onRequestTranslateAllPages = {
                    mangaController.showMangaOptionsSheet = false
                    mangaController.requestTranslateFullManga()
                },
                onCancelBatchTranslation = {
                    mangaController.cancelBatchTranslation()
                },
                canExportTranslatedPng = hasBakeableMangaBlocksForCurrent &&
                    mangaController.mangaImageBaker != null &&
                    !illust.originalImageUrl(currPage).isNullOrBlank(),
                isExportingPng = mangaController.isExportingMangaPng,
                onExportTranslatedPng = {
                    mangaController.showMangaOptionsSheet = false
                    mangaController.requestExportCurrentMangaPng()
                },
                previewImageQuality = mangaController.previewImageQuality,
                onToggleDetailUseOriginalImage = { enabled ->
                    SettingRepository.setMangaTranslationSettings(
                        mangaSettings.copy(detailUseOriginalImage = enabled),
                    )
                },
                onOpenBrowsingSettings = {
                    mangaController.showMangaOptionsSheet = false
                    onOpenBrowsingSettings()
                },
            )
        }
    }

    val batchEstimate = mangaController.pendingMangaBatchEstimate
    if (batchEstimate != null) {
        MangaBatchConfirmDialog(
            estimate = batchEstimate,
            serviceLabel = mangaController.aiConfig.mangaServiceLabel,
            onConfirm = {
                mangaController.confirmBatchTranslation(batchEstimate)
            },
            onDismiss = { mangaController.pendingMangaBatchEstimate = null },
        )
    }

    val mangaStatesState = mangaController.mangaStatesState
    if (mangaController.mangaCoordinator != null && mangaStatesState != null) {
        PictureMangaLongStripDialogHost(
            illustId = illust.id,
            targetLanguage = mangaController.mangaTargetLanguage,
            currPageState = currPageState,
            mangaStatesState = mangaStatesState,
            isActivePage = isActivePage,
            onConfirmListOnly = { pageIndex, key, forceRefresh ->
                mangaController.dismissLongStripConfirmation(key)
                mangaController.triggerTranslatePage(
                    pageIndex,
                    forceRefresh = forceRefresh,
                    allowLongStripListOnly = true,
                )
            },
            onDismiss = { key ->
                mangaController.dismissLongStripConfirmation(key)
            },
        )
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
