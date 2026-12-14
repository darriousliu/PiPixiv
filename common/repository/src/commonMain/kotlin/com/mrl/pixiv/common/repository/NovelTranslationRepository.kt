package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.data.setting.AiProvider
import com.mrl.pixiv.common.datasource.local.dao.NovelTranslationChunkStorageSummary
import com.mrl.pixiv.common.datasource.local.dao.NovelTranslationDao
import com.mrl.pixiv.common.datasource.local.dao.NovelTranslationStorageSummary
import com.mrl.pixiv.common.datasource.local.entity.NovelTranslationChunkEntity
import com.mrl.pixiv.common.datasource.local.entity.NovelTranslationEntity
import com.mrl.pixiv.common.util.currentTimeMillis
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.koin.core.annotation.Single
import kotlin.time.Duration.Companion.days

private const val CHUNK_DRAFT_RETENTION_DAYS = 30

data class NovelTranslationCache(
    val targetLanguage: String,
    val provider: AiProvider,
    val model: String,
    val configFingerprint: String,
    val sourceMd5: String,
    val translatedText: String,
    val translatedTitle: String = "",
    val translatedCaption: String = "",
    val metadataSourceMd5: String = "",
)

data class NovelTranslationChunkDraft(
    val chunkIndex: Int,
    val chunkCount: Int,
    val provider: AiProvider,
    val model: String,
    val configFingerprint: String,
    val sourceMd5: String,
    val chunkPlanVersion: Int,
    val translatedText: String,
)

@Single
class NovelTranslationRepository(
    private val dao: NovelTranslationDao
) {
    private val writeMutex = Mutex()

    suspend fun getTranslation(
        novelId: Long,
        targetLanguage: String,
    ): NovelTranslationCache? {
        return dao.getByNovelIdAndLanguage(
            novelId = novelId,
            targetLanguage = targetLanguage,
        )?.toDomain()
    }

    suspend fun getChunkDrafts(novelId: Long, targetLanguage: String): List<NovelTranslationChunkDraft> {
        return dao.getChunks(novelId, targetLanguage).map { it.toDomain() }
    }

    suspend fun saveChunkDraft(
        novelId: Long,
        targetLanguage: String,
        draft: NovelTranslationChunkDraft,
    ) {
        dao.upsertChunk(
            NovelTranslationChunkEntity(
                novelId = novelId,
                targetLanguage = targetLanguage,
                chunkIndex = draft.chunkIndex,
                chunkCount = draft.chunkCount,
                provider = draft.provider.name,
                model = draft.model,
                configFingerprint = draft.configFingerprint,
                sourceMd5 = draft.sourceMd5,
                chunkPlanVersion = draft.chunkPlanVersion,
                translatedText = draft.translatedText,
                updatedAtMillis = currentTimeMillis(),
            )
        )
    }

    suspend fun deleteChunkDrafts(novelId: Long, targetLanguage: String) {
        dao.deleteChunks(novelId, targetLanguage)
    }

    suspend fun deleteStaleChunkDrafts() {
        val cutoffMillis = currentTimeMillis() - CHUNK_DRAFT_RETENTION_DAYS.days.inWholeMilliseconds
        dao.deleteChunksUpdatedBefore(cutoffMillis)
    }

    suspend fun saveTranslation(
        novelId: Long,
        targetLanguage: String,
        provider: AiProvider,
        model: String,
        configFingerprint: String,
        sourceMd5: String,
        translatedText: String,
    ) {
        writeMutex.withLock {
            val existing = dao.getByNovelIdAndLanguage(
                novelId = novelId,
                targetLanguage = targetLanguage,
            )
            val preserveMetadata = existing.matchesConfiguration(
                provider = provider.name,
                model = model,
                configFingerprint = configFingerprint,
            )
            dao.upsertAndDeleteChunks(
                NovelTranslationEntity(
                    novelId = novelId,
                    targetLanguage = targetLanguage,
                    provider = provider.name,
                    model = model,
                    configFingerprint = configFingerprint,
                    sourceMd5 = sourceMd5,
                    translatedText = translatedText,
                    updatedAtMillis = currentTimeMillis(),
                    translatedTitle = existing?.translatedTitle
                        ?.takeIf { preserveMetadata }
                        .orEmpty(),
                    translatedCaption = existing?.translatedCaption
                        ?.takeIf { preserveMetadata }
                        .orEmpty(),
                    metadataSourceMd5 = existing?.metadataSourceMd5
                        ?.takeIf { preserveMetadata }
                        .orEmpty(),
                )
            )
        }
    }

    suspend fun saveMetadataTranslation(
        novelId: Long,
        targetLanguage: String,
        provider: AiProvider,
        model: String,
        configFingerprint: String,
        metadataSourceMd5: String,
        translatedTitle: String,
        translatedCaption: String,
    ) {
        writeMutex.withLock {
            val existing = dao.getByNovelIdAndLanguage(
                novelId = novelId,
                targetLanguage = targetLanguage,
            )
            val preserveBody = existing.matchesConfiguration(
                provider = provider.name,
                model = model,
                configFingerprint = configFingerprint,
            )
            dao.upsert(
                NovelTranslationEntity(
                    novelId = novelId,
                    targetLanguage = targetLanguage,
                    provider = provider.name,
                    model = model,
                    configFingerprint = configFingerprint,
                    sourceMd5 = existing?.sourceMd5
                        ?.takeIf { preserveBody }
                        .orEmpty(),
                    translatedText = existing?.translatedText
                        ?.takeIf { preserveBody }
                        .orEmpty(),
                    updatedAtMillis = currentTimeMillis(),
                    translatedTitle = translatedTitle,
                    translatedCaption = translatedCaption,
                    metadataSourceMd5 = metadataSourceMd5,
                )
            )
        }
    }

    suspend fun deleteTranslation(
        novelId: Long,
        targetLanguage: String,
    ) {
        dao.deleteWithChunks(
            novelId = novelId,
            targetLanguage = targetLanguage,
        )
    }

    fun observeTranslationStorageSummary(): Flow<NovelTranslationStorageSummary> =
        dao.observeTranslationStorageSummary()

    fun observeChunkStorageSummary(): Flow<NovelTranslationChunkStorageSummary> =
        dao.observeChunkStorageSummary()

    /** 清空全部本地已完成译文与未完成断点草稿。 */
    suspend fun deleteAllTranslationsAndChunks() {
        writeMutex.withLock {
            dao.deleteAllTranslationsAndChunks()
        }
    }

    /** 仅清空全部未完成的断点续译草稿分片。 */
    suspend fun deleteAllChunkDrafts() {
        writeMutex.withLock {
            dao.deleteAllChunks()
        }
    }
}

private fun NovelTranslationChunkEntity.toDomain(): NovelTranslationChunkDraft {
    return NovelTranslationChunkDraft(
        chunkIndex = chunkIndex,
        chunkCount = chunkCount,
        provider = runCatching { enumValueOf<AiProvider>(provider) }
            .getOrDefault(AiProvider.OPENAI),
        model = model,
        configFingerprint = configFingerprint,
        sourceMd5 = sourceMd5,
        chunkPlanVersion = chunkPlanVersion,
        translatedText = translatedText,
    )
}

private fun NovelTranslationEntity.toDomain(): NovelTranslationCache {
    return NovelTranslationCache(
        targetLanguage = targetLanguage,
        provider = runCatching { enumValueOf<AiProvider>(provider) }
            .getOrDefault(AiProvider.OPENAI),
        model = model,
        configFingerprint = configFingerprint,
        sourceMd5 = sourceMd5,
        translatedText = translatedText,
        translatedTitle = translatedTitle,
        translatedCaption = translatedCaption,
        metadataSourceMd5 = metadataSourceMd5,
    )
}

private fun NovelTranslationEntity?.matchesConfiguration(
    provider: String,
    model: String,
    configFingerprint: String,
): Boolean = this != null &&
        this.provider == provider &&
        this.model == model &&
        this.configFingerprint == configFingerprint
