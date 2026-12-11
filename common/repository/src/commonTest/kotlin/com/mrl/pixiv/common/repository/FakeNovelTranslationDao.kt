package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.datasource.local.dao.NovelTranslationChunkStorageSummary
import com.mrl.pixiv.common.datasource.local.dao.NovelTranslationDao
import com.mrl.pixiv.common.datasource.local.dao.NovelTranslationStorageSummary
import com.mrl.pixiv.common.datasource.local.entity.NovelTranslationChunkEntity
import com.mrl.pixiv.common.datasource.local.entity.NovelTranslationEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

internal class FakeNovelTranslationDao : NovelTranslationDao {
    private val entities = linkedMapOf<Pair<Long, String>, NovelTranslationEntity>()
    private val chunks = mutableMapOf<Triple<Long, String, Int>, NovelTranslationChunkEntity>()
    private val translationSummary = MutableStateFlow(NovelTranslationStorageSummary())
    private val chunkSummary = MutableStateFlow(NovelTranslationChunkStorageSummary())

    override suspend fun upsert(entity: NovelTranslationEntity) {
        entities[entity.novelId to entity.targetLanguage] = entity
        publishSummaries()
    }

    override suspend fun getByNovelIdAndLanguage(
        novelId: Long,
        targetLanguage: String,
    ): NovelTranslationEntity? = entities[novelId to targetLanguage]

    override suspend fun deleteByNovelIdAndLanguage(
        novelId: Long,
        targetLanguage: String,
    ) {
        entities.remove(novelId to targetLanguage)
        publishSummaries()
    }

    override fun observeTranslationStorageSummary(): Flow<NovelTranslationStorageSummary> = translationSummary

    override fun observeChunkStorageSummary(): Flow<NovelTranslationChunkStorageSummary> = chunkSummary

    override suspend fun deleteAllTranslations() {
        entities.clear()
        publishSummaries()
    }

    override suspend fun deleteAllChunks() {
        chunks.clear()
        publishSummaries()
    }

    override suspend fun getChunks(novelId: Long, targetLanguage: String): List<NovelTranslationChunkEntity> {
        return chunks.values
            .filter { it.novelId == novelId && it.targetLanguage == targetLanguage }
            .sortedBy { it.chunkIndex }
    }

    override suspend fun upsertChunk(entity: NovelTranslationChunkEntity) {
        chunks[Triple(entity.novelId, entity.targetLanguage, entity.chunkIndex)] = entity
        publishSummaries()
    }

    override suspend fun deleteChunks(novelId: Long, targetLanguage: String) {
        chunks.values.removeAll { it.novelId == novelId && it.targetLanguage == targetLanguage }
        publishSummaries()
    }

    override suspend fun deleteChunksUpdatedBefore(cutoffMillis: Long) {
        chunks.values.removeAll { it.updatedAtMillis < cutoffMillis }
        publishSummaries()
    }

    private fun publishSummaries() {
        val valid = entities.values.filter {
            it.translatedText.isNotEmpty() || it.translatedTitle.isNotEmpty() || it.translatedCaption.isNotEmpty()
        }
        translationSummary.value = NovelTranslationStorageSummary(
            translationCount = valid.size,
            distinctNovelCount = valid.map { it.novelId }.distinct().size,
            languageCount = valid.map { it.targetLanguage }.distinct().size,
            totalChars = valid.sumOf {
                (it.translatedText.length + it.translatedTitle.length + it.translatedCaption.length).toLong()
            },
            approxBytes = valid.sumOf {
                it.translatedText.encodeToByteArray().size.toLong() +
                    it.translatedTitle.encodeToByteArray().size.toLong() +
                    it.translatedCaption.encodeToByteArray().size.toLong()
            },
        )
        chunkSummary.value = NovelTranslationChunkStorageSummary(
            draftNovelCount = chunks.values.map { it.novelId to it.targetLanguage }.distinct().size,
            chunkCount = chunks.size,
            approxBytes = chunks.values.sumOf { it.translatedText.encodeToByteArray().size.toLong() },
        )
    }
}
