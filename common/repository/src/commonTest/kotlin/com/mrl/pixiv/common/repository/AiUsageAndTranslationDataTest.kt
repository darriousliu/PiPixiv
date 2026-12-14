package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.ai.AiTextRequest
import com.mrl.pixiv.common.ai.AiTextResponse
import com.mrl.pixiv.common.ai.AiTokenUsage
import com.mrl.pixiv.common.ai.provider.AiTextProviderClient
import com.mrl.pixiv.common.ai.provider.AiTextStreamEvent
import com.mrl.pixiv.common.data.setting.AiProvider
import com.mrl.pixiv.common.data.setting.AiTranslationConfig
import com.mrl.pixiv.common.datasource.local.dao.AiUsageDao
import com.mrl.pixiv.common.datasource.local.dao.MangaTranslationStorageSummary
import com.mrl.pixiv.common.datasource.local.entity.AiUsageMetaEntity
import com.mrl.pixiv.common.datasource.local.entity.AiUsageStatsEntity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AiUsageAndTranslationDataTest {
    @Test
    fun recordsStreamingAndMetadataUsageAndResetsCleanly() = runTest {
        val usageDao = FakeAiUsageDao()
        val usageRepo = AiUsageRepository(usageDao)
        var shouldFailOnce = true
        val client = object : AiTextProviderClient {
            override val provider: AiProvider = AiProvider.OPENAI

            override suspend fun generateText(request: AiTextRequest): AiTextResponse {
                return AiTextResponse(
                    text = """{"title":"译文标题","caption":"译文简介"}""",
                    usage = AiTokenUsage(inputTokens = 40, outputTokens = 20, totalTokens = 60),
                )
            }

            override fun generateTextStream(request: AiTextRequest): Flow<AiTextStreamEvent> = flow {
                if (shouldFailOnce) {
                    shouldFailOnce = false
                    throw IllegalStateException("network boom")
                }
                emit(AiTextStreamEvent.Delta("第一段译文"))
                emit(
                    AiTextStreamEvent.Completed(
                        text = "第一段译文",
                        usage = AiTokenUsage(
                            inputTokens = 100,
                            outputTokens = 50,
                            totalTokens = 150,
                            cachedInputTokens = 25,
                            reasoningTokens = 10,
                        ),
                    )
                )
            }
        }
        val service = NovelAiTranslationService(
            clientFor = { client },
            translationLimiter = NovelTranslationLimiter(),
            usageRecorder = usageRepo,
        )
        val config = AiTranslationConfig(
            provider = AiProvider.OPENAI,
            endpoint = "https://api.openai.com/v1",
            apiKey = "test-key",
            model = "gpt-6-luna",
        )

        // 首次正文调用失败，应记为 1 次失败请求且不产生 Token。
        runCatching {
            service.translateStreaming(
                text = "原文第一段",
                targetLanguageTag = "zh-CN",
                config = config,
            ).last()
        }
        // 第二次成功，且元数据翻译成功。
        val translated = service.translateStreaming(
            text = "原文第一段",
            targetLanguageTag = "zh-CN",
            config = config,
        ).last()
        assertEquals("第一段译文", translated.text)

        val meta = service.translateMetadata(
            title = "原标题",
            caption = "原简介",
            targetLanguageTag = "zh-CN",
            config = config,
        )
        assertEquals("译文标题", meta.title)
        usageRepo.recordCompletedNovelTranslation()

        val overview = usageRepo.observeOverview().first()
        assertEquals(3L, overview.totalRequests)
        assertEquals(2L, overview.successRequests)
        assertEquals(1L, overview.failedRequests)
        assertEquals(140L, overview.inputTokens)
        assertEquals(70L, overview.outputTokens)
        assertEquals(210L, overview.totalTokens)
        assertEquals(25L, overview.cachedInputTokens)
        assertEquals(10L, overview.reasoningTokens)
        assertEquals(1L, overview.completedNovelsCount)
        assertNotNull(overview.statsSinceMillis)
        assertEquals(1, overview.modelBreakdowns.size)

        usageRepo.resetStats()
        val afterReset = usageRepo.observeOverview().first()
        assertEquals(0L, afterReset.totalRequests)
        assertEquals(0L, afterReset.totalTokens)
        assertEquals(0L, afterReset.completedNovelsCount)
        assertFalse(afterReset.hasAnyStats)
        assertTrue(afterReset.modelBreakdowns.isEmpty())
        assertNotNull(afterReset.statsSinceMillis)
    }

    @Test
    fun deleteAllTranslationsStopsActiveTaskAndClearsTranslationsAndDrafts() = runTest {
        val dao = FakeNovelTranslationDao()
        val translationRepo = NovelTranslationRepository(dao)
        val started = CompletableDeferred<Unit>()
        val hangingClient = object : AiTextProviderClient {
            override val provider: AiProvider = AiProvider.OPENAI

            override suspend fun generateText(request: AiTextRequest): AiTextResponse {
                return AiTextResponse("""{"title":"标题","caption":""}""")
            }

            override fun generateTextStream(request: AiTextRequest): Flow<AiTextStreamEvent> = flow {
                started.complete(Unit)
                awaitCancellation()
            }
        }
        val service = NovelAiTranslationService(
            clientFor = { hangingClient },
            translationLimiter = NovelTranslationLimiter(),
        )
        val coordinator = NovelTranslationCoordinator(
            translationService = service,
            translationRepository = translationRepo,
            dispatcher = Dispatchers.Default,
        )
        val config = AiTranslationConfig(
            provider = AiProvider.OPENAI,
            endpoint = "https://api.openai.com/v1",
            apiKey = "secret",
            model = "gpt-6-luna",
        )
        val fp = buildNovelAiConfigFingerprint(config)

        // 先写入一篇已完成译文和一条草稿分片。
        translationRepo.saveTranslation(
            novelId = 1L,
            targetLanguage = "zh-CN",
            provider = config.provider,
            model = config.model,
            configFingerprint = fp,
            sourceMd5 = "md5",
            translatedText = "已有译文",
        )
        translationRepo.saveChunkDraft(
            novelId = 2L,
            targetLanguage = "zh-CN",
            draft = NovelTranslationChunkDraft(
                chunkIndex = 0,
                chunkCount = 2,
                provider = config.provider,
                model = config.model,
                configFingerprint = fp,
                sourceMd5 = "md5-2",
                chunkPlanVersion = 1,
                translatedText = "草稿片段",
            ),
        )

        val startJob = launch {
            coordinator.start(
                NovelTranslationRequest(
                    key = NovelTranslationTaskKey(3L, "zh-CN"),
                    sourceText = "进行中的小说正文",
                    title = "标题",
                    caption = "",
                    config = config,
                    configFingerprint = fp,
                    origin = NovelTranslationOrigin.READER,
                )
            )
        }
        started.await()
        startJob.join()

        coordinator.deleteAllTranslations()

        assertTrue(coordinator.activeTasks.value.isEmpty())
        assertTrue(coordinator.queuePaused.value)
        assertNull(translationRepo.getTranslation(1L, "zh-CN"))
        assertTrue(translationRepo.getChunkDrafts(2L, "zh-CN").isEmpty())
        assertEquals(0, dao.observeTranslationStorageSummary().first().translationCount)
        assertEquals(0, dao.observeChunkStorageSummary().first().chunkCount)
    }

    @Test
    fun snapshotCountsMangaCacheAsDeletableAndIncludesBytes() {
        val mangaOnly = AiTranslationDataSnapshot(
            mangaTranslations = MangaTranslationStorageSummary(
                pageCount = 5,
                distinctIllustCount = 2,
                approxBytes = 12_345L,
            ),
        )
        assertTrue(mangaOnly.hasDeletableTranslations)
        assertEquals(12_345L, mangaOnly.totalTranslationBytes)

        val empty = AiTranslationDataSnapshot()
        assertFalse(empty.hasDeletableTranslations)
        assertEquals(0L, empty.totalTranslationBytes)
    }
}

private class FakeAiUsageDao : AiUsageDao {
    private val rows = linkedMapOf<Pair<String, String>, AiUsageStatsEntity>()
    private val rowsFlow = MutableStateFlow<List<AiUsageStatsEntity>>(emptyList())
    private val metaFlow = MutableStateFlow<AiUsageMetaEntity?>(null)

    override fun observeModelStats(): Flow<List<AiUsageStatsEntity>> = rowsFlow

    override fun observeMeta(): Flow<AiUsageMetaEntity?> = metaFlow

    override suspend fun getModelStat(provider: String, model: String): AiUsageStatsEntity? = rows[provider to model]

    override suspend fun upsertModelStat(entity: AiUsageStatsEntity) {
        rows[entity.provider to entity.model] = entity
        rowsFlow.value = rows.values.sortedWith(
            compareByDescending<AiUsageStatsEntity> { it.totalTokens }
                .thenByDescending { it.requestCount }
                .thenByDescending { it.updatedAtMillis }
        )
    }

    override suspend fun getMeta(): AiUsageMetaEntity? = metaFlow.value

    override suspend fun upsertMeta(entity: AiUsageMetaEntity) {
        metaFlow.value = entity
    }

    override suspend fun deleteAllModelStats() {
        rows.clear()
        rowsFlow.value = emptyList()
    }
}
