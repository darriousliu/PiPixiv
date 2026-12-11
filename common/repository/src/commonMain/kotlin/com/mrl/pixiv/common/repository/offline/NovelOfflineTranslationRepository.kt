package com.mrl.pixiv.common.repository.offline

import com.mrl.pixiv.common.data.translation.NovelOfflineComposition
import com.mrl.pixiv.common.datasource.local.dao.NovelOfflineTranslationDao
import com.mrl.pixiv.common.datasource.local.dao.NovelOfflineTranslationStorageSummary
import com.mrl.pixiv.common.datasource.local.entity.NovelOfflineTranslationEntity
import com.mrl.pixiv.common.util.currentTimeMillis
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.koin.core.annotation.Single
import kotlin.time.Duration.Companion.days

/** 领域层小说离线/混合译文缓存对象。 */
data class NovelOfflineTranslationCache(
    val novelId: Long,
    val targetLanguage: String,
    val engineId: String,
    val modelId: String,
    val composition: NovelOfflineComposition,
    val mixedBoundaryParagraphIndex: Int,
    val sourceMd5: String,
    val translatedText: String,
    val translatedTitle: String = "",
    val translatedCaption: String = "",
    val updatedAtMillis: Long = 0L,
    val lastAccessedAtMillis: Long = 0L,
)

/**
 * 小说离线/混合译文仓库（底层读写 `novel_offline_translation`，不污染在线 `novel_translation` 表）。
 */
class NovelOfflineTranslationRepository internal constructor(
    private val dao: NovelOfflineTranslationDao,
    private val nowProvider: () -> Long = { currentTimeMillis() },
) {
    private val writeMutex = Mutex()

    suspend fun getTranslation(
        novelId: Long,
        targetLanguage: String,
    ): NovelOfflineTranslationCache? {
        val entity = dao.getByNovelIdAndLanguage(novelId, targetLanguage) ?: return null
        val now = nowProvider()
        // 节流刷新最近访问时间，保证 30 天 + 200 篇上限为真 LRU 淘汰。
        if (now - entity.lastAccessedAtMillis >= TOUCH_THROTTLE_MILLIS) {
            try {
                dao.touchLastAccessed(novelId, targetLanguage, now)
            } catch (_: Exception) {
                // LRU 访问时间更新失败不影响本次缓存读取。
            }
        }
        return entity.toDomain()
    }

    suspend fun saveTranslation(
        novelId: Long,
        targetLanguage: String,
        engineId: String,
        modelId: String,
        composition: NovelOfflineComposition,
        mixedBoundaryParagraphIndex: Int,
        sourceMd5: String,
        translatedText: String,
        translatedTitle: String = "",
        translatedCaption: String = "",
    ) {
        val now = nowProvider()
        writeMutex.withLock {
            dao.upsert(
                NovelOfflineTranslationEntity(
                    novelId = novelId,
                    targetLanguage = targetLanguage,
                    engineId = engineId,
                    modelId = modelId,
                    composition = composition.name,
                    mixedBoundaryParagraphIndex = if (composition == NovelOfflineComposition.MIXED) {
                        mixedBoundaryParagraphIndex.coerceAtLeast(0)
                    } else {
                        -1
                    },
                    sourceMd5 = sourceMd5,
                    translatedText = translatedText,
                    translatedTitle = translatedTitle,
                    translatedCaption = translatedCaption,
                    updatedAtMillis = now,
                    lastAccessedAtMillis = now,
                )
            )
        }
    }

    suspend fun deleteTranslation(
        novelId: Long,
        targetLanguage: String,
    ) {
        writeMutex.withLock {
            dao.delete(novelId, targetLanguage)
        }
    }

    suspend fun deleteAll() {
        writeMutex.withLock {
            dao.deleteAll()
        }
    }

    /** 启动异步清理：先按 30 天未访问清理，再按 200 篇真 LRU 裁剪上限。 */
    suspend fun evictStale() {
        val cutoffMillis = nowProvider() - RETENTION_DAYS.days.inWholeMilliseconds
        writeMutex.withLock {
            dao.deleteExpiredBefore(cutoffMillis)
            dao.pruneToLimit(MAX_CACHED_NOVELS)
        }
    }

    fun observeStorageSummary(): Flow<NovelOfflineTranslationStorageSummary> =
        dao.observeStorageSummary()

    companion object {
        const val RETENTION_DAYS = 30
        const val MAX_CACHED_NOVELS = 200
        private const val TOUCH_THROTTLE_MILLIS = 60_000L
    }
}

@Single
fun provideNovelOfflineTranslationRepository(
    dao: NovelOfflineTranslationDao,
): NovelOfflineTranslationRepository = NovelOfflineTranslationRepository(dao = dao)

private fun NovelOfflineTranslationEntity.toDomain(): NovelOfflineTranslationCache =
    NovelOfflineTranslationCache(
        novelId = novelId,
        targetLanguage = targetLanguage,
        engineId = engineId,
        modelId = modelId,
        composition = runCatching { NovelOfflineComposition.valueOf(composition) }
            .getOrDefault(NovelOfflineComposition.PURE_OFFLINE),
        mixedBoundaryParagraphIndex = mixedBoundaryParagraphIndex,
        sourceMd5 = sourceMd5,
        translatedText = translatedText,
        translatedTitle = translatedTitle,
        translatedCaption = translatedCaption,
        updatedAtMillis = updatedAtMillis,
        lastAccessedAtMillis = lastAccessedAtMillis,
    )
