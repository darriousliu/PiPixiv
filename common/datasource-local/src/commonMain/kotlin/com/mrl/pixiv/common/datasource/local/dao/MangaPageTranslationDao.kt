package com.mrl.pixiv.common.datasource.local.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import com.mrl.pixiv.common.datasource.local.entity.MangaPageTranslationEntity
import kotlinx.coroutines.flow.Flow

/** 漫画译文缓存占用概览。 */
data class MangaTranslationStorageSummary(
    val pageCount: Int = 0,
    val distinctIllustCount: Int = 0,
    val approxBytes: Long = 0L,
)

@Dao
interface MangaPageTranslationDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MangaPageTranslationEntity)

    @Query(
        """
        SELECT * FROM manga_page_translation
        WHERE illustId = :illustId
          AND pageIndex = :pageIndex
          AND targetLanguage = :targetLanguage
          AND engineTier = :engineTier
        LIMIT 1
        """
    )
    suspend fun get(
        illustId: Long,
        pageIndex: Int,
        targetLanguage: String,
        engineTier: String,
    ): MangaPageTranslationEntity?

    @Query(
        """
        SELECT * FROM manga_page_translation
        WHERE illustId = :illustId
          AND targetLanguage = :targetLanguage
          AND engineTier = :engineTier
        ORDER BY pageIndex ASC
        """
    )
    suspend fun getForIllust(
        illustId: Long,
        targetLanguage: String,
        engineTier: String,
    ): List<MangaPageTranslationEntity>

    @Query(
        """
        UPDATE manga_page_translation
        SET lastAccessedAtMillis = :lastAccessedAtMillis
        WHERE illustId = :illustId
          AND pageIndex = :pageIndex
          AND targetLanguage = :targetLanguage
          AND engineTier = :engineTier
        """
    )
    suspend fun touchLastAccessed(
        illustId: Long,
        pageIndex: Int,
        targetLanguage: String,
        engineTier: String,
        lastAccessedAtMillis: Long,
    )

    @Query(
        """
        DELETE FROM manga_page_translation
        WHERE illustId = :illustId
          AND pageIndex = :pageIndex
          AND targetLanguage = :targetLanguage
          AND engineTier = :engineTier
        """
    )
    suspend fun deletePage(
        illustId: Long,
        pageIndex: Int,
        targetLanguage: String,
        engineTier: String,
    )

    @Query("DELETE FROM manga_page_translation WHERE illustId = :illustId")
    suspend fun deleteIllust(illustId: Long)

    @Query("DELETE FROM manga_page_translation WHERE lastAccessedAtMillis < :cutoffMillis")
    suspend fun deleteExpiredBefore(cutoffMillis: Long)

    @Query(
        """
        DELETE FROM manga_page_translation
        WHERE rowid NOT IN (
            SELECT rowid FROM manga_page_translation
            ORDER BY lastAccessedAtMillis DESC, updatedAtMillis DESC
            LIMIT :maxEntries
        )
        """
    )
    suspend fun pruneToLimit(maxEntries: Int)

    @Query("DELETE FROM manga_page_translation")
    suspend fun deleteAll()

    @Query(
        """
        SELECT
            COUNT(*) AS pageCount,
            COUNT(DISTINCT illustId) AS distinctIllustCount,
            COALESCE(SUM(LENGTH(CAST(blocksJson AS BLOB))), 0) AS approxBytes
        FROM manga_page_translation
        """
    )
    fun observeStorageSummary(): Flow<MangaTranslationStorageSummary>
}
