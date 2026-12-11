package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.repository.manga.MangaBatchTaskState
import com.mrl.pixiv.common.repository.manga.MangaTranslationCoordinator
import com.mrl.pixiv.common.util.AppUtil.getString
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.ai_translation_notification_channel_progress
import com.mrl.pixiv.strings.ai_translation_notification_translating_multiple
import com.mrl.pixiv.strings.manga_batch_notification_progress
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.core.annotation.Single

/** 系统后台保活进度通知展示文本。 */
data class KeepAliveNotificationTexts(
    val title: String,
    val text: String?,
)

/**
 * 后台保活任务进度快照。
 *
 * 将结构化数值字段与本地化文案解析回调解耦，确保纯 JVM 单元测试无需初始化 Compose 资源即可断言进度聚合逻辑。
 */
class KeepAliveProgress(
    /** 当前活跃任务的唯一键集合（用于通知划掉后判断是否有新任务加入）。 */
    val activeWorkIds: Set<String>,
    /** 0..1000 归一化进度；null 表示不确定进度。 */
    val progressPermille: Int?,
    /** Android 16 Live Updates 紧凑状态文本（例如 `3/12`、`42%`）。 */
    val shortText: String?,
    /** Android 16 进度条分段数（默认 1）。 */
    val segmentCount: Int = 1,
    /** 单调累计完成单位（供 iOS `NSProgress`）。 */
    val completedUnits: Long = 0L,
    /** 单调累计总单位（供 iOS `NSProgress`）。 */
    val totalUnits: Long = 1L,
    /** 活跃任务条数（多源聚合时用于汇总计数）。 */
    val taskCount: Int = 1,
    /** 用于快照变更比较的标题摘要。 */
    val titleHint: String = "",
    /** 点击通知跳转的深链 URI（如 `pixiv://novels/...` 或 `pixiv://illusts/...`）。 */
    val deepLinkUri: String? = null,
    /** 实际构建系统通知时才执行的本地化文案解析器。 */
    val resolveTexts: () -> KeepAliveNotificationTexts,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is KeepAliveProgress) return false
        return activeWorkIds == other.activeWorkIds &&
            progressPermille == other.progressPermille &&
            shortText == other.shortText &&
            segmentCount == other.segmentCount &&
            completedUnits == other.completedUnits &&
            totalUnits == other.totalUnits &&
            taskCount == other.taskCount &&
            titleHint == other.titleHint &&
            deepLinkUri == other.deepLinkUri
    }

    override fun hashCode(): Int {
        var result = activeWorkIds.hashCode()
        result = 31 * result + (progressPermille ?: 0)
        result = 31 * result + (shortText?.hashCode() ?: 0)
        result = 31 * result + segmentCount
        result = 31 * result + completedUnits.hashCode()
        result = 31 * result + totalUnits.hashCode()
        result = 31 * result + taskCount
        result = 31 * result + titleHint.hashCode()
        result = 31 * result + (deepLinkUri?.hashCode() ?: 0)
        return result
    }
}

/**
 * 可接入双端后台保活宿主（Android `dataSync` 前台服务 / iOS `BGContinuedProcessingTask`）的长任务源协议。
 */
interface KeepAliveWorkSource {
    val sourceId: String

    /** 实时触发流：任意影响活跃状态或进度的内部状态变化时发射。 */
    val changes: Flow<Unit>

    /** 仅在用户主动发起或恢复长任务时发射，供 iOS 前台提交继续处理任务。 */
    val userInitiated: SharedFlow<Unit>

    /** 同步读取当前是否满足后台保活启动/维持条件。 */
    fun hasActiveWorkNow(): Boolean

    /** 同步读取当前进度快照；无活跃任务时返回 null。 */
    fun currentProgress(): KeepAliveProgress?

    /** 系统后台配额将耗尽时暂停本源全部活跃任务并保留断点。 */
    fun pauseForBackgroundLimit()

    /** 应用返回前台时恢复因后台配额暂停的任务。 */
    fun resumeAfterBackgroundLimit()

    /** 用户点击系统通知「停止」按钮时中止本源全部任务。 */
    fun stopAllFromNotification()
}

/**
 * 全局后台保活协调器注册表。
 *
 * 聚合小说翻译与漫画整部批量翻译等长任务源，供 `AndroidBackgroundTaskHost`、`NovelTranslationForegroundService`
 * 与 `IosBackgroundTaskHost` 统一订阅，不再直接耦合某单一协调器。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class KeepAliveCoordinatorRegistry internal constructor(
    initialSources: List<KeepAliveWorkSource> = emptyList(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val lock = SynchronizedObject()
    private val sourcesById = LinkedHashMap<String, KeepAliveWorkSource>()
    private val userInitiatedJobs = mutableMapOf<String, Job>()
    private val sourcesFlow = MutableStateFlow<List<KeepAliveWorkSource>>(emptyList())

    private val _userInitiated = MutableSharedFlow<Unit>(
        extraBufferCapacity = 4,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val userInitiated: SharedFlow<Unit> = _userInitiated.asSharedFlow()

    /** 聚合所有已注册任务源的活跃状态变化流。 */
    val hasActiveWork: StateFlow<Boolean> = sourcesFlow
        .flatMapLatest { sources ->
            if (sources.isEmpty()) {
                flowOf(false)
            } else {
                combine(sources.map { it.changes }) {
                    sources.any { it.hasActiveWorkNow() }
                }
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, initialSources.any { it.hasActiveWorkNow() })

    /** 聚合所有已注册任务源的实时进度快照流。 */
    val aggregatedProgress: StateFlow<KeepAliveProgress?> = sourcesFlow
        .flatMapLatest { sources ->
            if (sources.isEmpty()) {
                flowOf(null)
            } else {
                combine(sources.map { it.changes }) {
                    aggregateProgress(sources)
                }
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, aggregateProgress(initialSources))

    init {
        initialSources.forEach(::register)
    }

    /** 注册或替换指定 [KeepAliveWorkSource]。 */
    fun register(source: KeepAliveWorkSource) {
        synchronized(lock) {
            sourcesById[source.sourceId] = source
            userInitiatedJobs.remove(source.sourceId)?.cancel()
            userInitiatedJobs[source.sourceId] = scope.launch {
                source.userInitiated.collect {
                    _userInitiated.tryEmit(Unit)
                }
            }
            sourcesFlow.value = sourcesById.values.toList()
        }
    }

    /** 同步读取当前是否存在任意需要后台保活的活跃长任务（避免异步调度竞态）。 */
    fun hasActiveWorkNow(): Boolean = synchronized(lock) {
        sourcesById.values.any { it.hasActiveWorkNow() }
    }

    /** 同步读取聚合后的当前后台进度快照。 */
    fun currentProgress(): KeepAliveProgress? = synchronized(lock) {
        aggregateProgress(sourcesById.values.toList())
    }

    /** 系统后台配额将耗尽时暂停所有已注册任务源。 */
    fun pauseAllForBackgroundLimit() {
        val snapshot = synchronized(lock) { sourcesById.values.toList() }
        snapshot.forEach { it.pauseForBackgroundLimit() }
    }

    /** 应用回到前台后恢复所有因后台配额暂停的任务源。 */
    fun resumeAllAfterBackgroundLimit() {
        val snapshot = synchronized(lock) { sourcesById.values.toList() }
        snapshot.forEach { it.resumeAfterBackgroundLimit() }
    }

    /** 用户在系统通知点击「停止」后中止所有已注册任务源。 */
    fun stopAllFromNotification() {
        val snapshot = synchronized(lock) { sourcesById.values.toList() }
        snapshot.forEach { it.stopAllFromNotification() }
    }

    private fun aggregateProgress(sources: List<KeepAliveWorkSource>): KeepAliveProgress? {
        val activeProgresses = sources.mapNotNull { it.currentProgress() }
        if (activeProgresses.isEmpty()) return null
        if (activeProgresses.size == 1) return activeProgresses.single()

        val allIds = activeProgresses.flatMapTo(LinkedHashSet()) { it.activeWorkIds }
        val totalTasks = activeProgresses.sumOf { it.taskCount.coerceAtLeast(1) }
        val permilleValues = activeProgresses.mapNotNull { it.progressPermille }
        val avgPermille = if (permilleValues.isNotEmpty()) {
            (permilleValues.sum() / permilleValues.size).coerceIn(0, NOVEL_TRANSLATION_NOTIFICATION_PROGRESS_MAX)
        } else {
            null
        }
        val shortText = avgPermille?.let { "${it / 10}%" }
        val totalUnits = activeProgresses.sumOf { it.totalUnits.coerceAtLeast(1L) }.coerceAtLeast(1L)
        val completedUnits = activeProgresses.sumOf { it.completedUnits.coerceAtLeast(0L) }.coerceAtMost(totalUnits)

        return KeepAliveProgress(
            activeWorkIds = allIds,
            progressPermille = avgPermille,
            shortText = shortText,
            segmentCount = 1,
            completedUnits = completedUnits,
            totalUnits = totalUnits,
            taskCount = totalTasks,
            titleHint = "multi:$totalTasks",
            deepLinkUri = null,
            resolveTexts = {
                KeepAliveNotificationTexts(
                    title = getString(RStrings.ai_translation_notification_translating_multiple, totalTasks),
                    text = shortText,
                )
            },
        )
    }
}

/** 将 [NovelTranslationCoordinator] 适配为统一 [KeepAliveWorkSource]。 */
internal class NovelKeepAliveWorkSource(
    private val coordinator: NovelTranslationCoordinator,
) : KeepAliveWorkSource {
    private val progressUnitsLock = SynchronizedObject()
    private val progressUnits = NovelTranslationProgressUnits()

    override val sourceId: String = SOURCE_ID

    override val changes: Flow<Unit> = combine(
        coordinator.activeTasks,
        coordinator.readLaterQueue,
    ) { _, _ -> }

    override val userInitiated: SharedFlow<Unit>
        get() = coordinator.userInitiated

    override fun hasActiveWorkNow(): Boolean {
        val queue = coordinator.readLaterQueue.value
        val tasks = coordinator.activeTasks.value
        return queue != null || tasks.any { it.state.totalChunks > 0 }
    }

    override fun currentProgress(): KeepAliveProgress? {
        val tasks = coordinator.activeTasks.value
        val queue = coordinator.readLaterQueue.value
        val content = novelTranslationNotificationContent(tasks, queue) ?: return null
        val units = synchronized(progressUnitsLock) {
            progressUnits.update(tasks)
        }
        val workIds = buildSet {
            tasks.forEach { add("novel:${it.key.novelId}:${it.key.targetLanguage}:${it.key.mode.name}") }
            if (queue != null) add("novel:read_later")
        }
        val deepLink = content.currentTask?.key?.let { key ->
            "pixiv://novels/${key.novelId}?translation=${encodeSimpleUriSegment(key.targetLanguage)}"
        }
        return KeepAliveProgress(
            activeWorkIds = workIds,
            progressPermille = content.progress,
            shortText = content.shortText,
            segmentCount = content.segmentCount,
            completedUnits = units.completed,
            totalUnits = units.total,
            taskCount = maxOf(1, content.taskCount),
            titleHint = content.currentTask?.title ?: content.mode.name,
            deepLinkUri = deepLink,
            resolveTexts = {
                val (title, text) = content.texts()
                KeepAliveNotificationTexts(title = title, text = text)
            },
        )
    }

    override fun pauseForBackgroundLimit() {
        coordinator.pauseAll(NovelTranslationInterruptReason.BACKGROUND_LIMIT)
    }

    override fun resumeAfterBackgroundLimit() {
        coordinator.resumeInterrupted(NovelTranslationInterruptReason.BACKGROUND_LIMIT)
    }

    override fun stopAllFromNotification() {
        coordinator.stopAll()
    }

    companion object {
        const val SOURCE_ID = "novel_translation"
    }
}

/** 将 [MangaTranslationCoordinator] 整部批量翻译任务适配为统一 [KeepAliveWorkSource]。 */
internal class MangaKeepAliveWorkSource(
    private val coordinator: MangaTranslationCoordinator,
) : KeepAliveWorkSource {
    override val sourceId: String = SOURCE_ID

    override val changes: Flow<Unit> = coordinator.batchTasks.map { }

    override val userInitiated: SharedFlow<Unit>
        get() = coordinator.userInitiated

    override fun hasActiveWorkNow(): Boolean =
        coordinator.batchTasks.value.values.any { it.isRunning }

    override fun currentProgress(): KeepAliveProgress? {
        val running = coordinator.batchTasks.value.values.filter { it.isRunning }
        if (running.isEmpty()) return null
        val workIds = running.mapTo(LinkedHashSet()) { "manga:${it.illustId}:${it.targetLanguage}" }
        if (running.size == 1) {
            return singleBatchProgress(running.single(), workIds)
        }
        val totalPages = running.sumOf { it.totalPages.coerceAtLeast(1) }
        val completedPages = running.sumOf { it.completedPages.coerceIn(0, it.totalPages) }
        val permille = (completedPages.toLong() * NOVEL_TRANSLATION_NOTIFICATION_PROGRESS_MAX / totalPages)
            .coerceIn(0L, NOVEL_TRANSLATION_NOTIFICATION_PROGRESS_MAX.toLong())
            .toInt()
        val shortText = "${permille / 10}%"
        return KeepAliveProgress(
            activeWorkIds = workIds,
            progressPermille = permille,
            shortText = shortText,
            segmentCount = 1,
            completedUnits = completedPages.toLong(),
            totalUnits = totalPages.toLong().coerceAtLeast(1L),
            taskCount = running.size,
            titleHint = "manga_multi:${running.size}",
            deepLinkUri = null,
            resolveTexts = {
                KeepAliveNotificationTexts(
                    title = getString(RStrings.ai_translation_notification_translating_multiple, running.size),
                    text = shortText,
                )
            },
        )
    }

    private fun singleBatchProgress(
        batch: MangaBatchTaskState,
        workIds: Set<String>,
    ): KeepAliveProgress {
        val total = batch.totalPages.coerceAtLeast(1)
        val completed = batch.completedPages.coerceIn(0, total)
        val permille = (completed.toLong() * NOVEL_TRANSLATION_NOTIFICATION_PROGRESS_MAX / total)
            .coerceIn(0L, NOVEL_TRANSLATION_NOTIFICATION_PROGRESS_MAX.toLong())
            .toInt()
        val shortText = "$completed/$total"
        val segments = total.takeIf { it in 2..10 } ?: 1
        return KeepAliveProgress(
            activeWorkIds = workIds,
            progressPermille = permille,
            shortText = shortText,
            segmentCount = segments,
            completedUnits = completed.toLong(),
            totalUnits = total.toLong(),
            taskCount = 1,
            titleHint = batch.title,
            deepLinkUri = "pixiv://illusts/${batch.illustId}",
            resolveTexts = {
                KeepAliveNotificationTexts(
                    title = batch.title,
                    text = getString(RStrings.manga_batch_notification_progress, completed, total),
                )
            },
        )
    }

    override fun pauseForBackgroundLimit() {
        coordinator.pauseAllForBackgroundLimit()
    }

    override fun resumeAfterBackgroundLimit() {
        coordinator.resumeAfterBackgroundLimit()
    }

    override fun stopAllFromNotification() {
        coordinator.stopAllBatchTranslations()
    }

    companion object {
        const val SOURCE_ID = "manga_translation"
    }
}

/** 轻量跨平台查询参数编码（避免直接依赖 `android.net.Uri.encode`）。 */
private fun encodeSimpleUriSegment(value: String): String = buildString(value.length) {
    for (ch in value) {
        if (ch.isLetterOrDigit() || ch == '-' || ch == '_' || ch == '.' || ch == '~') {
            append(ch)
        } else {
            val bytes = ch.toString().encodeToByteArray()
            for (b in bytes) {
                val hex = (b.toInt() and 0xFF).toString(16).uppercase().padStart(2, '0')
                append('%')
                append(hex)
            }
        }
    }
}

internal fun KeepAliveProgress?.resolveTextsOrDefault(): KeepAliveNotificationTexts =
    this?.resolveTexts?.invoke() ?: KeepAliveNotificationTexts(
        title = getString(RStrings.ai_translation_notification_channel_progress),
        text = null,
    )

@Single
fun provideKeepAliveCoordinatorRegistry(
    novelCoordinator: NovelTranslationCoordinator,
    mangaCoordinator: MangaTranslationCoordinator,
): KeepAliveCoordinatorRegistry = KeepAliveCoordinatorRegistry(
    initialSources = listOf(
        NovelKeepAliveWorkSource(novelCoordinator),
        MangaKeepAliveWorkSource(mangaCoordinator),
    ),
)
