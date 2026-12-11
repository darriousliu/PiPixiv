package com.mrl.pixiv.common.repository.manga

import co.touchlab.kermit.Logger
import com.mrl.pixiv.common.ai.AiContentFilteredException
import com.mrl.pixiv.common.ai.AiOutputTruncatedException
import com.mrl.pixiv.common.ai.isReadyForAiRequest
import com.mrl.pixiv.common.data.manga.MangaPageBlocksPayload
import com.mrl.pixiv.common.data.manga.MangaReadingDirection
import com.mrl.pixiv.common.data.manga.MangaTranslationEngineTier
import com.mrl.pixiv.common.data.manga.MangaTranslationMode
import com.mrl.pixiv.common.data.setting.AiTranslationConfig
import com.mrl.pixiv.common.repository.buildNovelAiConfigFingerprint
import com.mrl.pixiv.common.repository.offline.OfflineTextTranslator
import com.mrl.pixiv.common.repository.offline.UnavailableOfflineTextTranslator
import com.mrl.pixiv.common.util.DefaultPlatformImageCodec
import com.mrl.pixiv.common.util.PlatformImageCodec
import com.mrl.pixiv.common.util.SomAnnotationBox
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.io.IOException
import org.koin.core.annotation.Single

/** 漫画单页翻译状态键（按作品 + 页码 + 目标语言隔离）。 */
data class MangaPageTaskKey(
    val illustId: Long,
    val pageIndex: Int,
    val targetLanguage: String,
)

/** 漫画翻译失败的可区分业务分类。 */
enum class MangaTranslationErrorKind {
    CONFIG_REQUIRED,
    VISION_UNSUPPORTED,
    LOCAL_OCR_UNAVAILABLE,
    OFFLINE_UNAVAILABLE,
    CONTENT_FILTERED,
    OUTPUT_TRUNCATED,
    GENERAL,
}

/** 漫画单页的实时翻译状态。 */
sealed interface MangaPageTranslationState {
    data object Idle : MangaPageTranslationState

    data object Translating : MangaPageTranslationState

    /** 超长条漫（高宽比 > 3.0），等待用户确认是否改用单次请求的列表面板模式。 */
    data class LongStripConfirmation(
        val imageWidth: Int,
        val imageHeight: Int,
        val aspectRatio: Float,
    ) : MangaPageTranslationState

    data class Translated(
        val payload: MangaPageBlocksPayload,
        val fromCache: Boolean,
        val model: String,
        val imageRevision: String,
        val mode: MangaTranslationMode = MangaTranslationMode.VLM,
        val engineTier: MangaTranslationEngineTier = MangaTranslationEngineTier.ONLINE_AI,
        /** 是否由在线模式遇拒答或断网后自动回退至 M3 全离线生成。 */
        val fellBackToOffline: Boolean = false,
    ) : MangaPageTranslationState

    data class Failed(
        val kind: MangaTranslationErrorKind,
        val message: String? = null,
    ) : MangaPageTranslationState
}

/** 翻页预译目标计算结果（用于费用透明提示）。 */
data class MangaPrefetchPlan(
    val candidatePageIndices: List<Int>,
    val uncachedPageIndices: List<Int>,
) {
    val estimatedRequestCount: Int get() = uncachedPageIndices.size
}

/**
 * 漫画单页翻译会话协调器。
 *
 * 供 `ImagePreviewScreen` 与 `PictureScreen` 共享同一份进行中任务与缓存状态：
 * - 同一页面在同一目标语言下自动去重，不重复发起 VLM 请求；
 * - 切换全屏/详情页时无缝复用已译结果与进行中状态；
 * - 支持透明费用预估的翻页预译（默认关闭，仅对未缓存页发请求）。
 */
class MangaTranslationCoordinator internal constructor(
    private val imageLoader: MangaPageImageLoader,
    private val vlmService: MangaVlmTranslationService,
    private val repository: MangaTranslationRepository,
    private val localOcrEngine: LocalMangaOcrEngine = UnavailableLocalMangaOcrEngine(),
    private val onlineTextTranslator: MangaOnlineTextTranslator? = null,
    private val offlineService: MangaOfflineTranslationService = MangaOfflineTranslationService(
        localOcrEngine = localOcrEngine,
        offlineTextTranslator = UnavailableOfflineTextTranslator,
    ),
    private val imageCodec: PlatformImageCodec = DefaultPlatformImageCodec,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    /** 当前设备是否具备可用的端侧漫画检测/OCR 能力（供界面展示 M2 / SoM 可用状态）。 */
    val isLocalOcrAvailable: Boolean
        get() = localOcrEngine.isReady()

    /** 当前设备是否具备完整的全离线漫画翻译能力（本地 OCR + 离线文本引擎均就绪）。 */
    val isOfflineMangaAvailable: Boolean
        get() = offlineService.isAvailable

    private val states = MutableStateFlow<Map<MangaPageTaskKey, MangaPageTranslationState>>(emptyMap())
    val pageStates: StateFlow<Map<MangaPageTaskKey, MangaPageTranslationState>> = states.asStateFlow()

    private val activeJobs = mutableMapOf<MangaPageTaskKey, Job>()
    private val vlmSemaphore = Semaphore(MAX_CONCURRENT_MANGA_REQUESTS)

    /** 预加载指定作品已有的有效本地漫画译文缓存到内存状态流（同时存在在线与离线缓存时优先展示在线 AI 译文）。 */
    suspend fun preloadCachedPages(
        illustId: Long,
        pageImageUrls: Map<Int, String>,
        targetLanguage: String,
        config: AiTranslationConfig,
    ) {
        if (pageImageUrls.isEmpty()) return
        val fingerprint = buildNovelAiConfigFingerprint(config)
        val cachedOnline = repository.getCachedPagesForIllust(
            illustId = illustId,
            pageImageUrls = pageImageUrls,
            targetLanguage = targetLanguage,
            engineTier = MangaTranslationEngineTier.ONLINE_AI,
            expectedConfigFingerprint = fingerprint,
        )
        val offlineFingerprint = buildOfflineFingerprint()
        val cachedOffline = repository.getCachedPagesForIllust(
            illustId = illustId,
            pageImageUrls = pageImageUrls,
            targetLanguage = targetLanguage,
            engineTier = MangaTranslationEngineTier.OFFLINE,
            expectedConfigFingerprint = offlineFingerprint,
        )
        if (cachedOnline.isEmpty() && cachedOffline.isEmpty()) return
        states.update { current ->
            val mutable = current.toMutableMap()
            // 先写入离线缓存，再由在线 AI 缓存覆盖，保证两者并存时默认优先展示 AI 译文。
            cachedOffline.forEach { (pageIndex, entry) ->
                val key = MangaPageTaskKey(illustId, pageIndex, targetLanguage)
                if (mutable[key] !is MangaPageTranslationState.Translating) {
                    mutable[key] = MangaPageTranslationState.Translated(
                        payload = entry.payload,
                        fromCache = true,
                        model = entry.model,
                        imageRevision = entry.imageRevision,
                        mode = entry.mode,
                        engineTier = entry.engineTier,
                    )
                }
            }
            cachedOnline.forEach { (pageIndex, entry) ->
                val key = MangaPageTaskKey(illustId, pageIndex, targetLanguage)
                if (mutable[key] !is MangaPageTranslationState.Translating) {
                    mutable[key] = MangaPageTranslationState.Translated(
                        payload = entry.payload,
                        fromCache = true,
                        model = entry.model,
                        imageRevision = entry.imageRevision,
                        mode = entry.mode,
                        engineTier = entry.engineTier,
                    )
                }
            }
            mutable
        }
    }

    /** 触发指定页漫画翻译（若同页正在翻译则自动复用，不重复扣费）。 */
    fun translatePage(
        illustId: Long,
        pageIndex: Int,
        imageUrl: String,
        fallbackCacheUrl: String? = null,
        targetLanguage: String,
        config: AiTranslationConfig,
        readingDirection: MangaReadingDirection,
        workContext: MangaPageWorkContext? = null,
        forceRefresh: Boolean = false,
        allowLongStripListOnly: Boolean = false,
        preferredMode: MangaTranslationMode = MangaTranslationMode.VLM,
        useLocalSomAnchors: Boolean = true,
        autoFallbackToOffline: Boolean = false,
    ) {
        val key = MangaPageTaskKey(illustId, pageIndex, targetLanguage)
        if (preferredMode == MangaTranslationMode.OFFLINE) {
            if (!isOfflineMangaAvailable) {
                setState(key, MangaPageTranslationState.Failed(MangaTranslationErrorKind.OFFLINE_UNAVAILABLE))
                return
            }
        } else if (!config.isReadyForAiRequest()) {
            setState(key, MangaPageTranslationState.Failed(MangaTranslationErrorKind.CONFIG_REQUIRED))
            return
        }
        if (preferredMode == MangaTranslationMode.OCR_ONLINE_TEXT &&
            (!localOcrEngine.isReady() || onlineTextTranslator == null)
        ) {
            setState(key, MangaPageTranslationState.Failed(MangaTranslationErrorKind.LOCAL_OCR_UNAVAILABLE))
            return
        }
        val existingJob = activeJobs[key]
        if (existingJob != null && existingJob.isActive) {
            return
        }

        setState(key, MangaPageTranslationState.Translating)
        val job = scope.launch {
            try {
                val imageRevision = extractMangaImageRevision(imageUrl)
                val fingerprint = buildNovelAiConfigFingerprint(config)

                if (preferredMode == MangaTranslationMode.OFFLINE) {
                    runAndStoreOfflineMangaPage(
                        key = key,
                        illustId = illustId,
                        pageIndex = pageIndex,
                        imageUrl = imageUrl,
                        fallbackCacheUrl = fallbackCacheUrl,
                        targetLanguage = targetLanguage,
                        config = config,
                        readingDirection = readingDirection,
                        imageRevision = imageRevision,
                        forceRefresh = forceRefresh,
                        fellBackToOffline = false,
                    )
                    return@launch
                }

                if (!forceRefresh) {
                    val cached = repository.getCachedPage(
                        illustId = illustId,
                        pageIndex = pageIndex,
                        targetLanguage = targetLanguage,
                        engineTier = MangaTranslationEngineTier.ONLINE_AI,
                        expectedImageRevision = imageRevision,
                        expectedConfigFingerprint = fingerprint,
                    )
                    if (cached != null) {
                        setState(
                            key,
                            MangaPageTranslationState.Translated(
                                payload = cached.payload,
                                fromCache = true,
                                model = cached.model,
                                imageRevision = cached.imageRevision,
                                mode = cached.mode,
                                engineTier = cached.engineTier,
                            ),
                        )
                        return@launch
                    }
                }

                var loadedImageBytes: ByteArray? = null
                val execution = try {
                    vlmSemaphore.withPermit {
                        val bytes = imageLoader.loadImageBytes(
                            illustId = illustId,
                            pageIndex = pageIndex,
                            imageUrl = imageUrl,
                            fallbackCacheUrl = fallbackCacheUrl,
                        )
                        loadedImageBytes = bytes
                        executeOnlineMangaTranslation(
                            imageBytes = bytes,
                            targetLanguage = targetLanguage,
                            config = config,
                            readingDirection = readingDirection,
                            workContext = workContext,
                            allowLongStripListOnly = allowLongStripListOnly,
                            preferredMode = preferredMode,
                            useLocalSomAnchors = useLocalSomAnchors,
                        )
                    }
                } catch (error: Throwable) {
                    if (autoFallbackToOffline && isOfflineMangaAvailable && error.shouldFallbackToOfflineManga()) {
                        Logger.w(error, tag = "MangaTranslationCoordinator") {
                            "Online manga translation refused or offline; falling back to M3 offline for illust=$illustId page=$pageIndex"
                        }
                        runAndStoreOfflineMangaPage(
                            key = key,
                            illustId = illustId,
                            pageIndex = pageIndex,
                            imageUrl = imageUrl,
                            fallbackCacheUrl = fallbackCacheUrl,
                            targetLanguage = targetLanguage,
                            config = config,
                            readingDirection = readingDirection,
                            imageRevision = imageRevision,
                            forceRefresh = forceRefresh,
                            fellBackToOffline = true,
                            preloadedImageBytes = loadedImageBytes,
                        )
                        return@launch
                    }
                    throw error
                }

                val saved = repository.savePage(
                    illustId = illustId,
                    pageIndex = pageIndex,
                    targetLanguage = targetLanguage,
                    engineTier = MangaTranslationEngineTier.ONLINE_AI,
                    mode = execution.mode,
                    provider = config.provider,
                    model = config.model.trim(),
                    configFingerprint = fingerprint,
                    imageRevision = imageRevision,
                    sourceImageWidth = execution.sourceImageWidth,
                    sourceImageHeight = execution.sourceImageHeight,
                    payload = execution.payload,
                )
                setState(
                    key,
                    MangaPageTranslationState.Translated(
                        payload = saved.payload,
                        fromCache = false,
                        model = saved.model,
                        imageRevision = saved.imageRevision,
                        mode = saved.mode,
                        engineTier = saved.engineTier,
                    ),
                )
            } catch (cancelled: CancellationException) {
                setState(key, MangaPageTranslationState.Idle)
                throw cancelled
            } catch (longStrip: MangaLongStripDetectedException) {
                setState(
                    key,
                    MangaPageTranslationState.LongStripConfirmation(
                        imageWidth = longStrip.imageWidth,
                        imageHeight = longStrip.imageHeight,
                        aspectRatio = longStrip.aspectRatio,
                    ),
                )
            } catch (error: Throwable) {
                Logger.w(error, tag = "MangaTranslationCoordinator") {
                    "Failed to translate manga page illust=$illustId page=$pageIndex"
                }
                setState(key, error.toMangaFailureState())
            } finally {
                if (activeJobs[key] === coroutineContext[Job]) {
                    activeJobs.remove(key)
                }
            }
        }
        activeJobs[key] = job
    }

    private suspend fun runAndStoreOfflineMangaPage(
        key: MangaPageTaskKey,
        illustId: Long,
        pageIndex: Int,
        imageUrl: String,
        fallbackCacheUrl: String?,
        targetLanguage: String,
        config: AiTranslationConfig,
        readingDirection: MangaReadingDirection,
        imageRevision: String,
        forceRefresh: Boolean,
        fellBackToOffline: Boolean,
        preloadedImageBytes: ByteArray? = null,
    ) {
        val offlineFingerprint = buildOfflineFingerprint()
        if (!forceRefresh) {
            val cached = repository.getCachedPage(
                illustId = illustId,
                pageIndex = pageIndex,
                targetLanguage = targetLanguage,
                engineTier = MangaTranslationEngineTier.OFFLINE,
                expectedImageRevision = imageRevision,
                expectedConfigFingerprint = offlineFingerprint,
            )
            if (cached != null) {
                setState(
                    key,
                    MangaPageTranslationState.Translated(
                        payload = cached.payload,
                        fromCache = true,
                        model = cached.model,
                        imageRevision = cached.imageRevision,
                        mode = MangaTranslationMode.OFFLINE,
                        engineTier = MangaTranslationEngineTier.OFFLINE,
                        fellBackToOffline = fellBackToOffline,
                    ),
                )
                return
            }
        }

        val bytes = preloadedImageBytes ?: imageLoader.loadImageBytes(
            illustId = illustId,
            pageIndex = pageIndex,
            imageUrl = imageUrl,
            fallbackCacheUrl = fallbackCacheUrl,
        )
        val offlineOut = offlineService.translatePage(
            imageBytes = bytes,
            targetLanguageTag = targetLanguage,
            readingDirection = readingDirection,
        )
        val saved = repository.savePage(
            illustId = illustId,
            pageIndex = pageIndex,
            targetLanguage = targetLanguage,
            engineTier = MangaTranslationEngineTier.OFFLINE,
            mode = MangaTranslationMode.OFFLINE,
            provider = config.provider,
            model = "${offlineOut.ocrEngineId}+${offlineOut.textIdentity.engineId}",
            configFingerprint = offlineFingerprint,
            imageRevision = imageRevision,
            sourceImageWidth = offlineOut.sourceImageWidth,
            sourceImageHeight = offlineOut.sourceImageHeight,
            payload = offlineOut.payload,
        )
        setState(
            key,
            MangaPageTranslationState.Translated(
                payload = saved.payload,
                fromCache = false,
                model = saved.model,
                imageRevision = saved.imageRevision,
                mode = MangaTranslationMode.OFFLINE,
                engineTier = MangaTranslationEngineTier.OFFLINE,
                fellBackToOffline = fellBackToOffline,
            ),
        )
    }

    private fun buildOfflineFingerprint(): String =
        "offline:${localOcrEngine.capabilities.engineId}:${offlineService.identity.engineId}:${offlineService.identity.modelId}"

    private fun Throwable.shouldFallbackToOfflineManga(): Boolean {
        var current: Throwable? = this
        val visited = mutableSetOf<Throwable>()
        while (current != null && visited.add(current)) {
            if (current is AiContentFilteredException || current is IOException) return true
            current = current.cause
        }
        return false
    }

    private data class OnlineExecutionResult(
        val payload: MangaPageBlocksPayload,
        val sourceImageWidth: Int,
        val sourceImageHeight: Int,
        val mode: MangaTranslationMode,
    )

    private suspend fun executeOnlineMangaTranslation(
        imageBytes: ByteArray,
        targetLanguage: String,
        config: AiTranslationConfig,
        readingDirection: MangaReadingDirection,
        workContext: MangaPageWorkContext?,
        allowLongStripListOnly: Boolean,
        preferredMode: MangaTranslationMode,
        useLocalSomAnchors: Boolean,
    ): OnlineExecutionResult {
        if (preferredMode == MangaTranslationMode.OCR_ONLINE_TEXT) {
            return runModeM2OcrOnlineText(
                imageBytes = imageBytes,
                targetLanguage = targetLanguage,
                config = config,
                readingDirection = readingDirection,
                workContext = workContext,
            )
        }

        // M1 在线 VLM：若本地检测器就绪，优先为常规页准备 Set-of-Mark（SoM）编号锚框；
        // 若遇超长条图或纯文本模型不支持视觉输入，且本地 OCR 就绪，则自动切入 M2（零 VLM 切片倍增费）。
        val dimensions = imageCodec.readDimensions(imageBytes)
        val isLongStrip = dimensions != null &&
            dimensions.heightToWidthRatio > MangaVlmTranslationService.LONG_STRIP_ASPECT_THRESHOLD
        if (isLongStrip && !allowLongStripListOnly && localOcrEngine.isReady() && onlineTextTranslator != null) {
            return runModeM2OcrOnlineText(
                imageBytes = imageBytes,
                targetLanguage = targetLanguage,
                config = config,
                readingDirection = readingDirection,
                workContext = workContext,
            )
        }

        val somAnchors = if (!isLongStrip && useLocalSomAnchors && localOcrEngine.isReady()) {
            runCatching {
                val (detected, _) = MangaLongStripSlicer.detectAndRecognizePage(
                    imageBytes = imageBytes,
                    imageCodec = imageCodec,
                    ocrEngine = localOcrEngine,
                    readingDirection = readingDirection,
                    requireNonEmptyText = false,
                )
                detected.take(MAX_SOM_ANCHOR_BOXES).mapIndexed { index, block ->
                    SomAnnotationBox(
                        id = index + 1,
                        left = block.rect.left,
                        top = block.rect.top,
                        right = block.rect.right,
                        bottom = block.rect.bottom,
                    )
                }
            }.getOrElse { emptyList() }
        } else {
            emptyList()
        }

        return try {
            val vlmOut = vlmService.translatePage(
                imageBytes = imageBytes,
                targetLanguageTag = targetLanguage,
                config = config,
                readingDirection = readingDirection,
                workContext = workContext,
                allowLongStripListOnly = allowLongStripListOnly,
                anchorBoxes = somAnchors,
            )
            OnlineExecutionResult(
                payload = vlmOut.payload,
                sourceImageWidth = vlmOut.sourceImageWidth,
                sourceImageHeight = vlmOut.sourceImageHeight,
                mode = MangaTranslationMode.VLM,
            )
        } catch (unsupported: MangaVisionUnsupportedException) {
            if (localOcrEngine.isReady() && onlineTextTranslator != null) {
                runModeM2OcrOnlineText(
                    imageBytes = imageBytes,
                    targetLanguage = targetLanguage,
                    config = config,
                    readingDirection = readingDirection,
                    workContext = workContext,
                )
            } else {
                throw unsupported
            }
        }
    }

    private suspend fun runModeM2OcrOnlineText(
        imageBytes: ByteArray,
        targetLanguage: String,
        config: AiTranslationConfig,
        readingDirection: MangaReadingDirection,
        workContext: MangaPageWorkContext?,
    ): OnlineExecutionResult {
        val textTranslator = checkNotNull(onlineTextTranslator) {
            "MangaOnlineTextTranslator is not configured."
        }
        val (detectedBlocks, isLongStrip) = MangaLongStripSlicer.detectAndRecognizePage(
            imageBytes = imageBytes,
            imageCodec = imageCodec,
            ocrEngine = localOcrEngine,
            readingDirection = readingDirection,
            requireNonEmptyText = true,
        )
        val output = textTranslator.translateDetectedBlocks(
            imageBytes = imageBytes,
            detectedBlocks = detectedBlocks,
            isLongStrip = isLongStrip,
            targetLanguageTag = targetLanguage,
            config = config,
            readingDirection = readingDirection,
            workContext = workContext,
        )
        return OnlineExecutionResult(
            payload = output.payload,
            sourceImageWidth = output.sourceImageWidth,
            sourceImageHeight = output.sourceImageHeight,
            mode = MangaTranslationMode.OCR_ONLINE_TEXT,
        )
    }

    /** 计算从当前页向后预译 [prefetchCount] 页时，扣除已缓存页后的实际预计请求数。 */
    suspend fun estimatePrefetchPlan(
        illustId: Long,
        pageImageUrls: Map<Int, String>,
        currentPageIndex: Int,
        prefetchCount: Int,
        targetLanguage: String,
        config: AiTranslationConfig,
    ): MangaPrefetchPlan {
        val count = prefetchCount.coerceIn(0, 5)
        if (count == 0 || pageImageUrls.isEmpty()) {
            return MangaPrefetchPlan(emptyList(), emptyList())
        }
        val candidates = (1..count)
            .map { currentPageIndex + it }
            .filter { it in pageImageUrls }
        if (candidates.isEmpty()) {
            return MangaPrefetchPlan(emptyList(), emptyList())
        }
        val fingerprint = buildNovelAiConfigFingerprint(config)
        val cached = repository.getCachedPagesForIllust(
            illustId = illustId,
            pageImageUrls = pageImageUrls,
            targetLanguage = targetLanguage,
            engineTier = MangaTranslationEngineTier.ONLINE_AI,
            expectedConfigFingerprint = fingerprint,
        )
        val uncached = candidates.filter { idx ->
            val key = MangaPageTaskKey(illustId, idx, targetLanguage)
            idx !in cached && states.value[key] !is MangaPageTranslationState.Translated
        }
        return MangaPrefetchPlan(
            candidatePageIndices = candidates,
            uncachedPageIndices = uncached,
        )
    }

    /** 按用户开启的翻页预译设置，静默预译当前页之后的未缓存页。 */
    fun prefetchNextPages(
        illustId: Long,
        pageImageUrls: Map<Int, String>,
        fallbackCacheUrls: Map<Int, String> = emptyMap(),
        currentPageIndex: Int,
        prefetchCount: Int,
        targetLanguage: String,
        config: AiTranslationConfig,
        readingDirection: MangaReadingDirection,
        workContext: MangaPageWorkContext? = null,
        preferredMode: MangaTranslationMode = MangaTranslationMode.VLM,
        useLocalSomAnchors: Boolean = true,
        autoFallbackToOffline: Boolean = false,
    ) {
        if (preferredMode == MangaTranslationMode.OFFLINE) {
            if (!isOfflineMangaAvailable) return
        } else if (!config.isReadyForAiRequest()) {
            return
        }
        if (prefetchCount <= 0) return
        scope.launch {
            val plan = estimatePrefetchPlan(
                illustId = illustId,
                pageImageUrls = pageImageUrls,
                currentPageIndex = currentPageIndex,
                prefetchCount = prefetchCount,
                targetLanguage = targetLanguage,
                config = config,
            )
            plan.uncachedPageIndices.forEach { pageIndex ->
                val key = MangaPageTaskKey(illustId, pageIndex, targetLanguage)
                val state = states.value[key]
                if (state is MangaPageTranslationState.Idle || state == null) {
                    val url = pageImageUrls[pageIndex] ?: return@forEach
                    translatePage(
                        illustId = illustId,
                        pageIndex = pageIndex,
                        imageUrl = url,
                        fallbackCacheUrl = fallbackCacheUrls[pageIndex],
                        targetLanguage = targetLanguage,
                        config = config,
                        readingDirection = readingDirection,
                        workContext = workContext,
                        forceRefresh = false,
                        allowLongStripListOnly = false,
                        preferredMode = preferredMode,
                        useLocalSomAnchors = useLocalSomAnchors,
                        autoFallbackToOffline = autoFallbackToOffline,
                    )
                }
            }
        }
    }

    /** 清理内存中全部非运行态缓存条目（例如用户手动清空全部漫画缓存后调用）。 */
    fun clearMemoryStates() {
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        states.value = emptyMap()
    }

    private fun setState(key: MangaPageTaskKey, state: MangaPageTranslationState) {
        states.update { current -> current + (key to state) }
    }

    private fun Throwable.toMangaFailureState(): MangaPageTranslationState.Failed {
        var current: Throwable? = this
        val visited = mutableSetOf<Throwable>()
        while (current != null && visited.add(current)) {
            when (current) {
                is MangaVisionUnsupportedException -> return MangaPageTranslationState.Failed(
                    kind = MangaTranslationErrorKind.VISION_UNSUPPORTED,
                    message = current.message,
                )

                is AiContentFilteredException -> return MangaPageTranslationState.Failed(
                    kind = MangaTranslationErrorKind.CONTENT_FILTERED,
                    message = current.message,
                )

                is AiOutputTruncatedException -> return MangaPageTranslationState.Failed(
                    kind = MangaTranslationErrorKind.OUTPUT_TRUNCATED,
                    message = current.message,
                )
            }
            current = current.cause
        }
        return MangaPageTranslationState.Failed(
            kind = MangaTranslationErrorKind.GENERAL,
            message = message,
        )
    }

    companion object {
        private const val MAX_CONCURRENT_MANGA_REQUESTS = 2
        private const val MAX_SOM_ANCHOR_BOXES = 24
    }
}

@Single
fun provideMangaTranslationCoordinator(
    imageLoader: MangaPageImageLoader,
    vlmService: MangaVlmTranslationService,
    repository: MangaTranslationRepository,
    localOcrEngine: LocalMangaOcrEngine,
    onlineTextTranslator: MangaOnlineTextTranslator,
    offlineService: MangaOfflineTranslationService,
): MangaTranslationCoordinator = MangaTranslationCoordinator(
    imageLoader = imageLoader,
    vlmService = vlmService,
    repository = repository,
    localOcrEngine = localOcrEngine,
    onlineTextTranslator = onlineTextTranslator,
    offlineService = offlineService,
)
