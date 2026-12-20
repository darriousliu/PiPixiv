package com.mrl.pixiv.common.datasource.local.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import com.mrl.pixiv.common.datasource.local.entity.IllustHistoryEntity
import com.mrl.pixiv.common.datasource.local.entity.NovelHistoryEntity
import kotlinx.coroutines.flow.Flow

/** 本地浏览历史表的轻量版本签名，用于判断统计摘要缓存是否需要重算。 */
data class BrowsingHistorySignature(
    val count: Int = 0,
    val minViewedAtMillis: Long = 0L,
    val maxViewedAtMillis: Long = 0L,
)

@Dao
interface BrowsingHistoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertIllust(entity: IllustHistoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertIllusts(entities: List<IllustHistoryEntity>)

    @Query(
        """
        SELECT * FROM browsing_history_illust
        WHERE userId = :userId
        ORDER BY viewedAtMillis DESC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun getIllusts(userId: Long, limit: Int, offset: Int): List<IllustHistoryEntity>

    @Query(
        """
        SELECT * FROM browsing_history_illust
        WHERE userId = :userId
        ORDER BY viewedAtMillis DESC
        """
    )
    suspend fun getAllIllusts(userId: Long): List<IllustHistoryEntity>

    @Query("SELECT COUNT(*) FROM browsing_history_illust WHERE userId = :userId")
    suspend fun countIllusts(userId: Long): Int

    @Query("SELECT COUNT(*) FROM browsing_history_illust WHERE userId = :userId")
    fun observeIllustCount(userId: Long): Flow<Int>

    @Query(
        """
        SELECT
            COUNT(*) AS count,
            COALESCE(MIN(viewedAtMillis), 0) AS minViewedAtMillis,
            COALESCE(MAX(viewedAtMillis), 0) AS maxViewedAtMillis
        FROM browsing_history_illust
        WHERE userId = :userId
        """
    )
    fun observeIllustSignature(userId: Long): Flow<BrowsingHistorySignature>

    @Query("DELETE FROM browsing_history_illust WHERE userId = :userId")
    suspend fun clearIllusts(userId: Long)

    @Query(
        """
        DELETE FROM browsing_history_illust
        WHERE userId = :userId
        AND illustId NOT IN (
            SELECT illustId FROM browsing_history_illust
            WHERE userId = :userId
            ORDER BY viewedAtMillis DESC
            LIMIT :maxEntries
        )
        """
    )
    suspend fun pruneIllusts(userId: Long, maxEntries: Int)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNovel(entity: NovelHistoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNovels(entities: List<NovelHistoryEntity>)

    @Query(
        """
        SELECT * FROM browsing_history_novel
        WHERE userId = :userId
        ORDER BY viewedAtMillis DESC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun getNovels(userId: Long, limit: Int, offset: Int): List<NovelHistoryEntity>

    @Query(
        """
        SELECT * FROM browsing_history_novel
        WHERE userId = :userId
        ORDER BY viewedAtMillis DESC
        """
    )
    suspend fun getAllNovels(userId: Long): List<NovelHistoryEntity>

    @Query("SELECT COUNT(*) FROM browsing_history_novel WHERE userId = :userId")
    suspend fun countNovels(userId: Long): Int

    @Query("SELECT COUNT(*) FROM browsing_history_novel WHERE userId = :userId")
    fun observeNovelCount(userId: Long): Flow<Int>

    @Query(
        """
        SELECT
            COUNT(*) AS count,
            COALESCE(MIN(viewedAtMillis), 0) AS minViewedAtMillis,
            COALESCE(MAX(viewedAtMillis), 0) AS maxViewedAtMillis
        FROM browsing_history_novel
        WHERE userId = :userId
        """
    )
    fun observeNovelSignature(userId: Long): Flow<BrowsingHistorySignature>

    @Query("DELETE FROM browsing_history_novel WHERE userId = :userId")
    suspend fun clearNovels(userId: Long)

    @Query(
        """
        DELETE FROM browsing_history_novel
        WHERE userId = :userId
        AND novelId NOT IN (
            SELECT novelId FROM browsing_history_novel
            WHERE userId = :userId
            ORDER BY viewedAtMillis DESC
            LIMIT :maxEntries
        )
        """
    )
    suspend fun pruneNovels(userId: Long, maxEntries: Int)
}
