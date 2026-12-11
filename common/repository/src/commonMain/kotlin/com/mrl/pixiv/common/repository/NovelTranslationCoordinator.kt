package com.mrl.pixiv.common.repository

import co.touchlab.kermit.Logger
import com.mrl.pixiv.common.ai.AiContentFilteredException
import com.mrl.pixiv.common.ai.AiOutputTruncatedException
import com.mrl.pixiv.common.data.setting.AiTranslationConfig
import com.mrl.pixiv.common.data.translation.NovelOfflineComposition
import com.mrl.pixiv.common.data.translation.NovelTranslationMode
import com.mrl.pixiv.common.repository.offline.NovelOfflineTranslationRepository
import com.mrl.pixiv.common.repository.offline.NovelOfflineTranslationRunner
import com.mrl.pixiv.common.repository.offline.countMixedBoundaryParagraphs
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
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
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.koin.core.annotation.Single

/** 小说翻译任务键：携带 [mode] 防止同篇小说的在线与离线任务在协调器中撞键。 */
data class NovelTranslationTaskKey(
    val novelId: Long,
    val targetLanguage: String,
    val mode: NovelTranslationMode = NovelTranslationMode.ONLINE_AI,
)

sealed interface NovelTranslationTaskState {
    data class Running(
        val completedChunks: Int,
        val totalChunks: Int,
        val completedSourceChars: Int,
        val totalSourceChars: Int,
    ) : NovelTranslationTaskState

    data class Interrupted(
        val reason: NovelTranslationInterruptReason,
        val prefixChunks: Int,
        val draftChunks: Int,
        val totalChunks: Int,
        val errorMessage: String? = null,
        val failureKind: NovelTranslationFailureKind? = null,
    ) : NovelTranslationTaskState

    data class Completed(
        val fromCache: Boolean,
        val mode: NovelTranslationMode = NovelTranslationMode.ONLINE_AI,
        val composition: NovelOfflineComposition? = null,
    ) : NovelTranslationTaskState
}

/** 翻译失败的可区分业务分类，便于界面给出明确操作提示与后续离线降级接入。 */
enum class NovelTranslationFailureKind {
    CONTENT_FILTERED,
    OUTPUT_TRUNCATED,
}

enum class NovelTranslationInterruptReason {
    STOPPED,
    FAILED,
    BACKGROUND_LIMIT,
}

enum class NovelTranslationOrigin { READER, READ_LATER }

data class NovelTranslationRequest(
    val key: NovelTranslationTaskKey,
    val sourceText: String,
    val title: String,
    val caption: String,
    val config: AiTranslationConfig,
    val configFingerprint: String,
    val origin: NovelTranslationOrigin,
    val forceRefresh: Boolean = false,
    val storyBibleScopeKey: String? = null,
    /** 在线模式第 k 块遇内容拦截/软拒答时，是否自动将剩余分片交由离线引擎补齐为 MIXED 译文。 */
    val autoFallbackToOfflineOnRefusal: Boolean = false,
    /** 离线模式是否保留既有 AI 前缀草稿（0..k-1），仅将剩余分片（k..N-1）离线补齐为 MIXED 译文。 */
    val completeRemainingWithOffline: Boolean = false,
)

data class NovelTranslationDraftSnapshot(
    val prefixText: String,
    val prefixChunks: Int,
    val draftChunks: Int,
    val totalChunks: Int,
)

data class NovelTranslationActiveTask(
    val key: NovelTranslationTaskKey,
    val title: String,
    val state: NovelTranslationTaskState.Running,
    val origins: Set<NovelTranslationOrigin>,
)

/** 翻译结束时的结果，包含发出当时阅读页是否正在查看该任务。 */
data class NovelTranslationTaskResult(
    val key: NovelTranslationTaskKey,
    val title: String,
    val state: NovelTranslationTaskState,
    val viewing: Boolean,
)

/** 当前一轮稍后读队列中已处理的项数与总项数。 */
data class NovelReadLaterQueueProgress(val completed: Int, val total: Int)

class NovelTranslationCoordinator internal constructor(
    private val translationService: NovelAiTranslationService,
    private val translationRepository: NovelTranslationRepository,
    dispatcher: CoroutineDispatcher,
    private val storyBibleRepository: NovelStoryBibleRepository? = null,
    private val aiUsageRepository: AiUsageRepository? = null,
    private val offlineTranslationRunner: NovelOfflineTranslationRunner? = null,
    private val offlineTranslationRepository: NovelOfflineTranslationRepository? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val operationMutex = Mutex()
    private val taskLock = SynchronizedObject()
    private val tasks = mutableMapOf<NovelTranslationTaskKey, Task>()
    private val viewingCounts = mutableMapOf<NovelTranslationTaskKey, Int>()

    private val _readLaterQueue = MutableStateFlow<NovelReadLaterQueueProgress?>(null)
    val readLaterQueue: StateFlow<NovelReadLaterQueueProgress?> = _readLaterQueue.asStateFlow()

    private val _queuePaused = MutableStateFlow(false)
    val queuePaused: StateFlow<Boolean> = _queuePaused.asStateFlow()

    private val _activeTasks = MutableStateFlow<List<NovelTranslationActiveTask>>(emptyList())
    val activeTasks: StateFlow<List<NovelTranslationActiveTask>> = _activeTasks.asStateFlow()

    private val _results = MutableSharedFlow<NovelTranslationTaskResult>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val results: SharedFlow<NovelTranslationTaskResult> = _results.asSharedFlow()

    private val _userInitiated = MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /** 只在用户操作直接开始或继续翻译时发出，iOS 据此在前台提交继续处理任务。 */
    val userInitiated: SharedFlow<Unit> = _userInitiated.asSharedFlow()

    private val _hasActiveWork = MutableStateFlow(false)
    val hasActiveWork: StateFlow<Boolean> = _hasActiveWork.asStateFlow()

    private val draftCleanup: Job

    init {
        draftCleanup = scope.launch {
            try {
                translationRepository.deleteStaleChunkDrafts()
                offlineTranslationRepository?.evictStale()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Logger.w(error, tag = "NovelTranslationCoordinator") { "Could not delete stale translation drafts" }
            }
        }
    }

    constructor(
        translationService: NovelAiTranslationService,
        translationRepository: NovelTranslationRepository,
        storyBibleRepository: NovelStoryBibleRepository? = null,
        aiUsageRepository: AiUsageRepository? = null,
        offlineTranslationRunner: NovelOfflineTranslationRunner? = null,
        offlineTranslationRepository: NovelOfflineTranslationRepository? = null,
    ) : this(
        translationService = translationService,
        translationRepository = translationRepository,
        dispatcher = Dispatchers.IO,
        storyBibleRepository = storyBibleRepository,
        aiUsageRepository = aiUsageRepository,
        offlineTranslationRunner = offlineTranslationRunner,
        offlineTranslationRepository = offlineTranslationRepository,
    )

    suspend fun start(request: NovelTranslationRequest): StateFlow<NovelTranslationTaskState> =
        operationMutex.withLock {
            if (request.origin == NovelTranslationOrigin.READER) _userInitiated.tryEmit(Unit)
            val old = synchronized(taskLock) {
                val existing = tasks[request.key]
                if (!request.forceRefresh && existing != null &&
                    existing.reason == null && existing.state.value is NovelTranslationTaskState.Running
                ) {
                    if (existing.origins.add(request.origin)) publishActiveTasks()
                    return existing.state
                }
                existing
            }
            if (request.forceRefresh) {
                stop(request.key)
            }
            old?.job?.join()
            if (request.forceRefresh && request.key.mode == NovelTranslationMode.ONLINE_AI) {
                draftCleanup.join()
                translationRepository.deleteChunkDrafts(request.key.novelId, request.key.targetLanguage)
            }
            if (request.key.mode == NovelTranslationMode.OFFLINE) {
                startNewOffline(request)
            } else {
                startNew(request)
            }
        }

    fun task(key: NovelTranslationTaskKey): StateFlow<NovelTranslationTaskState>? =
        synchronized(taskLock) { tasks[key]?.state }

    fun translatedText(key: NovelTranslationTaskKey): StateFlow<String>? =
        synchronized(taskLock) { tasks[key]?.text }

    suspend fun inspectDrafts(request: NovelTranslationRequest): NovelTranslationDraftSnapshot? =
        operationMutex.withLock {
            val running = synchronized(taskLock) {
                tasks[request.key]?.state?.value is NovelTranslationTaskState.Running
            }
            if (running) return@withLock null

            val totalChunks = translationService.planChunks(request.sourceText).size
            val drafts = loadDrafts(request, request.sourceHash(), totalChunks)
            if (drafts.isEmpty()) return@withLock null

            val prefix = drafts.completedPrefix(totalChunks)
            NovelTranslationDraftSnapshot(
                prefixText = prefix.joinToString("\n"),
                prefixChunks = prefix.size,
                draftChunks = drafts.size,
                totalChunks = totalChunks,
            )
        }

    fun stop(key: NovelTranslationTaskKey) {
        val job = synchronized(taskLock) { tasks[key]?.interrupt(NovelTranslationInterruptReason.STOPPED) }
        job?.cancel()
    }

    fun release(key: NovelTranslationTaskKey, origin: NovelTranslationOrigin) {
        val job = synchronized(taskLock) {
            val task = tasks[key] ?: return
            if (!task.origins.remove(origin)) return
            val stopped = if (task.origins.isEmpty()) task.interrupt(NovelTranslationInterruptReason.STOPPED) else null
            publishActiveTasks()
            stopped
        }
        job?.cancel()
    }

    fun stopAll() {
        val jobs = synchronized(taskLock) {
            val interrupted = tasks.values.mapNotNull { it.interrupt(NovelTranslationInterruptReason.STOPPED) }
            _queuePaused.value = true
            interrupted
        }
        jobs.forEach { it.cancel() }
    }

    fun pauseAll(reason: NovelTranslationInterruptReason) {
        val jobs = synchronized(taskLock) { tasks.values.mapNotNull { it.interrupt(reason) } }
        jobs.forEach { it.cancel() }
    }

    fun resumeQueue() {
        _userInitiated.tryEmit(Unit)
        synchronized(taskLock) { _queuePaused.value = false }
    }

    fun resumeInterrupted(reason: NovelTranslationInterruptReason) {
        val interrupted = synchronized(taskLock) {
            tasks.values.filter { it.reason == reason && NovelTranslationOrigin.READER in it.origins }
        }
        interrupted.forEach { old ->
            scope.launch {
                old.job.join()
                operationMutex.withLock {
                    if (synchronized(taskLock) { tasks[old.request.key] === old }) {
                        val nextReq = old.request.copy(origin = NovelTranslationOrigin.READER, forceRefresh = false)
                        if (nextReq.key.mode == NovelTranslationMode.OFFLINE) {
                            startNewOffline(nextReq)
                        } else {
                            startNew(nextReq)
                        }
                    }
                }
            }
        }
    }

    suspend fun delete(key: NovelTranslationTaskKey) {
        operationMutex.withLock {
            val old = synchronized(taskLock) { tasks[key] }
            stop(key)
            old?.job?.join()
            synchronized(taskLock) { tasks.remove(key) }
            if (key.mode == NovelTranslationMode.OFFLINE) {
                offlineTranslationRepository?.deleteTranslation(key.novelId, key.targetLanguage)
            } else {
                translationRepository.deleteTranslation(key.novelId, key.targetLanguage)
            }
        }
    }

    /** 停止全部进行中的翻译任务并等待收尾，再清空本地全部已完成译文与断点草稿。 */
    suspend fun deleteAllTranslations() {
        operationMutex.withLock {
            val jobs = synchronized(taskLock) {
                val activeJobs = tasks.values.map { task ->
                    task.interrupt(NovelTranslationInterruptReason.STOPPED)
                    task.job
                }
                _queuePaused.value = true
                activeJobs
            }
            jobs.forEach { it.cancel() }
            jobs.forEach { it.join() }
            synchronized(taskLock) {
                tasks.clear()
                publishActiveTasks()
            }
            draftCleanup.join()
            translationRepository.deleteAllTranslationsAndChunks()
            offlineTranslationRepository?.deleteAll()
        }
    }

    /** 清理全部未完成的断点续译草稿；如有进行中任务会先停止并等待退出，无任务时不暂停队列。 */
    suspend fun clearAllChunkDrafts() {
        operationMutex.withLock {
            val runningJobs = synchronized(taskLock) {
                val active = tasks.values.filter { it.state.value is NovelTranslationTaskState.Running }
                if (active.isNotEmpty()) {
                    _queuePaused.value = true
                }
                active.map { task ->
                    task.interrupt(NovelTranslationInterruptReason.STOPPED)
                    task.job
                }
            }
            runningJobs.forEach { it.cancel() }
            runningJobs.forEach { it.join() }
            synchronized(taskLock) {
                tasks.entries.removeAll { it.value.state.value !is NovelTranslationTaskState.Running }
                publishActiveTasks()
            }
            draftCleanup.join()
            translationRepository.deleteAllChunkDrafts()
        }
    }

    fun setReadLaterQueue(progress: NovelReadLaterQueueProgress?) {
        synchronized(taskLock) {
            _readLaterQueue.value = progress
            updateActiveWork()
        }
    }

    fun viewing(key: NovelTranslationTaskKey): AutoCloseable {
        synchronized(taskLock) { viewingCounts[key] = (viewingCounts[key] ?: 0) + 1 }
        var closed = false
        return AutoCloseable {
            synchronized(taskLock) {
                if (closed) return@synchronized
                closed = true
                val count = viewingCounts.getValue(key)
                if (count == 1) viewingCounts.remove(key) else viewingCounts[key] = count - 1
            }
        }
    }

    fun isViewing(key: NovelTranslationTaskKey): Boolean =
        synchronized(taskLock) { key in viewingCounts }

    private suspend fun startNew(request: NovelTranslationRequest): StateFlow<NovelTranslationTaskState> {
        val key = request.key
        val sourceMd5 = request.sourceHash()
        val metadataSourceMd5 = buildNovelTranslationMetadataSourceHash(
            title = request.title,
            caption = request.caption,
            extraBody = request.config.extraBody,
        )
        val cacheResult = if (request.forceRefresh) {
            Result.success(null)
        } else {
            try {
                Result.success(translationRepository.getTranslation(key.novelId, key.targetLanguage))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            }
        }
        val matchingCache = cacheResult.getOrNull()?.takeIf {
            it.provider == request.config.provider && it.model == request.config.model &&
                it.configFingerprint == request.configFingerprint
        }
        val cachedBody = matchingCache?.translatedText?.takeIf {
            matchingCache.sourceMd5 == sourceMd5 && it.isNotBlank()
        }
        val metadataHit = matchingCache != null && matchingCache.metadataSourceMd5 == metadataSourceMd5 &&
            matchingCache.translatedTitle.isNotBlank()
        val lengths = if (cachedBody == null) {
            translationService.planChunks(request.sourceText).map { it.length }
        } else {
            emptyList()
        }
        val tracker = NovelTranslationProgressTracker(lengths)
        val task = Task(request, NovelTranslationTaskState.Running(0, lengths.size, 0, tracker.totalSourceChars))

        // 先让协程进入收尾保护，再登记任务并放行，以处理登记后立即到达的取消。
        val registered = CompletableDeferred<Unit>()
        task.job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            runTask(
                task = task,
                tracker = tracker,
                cachedBody = cachedBody,
                metadataHit = metadataHit,
                sourceMd5 = sourceMd5,
                metadataSourceMd5 = metadataSourceMd5,
                beforeWork = {
                    registered.await()
                    currentCoroutineContext().ensureActive()
                    cacheResult.getOrThrow()
                },
            )
        }
        task.job.invokeOnCompletion {
            synchronized(taskLock) {
                if (task.state.value is NovelTranslationTaskState.Completed && tasks[key] === task) {
                    tasks.remove(key)
                }
            }
        }
        synchronized(taskLock) {
            tasks[key] = task
            publishActiveTasks()
        }
        registered.complete(Unit)
        return task.state
    }

    @OptIn(FlowPreview::class)
    private suspend fun runTask(
        task: Task,
        tracker: NovelTranslationProgressTracker,
        cachedBody: String?,
        metadataHit: Boolean,
        sourceMd5: String,
        metadataSourceMd5: String,
        beforeWork: suspend () -> Unit,
    ) {
        val request = task.request
        val key = request.key
        val drafts = mutableMapOf<Int, String>()
        var bodySaved = false
        val initialState = task.state.value as NovelTranslationTaskState.Running
        val totalChunks = initialState.totalChunks
        try {
            beforeWork()
            if (cachedBody == null) {
                drafts.putAll(loadDrafts(request, sourceMd5, totalChunks))
                task.updateRunning { copy(completedChunks = drafts.size) }
            } else {
                task.text.value = cachedBody
            }

            var translatedBodyForStoryBible: String? = null
            val existingStoryBible = if (cachedBody == null && request.storyBibleScopeKey != null) {
                // 稍后读乱序翻译时若前置术语表尚不存在，直接按常规翻译不阻塞队列。
                runCatching {
                    storyBibleRepository?.get(request.storyBibleScopeKey, key.targetLanguage)
                }.getOrNull()
            } else {
                null
            }
            val storyBibleContext = buildStoryBiblePromptContext(existingStoryBible)

            coroutineScope {
                val metadata = if (metadataHit) null else async {
                    translateAndSaveMetadata(request, metadataSourceMd5)
                }
                val progressJob = if (cachedBody == null) launch {
                    tracker.progressChars.sample(PROGRESS_INTERVAL_MILLIS).collect { chars ->
                        task.updateRunning { copy(completedSourceChars = chars) }
                    }
                } else {
                    null
                }
                try {
                    if (cachedBody == null) {
                        val translated = translationService.translateStreaming(
                            text = request.sourceText,
                            targetLanguageTag = key.targetLanguage,
                            config = request.config,
                            draftChunks = drafts.toMap(),
                            onChunkCompleted = { index, text ->
                                currentCoroutineContext().ensureActive()
                                // 草稿落盘和内存记录一起完成，收尾时才能得到一致的前缀。
                                withContext(NonCancellable) {
                                    saveDraft(request, sourceMd5, index, totalChunks, text)
                                    task.updateRunning {
                                        drafts[index] = text
                                        copy(completedChunks = drafts.size)
                                    }
                                }
                            },
                            progress = tracker,
                            storyBibleContext = storyBibleContext,
                            sequentialCoherence = request.config.sequentialCoherenceMode,
                        ).onEach { task.text.value = it.text }.last().text
                        currentCoroutineContext().ensureActive()
                        withContext(NonCancellable) {
                            translationRepository.saveTranslation(
                                novelId = key.novelId,
                                targetLanguage = key.targetLanguage,
                                provider = request.config.provider,
                                model = request.config.model,
                                configFingerprint = request.configFingerprint,
                                sourceMd5 = sourceMd5,
                                translatedText = translated,
                            )
                            aiUsageRepository?.recordCompletedNovelTranslation()
                            bodySaved = true
                            translatedBodyForStoryBible = translated
                        }
                    }
                    metadata?.await()
                } finally {
                    progressJob?.cancel()
                }
            }
            if (translatedBodyForStoryBible != null &&
                request.config.enableStoryBibleExtraction &&
                request.storyBibleScopeKey != null &&
                storyBibleRepository != null
            ) {
                val finalTranslated = translatedBodyForStoryBible
                val scopeKey = request.storyBibleScopeKey
                scope.launch {
                    try {
                        val extracted = translationService.extractStoryBible(
                            sourceText = request.sourceText,
                            translatedText = finalTranslated,
                            existingTerms = existingStoryBible?.terms.orEmpty(),
                            targetLanguageTag = key.targetLanguage,
                            config = request.config,
                        )
                        storyBibleRepository.mergeExtracted(
                            scopeKey = scopeKey,
                            targetLanguage = key.targetLanguage,
                            extracted = extracted,
                            sourceText = request.sourceText,
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Logger.w(error, tag = "NovelTranslationCoordinator") {
                            "Best-effort Story Bible extraction failed for $scopeKey"
                        }
                    }
                }
            }
            synchronized(taskLock) {
                currentCoroutineContext().ensureActive()
                if (task.reason != null) throw CancellationException("Translation interrupted")
                publishResult(task, NovelTranslationTaskState.Completed(fromCache = cachedBody != null && metadataHit))
            }
        } catch (error: Throwable) {
            val isReaderRefusal = task.reason == null &&
                request.origin == NovelTranslationOrigin.READER &&
                error.toNovelTranslationFailureKind() == NovelTranslationFailureKind.CONTENT_FILTERED
            val runner = offlineTranslationRunner
            val offlineRepo = offlineTranslationRepository
            if (isReaderRefusal &&
                request.autoFallbackToOfflineOnRefusal &&
                runner != null &&
                runner.isAvailable &&
                offlineRepo != null
            ) {
                try {
                    val savedComposition = runMixedTailFallback(
                        task = task,
                        request = request,
                        runner = runner,
                        offlineRepo = offlineRepo,
                        completedPrefixChunks = drafts.completedPrefix(totalChunks),
                    )
                    synchronized(taskLock) {
                        currentCoroutineContext().ensureActive()
                        if (task.reason != null) throw CancellationException("Translation interrupted")
                        publishResult(
                            task,
                            NovelTranslationTaskState.Completed(
                                fromCache = false,
                                mode = NovelTranslationMode.OFFLINE,
                                composition = savedComposition,
                            ),
                        )
                    }
                    return
                } catch (fallbackError: Throwable) {
                    // 离线补齐同样失败或被用户取消时，回落为常规中断态并保留既有 AI 草稿前缀。
                    publishInterrupted(task, drafts, totalChunks, bodySaved, fallbackError)
                    return
                }
            }
            publishInterrupted(task, drafts, totalChunks, bodySaved, error)
        }
    }

    private suspend fun publishInterrupted(
        task: Task,
        drafts: Map<Int, String>,
        totalChunks: Int,
        bodySaved: Boolean,
        error: Throwable,
    ) {
        withContext(NonCancellable) {
            val prefix = drafts.completedPrefix(totalChunks)
            task.text.value = prefix.joinToString("\n")
            synchronized(taskLock) {
                val reason = task.reason ?: NovelTranslationInterruptReason.FAILED
                task.reason = reason
                val interrupted = NovelTranslationTaskState.Interrupted(
                    reason = reason,
                    prefixChunks = prefix.size,
                    draftChunks = if (bodySaved) 0 else drafts.size,
                    totalChunks = totalChunks,
                    errorMessage = if (reason == NovelTranslationInterruptReason.FAILED) {
                        error.message ?: error::class.simpleName
                    } else {
                        null
                    },
                    failureKind = if (reason == NovelTranslationInterruptReason.FAILED) {
                        error.toNovelTranslationFailureKind()
                    } else {
                        null
                    },
                )
                publishResult(task, interrupted)
            }
        }
    }

    private suspend fun startNewOffline(request: NovelTranslationRequest): StateFlow<NovelTranslationTaskState> {
        val key = request.key
        val totalSourceChars = request.sourceText.trim().length.coerceAtLeast(1)
        val task = Task(request, NovelTranslationTaskState.Running(0, 1, 0, totalSourceChars))
        val registered = CompletableDeferred<Unit>()
        task.job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            runOfflineTask(
                task = task,
                beforeWork = {
                    registered.await()
                    currentCoroutineContext().ensureActive()
                },
            )
        }
        task.job.invokeOnCompletion {
            synchronized(taskLock) {
                if (task.state.value is NovelTranslationTaskState.Completed && tasks[key] === task) {
                    tasks.remove(key)
                }
            }
        }
        synchronized(taskLock) {
            tasks[key] = task
            publishActiveTasks()
        }
        registered.complete(Unit)
        return task.state
    }

    private suspend fun runOfflineTask(
        task: Task,
        beforeWork: suspend () -> Unit,
    ) {
        val request = task.request
        val key = request.key
        val runner = offlineTranslationRunner
        val offlineRepo = offlineTranslationRepository
        try {
            beforeWork()
            check(runner != null && runner.isAvailable && offlineRepo != null) {
                "Offline text translator is not available."
            }
            val rawSourceText = request.sourceText.trim()
            val rawSourceMd5 = buildNovelTranslationSourceHash(rawSourceText, extraBody = "")

            if (request.completeRemainingWithOffline) {
                val chunks = translationService.planChunks(request.sourceText)
                val existingDrafts = loadMatchingDraftsReadOnly(
                    request = request,
                    sourceMd5 = request.sourceHash(),
                    totalChunks = chunks.size,
                )
                val prefixChunks = existingDrafts.completedPrefix(chunks.size)
                val composition = runMixedTailFallback(
                    task = task,
                    request = request,
                    runner = runner,
                    offlineRepo = offlineRepo,
                    completedPrefixChunks = prefixChunks,
                )
                synchronized(taskLock) {
                    currentCoroutineContext().ensureActive()
                    if (task.reason != null) throw CancellationException("Translation interrupted")
                    publishResult(
                        task,
                        NovelTranslationTaskState.Completed(
                            fromCache = false,
                            mode = NovelTranslationMode.OFFLINE,
                            composition = composition,
                        ),
                    )
                }
                return
            }

            if (!request.forceRefresh) {
                val cached = offlineRepo.getTranslation(key.novelId, key.targetLanguage)
                if (cached != null && cached.sourceMd5 == rawSourceMd5 && cached.translatedText.isNotBlank()) {
                    task.text.value = cached.translatedText
                    synchronized(taskLock) {
                        currentCoroutineContext().ensureActive()
                        if (task.reason != null) throw CancellationException("Translation interrupted")
                        publishResult(
                            task,
                            NovelTranslationTaskState.Completed(
                                fromCache = true,
                                mode = NovelTranslationMode.OFFLINE,
                                composition = cached.composition,
                            ),
                        )
                    }
                    return
                }
            }

            val storyBibleTerms = loadStoryBibleTerms(request)
            val result = runner.translateNovel(
                sourceText = rawSourceText,
                title = request.title,
                caption = request.caption,
                targetLanguage = key.targetLanguage,
                storyBibleTerms = storyBibleTerms,
                onProgress = { completedUnits, totalUnits, partialText ->
                    task.text.value = partialText
                    task.updateRunning {
                        copy(
                            completedChunks = completedUnits,
                            totalChunks = totalUnits,
                            completedSourceChars = ((completedUnits.toLong() * totalSourceChars) / totalUnits.coerceAtLeast(1)).toInt(),
                        )
                    }
                },
            )
            currentCoroutineContext().ensureActive()
            withContext(NonCancellable) {
                offlineRepo.saveTranslation(
                    novelId = key.novelId,
                    targetLanguage = key.targetLanguage,
                    engineId = result.identity.engineId,
                    modelId = result.identity.modelId,
                    composition = NovelOfflineComposition.PURE_OFFLINE,
                    mixedBoundaryParagraphIndex = -1,
                    sourceMd5 = rawSourceMd5,
                    translatedText = result.translatedText,
                    translatedTitle = result.translatedTitle,
                    translatedCaption = result.translatedCaption,
                )
            }
            synchronized(taskLock) {
                currentCoroutineContext().ensureActive()
                if (task.reason != null) throw CancellationException("Translation interrupted")
                publishResult(
                    task,
                    NovelTranslationTaskState.Completed(
                        fromCache = false,
                        mode = NovelTranslationMode.OFFLINE,
                        composition = NovelOfflineComposition.PURE_OFFLINE,
                    ),
                )
            }
        } catch (error: Throwable) {
            // 阶段 2 离线模式不持久化分片草稿，中断后回到原文态并提示用户重试。
            publishInterrupted(
                task = task,
                drafts = emptyMap(),
                totalChunks = 0,
                bodySaved = false,
                error = error,
            )
        }
    }

    /**
     * 保留已完成的 `0..k-1` 在线 AI 分片前缀，将 `k..N-1` 剩余全部原文分片交给离线引擎补齐，
     * 合成写入 `novel_offline_translation`（不污染在线 `novel_translation` 表）。
     */
    private suspend fun runMixedTailFallback(
        task: Task,
        request: NovelTranslationRequest,
        runner: NovelOfflineTranslationRunner,
        offlineRepo: NovelOfflineTranslationRepository,
        completedPrefixChunks: List<String>,
    ): NovelOfflineComposition {
        val key = request.key
        val chunks = translationService.planChunks(request.sourceText)
        val remainingStart = completedPrefixChunks.size.coerceIn(0, chunks.size)
        val prefixText = completedPrefixChunks.joinToString("\n")
        val remainingSource = chunks.drop(remainingStart).joinToString("\n")
        val storyBibleTerms = loadStoryBibleTerms(request)

        val tailTranslated = if (remainingSource.isNotBlank()) {
            runner.translateBodyText(
                sourceText = remainingSource,
                targetLanguage = key.targetLanguage,
                storyBibleTerms = storyBibleTerms,
                onProgress = { completedUnits, totalUnits, partialTail ->
                    val combined = if (prefixText.isEmpty()) partialTail else "$prefixText\n$partialTail"
                    task.text.value = combined
                    task.updateRunning {
                        copy(
                            completedChunks = completedPrefixChunks.size + completedUnits,
                            totalChunks = completedPrefixChunks.size + totalUnits,
                        )
                    }
                },
            )
        } else {
            ""
        }

        val combinedText = when {
            prefixText.isEmpty() -> tailTranslated
            tailTranslated.isEmpty() -> prefixText
            else -> "$prefixText\n$tailTranslated"
        }

        // 若线上已存在匹配的元数据译文则复用，否则用离线引擎顺带补齐标题与简介。
        val existingOnline = runCatching {
            translationRepository.getTranslation(key.novelId, key.targetLanguage)
        }.getOrNull()
        val (translatedTitle, translatedCaption) = if (
            existingOnline != null &&
            existingOnline.translatedTitle.isNotBlank()
        ) {
            existingOnline.translatedTitle to existingOnline.translatedCaption
        } else {
            val meta = runner.translateNovel(
                sourceText = "",
                title = request.title,
                caption = request.caption,
                targetLanguage = key.targetLanguage,
                storyBibleTerms = storyBibleTerms,
            )
            meta.translatedTitle to meta.translatedCaption
        }

        val composition = if (completedPrefixChunks.isNotEmpty() && tailTranslated.isNotEmpty()) {
            NovelOfflineComposition.MIXED
        } else {
            NovelOfflineComposition.PURE_OFFLINE
        }
        val boundaryIndex = if (composition == NovelOfflineComposition.MIXED) {
            countMixedBoundaryParagraphs(prefixText)
        } else {
            -1
        }
        val rawSourceMd5 = buildNovelTranslationSourceHash(request.sourceText.trim(), extraBody = "")

        currentCoroutineContext().ensureActive()
        withContext(NonCancellable) {
            offlineRepo.saveTranslation(
                novelId = key.novelId,
                targetLanguage = key.targetLanguage,
                engineId = runner.identity.engineId,
                modelId = runner.identity.modelId,
                composition = composition,
                mixedBoundaryParagraphIndex = boundaryIndex,
                sourceMd5 = rawSourceMd5,
                translatedText = combinedText,
                translatedTitle = translatedTitle,
                translatedCaption = translatedCaption,
            )
        }
        return composition
    }

    private suspend fun loadStoryBibleTerms(request: NovelTranslationRequest): List<StoryBibleTerm> {
        val scopeKey = request.storyBibleScopeKey ?: return emptyList()
        return runCatching {
            storyBibleRepository?.get(scopeKey, request.key.targetLanguage)?.terms.orEmpty()
        }.getOrDefault(emptyList())
    }

    private suspend fun loadMatchingDraftsReadOnly(
        request: NovelTranslationRequest,
        sourceMd5: String,
        totalChunks: Int,
    ): Map<Int, String> {
        draftCleanup.join()
        val drafts = translationRepository.getChunkDrafts(request.key.novelId, request.key.targetLanguage)
        val valid = drafts.filter { draft ->
            draft.provider == request.config.provider &&
                draft.model == request.config.model &&
                draft.configFingerprint == request.configFingerprint &&
                draft.sourceMd5 == sourceMd5 &&
                draft.chunkPlanVersion == CHUNK_PLAN_VERSION &&
                draft.chunkCount == totalChunks &&
                draft.chunkIndex in 0 until totalChunks
        }
        return valid.associate { it.chunkIndex to it.translatedText }
    }

    private suspend fun translateAndSaveMetadata(request: NovelTranslationRequest, metadataSourceMd5: String) {
        val translated = translationService.translateMetadata(
            title = request.title,
            caption = request.caption,
            targetLanguageTag = request.key.targetLanguage,
            config = request.config,
        )
        currentCoroutineContext().ensureActive()
        translationRepository.saveMetadataTranslation(
            novelId = request.key.novelId,
            targetLanguage = request.key.targetLanguage,
            provider = request.config.provider,
            model = request.config.model,
            configFingerprint = request.configFingerprint,
            metadataSourceMd5 = metadataSourceMd5,
            translatedTitle = translated.title,
            translatedCaption = translated.caption,
        )
    }

    private suspend fun loadDrafts(
        request: NovelTranslationRequest,
        sourceMd5: String,
        totalChunks: Int,
    ): Map<Int, String> {
        draftCleanup.join()
        val (novelId, targetLanguage) = request.key
        val drafts = translationRepository.getChunkDrafts(novelId, targetLanguage)
        if (drafts.any { draft ->
                draft.provider != request.config.provider || draft.model != request.config.model ||
                    draft.configFingerprint != request.configFingerprint || draft.sourceMd5 != sourceMd5 ||
                    draft.chunkPlanVersion != CHUNK_PLAN_VERSION || draft.chunkCount != totalChunks ||
                    draft.chunkIndex !in 0 until totalChunks
            }
        ) {
            translationRepository.deleteChunkDrafts(novelId, targetLanguage)
            return emptyMap()
        }
        return drafts.associate { it.chunkIndex to it.translatedText }
    }

    private suspend fun saveDraft(
        request: NovelTranslationRequest,
        sourceMd5: String,
        index: Int,
        totalChunks: Int,
        text: String,
    ) {
        translationRepository.saveChunkDraft(
            novelId = request.key.novelId,
            targetLanguage = request.key.targetLanguage,
            draft = NovelTranslationChunkDraft(
                chunkIndex = index,
                chunkCount = totalChunks,
                provider = request.config.provider,
                model = request.config.model,
                configFingerprint = request.configFingerprint,
                sourceMd5 = sourceMd5,
                chunkPlanVersion = CHUNK_PLAN_VERSION,
                translatedText = text,
            ),
        )
    }

    private fun Throwable.toNovelTranslationFailureKind(): NovelTranslationFailureKind? {
        var current: Throwable? = this
        val visited = mutableSetOf<Throwable>()
        while (current != null && visited.add(current)) {
            when (current) {
                is AiContentFilteredException -> return NovelTranslationFailureKind.CONTENT_FILTERED
                is AiOutputTruncatedException -> return NovelTranslationFailureKind.OUTPUT_TRUNCATED
            }
            current = current.cause
        }
        return null
    }

    private fun NovelTranslationRequest.sourceHash(): String =
        buildNovelTranslationSourceHash(sourceText.trim(), config.extraBody)

    private fun Map<Int, String>.completedPrefix(totalChunks: Int): List<String> = buildList {
        for (index in 0 until totalChunks) add(this@completedPrefix[index] ?: break)
    }

    private inline fun Task.updateRunning(
        transform: NovelTranslationTaskState.Running.() -> NovelTranslationTaskState.Running,
    ) {
        synchronized(taskLock) {
            val running = state.value as NovelTranslationTaskState.Running
            state.value = running.transform()
            publishActiveTasks()
        }
    }

    private fun publishResult(task: Task, state: NovelTranslationTaskState) {
        val request = task.request
        val result = NovelTranslationTaskResult(request.key, request.title, state, viewing = request.key in viewingCounts)
        task.state.value = state
        _results.tryEmit(result)
        publishActiveTasks()
    }

    private fun publishActiveTasks() {
        _activeTasks.value = tasks.values.mapNotNull {
            val state = it.state.value as? NovelTranslationTaskState.Running ?: return@mapNotNull null
            NovelTranslationActiveTask(it.request.key, it.request.title, state, it.origins.toSet())
        }
        updateActiveWork()
    }

    private fun updateActiveWork() {
        _hasActiveWork.value = _activeTasks.value.isNotEmpty() || _readLaterQueue.value != null
    }

    private class Task(val request: NovelTranslationRequest, initialState: NovelTranslationTaskState.Running) {
        val state = MutableStateFlow<NovelTranslationTaskState>(initialState)
        val text = MutableStateFlow("")
        val origins = mutableSetOf(request.origin)
        var reason: NovelTranslationInterruptReason? = null
        lateinit var job: Job

        fun interrupt(reason: NovelTranslationInterruptReason): Job? {
            if (this.reason != null || state.value !is NovelTranslationTaskState.Running) return null
            this.reason = reason
            return job
        }
    }

    private companion object {
        const val PROGRESS_INTERVAL_MILLIS = 500L
    }
}

@Single
fun provideNovelTranslationCoordinator(
    translationService: NovelAiTranslationService,
    translationRepository: NovelTranslationRepository,
    storyBibleRepository: NovelStoryBibleRepository,
    aiUsageRepository: AiUsageRepository,
    offlineTranslationRunner: NovelOfflineTranslationRunner,
    offlineTranslationRepository: NovelOfflineTranslationRepository,
): NovelTranslationCoordinator = NovelTranslationCoordinator(
    translationService = translationService,
    translationRepository = translationRepository,
    storyBibleRepository = storyBibleRepository,
    aiUsageRepository = aiUsageRepository,
    offlineTranslationRunner = offlineTranslationRunner,
    offlineTranslationRepository = offlineTranslationRepository,
)
