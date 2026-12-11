package com.mrl.pixiv.common.repository

import co.touchlab.kermit.Logger
import com.mrl.pixiv.common.ai.AiTokenUsage
import com.mrl.pixiv.common.data.setting.AiProvider
import com.mrl.pixiv.common.datasource.local.dao.AiUsageDao
import com.mrl.pixiv.common.datasource.local.entity.AiUsageStatsEntity
import com.mrl.pixiv.common.util.currentTimeMillis
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.koin.core.annotation.Single

/** AI 调用用量记录回调，用于解耦翻译服务与数据库持久化，便于单元测试。 */
fun interface AiUsageRecorder {
    suspend fun recordCall(
        provider: AiProvider,
        model: String,
        success: Boolean,
        usage: AiTokenUsage?,
        sourceChars: Long,
        outputChars: Long,
    )
}

/** 单个「服务商 + 模型」维度的累计 AI 用量统计。 */
data class AiModelUsageStat(
    val provider: AiProvider,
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
) {
    /** 至少有一次调用从服务端返回了真实 Token 用量。 */
    val hasReportedTokens: Boolean
        get() = usageReportedCount > 0L && (totalTokens > 0L || inputTokens > 0L || outputTokens > 0L)
}

/** 本机累计 AI 用量总览（跨账号共享、仅本机保留、可一键重置）。 */
data class AiUsageOverview(
    val totalRequests: Long = 0L,
    val successRequests: Long = 0L,
    val failedRequests: Long = 0L,
    val inputTokens: Long = 0L,
    val outputTokens: Long = 0L,
    val totalTokens: Long = 0L,
    val cachedInputTokens: Long = 0L,
    val reasoningTokens: Long = 0L,
    val usageReportedRequests: Long = 0L,
    val sourceChars: Long = 0L,
    val outputChars: Long = 0L,
    val completedNovelsCount: Long = 0L,
    val statsSinceMillis: Long? = null,
    val modelBreakdowns: List<AiModelUsageStat> = emptyList(),
) {
    /** 是否已有任意可展示的 Token 数据。 */
    val hasReportedTokens: Boolean
        get() = usageReportedRequests > 0L && (totalTokens > 0L || inputTokens > 0L || outputTokens > 0L)

    /** 是否存在任何可重置的累计统计数据。 */
    val hasAnyStats: Boolean
        get() = totalRequests > 0L || completedNovelsCount > 0L || modelBreakdowns.isNotEmpty()
}

@Single
class AiUsageRepository(
    private val dao: AiUsageDao,
) : AiUsageRecorder {
    private val writeMutex = Mutex()

    fun observeOverview(): Flow<AiUsageOverview> {
        return combine(dao.observeModelStats(), dao.observeMeta()) { rows, meta ->
            val models = rows.map { it.toDomain() }
            AiUsageOverview(
                totalRequests = models.sumOf { it.requestCount },
                successRequests = models.sumOf { it.successCount },
                failedRequests = models.sumOf { it.failureCount },
                inputTokens = models.sumOf { it.inputTokens },
                outputTokens = models.sumOf { it.outputTokens },
                totalTokens = models.sumOf { it.totalTokens },
                cachedInputTokens = models.sumOf { it.cachedInputTokens },
                reasoningTokens = models.sumOf { it.reasoningTokens },
                usageReportedRequests = models.sumOf { it.usageReportedCount },
                sourceChars = models.sumOf { it.sourceChars },
                outputChars = models.sumOf { it.outputChars },
                completedNovelsCount = meta?.completedNovelsCount ?: 0L,
                statsSinceMillis = meta?.statsSinceMillis,
                modelBreakdowns = models,
            )
        }
    }

    override suspend fun recordCall(
        provider: AiProvider,
        model: String,
        success: Boolean,
        usage: AiTokenUsage?,
        sourceChars: Long,
        outputChars: Long,
    ) {
        val normalizedModel = model.trim().ifEmpty { "unknown" }
        val reportedUsage = usage?.takeIf { it.hasAnyTokens }
        try {
            writeMutex.withLock {
                dao.recordUsage(
                    provider = provider.name,
                    model = normalizedModel,
                    success = success,
                    inputTokens = reportedUsage?.inputTokens ?: 0L,
                    outputTokens = reportedUsage?.outputTokens ?: 0L,
                    totalTokens = reportedUsage?.resolvedTotalTokens ?: 0L,
                    cachedInputTokens = reportedUsage?.cachedInputTokens ?: 0L,
                    reasoningTokens = reportedUsage?.reasoningTokens ?: 0L,
                    usageReported = reportedUsage != null,
                    sourceChars = sourceChars.coerceAtLeast(0L),
                    outputChars = outputChars.coerceAtLeast(0L),
                    nowMillis = currentTimeMillis(),
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Logger.w(error, tag = "AiUsageRepository") { "Failed to record AI usage statistics" }
        }
    }

    /** 记录一次全新的整篇小说正文翻译完成（不含命中本地缓存的读取）。 */
    suspend fun recordCompletedNovelTranslation() {
        try {
            writeMutex.withLock {
                dao.recordCompletedNovelTranslation(currentTimeMillis())
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Logger.w(error, tag = "AiUsageRepository") { "Failed to record completed novel translation count" }
        }
    }

    /** 清空全部本机累计 AI 用量，并将统计起始时间刷新为当前时刻。 */
    suspend fun resetStats() {
        writeMutex.withLock {
            dao.resetAll(currentTimeMillis())
        }
    }
}

private fun AiUsageStatsEntity.toDomain(): AiModelUsageStat {
    return AiModelUsageStat(
        provider = runCatching { enumValueOf<AiProvider>(provider) }
            .getOrDefault(AiProvider.OPENAI),
        model = model,
        requestCount = requestCount,
        successCount = successCount,
        failureCount = failureCount,
        inputTokens = inputTokens,
        outputTokens = outputTokens,
        totalTokens = totalTokens,
        cachedInputTokens = cachedInputTokens,
        reasoningTokens = reasoningTokens,
        usageReportedCount = usageReportedCount,
        sourceChars = sourceChars,
        outputChars = outputChars,
        updatedAtMillis = updatedAtMillis,
    )
}
