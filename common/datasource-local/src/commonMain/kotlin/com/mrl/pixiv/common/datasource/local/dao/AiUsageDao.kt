package com.mrl.pixiv.common.datasource.local.dao

import androidx.room3.Dao
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Transaction
import com.mrl.pixiv.common.datasource.local.entity.AiUsageMetaEntity
import com.mrl.pixiv.common.datasource.local.entity.AiUsageStatsEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AiUsageDao {
    @Query(
        """
        SELECT * FROM ai_usage_stats
        ORDER BY totalTokens DESC, requestCount DESC, updatedAtMillis DESC
        """
    )
    fun observeModelStats(): Flow<List<AiUsageStatsEntity>>

    @Query("SELECT * FROM ai_usage_meta WHERE id = ${AiUsageMetaEntity.SINGLETON_ID} LIMIT 1")
    fun observeMeta(): Flow<AiUsageMetaEntity?>

    @Query("SELECT * FROM ai_usage_stats WHERE provider = :provider AND model = :model LIMIT 1")
    suspend fun getModelStat(provider: String, model: String): AiUsageStatsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertModelStat(entity: AiUsageStatsEntity)

    @Query("SELECT * FROM ai_usage_meta WHERE id = ${AiUsageMetaEntity.SINGLETON_ID} LIMIT 1")
    suspend fun getMeta(): AiUsageMetaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMeta(entity: AiUsageMetaEntity)

    @Query("DELETE FROM ai_usage_stats")
    suspend fun deleteAllModelStats()

    /** 原子累加单次 AI 调用的请求、Token 与字符统计，并在首次记录时写入统计起始时间。 */
    @Transaction
    suspend fun recordUsage(
        provider: String,
        model: String,
        success: Boolean,
        inputTokens: Long,
        outputTokens: Long,
        totalTokens: Long,
        cachedInputTokens: Long,
        reasoningTokens: Long,
        usageReported: Boolean,
        sourceChars: Long,
        outputChars: Long,
        nowMillis: Long,
    ) {
        val current = getModelStat(provider, model)
        val updated = AiUsageStatsEntity(
            provider = provider,
            model = model,
            requestCount = (current?.requestCount ?: 0L) + 1L,
            successCount = (current?.successCount ?: 0L) + if (success) 1L else 0L,
            failureCount = (current?.failureCount ?: 0L) + if (success) 0L else 1L,
            inputTokens = (current?.inputTokens ?: 0L) + inputTokens.coerceAtLeast(0L),
            outputTokens = (current?.outputTokens ?: 0L) + outputTokens.coerceAtLeast(0L),
            totalTokens = (current?.totalTokens ?: 0L) + totalTokens.coerceAtLeast(0L),
            cachedInputTokens = (current?.cachedInputTokens ?: 0L) + cachedInputTokens.coerceAtLeast(0L),
            reasoningTokens = (current?.reasoningTokens ?: 0L) + reasoningTokens.coerceAtLeast(0L),
            usageReportedCount = (current?.usageReportedCount ?: 0L) + if (usageReported) 1L else 0L,
            sourceChars = (current?.sourceChars ?: 0L) + sourceChars.coerceAtLeast(0L),
            outputChars = (current?.outputChars ?: 0L) + outputChars.coerceAtLeast(0L),
            updatedAtMillis = nowMillis,
        )
        upsertModelStat(updated)

        if (getMeta() == null) {
            upsertMeta(
                AiUsageMetaEntity(
                    id = AiUsageMetaEntity.SINGLETON_ID,
                    statsSinceMillis = nowMillis,
                    completedNovelsCount = 0L,
                )
            )
        }
    }

    /** 原子递增累计完成翻译的小说篇数。 */
    @Transaction
    suspend fun recordCompletedNovelTranslation(nowMillis: Long) {
        val current = getMeta()
        upsertMeta(
            AiUsageMetaEntity(
                id = AiUsageMetaEntity.SINGLETON_ID,
                statsSinceMillis = current?.statsSinceMillis ?: nowMillis,
                completedNovelsCount = (current?.completedNovelsCount ?: 0L) + 1L,
            )
        )
    }

    /** 清空所有按模型汇总的 AI 用量并重置统计起始时间与累计完成篇数。 */
    @Transaction
    suspend fun resetAll(nowMillis: Long) {
        deleteAllModelStats()
        upsertMeta(
            AiUsageMetaEntity(
                id = AiUsageMetaEntity.SINGLETON_ID,
                statsSinceMillis = nowMillis,
                completedNovelsCount = 0L,
            )
        )
    }
}
