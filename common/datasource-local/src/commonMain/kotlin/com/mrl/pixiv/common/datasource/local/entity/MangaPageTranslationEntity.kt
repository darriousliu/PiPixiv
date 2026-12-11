package com.mrl.pixiv.common.datasource.local.entity

import androidx.room3.ColumnInfo
import androidx.room3.Entity
import androidx.room3.Index
import kotlinx.serialization.Serializable

/**
 * 漫画单页译文缓存表。
 *
 * 仅存放结构化译文与 0..1 相对整页坐标，属于可再生缓存，不纳入本地应用备份导出。
 */
@Entity(
    tableName = "manga_page_translation",
    primaryKeys = ["illustId", "pageIndex", "targetLanguage", "engineTier"],
    indices = [Index(value = ["lastAccessedAtMillis"])],
)
@Serializable
data class MangaPageTranslationEntity(
    val illustId: Long,
    val pageIndex: Int,
    val targetLanguage: String,
    /** "ONLINE_AI" 或 "OFFLINE"。 */
    val engineTier: String,
    /** "VLM"、"OCR_ONLINE_TEXT" 或 "OFFLINE"。 */
    val mode: String,
    val provider: String,
    val model: String,
    val configFingerprint: String,
    /** 从 Pixiv 原图 URL 提取的上传时间戳（防作者替换同尺寸原图漏失效）。 */
    @ColumnInfo(defaultValue = "''")
    val imageRevision: String = "",
    /** 翻译时解码输入图的像素宽度（仅用于长宽比自检与调试）。 */
    val sourceImageWidth: Int,
    /** 翻译时解码输入图的像素高度（仅用于长宽比自检与调试）。 */
    val sourceImageHeight: Int,
    /** 结构化译文块 JSON（严格使用 0..1 相对整页归一化坐标）。 */
    val blocksJson: String,
    val updatedAtMillis: Long,
    val lastAccessedAtMillis: Long,
)
