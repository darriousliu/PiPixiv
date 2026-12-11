package com.mrl.pixiv.common.repository.offline

import com.mrl.pixiv.common.ai.AiFinishReason
import com.mrl.pixiv.common.ai.AiTextRequest
import com.mrl.pixiv.common.ai.AiTextResponse
import com.mrl.pixiv.common.ai.provider.AiTextProviderClient
import com.mrl.pixiv.common.ai.provider.AiTextStreamEvent
import com.mrl.pixiv.common.data.setting.AiProvider
import com.mrl.pixiv.common.data.setting.AiTranslationConfig
import com.mrl.pixiv.common.data.translation.NovelOfflineComposition
import com.mrl.pixiv.common.data.translation.NovelTranslationMode
import com.mrl.pixiv.common.data.translation.OfflineTranslationLanguageStatus
import com.mrl.pixiv.common.data.translation.OfflineTranslatorIdentity
import com.mrl.pixiv.common.datasource.local.dao.NovelOfflineTranslationDao
import com.mrl.pixiv.common.datasource.local.dao.NovelOfflineTranslationStorageSummary
import com.mrl.pixiv.common.datasource.local.dao.NovelTranslationChunkStorageSummary
import com.mrl.pixiv.common.datasource.local.dao.NovelTranslationDao
import com.mrl.pixiv.common.datasource.local.dao.NovelTranslationStorageSummary
import com.mrl.pixiv.common.datasource.local.entity.NovelOfflineTranslationEntity
import com.mrl.pixiv.common.datasource.local.entity.NovelTranslationChunkEntity
import com.mrl.pixiv.common.datasource.local.entity.NovelTranslationEntity
import com.mrl.pixiv.common.repository.NovelAiTranslationService
import com.mrl.pixiv.common.repository.NovelTranslationCoordinator
import com.mrl.pixiv.common.repository.NovelTranslationFailureKind
import com.mrl.pixiv.common.repository.NovelTranslationInterruptReason
import com.mrl.pixiv.common.repository.NovelTranslationLimiter
import com.mrl.pixiv.common.repository.NovelTranslationOrigin
import com.mrl.pixiv.common.repository.NovelTranslationRepository
import com.mrl.pixiv.common.repository.NovelTranslationRequest
import com.mrl.pixiv.common.repository.NovelTranslationTaskKey
import com.mrl.pixiv.common.repository.NovelTranslationTaskState
import com.mrl.pixiv.common.repository.StoryBibleTerm
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class NovelOfflineTranslationTest {
    @Test
    fun offlineRunnerPreservesPixivMarkupAndRecoversWhenPlaceholderMutated() = runTest {
        val translator = object : OfflineTextTranslator {
            override val identity = OfflineTranslatorIdentity("fake_engine", "v1")
            override val isAvailable = true
            override val supportsStoryBiblePlaceholders = true

            override suspend fun languageStatus(sourceLang: String?, targetLang: String) =
                OfflineTranslationLanguageStatus.INSTALLED

            override suspend fun translateBatch(
                texts: List<String>,
                sourceLang: String?,
                targetLang: String,
            ): List<String> = texts.map { line ->
                when {
                    // 模拟第二段占位符被引擎破坏，触发单段无占位重翻兜底。
                    line.contains("壊れる") && line.contains("ZZSB") -> "破损输出"
                    else -> "译:$line"
                }
            }
        }
        val runner = NovelOfflineTranslationRunner(translator)
        val source = """
            [chapter:第一章]
            アリスは歩いた。
            [newpage]
            [pixivimage:12345]
            アリスと壊れる場面。
        """.trimIndent()
        val result = runner.translateNovel(
            sourceText = source,
            title = "アリス物語",
            caption = "紹介文",
            targetLanguage = "zh-CN",
            storyBibleTerms = listOf(StoryBibleTerm(source = "アリス", target = "爱丽丝")),
        )

        val lines = result.translatedText.lines()
        assertEquals("[chapter:译:第一章]", lines[0])
        assertEquals("译:爱丽丝は歩いた。", lines[1])
        assertEquals("[newpage]", lines[2])
        assertEquals("[pixivimage:12345]", lines[3])
        // 占位符遭破坏后退回直译，绝不向读者输出原始 ZZSB 占位串。
        assertFalse(lines[4].contains("ZZSB"))
        assertEquals("译:アリスと壊れる場面。", lines[4])
        assertEquals("译:爱丽丝物語", result.translatedTitle)
        assertEquals("译:紹介文", result.translatedCaption)
    }

    @Test
    fun midTranslationRefusalAutoFallsBackToMixedWithoutPollutingOnlineTable() = runTest {
        val onlineDao = FakeOnlineNovelDao()
        val offlineDao = FakeOfflineNovelDao()
        val offlineRepo = NovelOfflineTranslationRepository(offlineDao, nowProvider = { 10_000L })
        val fakeTranslator = FakeOfflineTextTranslator()
        val offlineRunner = NovelOfflineTranslationRunner(fakeTranslator)

        val dispatcher = StandardTestDispatcher(testScheduler)
        val aiService = NovelAiTranslationService(
            clientFor = {
                object : AiTextProviderClient {
                    override val provider = AiProvider.OPENAI
                    override suspend fun generateText(request: AiTextRequest) =
                        AiTextResponse("""{"title":"AI标题","caption":"AI简介"}""")

                    override fun generateTextStream(request: AiTextRequest): Flow<AiTextStreamEvent> {
                        val chunkIndex = request.messages.single().content
                            .substringAfter("这是第 ").substringBefore('/').toInt() - 1
                        return if (chunkIndex == 0) {
                            flowOf(AiTextStreamEvent.Completed(text = "AI第1块段1\nAI第1块段2"))
                        } else {
                            flowOf(
                                AiTextStreamEvent.Completed(
                                    text = "",
                                    finishReason = AiFinishReason.REFUSAL,
                                    rawFinishReason = "content_filter",
                                )
                            )
                        }
                    }
                }
            },
            translationLimiter = NovelTranslationLimiter(),
        )
        val coordinator = NovelTranslationCoordinator(
            translationService = aiService,
            translationRepository = NovelTranslationRepository(onlineDao),
            dispatcher = dispatcher,
            offlineTranslationRunner = offlineRunner,
            offlineTranslationRepository = offlineRepo,
        )

        val sourceText = List(2) { "原".repeat(2000) }.joinToString("\n")
        val state = coordinator.start(
            NovelTranslationRequest(
                key = NovelTranslationTaskKey(101L, "zh-CN", NovelTranslationMode.ONLINE_AI),
                sourceText = sourceText,
                title = "原标题",
                caption = "原简介",
                config = AiTranslationConfig(model = "test", maxConcurrentRequests = 1, sequentialCoherenceMode = true),
                configFingerprint = "fp",
                origin = NovelTranslationOrigin.READER,
                autoFallbackToOfflineOnRefusal = true,
            )
        )
        advanceUntilIdle()

        val completed = assertIs<NovelTranslationTaskState.Completed>(state.value)
        assertEquals(NovelTranslationMode.OFFLINE, completed.mode)
        assertEquals(NovelOfflineComposition.MIXED, completed.composition)

        // 在线表绝不被混合译文污染（允许元数据或为空，但正文不得写入混合结果）
        val onlineSaved = onlineDao.getByNovelIdAndLanguage(101L, "zh-CN")
        assertTrue(onlineSaved == null || onlineSaved.translatedText.isEmpty())

        // 离线表写入 MIXED 译文并精确记录 AI 前缀段落边界（2 行）
        val offlineSaved = assertNotNull(offlineDao.getByNovelIdAndLanguage(101L, "zh-CN"))
        assertEquals("MIXED", offlineSaved.composition)
        assertEquals(2, offlineSaved.mixedBoundaryParagraphIndex)
        assertTrue(offlineSaved.translatedText.startsWith("AI第1块段1\nAI第1块段2\n"))
        assertTrue(offlineSaved.translatedText.contains("OFFLINE:"))

        // 主动再跑纯离线翻译会覆盖同主键 MIXED，但不删在线草稿
        val pureOfflineState = coordinator.start(
            NovelTranslationRequest(
                key = NovelTranslationTaskKey(101L, "zh-CN", NovelTranslationMode.OFFLINE),
                sourceText = sourceText,
                title = "原标题",
                caption = "原简介",
                config = AiTranslationConfig(model = "test"),
                configFingerprint = "fp",
                origin = NovelTranslationOrigin.READER,
                forceRefresh = true,
            )
        )
        advanceUntilIdle()
        val pureDone = assertIs<NovelTranslationTaskState.Completed>(pureOfflineState.value)
        assertEquals(NovelOfflineComposition.PURE_OFFLINE, pureDone.composition)
        val overwritten = assertNotNull(offlineDao.getByNovelIdAndLanguage(101L, "zh-CN"))
        assertEquals("PURE_OFFLINE", overwritten.composition)
        assertEquals(-1, overwritten.mixedBoundaryParagraphIndex)
        assertEquals(1, onlineDao.getChunks(101L, "zh-CN").size)
    }

    @Test
    fun manualTailFallbackCompletesRemainingChunksFromAiDrafts() = runTest {
        val onlineDao = FakeOnlineNovelDao()
        val offlineDao = FakeOfflineNovelDao()
        val offlineRepo = NovelOfflineTranslationRepository(offlineDao, nowProvider = { 20_000L })
        val offlineRunner = NovelOfflineTranslationRunner(FakeOfflineTextTranslator())
        val dispatcher = StandardTestDispatcher(testScheduler)

        val aiService = NovelAiTranslationService(
            clientFor = {
                object : AiTextProviderClient {
                    override val provider = AiProvider.OPENAI
                    override suspend fun generateText(request: AiTextRequest) =
                        AiTextResponse("""{"title":"T","caption":"C"}""")

                    override fun generateTextStream(request: AiTextRequest): Flow<AiTextStreamEvent> {
                        val chunkIndex = request.messages.single().content
                            .substringAfter("这是第 ").substringBefore('/').toInt() - 1
                        return if (chunkIndex == 0) {
                            flowOf(AiTextStreamEvent.Completed(text = "AI前缀正文"))
                        } else {
                            flowOf(
                                AiTextStreamEvent.Completed(
                                    text = "",
                                    finishReason = AiFinishReason.REFUSAL,
                                    rawFinishReason = "content_filter",
                                )
                            )
                        }
                    }
                }
            },
            translationLimiter = NovelTranslationLimiter(),
        )
        val coordinator = NovelTranslationCoordinator(
            translationService = aiService,
            translationRepository = NovelTranslationRepository(onlineDao),
            dispatcher = dispatcher,
            offlineTranslationRunner = offlineRunner,
            offlineTranslationRepository = offlineRepo,
        )

        val sourceText = List(2) { "文".repeat(2000) }.joinToString("\n")
        val config = AiTranslationConfig(model = "test", maxConcurrentRequests = 1, sequentialCoherenceMode = true)
        val onlineState = coordinator.start(
            NovelTranslationRequest(
                key = NovelTranslationTaskKey(202L, "zh-CN", NovelTranslationMode.ONLINE_AI),
                sourceText = sourceText,
                title = "标题",
                caption = "简介",
                config = config,
                configFingerprint = "fp",
                origin = NovelTranslationOrigin.READER,
                autoFallbackToOfflineOnRefusal = false,
            )
        )
        advanceUntilIdle()
        val interrupted = assertIs<NovelTranslationTaskState.Interrupted>(onlineState.value)
        assertEquals(NovelTranslationInterruptReason.FAILED, interrupted.reason)
        assertEquals(NovelTranslationFailureKind.CONTENT_FILTERED, interrupted.failureKind)
        assertNull(offlineDao.getByNovelIdAndLanguage(202L, "zh-CN"))

        // 用户点击「用离线完成剩余部分」
        val fallbackState = coordinator.start(
            NovelTranslationRequest(
                key = NovelTranslationTaskKey(202L, "zh-CN", NovelTranslationMode.OFFLINE),
                sourceText = sourceText,
                title = "标题",
                caption = "简介",
                config = config,
                configFingerprint = "fp",
                origin = NovelTranslationOrigin.READER,
                completeRemainingWithOffline = true,
            )
        )
        advanceUntilIdle()
        val done = assertIs<NovelTranslationTaskState.Completed>(fallbackState.value)
        assertEquals(NovelOfflineComposition.MIXED, done.composition)
        val saved = assertNotNull(offlineDao.getByNovelIdAndLanguage(202L, "zh-CN"))
        assertEquals(1, saved.mixedBoundaryParagraphIndex)
        assertTrue(saved.translatedText.startsWith("AI前缀正文\nOFFLINE:"))
    }

    private class FakeOfflineTextTranslator : OfflineTextTranslator {
        override val identity = OfflineTranslatorIdentity("apple_system", "apple_translation")
        override val isAvailable = true
        override suspend fun languageStatus(sourceLang: String?, targetLang: String) =
            OfflineTranslationLanguageStatus.INSTALLED

        override suspend fun translateBatch(texts: List<String>, sourceLang: String?, targetLang: String) =
            texts.map { "OFFLINE:${it.take(12)}" }
    }

    private class FakeOnlineNovelDao : NovelTranslationDao {
        private val translations = mutableMapOf<Pair<Long, String>, NovelTranslationEntity>()
        private val chunks = mutableListOf<NovelTranslationChunkEntity>()

        override suspend fun upsert(entity: NovelTranslationEntity) {
            translations[entity.novelId to entity.targetLanguage] = entity
        }

        override suspend fun getByNovelIdAndLanguage(novelId: Long, targetLanguage: String) =
            translations[novelId to targetLanguage]

        override suspend fun deleteByNovelIdAndLanguage(novelId: Long, targetLanguage: String) {
            translations.remove(novelId to targetLanguage)
        }

        override suspend fun upsertChunk(entity: NovelTranslationChunkEntity) {
            chunks.removeAll {
                it.novelId == entity.novelId &&
                    it.targetLanguage == entity.targetLanguage &&
                    it.chunkIndex == entity.chunkIndex
            }
            chunks += entity
        }

        override suspend fun getChunks(novelId: Long, targetLanguage: String) =
            chunks.filter { it.novelId == novelId && it.targetLanguage == targetLanguage }
                .sortedBy { it.chunkIndex }

        override suspend fun deleteChunks(novelId: Long, targetLanguage: String) {
            chunks.removeAll { it.novelId == novelId && it.targetLanguage == targetLanguage }
        }

        override suspend fun deleteChunksUpdatedBefore(cutoffMillis: Long) {
            chunks.removeAll { it.updatedAtMillis < cutoffMillis }
        }

        override suspend fun deleteAllTranslations() = translations.clear()
        override suspend fun deleteAllChunks() = chunks.clear()
        override fun observeTranslationStorageSummary(): Flow<NovelTranslationStorageSummary> = emptyFlow()
        override fun observeChunkStorageSummary(): Flow<NovelTranslationChunkStorageSummary> = emptyFlow()
    }

    private class FakeOfflineNovelDao : NovelOfflineTranslationDao {
        private val items = mutableMapOf<Pair<Long, String>, NovelOfflineTranslationEntity>()

        override suspend fun upsert(entity: NovelOfflineTranslationEntity) {
            items[entity.novelId to entity.targetLanguage] = entity
        }

        override suspend fun getByNovelIdAndLanguage(novelId: Long, targetLanguage: String) =
            items[novelId to targetLanguage]

        override suspend fun touchLastAccessed(novelId: Long, targetLanguage: String, lastAccessedAtMillis: Long) {
            val existing = items[novelId to targetLanguage] ?: return
            items[novelId to targetLanguage] = existing.copy(lastAccessedAtMillis = lastAccessedAtMillis)
        }

        override suspend fun delete(novelId: Long, targetLanguage: String) {
            items.remove(novelId to targetLanguage)
        }

        override suspend fun deleteExpiredBefore(cutoffMillis: Long) {
            items.entries.removeAll { it.value.lastAccessedAtMillis < cutoffMillis }
        }

        override suspend fun pruneToLimit(maxEntries: Int) {
            val keep = items.entries.sortedByDescending { it.value.lastAccessedAtMillis }.take(maxEntries).map { it.key }.toSet()
            items.entries.removeAll { it.key !in keep }
        }

        override suspend fun deleteAll() = items.clear()
        override fun observeStorageSummary(): Flow<NovelOfflineTranslationStorageSummary> = emptyFlow()
    }
}
