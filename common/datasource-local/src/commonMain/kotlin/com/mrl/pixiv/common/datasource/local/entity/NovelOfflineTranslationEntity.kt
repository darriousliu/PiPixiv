package com.mrl.pixiv.common.datasource.local.entity

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Index

/**
 * 小说离线或混合（AI 前缀 + 离线尾部）译文缓存表。
 *
 * 与在线表 `novel_translation` 物理隔离，不纳入本地应用备份导出；
 * `PURE_OFFLINE` 与 `MIXED` 共用主键 `(novelId, targetLanguage)`，后写覆盖前写。
 */
@Entity(
    tableName = "novel_offline_translation",
    primaryKeys = ["novelId", "targetLanguage"],
    indices = [
        Index(value = ["lastAccessedAtMillis"]),
    ],
)
data class NovelOfflineTranslationEntity(
    val novelId: Long,
    val targetLanguage: String,
    val engineId: String,
    val modelId: String,
    /** `"PURE_OFFLINE"` 或 `"MIXED"`。 */
    val composition: String,
    /** `MIXED` 模式下离线译文起始段落序号（用于阅读页渲染分隔提示）；纯离线时为 -1。 */
    @ColumnInfo(defaultValue = "-1")
    val mixedBoundaryParagraphIndex: Int = -1,
    val sourceMd5: String,
    val translatedText: String,
    @ColumnInfo(defaultValue = "''")
    val translatedTitle: String = "",
    @ColumnInfo(defaultValue = "''")
    val translatedCaption: String = "",
    val updatedAtMillis: Long,
    val lastAccessedAtMillis: Long,
)
