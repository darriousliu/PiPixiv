package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.datasource.local.dao.NovelTranslationChunkStorageSummary
import com.mrl.pixiv.common.datasource.local.dao.NovelTranslationStorageSummary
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
    val drafts: NovelTranslationChunkStorageSummary = NovelTranslationChunkStorageSummary(),
    val storyBibles: NovelStoryBibleSummary = NovelStoryBibleSummary(),
    val readLater: NovelReadLaterQueueSummary = NovelReadLaterQueueSummary(),
    val hasActiveTasks: Boolean = false,
    val usage: AiUsageOverview = AiUsageOverview(),
) {
    /** 本地译文与草稿合计近似占用字节数。 */
    val totalTranslationBytes: Long
        get() = translations.approxBytes + drafts.approxBytes

    /** 是否存在任何本地译文、草稿或正在进行的翻译任务可供清理。 */
    val hasDeletableTranslations: Boolean
        get() = translations.translationCount > 0 || drafts.chunkCount > 0 || hasActiveTasks
}

/** 汇总小说翻译本地存储、术语表、稍后读队列与 AI 用量统计，并提供安全的一键清理/重置能力。 */
@Single
class AiTranslationDataRepository(
    private val translationRepository: NovelTranslationRepository,
    private val storyBibleRepository: NovelStoryBibleRepository,
    private val coordinator: NovelTranslationCoordinator,
    private val readLaterRepository: NovelReadLaterRepository,
    private val usageRepository: AiUsageRepository,
) {
    fun observeSnapshot(): Flow<AiTranslationDataSnapshot> {
        val localStorageFlow = combine(
            translationRepository.observeTranslationStorageSummary(),
            translationRepository.observeChunkStorageSummary(),
            storyBibleRepository.observeSummary(),
        ) { translations, drafts, storyBibles ->
            Triple(translations, drafts, storyBibles)
        }

        val readLaterSummaryFlow = combine(
            readLaterRepository.observeItems(),
            coordinator.hasActiveWork,
        ) { items, hasActiveWork ->
            val summary = NovelReadLaterQueueSummary(
                totalCount = items.size,
                savedCount = items.count { it.state == NovelReadLaterState.SAVED },
                pendingCount = items.count { it.state == NovelReadLaterState.PENDING },
                runningCount = items.count { it.state == NovelReadLaterState.RUNNING },
                readyCount = items.count { it.state == NovelReadLaterState.READY },
                failedCount = items.count { it.state == NovelReadLaterState.FAILED },
            )
            summary to hasActiveWork
        }

        return combine(
            localStorageFlow,
            readLaterSummaryFlow,
            usageRepository.observeOverview(),
        ) { (translations, drafts, storyBibles), (readLater, hasActiveWork), usage ->
            AiTranslationDataSnapshot(
                translations = translations,
                drafts = drafts,
                storyBibles = storyBibles,
                readLater = readLater,
                hasActiveTasks = hasActiveWork,
                usage = usage,
            )
        }
    }

    /**
     * 一键删除本地全部已完成译文与断点草稿。
     *
     * 会先停止所有进行中的翻译任务，并将当前账号稍后读队列中已标记为「已就绪」的条目回退为「已保存」，
     * 避免误显示已译好或自动重译消耗额度；术语表与 AI 用量统计不受影响。
     */
    suspend fun deleteAllTranslations() {
        coordinator.deleteAllTranslations()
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
