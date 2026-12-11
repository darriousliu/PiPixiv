package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.ai.AiFinishReason
import com.mrl.pixiv.common.ai.AiTextRequest
import com.mrl.pixiv.common.ai.AiTextResponse
import com.mrl.pixiv.common.ai.provider.AiTextProviderClient
import com.mrl.pixiv.common.ai.provider.AiTextStreamEvent
import com.mrl.pixiv.common.data.setting.AiProvider
import com.mrl.pixiv.common.data.setting.AiTranslationConfig
import com.mrl.pixiv.common.datasource.local.dao.NovelTranslationDao
import com.mrl.pixiv.common.datasource.local.entity.NovelTranslationChunkEntity
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

@OptIn(ExperimentalCoroutinesApi::class)
class NovelTranslationCoordinatorTest {
    @Test
    fun draftHitSkipsRequestAndSuccessfulTranslationClearsDrafts() = runTest {
        val calls = mutableListOf<Int>()
        val fixture = fixture {
            calls += it.chunkIndex
            flowOf(AiTextStreamEvent.Completed("第二块"))
        }
        val request = translationRequest()
        fixture.saveDraft(request, 0, "草稿")

        assertEquals(
            NovelTranslationDraftSnapshot("草稿", prefixChunks = 1, draftChunks = 1, totalChunks = 2),
            fixture.coordinator.inspectDrafts(request),
        )
        val state = fixture.coordinator.start(request)
        advanceUntilIdle()

        assertEquals(listOf(1), calls)
        assertEquals(NovelTranslationTaskState.Completed(fromCache = false), state.value)
        assertEquals("草稿\n第二块", fixture.repository.getTranslation(1L, "en")?.translatedText)
        assertTrue(fixture.drafts(request).isEmpty())
        assertNull(fixture.coordinator.task(request.key))
    }

    @Test
    fun completedAndFailedTasksEachPublishOneResultWithTheCurrentViewingState() = runTest {
        val fixture = fixture {
            if (it.model == "failing") flow { error("翻译失败") }
            else flowOf(AiTextStreamEvent.Completed("译文"))
        }
        val coordinator = fixture.coordinator
        val request = translationRequest(chunkCount = 1)
        val failing = request.copy(
            key = request.key.copy(novelId = 2L),
            config = request.config.copy(model = "failing"),
        )
        val results = mutableListOf<NovelTranslationTaskResult>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            coordinator.results.collect { results += it }
        }

        val completed = coordinator.viewing(request.key).use {
            coordinator.start(request).also { advanceUntilIdle() }.value
        }
        val interrupted = coordinator.start(failing)
        advanceUntilIdle()

        assertIs<NovelTranslationTaskState.Completed>(completed)
        assertEquals(
            NovelTranslationInterruptReason.FAILED,
            assertIs<NovelTranslationTaskState.Interrupted>(interrupted.value).reason,
        )
        assertEquals(
            listOf(
                NovelTranslationTaskResult(request.key, request.title, completed, viewing = true),
                NovelTranslationTaskResult(failing.key, failing.title, interrupted.value, viewing = false),
            ),
            results,
        )
    }

    @Test
    fun oneStaleDraftInvalidatesTheEntireGroup() = runTest {
        val calls = mutableListOf<Int>()
        val fixture = fixture {
            calls += it.chunkIndex
            flowOf(AiTextStreamEvent.Completed("新译文"))
        }
        val request = translationRequest()
        fixture.saveDraft(request, 0, "可用")
        fixture.saveDraft(request, 1, "过期", planVersion = CHUNK_PLAN_VERSION - 1)

        assertNull(fixture.coordinator.inspectDrafts(request))
        assertTrue(fixture.drafts(request).isEmpty())
        fixture.coordinator.start(request)
        advanceUntilIdle()

        assertEquals(listOf(0, 1), calls)
    }

    @Test
    fun bodyCacheLeavesZeroChunksAndOnlyRequestsMissingMetadata() = runTest {
        val calls = mutableListOf<String>()
        val fixture = fixture(
            metadata = {
                calls += "metadata"
                AiTextResponse(METADATA)
            },
            stream = { error("正文已有缓存") },
        )
        val request = translationRequest()
        fixture.repository.saveTranslation(
            novelId = request.key.novelId,
            targetLanguage = request.key.targetLanguage,
            provider = request.config.provider,
            model = request.config.model,
            configFingerprint = request.configFingerprint,
            sourceMd5 = buildNovelTranslationSourceHash(request.sourceText.trim(), request.config.extraBody),
            translatedText = "完整译文",
        )

        val partial = fixture.coordinator.start(request)
        assertEquals(NovelTranslationTaskState.Running(0, 0, 0, 0), partial.value)
        advanceUntilIdle()
        assertEquals(NovelTranslationTaskState.Completed(fromCache = false), partial.value)

        val cached = fixture.coordinator.start(request)
        advanceUntilIdle()
        assertEquals(NovelTranslationTaskState.Completed(fromCache = true), cached.value)
        assertEquals(listOf("metadata"), calls)
    }

    @Test
    fun transientFailuresRetryTheChunkAndMetadataWithExponentialBackoff() = runTest {
        val chunkAttempts = mutableListOf<Long>()
        val metadataAttempts = mutableListOf<Long>()
        val fixture = fixture(
            metadata = {
                metadataAttempts += currentTime
                if (metadataAttempts.size < 4) throw IOException("网络错误")
                AiTextResponse(METADATA)
            },
        ) {
            flow {
                chunkAttempts += currentTime
                if (chunkAttempts.size < 4) throw IOException("网络错误")
                emit(AiTextStreamEvent.Completed("正文"))
            }
        }
        val state = fixture.coordinator.start(translationRequest(chunkCount = 1))
        advanceUntilIdle()

        assertEquals(listOf(0L, 1000L, 3000L, 7000L), chunkAttempts)
        assertEquals(chunkAttempts, metadataAttempts)
        assertEquals(NovelTranslationTaskState.Completed(fromCache = false), state.value)
    }

    @Test
    fun laterFailureWaitsForEarlierChunkToExitAndKeepsNoncontiguousDraft() = runTest {
        for (failure in listOf(IllegalStateException("认证失败"), IOException("网络错误"))) {
            val releaseExit = CompletableDeferred<Unit>()
            val firstExiting = CompletableDeferred<Unit>()
            val firstExited = CompletableDeferred<Unit>()
            val attempts = mutableListOf<Long>()
            val startedAt = currentTime
            val fixture = fixture { request ->
                flow {
                    when (request.chunkIndex) {
                        0 -> try {
                            emit(AiTextStreamEvent.Delta("未完成的首块"))
                            awaitCancellation()
                        } finally {
                            firstExiting.complete(Unit)
                            withContext(NonCancellable) { releaseExit.await() }
                            firstExited.complete(Unit)
                        }
                        1 -> emit(AiTextStreamEvent.Completed("先完成的后续块"))
                        2 -> {
                            attempts += currentTime - startedAt
                            throw failure
                        }
                    }
                }
            }
            val request = translationRequest(chunkCount = 3)
            val state = fixture.coordinator.start(request)
            val translated = assertNotNull(fixture.coordinator.translatedText(request.key))
            runCurrent()

            assertEquals(listOf(1), fixture.drafts(request).map { it.chunkIndex })
            assertEquals(1, assertIs<NovelTranslationTaskState.Running>(state.value).completedChunks)
            if (failure is IOException) {
                advanceTimeBy(7000)
                runCurrent()
                assertEquals(listOf(0L, 1000L, 3000L, 7000L), attempts)
            } else {
                assertEquals(listOf(0L), attempts)
            }
            assertTrue(firstExiting.isCompleted)
            assertIs<NovelTranslationTaskState.Running>(state.value)
            releaseExit.complete(Unit)
            advanceUntilIdle()

            assertTrue(firstExited.isCompleted)
            assertEquals(
                NovelTranslationTaskState.Interrupted(
                    NovelTranslationInterruptReason.FAILED, 0, 1, 3, failure.message,
                ),
                state.value,
            )
            assertEquals("", translated.value)
            assertEquals(listOf(1), fixture.drafts(request).map { it.chunkIndex })
            assertEquals(
                NovelTranslationDraftSnapshot("", prefixChunks = 0, draftChunks = 1, totalChunks = 3),
                fixture.coordinator.inspectDrafts(request),
            )
        }
    }

    @Test
    fun stopDropsPartialTextAndPublishesInterruptionAfterTheRequestExits() = runTest {
        val cleaningUp = CompletableDeferred<Unit>()
        val releaseExit = CompletableDeferred<Unit>()
        val fixture = fixture { request ->
            flow {
                if (request.chunkIndex == 0) {
                    emit(AiTextStreamEvent.Completed("已完成"))
                } else {
                    try {
                        emit(AiTextStreamEvent.Delta("半截"))
                        awaitCancellation()
                    } finally {
                        cleaningUp.complete(Unit)
                        withContext(NonCancellable) { releaseExit.await() }
                    }
                }
            }
        }
        val request = translationRequest()
        val state = fixture.coordinator.start(request)
        val translated = assertNotNull(fixture.coordinator.translatedText(request.key))
        runCurrent()
        assertEquals("已完成\n半截", translated.value)

        fixture.coordinator.stop(request.key)
        runCurrent()
        assertTrue(cleaningUp.isCompleted)
        assertIs<NovelTranslationTaskState.Running>(state.value)

        releaseExit.complete(Unit)
        advanceUntilIdle()
        assertEquals(NovelTranslationTaskState.Interrupted(NovelTranslationInterruptReason.STOPPED, 1, 1, 2), state.value)
        assertEquals("已完成", translated.value)
        assertEquals(listOf("已完成"), fixture.drafts(request).map { it.translatedText })
    }

    @Test
    fun releasingAnOriginStopsTheTaskOnlyAfterTheLastOriginLeaves() = runTest {
        val fixture = fixture { flow { awaitCancellation() } }
        val coordinator = fixture.coordinator
        val request = translationRequest(chunkCount = 1, origin = NovelTranslationOrigin.READ_LATER)
        val state = coordinator.start(request)
        val originalTask = coordinator.activeTasks.value.single()
        assertSame(state, coordinator.start(request.copy(origin = NovelTranslationOrigin.READER)))
        assertEquals(setOf(NovelTranslationOrigin.READ_LATER), originalTask.origins)
        assertEquals(
            setOf(NovelTranslationOrigin.READ_LATER, NovelTranslationOrigin.READER),
            coordinator.activeTasks.value.single().origins,
        )
        runCurrent()

        coordinator.release(request.key, NovelTranslationOrigin.READ_LATER)
        runCurrent()
        assertEquals(setOf(NovelTranslationOrigin.READER), coordinator.activeTasks.value.single().origins)
        assertIs<NovelTranslationTaskState.Running>(state.value)

        coordinator.release(request.key, NovelTranslationOrigin.READER)
        advanceUntilIdle()
        val interrupted = assertIs<NovelTranslationTaskState.Interrupted>(state.value)
        assertEquals(NovelTranslationInterruptReason.STOPPED, interrupted.reason)
    }

    @Test
    fun sharedReaderTaskResumesAfterPauseAndQueueOnlyTaskStaysInterrupted() = runTest {
        val releaseExit = CompletableDeferred<Unit>()
        val attempts = mutableMapOf<String, Int>()
        val fixture = fixture { request ->
            flow {
                val count = (attempts[request.model] ?: 0) + 1
                attempts[request.model] = count
                if (count == 1) {
                    try {
                        awaitCancellation()
                    } finally {
                        withContext(NonCancellable) { releaseExit.await() }
                    }
                } else {
                    emit(AiTextStreamEvent.Completed("续译"))
                }
            }
        }
        val coordinator = fixture.coordinator
        val shared = translationRequest(chunkCount = 1, origin = NovelTranslationOrigin.READ_LATER)
        val queueOnly = shared.copy(
            key = shared.key.copy(novelId = 2L),
            config = shared.config.copy(model = "queue-only"),
        )
        val sharedState = coordinator.start(shared)
        assertSame(sharedState, coordinator.start(shared.copy(origin = NovelTranslationOrigin.READER)))
        val queueState = coordinator.start(queueOnly)
        runCurrent()

        coordinator.pauseAll(NovelTranslationInterruptReason.BACKGROUND_LIMIT)
        coordinator.stop(shared.key)
        coordinator.resumeInterrupted(NovelTranslationInterruptReason.BACKGROUND_LIMIT)
        runCurrent()
        assertIs<NovelTranslationTaskState.Running>(sharedState.value)
        assertIs<NovelTranslationTaskState.Running>(queueState.value)
        assertEquals(mapOf(shared.config.model to 1, "queue-only" to 1), attempts)

        releaseExit.complete(Unit)
        advanceUntilIdle()
        val interrupted = NovelTranslationTaskState.Interrupted(
            NovelTranslationInterruptReason.BACKGROUND_LIMIT, 0, 0, 1,
        )
        assertEquals(interrupted, sharedState.value)
        assertEquals(interrupted, queueState.value)
        assertEquals(mapOf(shared.config.model to 2, "queue-only" to 1), attempts)
        assertEquals("续译", fixture.repository.getTranslation(shared.key.novelId, shared.key.targetLanguage)?.translatedText)
        assertNull(coordinator.task(shared.key))
        assertSame(queueState, coordinator.task(queueOnly.key))
    }

    @Test
    fun onlyReaderStartsAndExplicitQueueResumesEmitUserInitiated() = runTest {
        val coordinator = fixture { flow { awaitCancellation() } }.coordinator
        val reader = translationRequest(chunkCount = 1)
        val queue = reader.copy(key = reader.key.copy(novelId = 2L), origin = NovelTranslationOrigin.READ_LATER)
        var events = 0
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            coordinator.userInitiated.collect { events++ }
        }

        coordinator.start(reader)
        assertEquals(1, events)

        coordinator.pauseAll(NovelTranslationInterruptReason.BACKGROUND_LIMIT)
        coordinator.resumeInterrupted(NovelTranslationInterruptReason.BACKGROUND_LIMIT)
        runCurrent()
        assertIs<NovelTranslationTaskState.Running>(coordinator.task(reader.key)?.value)
        assertEquals(1, events)

        coordinator.resumeQueue()
        assertEquals(2, events)
        coordinator.start(queue)
        assertEquals(2, events)

        coordinator.pauseAll(NovelTranslationInterruptReason.BACKGROUND_LIMIT)
        coordinator.start(reader)
        assertEquals(3, events)
        coordinator.stopAll()
        runCurrent()
    }

    @Test
    fun forceRefreshWaitsBeforeDeletingDraftsAndDeleteRemovesBothStoredFragments() = runTest {
        val oldWriteStarted = CompletableDeferred<Unit>()
        val finishOldWrite = CompletableDeferred<Unit>()
        val finishFreshFirstBlock = CompletableDeferred<Unit>()
        val attempts = IntArray(2)
        val baseDao = FakeNovelTranslationDao()
        val dao = object : NovelTranslationDao by baseDao {
            override suspend fun upsertChunk(entity: NovelTranslationChunkEntity) {
                if (entity.translatedText == "待写入的旧草稿") {
                    oldWriteStarted.complete(Unit)
                    finishOldWrite.await()
                }
                baseDao.upsertChunk(entity)
            }
        }
        val fixture = fixture(dao = dao) { request ->
            flow {
                val index = request.chunkIndex
                val attempt = ++attempts[index]
                if (index == 0) {
                    if (attempt == 2) finishFreshFirstBlock.await()
                    emit(AiTextStreamEvent.Completed(if (attempt == 1) "旧草稿" else "新草稿"))
                } else if (attempt == 1) {
                    emit(AiTextStreamEvent.Completed("待写入的旧草稿"))
                } else {
                    awaitCancellation()
                }
            }
        }
        val request = translationRequest()
        val coordinator = fixture.coordinator
        coordinator.start(request)
        runCurrent()
        assertTrue(oldWriteStarted.isCompleted)
        val refresh = async { coordinator.start(request.copy(forceRefresh = true)) }
        runCurrent()

        assertFalse(refresh.isCompleted)
        assertEquals(listOf("旧草稿"), fixture.drafts(request).map { it.translatedText })
        finishOldWrite.complete(Unit)
        runCurrent()
        val freshState = refresh.await()
        assertEquals(listOf(2, 2), attempts.toList())
        assertTrue(fixture.drafts(request).isEmpty())

        finishFreshFirstBlock.complete(Unit)
        runCurrent()
        assertEquals(listOf("新草稿"), fixture.drafts(request).map { it.translatedText })
        assertNotNull(fixture.repository.getTranslation(request.key.novelId, request.key.targetLanguage))
        coordinator.delete(request.key)
        assertIs<NovelTranslationTaskState.Interrupted>(freshState.value)
        assertNull(coordinator.task(request.key))
        assertNull(fixture.repository.getTranslation(request.key.novelId, request.key.targetLanguage))
        assertTrue(fixture.drafts(request).isEmpty())
    }

    @Test
    fun characterProgressIsSampledWhileDraftCountsAndTextUpdateImmediately() = runTest {
        val finishMetadata = CompletableDeferred<Unit>()
        val fixture = fixture(metadata = {
            finishMetadata.await()
            AiTextResponse(METADATA)
        }) {
            flow {
                emit(AiTextStreamEvent.Delta("半截译文".repeat(100)))
                delay(700)
                emit(AiTextStreamEvent.Completed("第一块"))
            }
        }
        val request = translationRequest(chunkCount = 1)
        val state = fixture.coordinator.start(request)
        val translated = assertNotNull(fixture.coordinator.translatedText(request.key))
        runCurrent()
        assertTrue(translated.value.startsWith("半截译文"))
        assertEquals(0, assertIs<NovelTranslationTaskState.Running>(state.value).completedSourceChars)

        advanceTimeBy(500)
        runCurrent()
        val partialProgress = assertIs<NovelTranslationTaskState.Running>(state.value).completedSourceChars
        assertTrue(partialProgress > 0)
        advanceTimeBy(250)
        runCurrent()
        val bodyComplete = assertIs<NovelTranslationTaskState.Running>(state.value)
        assertEquals(1, bodyComplete.completedChunks)
        assertEquals(partialProgress, bodyComplete.completedSourceChars)
        assertEquals("第一块", translated.value)

        advanceTimeBy(250)
        runCurrent()
        val fullProgress = assertIs<NovelTranslationTaskState.Running>(state.value)
        assertEquals(fullProgress.totalSourceChars, fullProgress.completedSourceChars)
        finishMetadata.complete(Unit)
        advanceUntilIdle()
        assertEquals(NovelTranslationTaskState.Completed(fromCache = false), state.value)
    }

    @Test
    fun progressKeepsIncreasingPastSourceLengthAndDoesNotGoBackOnReset() {
        val tracker = NovelTranslationProgressTracker(listOf(1000))
        tracker.onDelta(0, 1000)
        val beforeReset = tracker.progressChars.value
        tracker.onReset(0)
        tracker.onDelta(0, 100)
        assertEquals(beforeReset, tracker.progressChars.value)
        tracker.onDelta(0, 1900)
        assertTrue(tracker.progressChars.value in beforeReset + 1 until 800)
        tracker.onCompleted(0)
        assertEquals(1000, tracker.progressChars.value)
    }

    @Test
    fun reasoningProgressAdvancesOnlyOnEventsAndStaysBelowTenPercent() {
        val timeSource = TestTimeSource()
        val tracker = NovelTranslationProgressTracker(listOf(1000), timeSource)
        tracker.onReasoning(0)
        timeSource += 60.seconds
        assertEquals(0, tracker.progressChars.value)
        tracker.onReasoning(0)
        assertEquals(50, tracker.progressChars.value)
        timeSource += 600.seconds
        tracker.onReasoning(0)
        assertTrue(tracker.progressChars.value in 51..100)
    }

    @Test
    fun coordinatorClassifiesContentFilteredAndOutputTruncatedFailures() = runTest {
        val refusalFixture = fixture { request ->
            flow {
                if (request.chunkIndex == 0) {
                    emit(AiTextStreamEvent.Completed("第一块译文"))
                } else {
                    emit(
                        AiTextStreamEvent.Completed(
                            text = "半截",
                            finishReason = AiFinishReason.REFUSAL,
                            rawFinishReason = "content_filter",
                        )
                    )
                }
            }
        }
        val refusalState = refusalFixture.coordinator.start(translationRequest(chunkCount = 2))
        advanceUntilIdle()
        val refusalInterrupted = assertIs<NovelTranslationTaskState.Interrupted>(refusalState.value)
        assertEquals(NovelTranslationInterruptReason.FAILED, refusalInterrupted.reason)
        assertEquals(NovelTranslationFailureKind.CONTENT_FILTERED, refusalInterrupted.failureKind)
        assertEquals(1, refusalInterrupted.prefixChunks)

        val truncatedFixture = fixture {
            flowOf(
                AiTextStreamEvent.Completed(
                    text = "截断",
                    finishReason = AiFinishReason.LENGTH,
                    rawFinishReason = "max_tokens",
                )
            )
        }
        val truncatedState = truncatedFixture.coordinator.start(translationRequest(chunkCount = 1))
        advanceUntilIdle()
        val truncatedInterrupted = assertIs<NovelTranslationTaskState.Interrupted>(truncatedState.value)
        assertEquals(NovelTranslationInterruptReason.FAILED, truncatedInterrupted.reason)
        assertEquals(NovelTranslationFailureKind.OUTPUT_TRUNCATED, truncatedInterrupted.failureKind)
    }

    private fun TestScope.fixture(
        dao: NovelTranslationDao = FakeNovelTranslationDao(),
        metadata: suspend (AiTextRequest) -> AiTextResponse = { AiTextResponse(METADATA) },
        stream: (AiTextRequest) -> Flow<AiTextStreamEvent>,
    ): Fixture {
        val client = object : AiTextProviderClient {
            override val provider = AiProvider.OPENAI
            override suspend fun generateText(request: AiTextRequest): AiTextResponse = metadata(request)
            override fun generateTextStream(request: AiTextRequest): Flow<AiTextStreamEvent> = stream(request)
        }
        val repository = NovelTranslationRepository(dao)
        val service = NovelAiTranslationService({ client }, NovelTranslationLimiter())
        return Fixture(
            repository,
            NovelTranslationCoordinator(service, repository, StandardTestDispatcher(testScheduler)),
        )
    }

    private class Fixture(
        val repository: NovelTranslationRepository,
        val coordinator: NovelTranslationCoordinator,
    ) {
        suspend fun drafts(request: NovelTranslationRequest): List<NovelTranslationChunkDraft> =
            repository.getChunkDrafts(request.key.novelId, request.key.targetLanguage)

        suspend fun saveDraft(
            request: NovelTranslationRequest,
            index: Int,
            text: String,
            planVersion: Int = CHUNK_PLAN_VERSION,
        ) {
            repository.saveChunkDraft(
                novelId = request.key.novelId,
                targetLanguage = request.key.targetLanguage,
                draft = NovelTranslationChunkDraft(
                    chunkIndex = index,
                    chunkCount = request.sourceText.trim().lines().size,
                    provider = request.config.provider,
                    model = request.config.model,
                    configFingerprint = request.configFingerprint,
                    sourceMd5 = buildNovelTranslationSourceHash(request.sourceText.trim(), request.config.extraBody),
                    chunkPlanVersion = planVersion,
                    translatedText = text,
                ),
            )
        }
    }

    private fun translationRequest(
        chunkCount: Int = 2,
        origin: NovelTranslationOrigin = NovelTranslationOrigin.READER,
    ) = NovelTranslationRequest(
        key = NovelTranslationTaskKey(1L, "en"),
        sourceText = List(chunkCount) { "原".repeat(2000) }.joinToString("\n", prefix = " ", postfix = "\n"),
        title = "标题",
        caption = "简介",
        config = AiTranslationConfig(model = "test", maxConcurrentRequests = 4),
        configFingerprint = "config",
        origin = origin,
    )

    private val AiTextRequest.chunkIndex: Int
        get() = messages.single().content.substringAfter("这是第 ").substringBefore('/').toInt() - 1

    private companion object {
        const val METADATA = """{"title":"译文标题","caption":"译文简介"}"""
    }
}
