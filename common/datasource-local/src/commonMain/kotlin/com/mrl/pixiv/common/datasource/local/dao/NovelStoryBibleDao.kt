package com.mrl.pixiv.common.datasource.local.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import com.mrl.pixiv.common.datasource.local.entity.NovelStoryBibleEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface NovelStoryBibleDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: NovelStoryBibleEntity)

    @Query(
        "SELECT * FROM novel_story_bible WHERE scopeKey = :scopeKey AND targetLanguage = :targetLanguage LIMIT 1"
    )
    suspend fun get(
        scopeKey: String,
        targetLanguage: String,
    ): NovelStoryBibleEntity?

    @Query(
        "SELECT * FROM novel_story_bible WHERE scopeKey = :scopeKey AND targetLanguage = :targetLanguage LIMIT 1"
    )
    fun observe(
        scopeKey: String,
        targetLanguage: String,
    ): Flow<NovelStoryBibleEntity?>

    @Query(
        "DELETE FROM novel_story_bible WHERE scopeKey = :scopeKey AND targetLanguage = :targetLanguage"
    )
    suspend fun delete(
        scopeKey: String,
        targetLanguage: String,
    )

    @Query("SELECT * FROM novel_story_bible ORDER BY updatedAtMillis DESC")
    fun observeAll(): Flow<List<NovelStoryBibleEntity>>

    @Query("DELETE FROM novel_story_bible")
    suspend fun deleteAll()
}
