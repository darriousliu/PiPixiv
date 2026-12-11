package com.mrl.pixiv.common.datasource.local.dao

import androidx.room3.Dao
import androidx.room3.Query
import androidx.room3.Upsert
import com.mrl.pixiv.common.datasource.local.entity.NovelOfflineTranslationEntity
import kotlinx.coroutines.flow.Flow

/** 小说离线/混合译文缓存占用汇总。 */
data class NovelOfflineTranslationStorageSummary(
    val novelCount: Int = 0,
    val totalBytes: Long = 0L,
)

@Dao
interface NovelOfflineTranslationDao {
    @Upsert
    suspend fun upsert(entity: NovelOfflineTranslationEntity)

    @Query(
        """
        SELECT * FROM novel_offline_translation
        WHERE novelId = :novelId AND targetLanguage = :targetLanguage
        LIMIT 1
        """
    )
    suspend fun getByNovelIdAndLanguage(
        novelId: Long,
        targetLanguage: String,
    ): NovelOfflineTranslationEntity?

    @Query(
        """
        UPDATE novel_offline_translation
        SET lastAccessedAtMillis = :lastAccessedAtMillis
        WHERE novelId = :novelId AND targetLanguage = :targetLanguage
        """
    )
    suspend fun touchLastAccessed(
        novelId: Long,
        targetLanguage: String,
        lastAccessedAtMillis: Long,
    )

    @Query(
        """
        DELETE FROM novel_offline_translation
        WHERE novelId = :novelId AND targetLanguage = :targetLanguage
        """
    )
    suspend fun delete(
        novelId: Long,
        targetLanguage: String,
    )

    /** 清理超过保留期未访问的缓存记录。 */
    @Query("DELETE FROM novel_offline_translation WHERE lastAccessedAtMillis < :cutoffMillis")
    suspend fun deleteExpiredBefore(cutoffMillis: Long)

    /** 按最近访问时间真 LRU 裁剪，仅保留最近访问的 [maxEntries] 篇。 */
    @Query(
        """
        DELETE FROM novel_offline_translation
        WHERE rowid NOT IN (
            SELECT rowid FROM novel_offline_translation
            ORDER BY lastAccessedAtMillis DESC
            LIMIT :maxEntries
        )
        """
    )
    suspend fun pruneToLimit(maxEntries: Int)

    @Query("DELETE FROM novel_offline_translation")
    suspend fun deleteAll()

    @Query(
        """
        SELECT
            COUNT(*) AS novelCount,
            COALESCE(
                SUM(
                    LENGTH(CAST(translatedText AS BLOB)) +
                    LENGTH(CAST(translatedTitle AS BLOB)) +
                    LENGTH(CAST(translatedCaption AS BLOB))
                ),
                0
            ) AS totalBytes
        FROM novel_offline_translation
        """
    )
    fun observeStorageSummary(): Flow<NovelOfflineTranslationStorageSummary>
}
