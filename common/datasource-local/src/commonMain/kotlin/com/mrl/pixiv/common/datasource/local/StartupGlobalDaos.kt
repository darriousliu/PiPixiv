package com.mrl.pixiv.common.datasource.local

import com.mrl.pixiv.common.datasource.local.dao.AiUsageDao
import com.mrl.pixiv.common.datasource.local.dao.BlockContentDao
import com.mrl.pixiv.common.datasource.local.dao.DownloadDao
import com.mrl.pixiv.common.datasource.local.dao.MangaPageTranslationDao
import com.mrl.pixiv.common.datasource.local.dao.NovelOfflineTranslationDao
import com.mrl.pixiv.common.datasource.local.dao.NovelStoryBibleDao
import com.mrl.pixiv.common.datasource.local.dao.NovelTranslationDao
import com.mrl.pixiv.common.datasource.local.entity.AiUsageMetaEntity
import com.mrl.pixiv.common.datasource.local.entity.AiUsageStatsEntity
import com.mrl.pixiv.common.datasource.local.entity.BlockCommentEntity
import com.mrl.pixiv.common.datasource.local.entity.BlockIllustEntity
import com.mrl.pixiv.common.datasource.local.entity.BlockNovelEntity
import com.mrl.pixiv.common.datasource.local.entity.BlockTagEntity
import com.mrl.pixiv.common.datasource.local.entity.BlockUserEntity
import com.mrl.pixiv.common.datasource.local.entity.DownloadEntity
import com.mrl.pixiv.common.datasource.local.entity.MangaPageTranslationEntity
import com.mrl.pixiv.common.datasource.local.entity.NovelOfflineTranslationEntity
import com.mrl.pixiv.common.datasource.local.entity.NovelStoryBibleEntity
import com.mrl.pixiv.common.datasource.local.entity.NovelTranslationChunkEntity
import com.mrl.pixiv.common.datasource.local.entity.NovelTranslationEntity
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

// Resolve the Room DAOs only when startup has selected and opened the final database.
internal class StartupDownloadDao(private val provider: GlobalDatabaseProvider) : DownloadDao {
    private suspend fun dao() = provider.awaitOpen().downloadDao()

    override suspend fun insert(entity: DownloadEntity) = dao().insert(entity)

    override suspend fun insertAll(entities: List<DownloadEntity>) = dao().insertAll(entities)

    override suspend fun update(entity: DownloadEntity) = dao().update(entity)

    override suspend fun updateProgress(illustId: Long, index: Int, progress: Float) =
        dao().updateProgress(illustId, index, progress)

    override suspend fun updateActiveAttempt(
        illustId: Long,
        index: Int,
        createTime: Long,
        status: Int,
        progress: Float?,
        filePath: String?,
        fileUri: String?,
    ): Int = dao().updateActiveAttempt(illustId, index, createTime, status, progress, filePath, fileUri)

    override suspend fun delete(entity: DownloadEntity) = dao().delete(entity)

    override suspend fun deleteAll() = dao().deleteAll()

    override fun getAllDownloads() = flow { emitAll(dao().getAllDownloads()) }

    override fun getDownloadsByStatus(status: Int) = flow { emitAll(dao().getDownloadsByStatus(status)) }

    override suspend fun getDownload(illustId: Long, index: Int): DownloadEntity? =
        dao().getDownload(illustId, index)
}

internal class StartupNovelTranslationDao(private val provider: GlobalDatabaseProvider) : NovelTranslationDao {
    private suspend fun dao() = provider.awaitOpen().novelTranslationDao()

    override suspend fun upsert(entity: NovelTranslationEntity) = dao().upsert(entity)

    override suspend fun getByNovelIdAndLanguage(novelId: Long, targetLanguage: String): NovelTranslationEntity? =
        dao().getByNovelIdAndLanguage(novelId, targetLanguage)

    override suspend fun deleteByNovelIdAndLanguage(novelId: Long, targetLanguage: String) =
        dao().deleteByNovelIdAndLanguage(novelId, targetLanguage)

    override fun observeTranslationStorageSummary() = flow { emitAll(dao().observeTranslationStorageSummary()) }

    override fun observeChunkStorageSummary() = flow { emitAll(dao().observeChunkStorageSummary()) }

    override suspend fun deleteAllTranslations() = dao().deleteAllTranslations()

    override suspend fun deleteAllChunks() = dao().deleteAllChunks()

    override suspend fun getChunks(novelId: Long, targetLanguage: String) =
        dao().getChunks(novelId, targetLanguage)

    override suspend fun upsertChunk(entity: NovelTranslationChunkEntity) = dao().upsertChunk(entity)

    override suspend fun deleteChunks(novelId: Long, targetLanguage: String) =
        dao().deleteChunks(novelId, targetLanguage)

    override suspend fun deleteChunksUpdatedBefore(cutoffMillis: Long) =
        dao().deleteChunksUpdatedBefore(cutoffMillis)

    override suspend fun upsertAndDeleteChunks(entity: NovelTranslationEntity) =
        dao().upsertAndDeleteChunks(entity)

    override suspend fun deleteWithChunks(novelId: Long, targetLanguage: String) =
        dao().deleteWithChunks(novelId, targetLanguage)

    override suspend fun deleteAllTranslationsAndChunks() = dao().deleteAllTranslationsAndChunks()
}

internal class StartupNovelStoryBibleDao(private val provider: GlobalDatabaseProvider) : NovelStoryBibleDao {
    private suspend fun dao() = provider.awaitOpen().novelStoryBibleDao()

    override suspend fun upsert(entity: NovelStoryBibleEntity) = dao().upsert(entity)

    override suspend fun get(scopeKey: String, targetLanguage: String): NovelStoryBibleEntity? =
        dao().get(scopeKey, targetLanguage)

    override fun observe(scopeKey: String, targetLanguage: String) =
        flow { emitAll(dao().observe(scopeKey, targetLanguage)) }

    override suspend fun delete(scopeKey: String, targetLanguage: String) =
        dao().delete(scopeKey, targetLanguage)

    override fun observeAll() = flow { emitAll(dao().observeAll()) }

    override suspend fun deleteAll() = dao().deleteAll()
}

internal class StartupAiUsageDao(private val provider: GlobalDatabaseProvider) : AiUsageDao {
    private suspend fun dao() = provider.awaitOpen().aiUsageDao()

    override fun observeModelStats() = flow { emitAll(dao().observeModelStats()) }

    override fun observeMeta() = flow { emitAll(dao().observeMeta()) }

    override suspend fun getModelStat(provider: String, model: String) = dao().getModelStat(provider, model)

    override suspend fun upsertModelStat(entity: AiUsageStatsEntity) = dao().upsertModelStat(entity)

    override suspend fun getMeta() = dao().getMeta()

    override suspend fun upsertMeta(entity: AiUsageMetaEntity) = dao().upsertMeta(entity)

    override suspend fun deleteAllModelStats() = dao().deleteAllModelStats()

    override suspend fun recordUsage(
        provider: String,
        model: String,
        success: Boolean,
        inputTokens: Long,
        outputTokens: Long,
        totalTokens: Long,
        cachedInputTokens: Long,
        reasoningTokens: Long,
        usageReported: Boolean,
        sourceChars: Long,
        outputChars: Long,
        nowMillis: Long,
    ) = dao().recordUsage(
        provider = provider,
        model = model,
        success = success,
        inputTokens = inputTokens,
        outputTokens = outputTokens,
        totalTokens = totalTokens,
        cachedInputTokens = cachedInputTokens,
        reasoningTokens = reasoningTokens,
        usageReported = usageReported,
        sourceChars = sourceChars,
        outputChars = outputChars,
        nowMillis = nowMillis,
    )

    override suspend fun recordCompletedNovelTranslation(nowMillis: Long) =
        dao().recordCompletedNovelTranslation(nowMillis)

    override suspend fun resetAll(nowMillis: Long) = dao().resetAll(nowMillis)
}

internal class StartupBlockContentDao(private val provider: GlobalDatabaseProvider) : BlockContentDao {
    private suspend fun dao() = provider.awaitOpen().blockContentDao()

    override suspend fun insertMissingIllusts(entities: List<BlockIllustEntity>) = dao().insertMissingIllusts(entities)

    override suspend fun insertMissingNovels(entities: List<BlockNovelEntity>) = dao().insertMissingNovels(entities)

    override suspend fun insertMissingUsers(entities: List<BlockUserEntity>) = dao().insertMissingUsers(entities)

    override suspend fun insertMissingTags(entities: List<BlockTagEntity>) = dao().insertMissingTags(entities)

    override suspend fun insertMissingComments(entities: List<BlockCommentEntity>) = dao().insertMissingComments(entities)

    override suspend fun insertMissing(
        illusts: List<BlockIllustEntity>,
        novels: List<BlockNovelEntity>,
        users: List<BlockUserEntity>,
        tags: List<BlockTagEntity>,
        comments: List<BlockCommentEntity>,
    ) = dao().insertMissing(illusts, novels, users, tags, comments)

    override suspend fun upsertIllust(entity: BlockIllustEntity) = dao().upsertIllust(entity)

    override suspend fun upsertIllusts(entities: List<BlockIllustEntity>) = dao().upsertIllusts(entities)

    override suspend fun deleteIllust(illustId: Long) = dao().deleteIllust(illustId)

    override suspend fun clearIllusts() = dao().clearIllusts()

    override suspend fun getAllIllusts() = dao().getAllIllusts()

    override fun observeIllusts() = flow { emitAll(dao().observeIllusts()) }

    override suspend fun upsertNovel(entity: BlockNovelEntity) = dao().upsertNovel(entity)

    override suspend fun upsertNovels(entities: List<BlockNovelEntity>) = dao().upsertNovels(entities)

    override suspend fun deleteNovel(novelId: Long) = dao().deleteNovel(novelId)

    override suspend fun clearNovels() = dao().clearNovels()

    override suspend fun getAllNovels() = dao().getAllNovels()

    override fun observeNovels() = flow { emitAll(dao().observeNovels()) }

    override suspend fun upsertUser(entity: BlockUserEntity) = dao().upsertUser(entity)

    override suspend fun upsertUsers(entities: List<BlockUserEntity>) = dao().upsertUsers(entities)

    override suspend fun deleteUser(userId: Long) = dao().deleteUser(userId)

    override suspend fun deleteUsers(userIds: List<Long>) = dao().deleteUsers(userIds)

    override suspend fun clearUsers() = dao().clearUsers()

    override suspend fun getAllUsers() = dao().getAllUsers()

    override fun observeUsers() = flow { emitAll(dao().observeUsers()) }

    override suspend fun upsertTag(entity: BlockTagEntity) = dao().upsertTag(entity)

    override suspend fun upsertTags(entities: List<BlockTagEntity>) = dao().upsertTags(entities)

    override suspend fun deleteTag(tag: String) = dao().deleteTag(tag)

    override suspend fun clearTags() = dao().clearTags()

    override suspend fun getAllTags() = dao().getAllTags()

    override fun observeTags() = flow { emitAll(dao().observeTags()) }

    override suspend fun upsertComment(entity: BlockCommentEntity) = dao().upsertComment(entity)

    override suspend fun upsertComments(entities: List<BlockCommentEntity>) = dao().upsertComments(entities)

    override suspend fun deleteComment(commentId: Long) = dao().deleteComment(commentId)

    override suspend fun clearComments() = dao().clearComments()

    override suspend fun getAllComments() = dao().getAllComments()

    override fun observeComments() = flow { emitAll(dao().observeComments()) }
}

internal class StartupMangaPageTranslationDao(
    private val provider: GlobalDatabaseProvider,
) : MangaPageTranslationDao {
    private suspend fun dao() = provider.awaitOpen().mangaPageTranslationDao()

    override suspend fun upsert(entity: MangaPageTranslationEntity) = dao().upsert(entity)

    override suspend fun get(
        illustId: Long,
        pageIndex: Int,
        targetLanguage: String,
        engineTier: String,
    ) = dao().get(illustId, pageIndex, targetLanguage, engineTier)

    override suspend fun getForIllust(
        illustId: Long,
        targetLanguage: String,
        engineTier: String,
    ) = dao().getForIllust(illustId, targetLanguage, engineTier)

    override suspend fun touchLastAccessed(
        illustId: Long,
        pageIndex: Int,
        targetLanguage: String,
        engineTier: String,
        lastAccessedAtMillis: Long,
    ) = dao().touchLastAccessed(illustId, pageIndex, targetLanguage, engineTier, lastAccessedAtMillis)

    override suspend fun deletePage(
        illustId: Long,
        pageIndex: Int,
        targetLanguage: String,
        engineTier: String,
    ) = dao().deletePage(illustId, pageIndex, targetLanguage, engineTier)

    override suspend fun deleteIllust(illustId: Long) = dao().deleteIllust(illustId)

    override suspend fun deleteExpiredBefore(cutoffMillis: Long) = dao().deleteExpiredBefore(cutoffMillis)

    override suspend fun pruneToLimit(maxEntries: Int) = dao().pruneToLimit(maxEntries)

    override suspend fun deleteAll() = dao().deleteAll()

    override fun observeStorageSummary() = flow { emitAll(dao().observeStorageSummary()) }
}

internal class StartupNovelOfflineTranslationDao(
    private val provider: GlobalDatabaseProvider,
) : NovelOfflineTranslationDao {
    private suspend fun dao() = provider.awaitOpen().novelOfflineTranslationDao()

    override suspend fun upsert(entity: NovelOfflineTranslationEntity) = dao().upsert(entity)

    override suspend fun getByNovelIdAndLanguage(
        novelId: Long,
        targetLanguage: String,
    ) = dao().getByNovelIdAndLanguage(novelId, targetLanguage)

    override suspend fun touchLastAccessed(
        novelId: Long,
        targetLanguage: String,
        lastAccessedAtMillis: Long,
    ) = dao().touchLastAccessed(novelId, targetLanguage, lastAccessedAtMillis)

    override suspend fun delete(
        novelId: Long,
        targetLanguage: String,
    ) = dao().delete(novelId, targetLanguage)

    override suspend fun deleteExpiredBefore(cutoffMillis: Long) = dao().deleteExpiredBefore(cutoffMillis)

    override suspend fun pruneToLimit(maxEntries: Int) = dao().pruneToLimit(maxEntries)

    override suspend fun deleteAll() = dao().deleteAll()

    override fun observeStorageSummary() = flow { emitAll(dao().observeStorageSummary()) }
}
