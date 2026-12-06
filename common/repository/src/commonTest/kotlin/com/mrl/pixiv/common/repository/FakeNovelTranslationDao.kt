package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.datasource.local.dao.NovelTranslationDao
import com.mrl.pixiv.common.datasource.local.entity.NovelTranslationChunkEntity
import com.mrl.pixiv.common.datasource.local.entity.NovelTranslationEntity

internal class FakeNovelTranslationDao : NovelTranslationDao {
    private var entity: NovelTranslationEntity? = null
    private val chunks = mutableMapOf<Triple<Long, String, Int>, NovelTranslationChunkEntity>()

    override suspend fun upsert(entity: NovelTranslationEntity) {
        this.entity = entity
    }

    override suspend fun getByNovelIdAndLanguage(
        novelId: Long,
        targetLanguage: String,
    ): NovelTranslationEntity? = entity?.takeIf {
        it.novelId == novelId &&
                it.targetLanguage == targetLanguage
    }

    override suspend fun deleteByNovelIdAndLanguage(
        novelId: Long,
        targetLanguage: String,
    ) {
        if (getByNovelIdAndLanguage(novelId, targetLanguage) != null) {
            entity = null
        }
    }

    override suspend fun getChunks(novelId: Long, targetLanguage: String): List<NovelTranslationChunkEntity> {
        return chunks.values
            .filter { it.novelId == novelId && it.targetLanguage == targetLanguage }
            .sortedBy { it.chunkIndex }
    }

    override suspend fun upsertChunk(entity: NovelTranslationChunkEntity) {
        chunks[Triple(entity.novelId, entity.targetLanguage, entity.chunkIndex)] = entity
    }

    override suspend fun deleteChunks(novelId: Long, targetLanguage: String) {
        chunks.values.removeAll { it.novelId == novelId && it.targetLanguage == targetLanguage }
    }

    override suspend fun deleteChunksUpdatedBefore(cutoffMillis: Long) {
        chunks.values.removeAll { it.updatedAtMillis < cutoffMillis }
    }
}
