package com.mrl.pixiv.splash

import com.mrl.pixiv.common.ai.AiLocalNetworkAccessGate
import com.mrl.pixiv.common.ai.AiLocalNetworkAccessState
import com.mrl.pixiv.common.ai.internal.AiHttpClientHolder
import com.mrl.pixiv.common.ai.provider.ClaudeTextClient
import com.mrl.pixiv.common.ai.provider.GeminiTextClient
import com.mrl.pixiv.common.ai.provider.OpenAiTextClient
import com.mrl.pixiv.common.data.AiType
import com.mrl.pixiv.common.data.ImageUrls
import com.mrl.pixiv.common.data.Novel
import com.mrl.pixiv.common.data.Series
import com.mrl.pixiv.common.data.User
import com.mrl.pixiv.common.data.XRestrict
import com.mrl.pixiv.common.data.setting.AiTranslationConfig
import com.mrl.pixiv.common.repository.JvmBackgroundTaskHost
import com.mrl.pixiv.common.repository.NetworkFeatureImpl
import com.mrl.pixiv.common.repository.NovelAiTranslationService
import com.mrl.pixiv.common.repository.NovelReadLaterQueueProgress
import com.mrl.pixiv.common.repository.NovelReadLaterRepository
import com.mrl.pixiv.common.repository.NovelReadLaterSource
import com.mrl.pixiv.common.repository.NovelReadLaterSourceContent
import com.mrl.pixiv.common.repository.NovelReadLaterState
import com.mrl.pixiv.common.repository.NovelTranslationCoordinator
import com.mrl.pixiv.common.repository.NovelTranslationInterruptReason
import com.mrl.pixiv.common.repository.NovelTranslationLimiter
import com.mrl.pixiv.common.repository.NovelTranslationRepository
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.requireUserPreferenceValue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.io.IOException
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class NovelReadLaterRepositoryTest {
    @Test
    fun backgroundLimitRestoresTheAttemptWithoutConsumingAQueueRetry() = withQueue { queue, coordinator, limiter ->
        limiter.withPermit(1) {
            queue.enqueue(novel(1), "en", config)
            coordinator.activeTasks.first { it.isNotEmpty() }
            queue.enqueue(novel(2), "en", config)

            queue.withQueueClaimsPaused {
                coordinator.pauseAll(NovelTranslationInterruptReason.BACKGROUND_LIMIT)
                // 桌面恒为前台，通过已暂停状态关闭认领闸门。
                coordinator.stopAll()
            }
            coordinator.hasActiveWork.first { !it }
            val pending = queue.observeItem(1, "en").first()
            assertEquals(NovelReadLaterState.PENDING, pending?.state)
            assertEquals(0, pending?.retryCount)
            assertNull(coordinator.readLaterQueue.value)

            queue.resumeQueue()
            val first = coordinator.activeTasks.first { it.isNotEmpty() }.single()
            assertEquals(NovelReadLaterQueueProgress(0, 2), coordinator.readLaterQueue.value)
            coordinator.stop(first.key)
            val failed = queue.observeItem(1, "en").first { it?.state == NovelReadLaterState.FAILED }
            assertEquals("Translation stopped.", failed?.lastError)
            val second = coordinator.activeTasks.first { tasks -> tasks.any { it.key != first.key } }.single()
            assertEquals(NovelReadLaterQueueProgress(1, 2), coordinator.readLaterQueue.value)
            coordinator.stop(second.key)
            coordinator.readLaterQueue.first { it == null }
        }
    }

    @Test
    fun stopAllRequeuesTheCurrentItemAndResumeContinuesIt() = withQueue { queue, coordinator, limiter ->
        limiter.withPermit(1) {
            coordinator.stopAll()
            queue.enqueue(novel(1), "en", config)
            assertFalse(queue.queuePaused.value)
            coordinator.activeTasks.first { it.any { task -> task.key.novelId == 1L } }

            queue.enqueue(novel(2), "en", config)
            coordinator.stopAll()
            val pending = queue.observeItem(1, "en").first { it?.state == NovelReadLaterState.PENDING }
            coordinator.hasActiveWork.first { !it }
            assertEquals(0, pending?.retryCount)
            assertNull(pending?.lastError)
            assertEquals(NovelReadLaterState.PENDING, queue.observeItem(2, "en").first()?.state)
            assertTrue(queue.queuePaused.value)
            assertNull(coordinator.readLaterQueue.value)

            queue.resumeQueue()
            assertFalse(queue.queuePaused.value)
            coordinator.activeTasks.first { it.any { task -> task.key.novelId == 1L } }
            coordinator.stopAll()
        }
    }

    @Test
    fun queueTotalUpdatesWhileTheCurrentItemIsRunning() = withQueue { queue, coordinator, limiter ->
        limiter.withPermit(1) {
            queue.enqueue(novel(1), "en", config)
            coordinator.activeTasks.first { it.any { task -> task.key.novelId == 1L } }

            queue.enqueue(novel(2), "en", config)
            queue.enqueue(novel(3), "en", config)
            coordinator.readLaterQueue.first { it == NovelReadLaterQueueProgress(0, 3) }
            coordinator.stopAll()
        }
    }

    @Test
    fun sourceRetryRemainsSeparateFromTranslationFailureAndTheQueueUnregistersWhileWaitingForPermission() {
        var sourceAttempts = 0
        val source = object : NovelReadLaterSource {
            override suspend fun load(novelId: Long): NovelReadLaterSourceContent {
                if (++sourceAttempts == 1) throw IOException("Temporary source error.")
                return NovelReadLaterSourceContent(novel(novelId), "Source text.")
            }
        }
        withQueue(source) { queue, coordinator, _ ->
            queue.enqueue(novel(1), "en", config)
            val failed = queue.observeItem(1, "en").first { it?.state == NovelReadLaterState.FAILED }
            assertEquals(1, failed?.retryCount)
            assertTrue(failed?.lastError.orEmpty().contains("extra_body"))

            queue.enqueue(novel(2), "en", config.copy(endpoint = "http://127.0.0.1:1234/v1"))
            AiLocalNetworkAccessGate.state.first { it == AiLocalNetworkAccessState.REQUESTED }
            coordinator.hasActiveWork.first { !it }
            assertNull(coordinator.readLaterQueue.value)
            assertEquals(NovelReadLaterState.PENDING, queue.observeItem(2, "en").first()?.state)
        }
    }

    private fun withQueue(
        source: NovelReadLaterSource = object : NovelReadLaterSource {
            override suspend fun load(novelId: Long) = NovelReadLaterSourceContent(novel(novelId), "Source text.")
        },
        test: suspend (NovelReadLaterRepository, NovelTranslationCoordinator, NovelTranslationLimiter) -> Unit,
    ) = runBlocking {
        initializeMigrationTestStorage()
        val directory = createTempDirectory("pipixiv-read-later-queue-test").toFile()
        val previousConfig = requireUserPreferenceValue.aiTranslationConfig
        try {
            MigrationTestRun(directory).useRun { run ->
                val limiter = NovelTranslationLimiter()
                val holder = AiHttpClientHolder(NetworkFeatureImpl())
                val translations = NovelTranslationRepository(run.database.open().novelTranslationDao())
                val service = NovelAiTranslationService(
                    OpenAiTextClient(holder),
                    ClaudeTextClient(holder),
                    GeminiTextClient(holder),
                    limiter,
                )
                val coordinator = NovelTranslationCoordinator(service, translations)
                val queue = NovelReadLaterRepository(
                    run.accounts,
                    translations,
                    coordinator,
                    JvmBackgroundTaskHost(),
                    source,
                )
                SettingRepository.setAiTranslationConfig(config)
                run.accounts.publish(ACCOUNT_ID)
                try {
                    withTimeout(15.seconds) { test(queue, coordinator, limiter) }
                } finally {
                    run.accounts.clearCurrent()
                    queue.cancelAccountWork(ACCOUNT_ID)
                }
            }
        } finally {
            SettingRepository.setAiTranslationConfig(previousConfig)
            directory.deleteRecursively()
        }
        Unit
    }

    private fun novel(id: Long) = Novel(
        id = id,
        title = "Novel $id",
        caption = "",
        restrict = 0,
        xRestrict = XRestrict.Normal,
        isOriginal = true,
        imageUrls = ImageUrls(),
        createDate = "",
        tags = emptyList(),
        pageCount = 1,
        textLength = 12,
        user = User(),
        series = Series(),
        isBookmarked = false,
        totalBookmarks = 0,
        totalView = 0,
        visible = true,
        isMuted = false,
        isMypixivOnly = false,
        isXRestricted = false,
        novelAiType = AiType.NotAiGeneratedWork,
    )

    private companion object {
        const val ACCOUNT_ID = 470001L
        val config = AiTranslationConfig(
            endpoint = "https://example.invalid/v1",
            apiKey = "fixture",
            model = "fixture",
            extraBody = "[]",
        )
    }
}
