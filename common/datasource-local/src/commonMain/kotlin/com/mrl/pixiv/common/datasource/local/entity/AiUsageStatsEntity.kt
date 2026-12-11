package com.mrl.pixiv.common.datasource.local.entity

import androidx.room3.Entity

/**
 * 按服务商与模型聚合的本机 AI 用量统计实体。
 *
 * 仅在当前设备本地持久化，不纳入备份导入导出。
 */
@Entity(
    tableName = "ai_usage_stats",
    primaryKeys = ["provider", "model"],
)
data class AiUsageStatsEntity(
    val provider: String,
    val model: String,
    val requestCount: Long,
    val successCount: Long,
    val failureCount: Long,
    val inputTokens: Long,
    val outputTokens: Long,
    val totalTokens: Long,
    val cachedInputTokens: Long,
    val reasoningTokens: Long,
    val usageReportedCount: Long,
    val sourceChars: Long,
    val outputChars: Long,
    val updatedAtMillis: Long,
)
