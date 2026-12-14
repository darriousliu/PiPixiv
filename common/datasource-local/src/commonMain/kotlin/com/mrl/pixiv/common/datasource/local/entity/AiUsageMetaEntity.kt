package com.mrl.pixiv.common.datasource.local.entity

import androidx.room3.Entity

/**
 * 本机 AI 用量统计元数据（单行记录，固定主键 [id] = 1）。
 *
 * 记录统计起始/上次重置时间以及累计完成的整篇小说翻译次数，仅本机保留，不纳入备份。
 */
@Entity(
    tableName = "ai_usage_meta",
    primaryKeys = ["id"],
)
data class AiUsageMetaEntity(
    val id: Int = SINGLETON_ID,
    val statsSinceMillis: Long,
    val completedNovelsCount: Long,
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}
