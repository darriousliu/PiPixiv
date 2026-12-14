package com.mrl.pixiv.common.datasource.local.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import com.mrl.pixiv.common.datasource.local.entity.NovelTranslationChunkEntity
import com.mrl.pixiv.common.datasource.local.entity.NovelTranslationEntity
import kotlinx.coroutines.flow.Flow

/** 本地已完成译文缓存的聚合统计快照。 */
data class NovelTranslationStorageSummary(
    val translationCount: Int = 0,
    val distinctNovelCount: Int = 0,
    val languageCount: Int = 0,
    val totalChars: Long = 0L,
    val approxBytes: Long = 0L,
)

/** 本地断点续译草稿分片的聚合统计快照。 */
data class NovelTranslationChunkStorageSummary(
    val draftNovelCount: Int = 0,
    val chunkCount: Int = 0,
    val approxBytes: Long = 0L,
)

@Dao
interface NovelTranslationDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: NovelTranslationEntity)

    @Query(
        "SELECT * FROM novel_translation WHERE novelId = :novelId AND targetLanguage = :targetLanguage LIMIT 1"
    )
    suspend fun getByNovelIdAndLanguage(
        novelId: Long,
        targetLanguage: String
    ): NovelTranslationEntity?

    @Query(
        "DELETE FROM novel_translation WHERE novelId = :novelId AND targetLanguage = :targetLanguage"
    )
    suspend fun deleteByNovelIdAndLanguage(
        novelId: Long,
        targetLanguage: String
    )

    @Query(
        """
        SELECT
            COUNT(*) AS translationCount,
            COUNT(DISTINCT novelId) AS distinctNovelCount,
            COUNT(DISTINCT targetLanguage) AS languageCount,
            COALESCE(SUM(LENGTH(translatedText) + LENGTH(translatedTitle) + LENGTH(translatedCaption)), 0) AS totalChars,
            COALESCE(
                SUM(
                    LENGTH(CAST(translatedText AS BLOB)) +
                    LENGTH(CAST(translatedTitle AS BLOB)) +
                    LENGTH(CAST(translatedCaption AS BLOB))
                ),
                0
            ) AS approxBytes
        FROM novel_translation
        WHERE translatedText != '' OR translatedTitle != '' OR translatedCaption != ''
        """
    )
    fun observeTranslationStorageSummary(): Flow<NovelTranslationStorageSummary>

    @Query(
        """
        SELECT
            COUNT(DISTINCT novelId || ':' || targetLanguage) AS draftNovelCount,
            COUNT(*) AS chunkCount,
            COALESCE(SUM(LENGTH(CAST(translatedText AS BLOB))), 0) AS approxBytes
        FROM novel_translation_chunk
        """
    )
    fun observeChunkStorageSummary(): Flow<NovelTranslationChunkStorageSummary>

    @Query("DELETE FROM novel_translation")
    suspend fun deleteAllTranslations()

    @Query("DELETE FROM novel_translation_chunk")
    suspend fun deleteAllChunks()

    @Query(
        """
        SELECT * FROM novel_translation_chunk
        WHERE novelId = :novelId AND targetLanguage = :targetLanguage
        ORDER BY chunkIndex ASC
        """
    )
    suspend fun getChunks(novelId: Long, targetLanguage: String): List<NovelTranslationChunkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChunk(entity: NovelTranslationChunkEntity)

    @Query("DELETE FROM novel_translation_chunk WHERE novelId = :novelId AND targetLanguage = :targetLanguage")
    suspend fun deleteChunks(novelId: Long, targetLanguage: String)

    @Query("DELETE FROM novel_translation_chunk WHERE updatedAtMillis < :cutoffMillis")
    suspend fun deleteChunksUpdatedBefore(cutoffMillis: Long)

    @Transaction
    suspend fun upsertAndDeleteChunks(entity: NovelTranslationEntity) {
        upsert(entity)
        deleteChunks(entity.novelId, entity.targetLanguage)
    }

    @Transaction
    suspend fun deleteWithChunks(novelId: Long, targetLanguage: String) {
        deleteByNovelIdAndLanguage(novelId, targetLanguage)
        deleteChunks(novelId, targetLanguage)
    }

    @Transaction
    suspend fun deleteAllTranslationsAndChunks() {
        deleteAllTranslations()
        deleteAllChunks()
    }
}
