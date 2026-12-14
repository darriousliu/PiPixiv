package com.mrl.pixiv.common.datasource.local.entity

import androidx.room3.Entity

/**
 * 小说翻译术语表 / Story Bible 持久化实体。
 *
 * [scopeKey] 以 `"series:<seriesId>"`（系列级）或 `"novel:<novelId>"`（单篇级）标识作用域。
 */
@Entity(
    tableName = "novel_story_bible",
    primaryKeys = ["scopeKey", "targetLanguage"],
)
data class NovelStoryBibleEntity(
    val scopeKey: String,
    val targetLanguage: String,
    val glossaryJson: String,
    val summaryTail: String,
    val updatedAtMillis: Long,
)
