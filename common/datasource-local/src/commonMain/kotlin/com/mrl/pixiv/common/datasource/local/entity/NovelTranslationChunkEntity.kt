package com.mrl.pixiv.common.datasource.local.entity

import androidx.room3.Entity

@Entity(
    tableName = "novel_translation_chunk",
    primaryKeys = ["novelId", "targetLanguage", "chunkIndex"],
)
data class NovelTranslationChunkEntity(
    val novelId: Long,
    val targetLanguage: String,
    val chunkIndex: Int,
    val chunkCount: Int,
    val provider: String,
    val model: String,
    val configFingerprint: String,
    val sourceMd5: String,
    val chunkPlanVersion: Int,
    val translatedText: String,
    val updatedAtMillis: Long,
)
