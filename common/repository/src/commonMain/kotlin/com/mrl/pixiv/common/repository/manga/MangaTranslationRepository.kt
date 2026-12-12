package com.mrl.pixiv.common.repository.manga

import com.mrl.pixiv.common.data.manga.MangaPageBlocksPayload
import com.mrl.pixiv.common.data.manga.MangaTranslationMode
import com.mrl.pixiv.common.data.setting.AiProvider
import com.mrl.pixiv.common.datasource.local.dao.MangaPageTranslationDao
import com.mrl.pixiv.common.datasource.local.dao.MangaTranslationStorageSummary
import com.mrl.pixiv.common.datasource.local.entity.MangaPageTranslationEntity
import com.mrl.pixiv.common.util.currentTimeMillis
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json
import org.koin.core.annotation.Single
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

/** 漫画单页译文缓存领域模型。 */
data class MangaPageTranslationCache(
    val illustId: Long,
    val pageIndex: Int,
    val targetLanguage: String,
    val mode: MangaTranslationMode,
    val provider: AiProvider,
    val model: String,
    val configFingerprint: String,
    val imageRevision: String,
    val sourceImageWidth: Int,
    val sourceImageHeight: Int,
    val payload: MangaPageBlocksPayload,
    val updatedAtMillis: Long,
    val lastAccessedAtMillis: Long,
)

private val mangaBlocksJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/**
 * 漫画单页译文持久化缓存仓库。
 *
 * - 读取时强制比对 `imageRevision`（Pixiv 图片 URL 上传时间戳）与在线配置指纹，防作者替换同尺寸原图时读到过期译文；
 * - 命中时按 6 小时节流刷新 `lastAccessedAtMillis`，配合 30 天有效期 + 2,000 页上限实现真 LRU 淘汰。
 */
class MangaTranslationRepository internal constructor(
    private val dao: MangaPageTranslationDao,
    private val nowProvider: () -> Long = { currentTimeMillis() },
) {
    private var lastPrunedAtMillis: Long = 0L

    suspend fun getCachedPage(
        illustId: Long,
        pageIndex: Int,
        targetLanguage: String,
        expectedImageRevision: String,
        expectedConfigFingerprint: String,
    ): MangaPageTranslationCache? {
        val entity = dao.get(
            illustId = illustId,
            pageIndex = pageIndex,
            targetLanguage = targetLanguage,
        ) ?: return null

        if (!isCacheValid(entity, expectedImageRevision, expectedConfigFingerprint)) {
            return null
        }

        val parsed = entity.toDomainOrNull() ?: return null
        val now = nowProvider()
        if (now - entity.lastAccessedAtMillis >= TOUCH_THROTTLE_MILLIS) {
            dao.touchLastAccessed(
                illustId = illustId,
                pageIndex = pageIndex,
                targetLanguage = targetLanguage,
                lastAccessedAtMillis = now,
            )
            return parsed.copy(lastAccessedAtMillis = now)
        }
        return parsed
    }

    suspend fun getCachedPagesForIllust(
        illustId: Long,
        pageImageUrls: Map<Int, String>,
        targetLanguage: String,
        expectedConfigFingerprint: String,
    ): Map<Int, MangaPageTranslationCache> {
        val entities = dao.getForIllust(
            illustId = illustId,
            targetLanguage = targetLanguage,
        )
        if (entities.isEmpty()) return emptyMap()
        val now = nowProvider()
        val valid = LinkedHashMap<Int, MangaPageTranslationCache>(entities.size)
        for (entity in entities) {
            val url = pageImageUrls[entity.pageIndex] ?: continue
            val expectedRevision = extractMangaImageRevision(url)
            if (!isCacheValid(entity, expectedRevision, expectedConfigFingerprint)) {
                continue
            }
            val parsed = entity.toDomainOrNull() ?: continue
            if (now - entity.lastAccessedAtMillis >= TOUCH_THROTTLE_MILLIS) {
                dao.touchLastAccessed(
                    illustId = entity.illustId,
                    pageIndex = entity.pageIndex,
                    targetLanguage = entity.targetLanguage,
                    lastAccessedAtMillis = now,
                )
            }
            valid[entity.pageIndex] = parsed
        }
        return valid
    }

    suspend fun savePage(
        illustId: Long,
        pageIndex: Int,
        targetLanguage: String,
        mode: MangaTranslationMode,
        provider: AiProvider,
        model: String,
        configFingerprint: String,
        imageRevision: String,
        sourceImageWidth: Int,
        sourceImageHeight: Int,
        payload: MangaPageBlocksPayload,
    ): MangaPageTranslationCache {
        val now = nowProvider()
        val blocksJson = mangaBlocksJson.encodeToString(payload)
        val entity = MangaPageTranslationEntity(
            illustId = illustId,
            pageIndex = pageIndex,
            targetLanguage = targetLanguage,
            mode = mode.name,
            provider = provider.name,
            model = model,
            configFingerprint = configFingerprint,
            imageRevision = imageRevision,
            sourceImageWidth = sourceImageWidth,
            sourceImageHeight = sourceImageHeight,
            blocksJson = blocksJson,
            updatedAtMillis = now,
            lastAccessedAtMillis = now,
        )
        dao.upsert(entity)
        maybePruneCache(now)
        return MangaPageTranslationCache(
            illustId = illustId,
            pageIndex = pageIndex,
            targetLanguage = targetLanguage,
            mode = mode,
            provider = provider,
            model = model,
            configFingerprint = configFingerprint,
            imageRevision = imageRevision,
            sourceImageWidth = sourceImageWidth,
            sourceImageHeight = sourceImageHeight,
            payload = payload,
            updatedAtMillis = now,
            lastAccessedAtMillis = now,
        )
    }

    suspend fun deletePage(
        illustId: Long,
        pageIndex: Int,
        targetLanguage: String,
    ) {
        dao.deletePage(illustId, pageIndex, targetLanguage)
    }

    suspend fun deleteIllust(illustId: Long) {
        dao.deleteIllust(illustId)
    }

    suspend fun deleteAll() {
        dao.deleteAll()
    }

    suspend fun pruneCache() {
        val now = nowProvider()
        val cutoffMillis = now - CACHE_RETENTION_DAYS.days.inWholeMilliseconds
        dao.deleteExpiredBefore(cutoffMillis)
        dao.pruneToLimit(MAX_CACHED_PAGES)
        lastPrunedAtMillis = now
    }

    fun observeStorageSummary(): Flow<MangaTranslationStorageSummary> = dao.observeStorageSummary()

    private suspend fun maybePruneCache(nowMillis: Long) {
        if (nowMillis - lastPrunedAtMillis < PRUNE_INTERVAL_MILLIS) return
        val cutoffMillis = nowMillis - CACHE_RETENTION_DAYS.days.inWholeMilliseconds
        dao.deleteExpiredBefore(cutoffMillis)
        dao.pruneToLimit(MAX_CACHED_PAGES)
        lastPrunedAtMillis = nowMillis
    }

    private fun isCacheValid(
        entity: MangaPageTranslationEntity,
        expectedImageRevision: String,
        expectedConfigFingerprint: String,
    ): Boolean {
        return entity.imageRevision == expectedImageRevision &&
            entity.configFingerprint == expectedConfigFingerprint
    }

    private fun MangaPageTranslationEntity.toDomainOrNull(): MangaPageTranslationCache? {
        val parsedPayload = runCatching {
            mangaBlocksJson.decodeFromString<MangaPageBlocksPayload>(blocksJson)
        }.getOrNull() ?: return null
        val parsedMode = runCatching { enumValueOf<MangaTranslationMode>(mode) }
            .getOrNull() ?: return null
        val parsedProvider = runCatching { enumValueOf<AiProvider>(provider) }.getOrNull() ?: return null
        return MangaPageTranslationCache(
            illustId = illustId,
            pageIndex = pageIndex,
            targetLanguage = targetLanguage,
            mode = parsedMode,
            provider = parsedProvider,
            model = model,
            configFingerprint = configFingerprint,
            imageRevision = imageRevision,
            sourceImageWidth = sourceImageWidth,
            sourceImageHeight = sourceImageHeight,
            payload = parsedPayload,
            updatedAtMillis = updatedAtMillis,
            lastAccessedAtMillis = lastAccessedAtMillis,
        )
    }

    companion object {
        const val CACHE_RETENTION_DAYS = 30
        const val MAX_CACHED_PAGES = 2_000
        private val TOUCH_THROTTLE_MILLIS = 6.hours.inWholeMilliseconds
        private val PRUNE_INTERVAL_MILLIS = 1.hours.inWholeMilliseconds
    }
}

@Single
fun provideMangaTranslationRepository(
    dao: MangaPageTranslationDao,
): MangaTranslationRepository = MangaTranslationRepository(dao = dao)
