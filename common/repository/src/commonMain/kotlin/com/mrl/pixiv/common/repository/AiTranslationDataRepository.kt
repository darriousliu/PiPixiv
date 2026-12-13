package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.datasource.local.dao.MangaTranslationStorageSummary
import com.mrl.pixiv.common.datasource.local.dao.NovelTranslationChunkStorageSummary
import com.mrl.pixiv.common.datasource.local.dao.NovelTranslationStorageSummary
import com.mrl.pixiv.common.repository.manga.MangaTranslationCoordinator
import com.mrl.pixiv.common.repository.manga.MangaTranslationRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import org.koin.core.annotation.Single

/** 当前账号稍后读队列的状态计数概览。 */
data class NovelReadLaterQueueSummary(
    val totalCount: Int = 0,
    val savedCount: Int = 0,
    val pendingCount: Int = 0,
    val runningCount: Int = 0,
    val readyCount: Int = 0,
    val failedCount: Int = 0,
)

/** 翻译数据与 AI 用量管理页的聚合实时快照。 */
data class AiTranslationDataSnapshot(
    val translations: NovelTranslationStorageSummary = NovelTranslationStorageSummary(),
    val mangaTranslations: MangaTranslationStorageSummary = MangaTranslationStorageSummary(),
    val drafts: NovelTranslationChunkStorageSummary = NovelTranslationChunkStorageSummary(),
    val storyBibles: NovelStoryBibleSummary = NovelStoryBibleSummary(),
    val readLater: NovelReadLaterQueueSummary = NovelReadLaterQueueSummary(),
    val hasActiveTasks: Boolean = false,
    val hasActiveNovelTasks: Boolean = false,
    val usage: AiUsageOverview = AiUsageOverview(),
) {
    /** 本地小说译文、漫画译文与断点草稿合计近似占用字节数。 */
    val totalTranslationBytes: Long
        get() = translations.approxBytes + mangaTranslations.approxBytes + drafts.approxBytes

    /** 是否存在任何本地小说/漫画译文、草稿或正在进行的翻译任务可供清理。 */
    val hasDeletableTranslations: Boolean
        get() = translations.translationCount > 0 ||
            mangaTranslations.pageCount > 0 ||
            drafts.chunkCount > 0 ||
            hasActiveTasks
}

/** 汇总小说与漫画翻译本地存储、术语表、稍后读队列与 AI 用量统计，并提供安全的一键清理/重置能力。 */
@Single
class AiTranslationDataRepository(
    private val translationRepository: NovelTranslationRepository,
    private val mangaTranslationRepository: MangaTranslationRepository,
    private val storyBibleRepository: NovelStoryBibleRepository,
    private val coordinator: NovelTranslationCoordinator,
    private val mangaCoordinator: MangaTranslationCoordinator,
    private val readLaterRepository: NovelReadLaterRepository,
    private val usageRepository: AiUsageRepository,
) {
    private data class LocalStorageTuple(
        val translations: NovelTranslationStorageSummary,
        val mangaTranslations: MangaTranslationStorageSummary,
        val drafts: NovelTranslationChunkStorageSummary,
        val storyBibles: NovelStoryBibleSummary,
    )

    private data class ActiveQueueTuple(
        val readLater: NovelReadLaterQueueSummary,
        val hasActiveTasks: Boolean,
        val hasActiveNovelTasks: Boolean,
    )

    fun observeSnapshot(): Flow<AiTranslationDataSnapshot> {
        val localStorageFlow = combine(
            translationRepository.observeTranslationStorageSummary(),
            mangaTranslationRepository.observeStorageSummary(),
            translationRepository.observeChunkStorageSummary(),
            storyBibleRepository.observeSummary(),
        ) { translations, mangaTranslations, drafts, storyBibles ->
            LocalStorageTuple(
                translations = translations,
                mangaTranslations = mangaTranslations,
                drafts = drafts,
                storyBibles = storyBibles,
            )
        }

        val readLaterSummaryFlow = combine(
            readLaterRepository.observeItems(),
            coordinator.hasActiveWork,
            mangaCoordinator.hasActiveWork,
        ) { items, hasActiveNovelWork, hasActiveMangaWork ->
            val summary = NovelReadLaterQueueSummary(
                totalCount = items.size,
                savedCount = items.count { it.state == NovelReadLaterState.SAVED },
                pendingCount = items.count { it.state == NovelReadLaterState.PENDING },
                runningCount = items.count { it.state == NovelReadLaterState.RUNNING },
                readyCount = items.count { it.state == NovelReadLaterState.READY },
                failedCount = items.count { it.state == NovelReadLaterState.FAILED },
            )
            ActiveQueueTuple(
                readLater = summary,
                hasActiveTasks = hasActiveNovelWork || hasActiveMangaWork,
                hasActiveNovelTasks = hasActiveNovelWork,
            )
        }

        return combine(
            localStorageFlow,
            readLaterSummaryFlow,
            usageRepository.observeOverview(),
        ) { storage, queue, usage ->
            AiTranslationDataSnapshot(
                translations = storage.translations,
                mangaTranslations = storage.mangaTranslations,
                drafts = storage.drafts,
                storyBibles = storage.storyBibles,
                readLater = queue.readLater,
                hasActiveTasks = queue.hasActiveTasks,
                hasActiveNovelTasks = queue.hasActiveNovelTasks,
                usage = usage,
            )
        }
    }

    /**
     * 一键删除本地全部已完成译文（含小说与漫画）及断点草稿。
     *
     * 会先停止所有进行中的小说与漫画翻译任务并等待收尾，清空内存与数据库缓存，
     * 并将当前账号稍后读队列中已标记为「已就绪」的条目回退为「已保存」，
     * 避免误显示已译好或自动重译消耗额度；术语表与 AI 用量统计不受影响。
     */
    suspend fun deleteAllTranslations() {
        coordinator.deleteAllTranslations()
        mangaCoordinator.deleteAllTranslations()
        readLaterRepository.downgradeAllReadyToSaved()
    }

    /** 仅清理全部未完成的断点续译草稿，保留已完成译文、术语表与用量统计。 */
    suspend fun clearAllChunkDrafts() {
        coordinator.clearAllChunkDrafts()
    }

    /** 清空全部作品与系列术语表（含自动提炼与手动编辑词条），不影响译文与用量统计。 */
    suspend fun clearAllStoryBibles() {
        storyBibleRepository.clearAll()
    }

    /** 重置本机累计 AI 用量统计，不影响本地译文与术语表。 */
    suspend fun resetUsageStats() {
        usageRepository.resetStats()
    }
}
