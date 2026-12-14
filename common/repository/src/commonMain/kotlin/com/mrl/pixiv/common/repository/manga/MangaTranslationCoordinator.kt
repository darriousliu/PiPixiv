package com.mrl.pixiv.common.repository.manga

import co.touchlab.kermit.Logger
import com.mrl.pixiv.common.ai.AiContentFilteredException
import com.mrl.pixiv.common.ai.AiOutputTruncatedException
import com.mrl.pixiv.common.ai.isReadyForAiRequest
import com.mrl.pixiv.common.data.manga.MangaDisplayHint
import com.mrl.pixiv.common.data.manga.MangaPageBlocksPayload
import com.mrl.pixiv.common.data.manga.MangaReadingDirection
import com.mrl.pixiv.common.data.manga.MangaTranslationMode
import com.mrl.pixiv.common.data.manga.MangaTranslationSettings
import com.mrl.pixiv.common.data.setting.AiTranslationConfig
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.buildNovelAiConfigFingerprint
import com.mrl.pixiv.common.util.DefaultPlatformImageCodec
import com.mrl.pixiv.common.util.PlatformImageCodec
import com.mrl.pixiv.common.util.SomAnnotationBox
import io.ktor.http.Url
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import org.koin.core.annotation.Single

/** 确认发送范围时只展示服务主机，不展示可能含凭据的路径及参数。 */
val AiTranslationConfig.mangaServiceLabel: String
    get() = runCatching { Url(endpoint.trim()).host }.getOrNull().orEmpty().ifBlank { provider.name }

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
        val forceRefresh: Boolean = false,
        val configFingerprint: String = "",
        val imageRevision: String = "",
        val previousTranslated: Translated? = null,
    ) : MangaPageTranslationState

    data class Translated(
        val payload: MangaPageBlocksPayload,
        val fromCache: Boolean,
        val model: String,
        val imageRevision: String,
        val mode: MangaTranslationMode,
        val configFingerprint: String,
    ) : MangaPageTranslationState

    data class Failed(
        val kind: MangaTranslationErrorKind,
        val message: String? = null,
        val configFingerprint: String = "",
        val imageRevision: String = "",
    ) : MangaPageTranslationState
}

/** 翻页预译目标计算结果（用于费用透明提示）。 */
data class MangaPrefetchPlan(
    val candidatePageIndices: List<Int>,
    val uncachedPageIndices: List<Int>,
) {
    val estimatedRequestCount: Int get() = uncachedPageIndices.size
}

/** 整部漫画批量翻译的预估结果（用于启动前二次确认与费用透明提示）。 */
data class MangaBatchEstimate(
    val totalPages: Int,
    val cachedPages: Int,
    val uncachedPageIndices: List<Int>,
    val mode: MangaTranslationMode,
) {
    val estimatedApiRequests: Int get() = uncachedPageIndices.size
}

/** 整部漫画批量翻译的实时任务状态。 */
data class MangaBatchTaskState(
    val illustId: Long,
    val title: String,
    val targetLanguage: String,
    val mode: MangaTranslationMode,
    val completedPages: Int,
    val totalPages: Int,
    val failedPages: Int,
    val isRunning: Boolean,
    val pausedByBackgroundLimit: Boolean = false,
)

/** 整部漫画批量翻译结束通知事件（供页面展示一次性完成/部分失败轻提示）。 */
data class MangaBatchCompletionEvent(
    val illustId: Long,
    val totalPages: Int,
    val succeededPages: Int,
    val failedPages: Int,
)

/** 漫画单页在线翻译完成的一次性通知事件（供页面提示无文字或展开列表面板，避免翻页或返回时重放）。 */
data class MangaPageCompletionEvent(
    val illustId: Long,
    val pageIndex: Int,
    val targetLanguage: String,
    val isEmpty: Boolean,
    val displayHint: MangaDisplayHint,
    val isFromBatch: Boolean = false,
)

/** 漫画单页翻译失败的一次性通知事件（供页面展示轻提示，避免离开页面再返回时重放旧错误）。 */
data class MangaPageFailureEvent(
    val illustId: Long,
    val pageIndex: Int,
    val targetLanguage: String,
    val kind: MangaTranslationErrorKind,
    val message: String? = null,
    val isFromBatch: Boolean = false,
)

/** 用于后台配额暂停后恢复整部漫画批量翻译的请求快照。 */
private data class MangaBatchRequestSpec(
    val illustId: Long,
    val title: String,
    val pageImageUrls: Map<Int, String>,
    val fallbackCacheUrls: Map<Int, String>,
    val targetLanguage: String,
    val config: AiTranslationConfig,
    val readingDirection: MangaReadingDirection,
    val workContext: MangaPageWorkContext?,
    val preferredMode: MangaTranslationMode,
    val useLocalSomAnchors: Boolean,
)

/**
 * 漫画单页翻译会话协调器。
 *
 * 供 `ImagePreviewScreen` 与 `PictureScreen` 共享同一份进行中任务与缓存状态：
 * - 同一页面在同一目标语言下自动去重，不重复发起翻译请求；
 * - 切换全屏/详情页时无缝复用已译结果与进行中状态；
 * - 支持透明费用预估的翻页预译（默认关闭，仅对未缓存页发请求）。
 */
class MangaTranslationCoordinator internal constructor(
    private val imageLoader: MangaPageImageLoader,
    private val vlmService: MangaVlmTranslationService,
    private val repository: MangaTranslationRepository,
    private val localOcrEngine: LocalMangaOcrEngine = UnavailableLocalMangaOcrEngine,
    private val onlineTextTranslator: MangaOnlineTextTranslator? = null,
    private val imageCodec: PlatformImageCodec = DefaultPlatformImageCodec,
    private val settingsProvider: (() -> MangaTranslationSettings)? = null,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private class ActivePageTask(
        val deferred: Deferred<Boolean>,
        val preferredMode: MangaTranslationMode,
        var isPrefetchOnly: Boolean,
    )

    /** 当前设备是否具备可用的端侧漫画检测/OCR 能力（供界面展示 M2 / SoM 可用状态）。 */
    val localOcrAvailability = localOcrEngine.availability
    val isLocalOcrAvailable: Boolean
        get() = localOcrEngine.isReady() && onlineTextTranslator != null

    private val states = MutableStateFlow<Map<MangaPageTaskKey, MangaPageTranslationState>>(emptyMap())
    val pageStates: StateFlow<Map<MangaPageTaskKey, MangaPageTranslationState>> = states.asStateFlow()

    private val _batchTasks = MutableStateFlow<Map<Long, MangaBatchTaskState>>(emptyMap())
    val batchTasks: StateFlow<Map<Long, MangaBatchTaskState>> = _batchTasks.asStateFlow()

    private val _hasActiveWork = MutableStateFlow(false)
    /** 当前是否存在进行中的漫画单页翻译、预译或整部批量任务。 */
    val hasActiveWork: StateFlow<Boolean> = _hasActiveWork.asStateFlow()

    private val _batchEvents = MutableSharedFlow<MangaBatchCompletionEvent>(
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val batchEvents: SharedFlow<MangaBatchCompletionEvent> = _batchEvents.asSharedFlow()

    private val _completionEvents = MutableSharedFlow<MangaPageCompletionEvent>(
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val completionEvents: SharedFlow<MangaPageCompletionEvent> = _completionEvents.asSharedFlow()

    private val _failureEvents = MutableSharedFlow<MangaPageFailureEvent>(
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val failureEvents: SharedFlow<MangaPageFailureEvent> = _failureEvents.asSharedFlow()

    private val _userInitiated = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    /** 仅在用户主动发起或恢复整部批量翻译时发出，供 iOS 前台申请继续处理任务。 */
    val userInitiated: SharedFlow<Unit> = _userInitiated.asSharedFlow()

    private val taskLock = SynchronizedObject()
    private val deleteMutex = Mutex()
    private val activeJobs = mutableMapOf<MangaPageTaskKey, ActivePageTask>()
    private val activePrefetchJobs = mutableSetOf<Job>()
    private val activeBatchJobs = mutableMapOf<Long, Job>()
    private val activeBatchSpecs = mutableMapOf<Long, MangaBatchRequestSpec>()
    private val pausedBatches = mutableMapOf<Long, MangaBatchRequestSpec>()
    private val pausingBatchIds = mutableSetOf<Long>()
    private var clearGeneration: Long = 0L
    private val requestSemaphore = Semaphore(MAX_CONCURRENT_MANGA_REQUESTS)

    /** 预加载指定作品已有的有效本地漫画译文缓存到内存状态流，并清理因配置或图片变化已失效的旧状态。 */
    suspend fun preloadCachedPages(
        illustId: Long,
        pageImageUrls: Map<Int, String>,
        targetLanguage: String,
        config: AiTranslationConfig,
    ) {
        if (pageImageUrls.isEmpty()) return
        val fingerprint = buildNovelAiConfigFingerprint(config)
        val revisions = pageImageUrls.mapValues { (_, url) -> extractMangaImageRevision(url) }
        // 先立即清理已失效的失败与长条确认状态，避免等待数据库查询期间界面仍停留在旧状态。
        states.update { current ->
            var mutable: MutableMap<MangaPageTaskKey, MangaPageTranslationState>? = null
            revisions.forEach { (pageIndex, revision) ->
                val key = MangaPageTaskKey(illustId, pageIndex, targetLanguage)
                val stale = when (val state = current[key]) {
                    is MangaPageTranslationState.Failed ->
                        isStaleFailure(state, revision, fingerprint, config)

                    is MangaPageTranslationState.LongStripConfirmation ->
                        isStaleLongStripConfirmation(state, revision, fingerprint)

                    else -> false
                }
                if (stale) {
                    (mutable ?: current.toMutableMap().also { mutable = it }).remove(key)
                }
            }
            mutable ?: current
        }
        val cachedPages = repository.getCachedPagesForIllust(
            illustId = illustId,
            pageImageUrls = pageImageUrls,
            targetLanguage = targetLanguage,
            expectedConfigFingerprint = fingerprint,
        )
        states.update { current ->
            val mutable = current.toMutableMap()
            // 数据库已按图片修订与配置校验，内存中也不能继续保留换图前或旧配置遗留的译文、失败与待确认状态。
            revisions.forEach { (pageIndex, revision) ->
                val key = MangaPageTaskKey(illustId, pageIndex, targetLanguage)
                when (val state = current[key]) {
                    is MangaPageTranslationState.Translated -> {
                        if (state.imageRevision != revision || state.configFingerprint != fingerprint) {
                            mutable.remove(key)
                        }
                    }

                    is MangaPageTranslationState.Failed -> {
                        if (isStaleFailure(state, revision, fingerprint, config)) {
                            mutable.remove(key)
                        }
                    }

                    is MangaPageTranslationState.LongStripConfirmation -> {
                        if (isStaleLongStripConfirmation(state, revision, fingerprint)) {
                            mutable.remove(key)
                        }
                    }

                    else -> Unit
                }
            }
            cachedPages.forEach { (pageIndex, entry) ->
                val key = MangaPageTaskKey(illustId, pageIndex, targetLanguage)
                val existing = mutable[key]
                if (existing !is MangaPageTranslationState.Translating &&
                    existing !is MangaPageTranslationState.LongStripConfirmation
                ) {
                    mutable[key] = entry.toPageState(fromCache = true)
                }
            }
            mutable
        }
    }

    /** 清理用户已取消或已处理的超长条漫待确认状态，避免切页、进全屏或返回页面时重复弹窗。 */
    fun dismissLongStripConfirmation(key: MangaPageTaskKey) {
        states.update { current ->
            val confirmation = current[key] as? MangaPageTranslationState.LongStripConfirmation
                ?: return@update current
            val restored = confirmation.previousTranslated
            if (restored != null) {
                current + (key to restored)
            } else {
                current - key
            }
        }
    }

    private fun isStaleLongStripConfirmation(
        confirmation: MangaPageTranslationState.LongStripConfirmation,
        imageRevision: String,
        configFingerprint: String,
    ): Boolean = (confirmation.imageRevision.isNotEmpty() && confirmation.imageRevision != imageRevision) ||
        (confirmation.configFingerprint.isNotEmpty() && confirmation.configFingerprint != configFingerprint)

    private fun isStaleFailure(
        failed: MangaPageTranslationState.Failed,
        imageRevision: String,
        configFingerprint: String,
        config: AiTranslationConfig,
    ): Boolean = (failed.imageRevision.isNotEmpty() && failed.imageRevision != imageRevision) ||
        (failed.configFingerprint.isNotEmpty() && failed.configFingerprint != configFingerprint) ||
        (failed.kind == MangaTranslationErrorKind.CONFIG_REQUIRED && config.isReadyForAiRequest()) ||
        (failed.kind == MangaTranslationErrorKind.LOCAL_OCR_UNAVAILABLE && isLocalOcrAvailable)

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
        preferredMode: MangaTranslationMode,
        useLocalSomAnchors: Boolean = true,
    ) {
        val key = MangaPageTaskKey(illustId, pageIndex, targetLanguage)
        scope.pageTask(
            key = key,
            preferredMode = preferredMode,
            isPrefetch = false,
        ) { task, startClearGeneration ->
            translatePageInternal(
                key = key,
                task = task,
                startClearGeneration = startClearGeneration,
                illustId = illustId,
                pageIndex = pageIndex,
                imageUrl = imageUrl,
                fallbackCacheUrl = fallbackCacheUrl,
                targetLanguage = targetLanguage,
                config = config,
                readingDirection = readingDirection,
                workContext = workContext,
                forceRefresh = forceRefresh,
                allowLongStripListOnly = allowLongStripListOnly,
                preferredMode = preferredMode,
                useLocalSomAnchors = useLocalSomAnchors,
            )
        }
    }

    /** 同一页由首个调用者持有任务，批量翻译和预译等待同一份结果。 */
    private fun CoroutineScope.pageTask(
        key: MangaPageTaskKey,
        preferredMode: MangaTranslationMode,
        isPrefetch: Boolean = false,
        expectedClearGeneration: Long? = null,
        translate: suspend (ActivePageTask, Long) -> Boolean,
    ): Deferred<Boolean>? {
        var replacedPrefetch: Deferred<Boolean>? = null
        val task = synchronized(taskLock) {
            if (expectedClearGeneration != null && clearGeneration != expectedClearGeneration) {
                return null
            }
            val existing = activeJobs[key]?.takeUnless { it.deferred.isCompleted }
            if (existing != null) {
                if (!isPrefetch) {
                    if (existing.isPrefetchOnly && existing.preferredMode != preferredMode) {
                        // 用户切换模式后主动翻译该页时，取消旧模式的自动预译任务。
                        replacedPrefetch = existing.deferred
                    } else {
                        // 手动或整部翻译复用进行中的预译任务时将其晋升为非预译，避免关闭预译时误取消。
                        existing.isPrefetchOnly = false
                        return existing.deferred
                    }
                } else {
                    return existing.deferred
                }
            }
            val startClearGeneration = clearGeneration
            lateinit var holder: ActivePageTask
            val deferred = async(start = CoroutineStart.LAZY) {
                translate(holder, startClearGeneration)
            }
            holder = ActivePageTask(
                deferred = deferred,
                preferredMode = preferredMode,
                isPrefetchOnly = isPrefetch,
            )
            activeJobs[key] = holder
            refreshActiveWorkLocked()
            holder
        }
        replacedPrefetch?.cancel()
        task.deferred.invokeOnCompletion {
            synchronized(taskLock) {
                if (activeJobs[key] === task) {
                    activeJobs.remove(key)
                    refreshActiveWorkLocked()
                }
            }
        }
        task.deferred.start()
        return task.deferred
    }

    private fun refreshActiveWorkLocked() {
        _hasActiveWork.value = activeJobs.isNotEmpty() ||
            activePrefetchJobs.isNotEmpty() ||
            activeBatchJobs.isNotEmpty()
    }

    private fun isPrefetchModeAuthorized(preferredMode: MangaTranslationMode): Boolean {
        val settings = settingsProvider?.invoke() ?: return true
        return settings.prefetchEnabled && settings.preferredMode == preferredMode
    }

    private fun ensurePrefetchAuthorized(task: ActivePageTask) {
        val stillPrefetchOnly = synchronized(taskLock) { task.isPrefetchOnly }
        if (stillPrefetchOnly && !isPrefetchModeAuthorized(task.preferredMode)) {
            throw CancellationException("Auto-prefetch cancelled because translation preference changed.")
        }
    }

    private fun MangaPageTranslationCache.toPageState(fromCache: Boolean) =
        MangaPageTranslationState.Translated(
            payload = payload,
            fromCache = fromCache,
            model = model,
            imageRevision = imageRevision,
            mode = mode,
            configFingerprint = configFingerprint,
        )

    /** 供单页与批量整部翻译共用的核心单页执行逻辑，返回本页是否成功得到译文。 */
    private suspend fun translatePageInternal(
        key: MangaPageTaskKey,
        task: ActivePageTask,
        startClearGeneration: Long,
        illustId: Long,
        pageIndex: Int,
        imageUrl: String,
        fallbackCacheUrl: String?,
        targetLanguage: String,
        config: AiTranslationConfig,
        readingDirection: MangaReadingDirection,
        workContext: MangaPageWorkContext?,
        forceRefresh: Boolean,
        allowLongStripListOnly: Boolean,
        preferredMode: MangaTranslationMode,
        useLocalSomAnchors: Boolean,
        isFromBatch: Boolean = false,
    ): Boolean {
        val imageRevision = extractMangaImageRevision(imageUrl)
        val fingerprint = buildNovelAiConfigFingerprint(config)
        val previousTranslated = (states.value[key] as? MangaPageTranslationState.Translated)?.takeIf {
            it.imageRevision == imageRevision && it.configFingerprint == fingerprint
        }
        setState(key, MangaPageTranslationState.Translating)
        return try {
            ensurePrefetchAuthorized(task)

            if (!forceRefresh) {
                val cached = repository.getCachedPage(
                    illustId = illustId,
                    pageIndex = pageIndex,
                    targetLanguage = targetLanguage,
                    expectedImageRevision = imageRevision,
                    expectedConfigFingerprint = fingerprint,
                )
                if (cached != null) {
                    ensureClearGenerationUnchanged(startClearGeneration)
                    setState(key, cached.toPageState(fromCache = true))
                    return true
                }
            }

            if (!config.isReadyForAiRequest()) {
                recordFailure(
                    key = key,
                    task = task,
                    failure = MangaPageTranslationState.Failed(
                        kind = MangaTranslationErrorKind.CONFIG_REQUIRED,
                        configFingerprint = fingerprint,
                        imageRevision = imageRevision,
                    ),
                    isFromBatch = isFromBatch,
                )
                return false
            }
            if (preferredMode == MangaTranslationMode.OCR_ONLINE_TEXT && !isLocalOcrAvailable) {
                recordFailure(
                    key = key,
                    task = task,
                    failure = MangaPageTranslationState.Failed(
                        kind = MangaTranslationErrorKind.LOCAL_OCR_UNAVAILABLE,
                        configFingerprint = fingerprint,
                        imageRevision = imageRevision,
                    ),
                    isFromBatch = isFromBatch,
                )
                return false
            }

            val execution = requestSemaphore.withPermit {
                ensurePrefetchAuthorized(task)
                val bytes = imageLoader.loadImageBytes(
                    illustId = illustId,
                    pageIndex = pageIndex,
                    imageUrl = imageUrl,
                    fallbackCacheUrl = fallbackCacheUrl,
                    allowNetwork = true,
                )
                ensurePrefetchAuthorized(task)
                executeOnlineMangaTranslation(
                    imageBytes = bytes,
                    targetLanguage = targetLanguage,
                    config = config,
                    readingDirection = readingDirection,
                    workContext = workContext,
                    allowLongStripListOnly = allowLongStripListOnly,
                    preferredMode = preferredMode,
                    useLocalSomAnchors = useLocalSomAnchors,
                    beforeRemoteRequest = { ensurePrefetchAuthorized(task) },
                )
            }
            currentCoroutineContext().ensureActive()
            ensureClearGenerationUnchanged(startClearGeneration)
            val saved = repository.savePage(
                illustId = illustId,
                pageIndex = pageIndex,
                targetLanguage = targetLanguage,
                mode = execution.mode,
                provider = config.provider,
                model = config.model.trim(),
                configFingerprint = fingerprint,
                imageRevision = imageRevision,
                sourceImageWidth = execution.sourceImageWidth,
                sourceImageHeight = execution.sourceImageHeight,
                payload = execution.payload,
            )
            ensureClearGenerationUnchanged(startClearGeneration)
            setState(key, saved.toPageState(fromCache = false))
            val isPrefetchOnly = synchronized(taskLock) { task.isPrefetchOnly }
            if (!isPrefetchOnly) {
                _completionEvents.tryEmit(
                    MangaPageCompletionEvent(
                        illustId = key.illustId,
                        pageIndex = key.pageIndex,
                        targetLanguage = key.targetLanguage,
                        isEmpty = saved.payload.blocks.isEmpty(),
                        displayHint = saved.payload.displayHint,
                        isFromBatch = isFromBatch,
                    )
                )
            }
            true
        } catch (cancelled: CancellationException) {
            val shouldResetState = synchronized(taskLock) {
                val active = activeJobs[key]
                active === task || active == null
            }
            if (shouldResetState) {
                setState(key, MangaPageTranslationState.Idle)
            }
            throw cancelled
        } catch (longStrip: MangaLongStripDetectedException) {
            setState(
                key,
                MangaPageTranslationState.LongStripConfirmation(
                    imageWidth = longStrip.imageWidth,
                    imageHeight = longStrip.imageHeight,
                    aspectRatio = longStrip.aspectRatio,
                    forceRefresh = forceRefresh,
                    configFingerprint = fingerprint,
                    imageRevision = imageRevision,
                    previousTranslated = previousTranslated,
                ),
            )
            false
        } catch (error: Throwable) {
            Logger.w(error, tag = "MangaTranslationCoordinator") {
                "Failed to translate manga page illust=$illustId page=$pageIndex"
            }
            recordFailure(
                key = key,
                task = task,
                failure = error.toMangaFailureState(
                    configFingerprint = fingerprint,
                    imageRevision = imageRevision,
                ),
                isFromBatch = isFromBatch,
            )
            false
        }
    }

    private fun ensureClearGenerationUnchanged(startClearGeneration: Long) {
        if (synchronized(taskLock) { clearGeneration != startClearGeneration }) {
            throw CancellationException("Manga translation discarded by clear-all.")
        }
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
        beforeRemoteRequest: (() -> Unit)? = null,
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

        // 仅在用户选择在线识图后准备图片。长图和不支持视觉输入的接口都不自动切换模式。
        val dimensions = imageCodec.readDimensions(imageBytes)
        val isLongStrip = dimensions != null &&
            dimensions.heightToWidthRatio > MangaVlmTranslationService.LONG_STRIP_ASPECT_THRESHOLD
        val somAnchors = if (!isLongStrip && useLocalSomAnchors && localOcrEngine.isReady()) {
            runCatching {
                val detected = MangaLongStripSlicer.filterAndSortDetectedBlocks(
                    blocks = localOcrEngine.detect(imageBytes),
                    readingDirection = readingDirection,
                    requireNonEmptyText = false,
                )
                if (detected.size > MAX_SOM_ANCHOR_BOXES) {
                    // 锚框数量超过单页编号上限时回退整图 VLM 识别，避免截断导致剩余气泡静默漏译。
                    emptyList()
                } else {
                    detected.mapIndexed { index, block ->
                        SomAnnotationBox(
                            id = index + 1,
                            left = block.rect.left,
                            top = block.rect.top,
                            right = block.rect.right,
                            bottom = block.rect.bottom,
                        )
                    }
                }
            }.getOrElse { error ->
                if (error is CancellationException) throw error
                emptyList()
            }
        } else {
            emptyList()
        }

        val vlmOut = vlmService.translatePage(
            imageBytes = imageBytes,
            targetLanguageTag = targetLanguage,
            config = config,
            readingDirection = readingDirection,
            workContext = workContext,
            allowLongStripListOnly = allowLongStripListOnly,
            anchorBoxes = somAnchors,
            beforeRemoteRequest = beforeRemoteRequest,
        )
        return OnlineExecutionResult(
            payload = vlmOut.payload,
            sourceImageWidth = vlmOut.sourceImageWidth,
            sourceImageHeight = vlmOut.sourceImageHeight,
            mode = MangaTranslationMode.VLM,
        )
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
        val (detectedBlocks, isLongStrip, isSpread) = MangaLongStripSlicer.detectAndRecognizePage(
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
            isSpread = isSpread,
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
            expectedConfigFingerprint = fingerprint,
        )
        val uncached = candidates.filterNot { it in cached }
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
        preferredMode: MangaTranslationMode,
        useLocalSomAnchors: Boolean = true,
    ) {
        if (!config.isReadyForAiRequest()) return
        if (preferredMode == MangaTranslationMode.OCR_ONLINE_TEXT && !isLocalOcrAvailable) return
        if (prefetchCount <= 0) return
        if (!isPrefetchModeAuthorized(preferredMode)) return
        val job = synchronized(taskLock) {
            val startClearGeneration = clearGeneration
            scope.launch(start = CoroutineStart.LAZY) {
                if (!isPrefetchModeAuthorized(preferredMode)) return@launch
                val plan = estimatePrefetchPlan(
                    illustId = illustId,
                    pageImageUrls = pageImageUrls,
                    currentPageIndex = currentPageIndex,
                    prefetchCount = prefetchCount,
                    targetLanguage = targetLanguage,
                    config = config,
                )
                currentCoroutineContext().ensureActive()
                if (!isPrefetchModeAuthorized(preferredMode)) return@launch
                plan.uncachedPageIndices.forEach { pageIndex ->
                    currentCoroutineContext().ensureActive()
                    if (!isPrefetchModeAuthorized(preferredMode)) return@forEach
                    val key = MangaPageTaskKey(illustId, pageIndex, targetLanguage)
                    val state = states.value[key]
                    if (state is MangaPageTranslationState.Idle || state == null) {
                        val url = pageImageUrls[pageIndex] ?: return@forEach
                        scope.pageTask(
                            key = key,
                            preferredMode = preferredMode,
                            isPrefetch = true,
                            expectedClearGeneration = startClearGeneration,
                        ) { task, taskClearGeneration ->
                            translatePageInternal(
                                key = key,
                                task = task,
                                startClearGeneration = taskClearGeneration,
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
                            )
                        }
                    }
                }
            }.also { created ->
                activePrefetchJobs.add(created)
                refreshActiveWorkLocked()
            }
        }
        job.invokeOnCompletion {
            synchronized(taskLock) {
                if (activePrefetchJobs.remove(job)) {
                    refreshActiveWorkLocked()
                }
            }
        }
        job.start()
    }

    /** 取消所有尚未晋升为手动/批量任务的自动预译计划与排队页任务。 */
    fun cancelPrefetchTasks() {
        val (prefetchJobs, prefetchPageJobs) = synchronized(taskLock) {
            val plans = activePrefetchJobs.toList().also { activePrefetchJobs.clear() }
            val pages = activeJobs.entries
                .filter { (_, task) -> task.isPrefetchOnly }
                .map { (key, task) -> key to task.deferred }
            pages.forEach { (key, _) -> activeJobs.remove(key) }
            refreshActiveWorkLocked()
            plans to pages.map { it.second }
        }
        prefetchJobs.forEach { it.cancel() }
        prefetchPageJobs.forEach { it.cancel() }
    }

    /** 计算整部漫画扣除已缓存页后的实际未译页数与预计 API 请求次数（用于确认弹窗）。 */
    suspend fun estimateFullMangaPlan(
        illustId: Long,
        pageImageUrls: Map<Int, String>,
        targetLanguage: String,
        config: AiTranslationConfig,
        preferredMode: MangaTranslationMode,
    ): MangaBatchEstimate {
        if (pageImageUrls.isEmpty()) {
            return MangaBatchEstimate(
                totalPages = 0,
                cachedPages = 0,
                uncachedPageIndices = emptyList(),
                mode = preferredMode,
            )
        }
        val sortedPages = pageImageUrls.keys.sorted()
        val expectedFingerprint = buildNovelAiConfigFingerprint(config)
        val cachedMap = repository.getCachedPagesForIllust(
            illustId = illustId,
            pageImageUrls = pageImageUrls,
            targetLanguage = targetLanguage,
            expectedConfigFingerprint = expectedFingerprint,
        )
        // 译文先落盘再更新页面状态，以校验过图片修订和引擎配置的缓存为准。
        val uncached = sortedPages.filterNot { it in cachedMap }
        return MangaBatchEstimate(
            totalPages = sortedPages.size,
            cachedPages = sortedPages.size - uncached.size,
            uncachedPageIndices = uncached,
            mode = preferredMode,
        )
    }

    /**
     * 启动整部漫画批量翻译（按并发上限逐页翻译并实时落盘，接入双端后台保活进度通知）。
     *
     * 返回 false 表示配置或本地引擎前置检查未通过。
     */
    fun startFullMangaTranslation(
        illustId: Long,
        title: String,
        pageImageUrls: Map<Int, String>,
        fallbackCacheUrls: Map<Int, String> = emptyMap(),
        targetLanguage: String,
        config: AiTranslationConfig,
        readingDirection: MangaReadingDirection,
        workContext: MangaPageWorkContext? = null,
        preferredMode: MangaTranslationMode,
        useLocalSomAnchors: Boolean = true,
    ): Boolean {
        if (pageImageUrls.isEmpty()) return false
        if (!config.isReadyForAiRequest()) return false
        if (preferredMode == MangaTranslationMode.OCR_ONLINE_TEXT && !isLocalOcrAvailable) return false

        val spec = MangaBatchRequestSpec(
            illustId = illustId,
            title = title.ifBlank { "#$illustId" },
            pageImageUrls = pageImageUrls,
            fallbackCacheUrls = fallbackCacheUrls,
            targetLanguage = targetLanguage,
            config = config,
            readingDirection = readingDirection,
            workContext = workContext,
            preferredMode = preferredMode,
            useLocalSomAnchors = useLocalSomAnchors,
        )
        launchBatchFromSpec(spec, emitUserInitiated = true)
        return true
    }

    private fun launchBatchFromSpec(
        spec: MangaBatchRequestSpec,
        emitUserInitiated: Boolean,
    ) {
        val illustId = spec.illustId
        val (previousJob, startClearGeneration) = synchronized(taskLock) {
            pausedBatches.remove(illustId)
            pausingBatchIds.remove(illustId)
            activeBatchSpecs[illustId] = spec
            val prev = activeBatchJobs.remove(illustId)
            refreshActiveWorkLocked()
            prev to clearGeneration
        }
        previousJob?.cancel()
        if (emitUserInitiated) {
            _userInitiated.tryEmit(Unit)
        }

        val totalPages = spec.pageImageUrls.size
        _batchTasks.update { current ->
            current + (
                illustId to MangaBatchTaskState(
                    illustId = illustId,
                    title = spec.title,
                    targetLanguage = spec.targetLanguage,
                    mode = spec.preferredMode,
                    completedPages = 0,
                    totalPages = totalPages,
                    failedPages = 0,
                    isRunning = true,
                    pausedByBackgroundLimit = false,
                )
            )
        }

        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                // 先加载已有缓存并估算剩余页数，避免重复消耗 API。
                val estimate = estimateFullMangaPlan(
                    illustId = illustId,
                    pageImageUrls = spec.pageImageUrls,
                    targetLanguage = spec.targetLanguage,
                    config = spec.config,
                    preferredMode = spec.preferredMode,
                )
                ensureClearGenerationUnchanged(startClearGeneration)
                preloadCachedPages(
                    illustId = illustId,
                    pageImageUrls = spec.pageImageUrls,
                    targetLanguage = spec.targetLanguage,
                    config = spec.config,
                )
                _batchTasks.update { current ->
                    val existing = current[illustId] ?: return@update current
                    current + (
                        illustId to existing.copy(
                            completedPages = estimate.cachedPages,
                            totalPages = estimate.totalPages,
                        )
                    )
                }

                // 批量模式下并发度受 requestSemaphore 约束（最多 2 页同时请求），并按页码顺序调度。
                val pageSemaphore = Semaphore(MAX_CONCURRENT_MANGA_REQUESTS)
                coroutineScope {
                    estimate.uncachedPageIndices.map { pageIndex ->
                        async {
                            pageSemaphore.withPermit {
                                val url = spec.pageImageUrls[pageIndex] ?: return@withPermit
                                val key = MangaPageTaskKey(illustId, pageIndex, spec.targetLanguage)
                                // 批量场景下超长图自动允许退回列表面板，避免单页确认阻塞整部任务。
                                val deferred = pageTask(
                                    key = key,
                                    preferredMode = spec.preferredMode,
                                    isPrefetch = false,
                                    expectedClearGeneration = startClearGeneration,
                                ) { task, taskClearGeneration ->
                                    translatePageInternal(
                                        key = key,
                                        task = task,
                                        startClearGeneration = taskClearGeneration,
                                        illustId = illustId,
                                        pageIndex = pageIndex,
                                        imageUrl = url,
                                        fallbackCacheUrl = spec.fallbackCacheUrls[pageIndex],
                                        targetLanguage = spec.targetLanguage,
                                        config = spec.config,
                                        readingDirection = spec.readingDirection,
                                        workContext = spec.workContext,
                                        forceRefresh = false,
                                        allowLongStripListOnly = true,
                                        preferredMode = spec.preferredMode,
                                        useLocalSomAnchors = spec.useLocalSomAnchors,
                                        isFromBatch = true,
                                    )
                                } ?: throw CancellationException("Batch translation discarded by clear-all.")
                                val ok = deferred.await()
                                _batchTasks.update { current ->
                                    val existing = current[illustId] ?: return@update current
                                    current + (
                                        illustId to existing.copy(
                                            completedPages = existing.completedPages + 1,
                                            failedPages = existing.failedPages + if (ok) 0 else 1,
                                        )
                                    )
                                }
                            }
                        }
                    }.awaitAll()
                }

                val finalState = _batchTasks.value[illustId]
                val finalFailed = finalState?.failedPages ?: 0
                val finalSucceeded = (estimate.totalPages - finalFailed).coerceAtLeast(0)
                _batchTasks.update { current -> current - illustId }
                _batchEvents.tryEmit(
                    MangaBatchCompletionEvent(
                        illustId = illustId,
                        totalPages = estimate.totalPages,
                        succeededPages = finalSucceeded,
                        failedPages = finalFailed,
                    )
                )
            } catch (cancelled: CancellationException) {
                val isPaused = synchronized(taskLock) { illustId in pausingBatchIds }
                if (isPaused) {
                    _batchTasks.update { current ->
                        val existing = current[illustId] ?: return@update current
                        current + (
                            illustId to existing.copy(
                                isRunning = false,
                                pausedByBackgroundLimit = true,
                            )
                        )
                    }
                } else {
                    _batchTasks.update { current -> current - illustId }
                }
                throw cancelled
            } finally {
                synchronized(taskLock) {
                    if (activeBatchJobs[illustId] === coroutineContext[Job]) {
                        activeBatchJobs.remove(illustId)
                        activeBatchSpecs.remove(illustId)
                        refreshActiveWorkLocked()
                    }
                    pausingBatchIds.remove(illustId)
                }
            }
        }
        synchronized(taskLock) {
            activeBatchJobs[illustId] = job
            refreshActiveWorkLocked()
        }
        job.start()
    }

    /** 取消指定作品的整部批量翻译任务。 */
    fun cancelBatchTranslation(illustId: Long) {
        val job = synchronized(taskLock) {
            pausingBatchIds.remove(illustId)
            pausedBatches.remove(illustId)
            activeBatchSpecs.remove(illustId)
            activeBatchJobs.remove(illustId).also { refreshActiveWorkLocked() }
        }
        job?.cancel()
        _batchTasks.update { current -> current - illustId }
    }

    /** 系统后台配额将耗尽时暂停全部批量漫画翻译，保留已落盘页待回到前台续译。 */
    fun pauseAllForBackgroundLimit() {
        val jobsToCancel = synchronized(taskLock) {
            if (activeBatchSpecs.isEmpty()) return
            val jobs = mutableListOf<Job>()
            activeBatchSpecs.forEach { (illustId, spec) ->
                pausedBatches[illustId] = spec
                pausingBatchIds.add(illustId)
                activeBatchJobs[illustId]?.let { jobs.add(it) }
            }
            jobs
        }
        jobsToCancel.forEach { it.cancel() }
    }

    /** 应用回到前台后自动恢复因后台配额暂停的整部漫画批量翻译（已译页直接命中缓存跳过）。 */
    fun resumeAfterBackgroundLimit() {
        val toResume = synchronized(taskLock) {
            if (pausedBatches.isEmpty()) return
            val list = pausedBatches.values.toList()
            pausedBatches.clear()
            list
        }
        toResume.forEachIndexed { index, spec ->
            launchBatchFromSpec(spec, emitUserInitiated = index == 0)
        }
    }

    /** 用户在系统进度通知中点击「停止」时中止全部漫画批量任务。 */
    fun stopAllBatchTranslations() {
        val jobs = synchronized(taskLock) {
            pausingBatchIds.clear()
            pausedBatches.clear()
            activeBatchSpecs.clear()
            val list = activeBatchJobs.values.toList()
            activeBatchJobs.clear()
            refreshActiveWorkLocked()
            list
        }
        jobs.forEach { it.cancel() }
        _batchTasks.value = emptyMap()
    }

    /** 停止所有进行中的漫画翻译与预译任务并等待收尾，再清空内存状态与本地数据库缓存。 */
    suspend fun deleteAllTranslations() {
        deleteMutex.withLock {
            val (prefetchJobs, batchJobs, pageJobs) = synchronized(taskLock) {
                clearGeneration++
                pausingBatchIds.clear()
                pausedBatches.clear()
                activeBatchSpecs.clear()
                val prefetches = activePrefetchJobs.toList().also { activePrefetchJobs.clear() }
                val batches = activeBatchJobs.values.toList().also { activeBatchJobs.clear() }
                val pages = activeJobs.values.map { it.deferred }.also { activeJobs.clear() }
                refreshActiveWorkLocked()
                Triple(prefetches, batches, pages)
            }
            prefetchJobs.forEach { it.cancel() }
            batchJobs.forEach { it.cancel() }
            pageJobs.forEach { it.cancel() }
            prefetchJobs.forEach { it.join() }
            batchJobs.forEach { it.join() }
            pageJobs.forEach { it.join() }
            _batchTasks.value = emptyMap()
            states.value = emptyMap()
            repository.deleteAll()
        }
    }

    /** 清理内存中全部非运行态缓存条目（例如用户手动清空全部漫画缓存后调用）。 */
    fun clearMemoryStates() {
        stopAllBatchTranslations()
        cancelPrefetchTasks()
        val jobs = synchronized(taskLock) {
            activeJobs.values.map { it.deferred }.also {
                activeJobs.clear()
                refreshActiveWorkLocked()
            }
        }
        jobs.forEach { it.cancel() }
        states.value = emptyMap()
    }

    private fun recordFailure(
        key: MangaPageTaskKey,
        task: ActivePageTask,
        failure: MangaPageTranslationState.Failed,
        isFromBatch: Boolean,
    ) {
        setState(key, failure)
        val isPrefetchOnly = synchronized(taskLock) { task.isPrefetchOnly }
        if (!isPrefetchOnly) {
            _failureEvents.tryEmit(
                MangaPageFailureEvent(
                    illustId = key.illustId,
                    pageIndex = key.pageIndex,
                    targetLanguage = key.targetLanguage,
                    kind = failure.kind,
                    message = failure.message,
                    isFromBatch = isFromBatch,
                )
            )
        }
    }

    private fun setState(key: MangaPageTaskKey, state: MangaPageTranslationState) {
        states.update { current -> current + (key to state) }
    }

    private fun Throwable.toMangaFailureState(
        configFingerprint: String,
        imageRevision: String,
    ): MangaPageTranslationState.Failed {
        var current: Throwable? = this
        val visited = mutableSetOf<Throwable>()
        while (current != null && visited.add(current)) {
            when (current) {
                is MangaVisionUnsupportedException -> return MangaPageTranslationState.Failed(
                    kind = MangaTranslationErrorKind.VISION_UNSUPPORTED,
                    message = current.message,
                    configFingerprint = configFingerprint,
                    imageRevision = imageRevision,
                )

                is AiContentFilteredException -> return MangaPageTranslationState.Failed(
                    kind = MangaTranslationErrorKind.CONTENT_FILTERED,
                    message = current.message,
                    configFingerprint = configFingerprint,
                    imageRevision = imageRevision,
                )

                is AiOutputTruncatedException -> return MangaPageTranslationState.Failed(
                    kind = MangaTranslationErrorKind.OUTPUT_TRUNCATED,
                    message = current.message,
                    configFingerprint = configFingerprint,
                    imageRevision = imageRevision,
                )
            }
            current = current.cause
        }
        return MangaPageTranslationState.Failed(
            kind = MangaTranslationErrorKind.GENERAL,
            message = message,
            configFingerprint = configFingerprint,
            imageRevision = imageRevision,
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
): MangaTranslationCoordinator = MangaTranslationCoordinator(
    imageLoader = imageLoader,
    vlmService = vlmService,
    repository = repository,
    localOcrEngine = localOcrEngine,
    onlineTextTranslator = onlineTextTranslator,
    settingsProvider = { SettingRepository.userPreferenceFlow.value.mangaTranslationSettings },
)
