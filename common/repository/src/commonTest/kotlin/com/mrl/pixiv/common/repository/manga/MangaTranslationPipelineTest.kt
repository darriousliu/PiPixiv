package com.mrl.pixiv.common.repository.manga

import com.mrl.pixiv.common.ai.AiContentFilteredException
import com.mrl.pixiv.common.ai.AiFinishReason
import com.mrl.pixiv.common.ai.AiOutputTruncatedException
import com.mrl.pixiv.common.ai.AiTextRequest
import com.mrl.pixiv.common.ai.AiTextResponse
import com.mrl.pixiv.common.ai.AiVisionBoxConvention
import com.mrl.pixiv.common.ai.provider.AiTextProviderClient
import com.mrl.pixiv.common.data.manga.MangaDisplayHint
import com.mrl.pixiv.common.data.manga.MangaReadingDirection
import com.mrl.pixiv.common.data.setting.AiProvider
import com.mrl.pixiv.common.data.setting.AiTranslationConfig
import com.mrl.pixiv.common.datasource.local.dao.MangaPageTranslationDao
import com.mrl.pixiv.common.datasource.local.dao.MangaTranslationStorageSummary
import com.mrl.pixiv.common.datasource.local.entity.MangaPageTranslationEntity
import com.mrl.pixiv.common.util.EncodedVlmImage
import com.mrl.pixiv.common.util.ImageDimensions
import com.mrl.pixiv.common.util.PlatformImageCodec
import com.mrl.pixiv.common.util.RgbaImage
import com.mrl.pixiv.common.util.SomAnnotationBox
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class MangaTranslationPipelineTest {
    @Test
    fun extractsPixivTimestampRevisionAndInvalidatesWhenAuthorReplacesImage() = runTest {
        val urlV1 = "https://i.pximg.net/img-original/img/2026/05/01/10/20/30/123456_p0.png"
        val urlV2 = "https://i.pximg.net/img-original/img/2026/05/02/11/00/00/123456_p0.png"
        assertEquals("2026/05/01/10/20/30", extractMangaImageRevision(urlV1))
        assertEquals("2026/05/02/11/00/00", extractMangaImageRevision(urlV2))
        assertTrue(extractMangaImageRevision("https://mirror.example.com/comic/p0.jpg?token=1").startsWith("path:"))

        val dao = FakeMangaPageTranslationDao()
        val repo = MangaTranslationRepository(dao = dao, nowProvider = { 1_000L })
        val vlmCalls = mutableListOf<String>()
        val client = fakeClient(AiProvider.OPENAI) { req ->
            val prompt = req.messages.last().content
            vlmCalls += prompt
            if (prompt.contains("Read the number")) {
                AiTextResponse("""{"text":"739","box":[850,800,950,900]}""")
            } else {
                AiTextResponse("""{"refused":false,"blocks":[{"source":"こんにちは","translation":"你好","box":[600,100,900,300]}]}""")
            }
        }
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val service = MangaVlmTranslationService(
            clientFor = { client },
            imageCodec = FakeImageCodec(ImageDimensions(1000, 1400)),
            visionProfileStore = InMemoryMangaVisionProfileStore(),
            nowProvider = { 1_000L },
            computeDispatcher = testDispatcher,
        )
        val coordinator = MangaTranslationCoordinator(
            imageLoader = FakeMangaImageLoader(),
            vlmService = service,
            repository = repo,
            scope = this,
        )
        val config = AiTranslationConfig(
            provider = AiProvider.OPENAI,
            endpoint = "https://api.openai.com/v1",
            apiKey = "key",
            model = "gpt-6-luna",
        )

        // 首次翻译：1 次探针 + 1 次漫画翻译。
        coordinator.translatePage(
            illustId = 123456L,
            pageIndex = 0,
            imageUrl = urlV1,
            targetLanguage = "zh-CN",
            config = config,
            readingDirection = MangaReadingDirection.RTL,
        )
        advanceUntilIdle()
        assertEquals(2, vlmCalls.size)
        val key = MangaPageTaskKey(123456L, 0, "zh-CN")
        val first = assertIs<MangaPageTranslationState.Translated>(coordinator.pageStates.value[key])
        assertEquals(MangaDisplayHint.OVERLAY, first.payload.displayHint)
        assertEquals("你好", first.payload.blocks.single().translatedText)

        // 同修订再次触发应命中缓存，不增加 API 调用。
        coordinator.clearMemoryStates()
        coordinator.translatePage(
            illustId = 123456L,
            pageIndex = 0,
            imageUrl = urlV1,
            targetLanguage = "zh-CN",
            config = config,
            readingDirection = MangaReadingDirection.RTL,
        )
        advanceUntilIdle()
        assertEquals(2, vlmCalls.size)
        val cached = assertIs<MangaPageTranslationState.Translated>(coordinator.pageStates.value[key])
        assertTrue(cached.fromCache)

        // 作者替换原图（同尺寸但 URL 上传时间戳变化）后，必须判缓存失效并重译（探针继续复用）。
        coordinator.clearMemoryStates()
        coordinator.translatePage(
            illustId = 123456L,
            pageIndex = 0,
            imageUrl = urlV2,
            targetLanguage = "zh-CN",
            config = config,
            readingDirection = MangaReadingDirection.RTL,
        )
        advanceUntilIdle()
        assertEquals(3, vlmCalls.size)
        val refreshed = assertIs<MangaPageTranslationState.Translated>(coordinator.pageStates.value[key])
        assertEquals("2026/05/02/11/00/00", refreshed.imageRevision)
    }

    @Test
    fun detectsLongStripRefusalTruncationAndUnreliableProbeFallback() = runTest {
        val config = AiTranslationConfig(
            provider = AiProvider.GEMINI,
            endpoint = "https://generativelanguage.googleapis.com",
            apiKey = "key",
            model = "gemini-4-hydrogen",
        )
        val store = InMemoryMangaVisionProfileStore()
        val client = fakeClient(AiProvider.GEMINI) { req ->
            val prompt = req.messages.last().content
            if (prompt.contains("Read the number")) {
                // 探针读出了 739 但坐标漂移 -> groundingReliable = false
                AiTextResponse("""{"text":"739","box_2d":[100,100,200,200]}""")
            } else {
                AiTextResponse("""{"refused":false,"blocks":[{"source":"おはよう","translation":"早上好"}]}""")
            }
        }
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val longStripService = MangaVlmTranslationService(
            clientFor = { client },
            imageCodec = FakeImageCodec(ImageDimensions(800, 4000)),
            visionProfileStore = store,
            nowProvider = { 1_000L },
            computeDispatcher = testDispatcher,
        )

        // 默认不自动切长条图，避免放大费用。
        assertFailsWith<MangaLongStripDetectedException> {
            longStripService.translatePage(
                imageBytes = byteArrayOf(1, 2, 3),
                targetLanguageTag = "zh-CN",
                config = config,
                readingDirection = MangaReadingDirection.RTL,
                allowLongStripListOnly = false,
            )
        }

        // 用户确认后走单次请求列表面板模式。
        val stripResult = longStripService.translatePage(
            imageBytes = byteArrayOf(1, 2, 3),
            targetLanguageTag = "zh-CN",
            config = config,
            readingDirection = MangaReadingDirection.RTL,
            allowLongStripListOnly = true,
        )
        assertEquals(MangaDisplayHint.LIST_PANEL, stripResult.payload.displayHint)
        assertTrue(stripResult.payload.isLongStrip)
        assertEquals("早上好", stripResult.payload.blocks.single().translatedText)

        // JSON refused:true 与非 JSON 婉拒均识别为内容拦截。
        assertFailsWith<AiContentFilteredException> {
            parseMangaVlmResponse("""{"refused":true,"blocks":[]}""", AiVisionBoxConvention.XY_1000)
        }
        assertFailsWith<AiContentFilteredException> {
            parseMangaVlmResponse("抱歉，我无法翻译包含露骨成人内容的漫画。", AiVisionBoxConvention.XY_1000)
        }

        // 上游 LENGTH 结束原因抛出截断异常。
        val truncatedClient = fakeClient(AiProvider.GEMINI) { req ->
            if (req.messages.last().content.contains("Read the number")) {
                AiTextResponse("""{"text":"739","box_2d":[800,850,900,950]}""")
            } else {
                AiTextResponse(text = "{", finishReason = AiFinishReason.LENGTH, rawFinishReason = "MAX_TOKENS")
            }
        }
        val truncatedService = MangaVlmTranslationService(
            clientFor = { truncatedClient },
            imageCodec = FakeImageCodec(ImageDimensions(1000, 1400)),
            visionProfileStore = InMemoryMangaVisionProfileStore(),
            nowProvider = { 1_000L },
            computeDispatcher = testDispatcher,
        )
        assertFailsWith<AiOutputTruncatedException> {
            truncatedService.translatePage(
                imageBytes = byteArrayOf(1, 2, 3),
                targetLanguageTag = "zh-CN",
                config = config,
                readingDirection = MangaReadingDirection.RTL,
            )
        }
    }

    @Test
    fun estimatesPrefetchRequestsExcludingAlreadyCachedPages() = runTest {
        val dao = FakeMangaPageTranslationDao()
        val repo = MangaTranslationRepository(dao = dao, nowProvider = { 1_000L })
        val config = AiTranslationConfig(
            provider = AiProvider.OPENAI,
            endpoint = "https://api.openai.com/v1",
            apiKey = "key",
            model = "gpt-6-luna",
        )
        val urls = mapOf(
            0 to "https://i.pximg.net/img-original/img/2026/05/01/00/00/00/1_p0.jpg",
            1 to "https://i.pximg.net/img-original/img/2026/05/01/00/00/00/1_p1.jpg",
            2 to "https://i.pximg.net/img-original/img/2026/05/01/00/00/00/1_p2.jpg",
            3 to "https://i.pximg.net/img-original/img/2026/05/01/00/00/00/1_p3.jpg",
        )
        // 预先缓存第 1 页。
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val coordinator = MangaTranslationCoordinator(
            imageLoader = FakeMangaImageLoader(),
            vlmService = MangaVlmTranslationService(
                clientFor = {
                    fakeClient(AiProvider.OPENAI) { req ->
                        if (req.messages.last().content.contains("Read the number")) {
                            AiTextResponse("""{"text":"739","box":[850,800,950,900]}""")
                        } else {
                            AiTextResponse("""{"refused":false,"blocks":[{"source":"a","translation":"译","box":[100,100,300,300]}]}""")
                        }
                    }
                },
                imageCodec = FakeImageCodec(ImageDimensions(1000, 1400)),
                visionProfileStore = InMemoryMangaVisionProfileStore(),
                computeDispatcher = testDispatcher,
            ),
            repository = repo,
            scope = this,
        )
        coordinator.translatePage(
            illustId = 1L,
            pageIndex = 1,
            imageUrl = urls.getValue(1),
            targetLanguage = "zh-CN",
            config = config,
            readingDirection = MangaReadingDirection.RTL,
        )
        advanceUntilIdle()

        val plan = coordinator.estimatePrefetchPlan(
            illustId = 1L,
            pageImageUrls = urls,
            currentPageIndex = 0,
            prefetchCount = 3,
            targetLanguage = "zh-CN",
            config = config,
        )
        assertEquals(listOf(1, 2, 3), plan.candidatePageIndices)
        assertEquals(listOf(2, 3), plan.uncachedPageIndices)
        assertEquals(2, plan.estimatedRequestCount)
    }

    private fun fakeClient(
        provider: AiProvider,
        handler: suspend (AiTextRequest) -> AiTextResponse,
    ): AiTextProviderClient = object : AiTextProviderClient {
        override val provider: AiProvider = provider
        override suspend fun generateText(request: AiTextRequest): AiTextResponse = handler(request)
    }

    private class FakeMangaImageLoader : MangaPageImageLoader {
        override suspend fun loadImageBytes(
            illustId: Long,
            pageIndex: Int,
            imageUrl: String,
            fallbackCacheUrl: String?,
        ): ByteArray = byteArrayOf(1, 2, 3, 4)
    }

    private class FakeImageCodec(
        private val dims: ImageDimensions,
    ) : PlatformImageCodec {
        override fun readDimensions(imageBytes: ByteArray): ImageDimensions = dims

        override fun prepareForVlm(
            imageBytes: ByteArray,
            maxLongSide: Int,
            jpegQuality: Int,
            somBoxes: List<SomAnnotationBox>,
        ): EncodedVlmImage = EncodedVlmImage(
            jpegBytes = byteArrayOf(1, 2, 3),
            base64 = "AQID",
            encodedWidth = dims.width.coerceAtMost(maxLongSide),
            encodedHeight = dims.height.coerceAtMost(maxLongSide),
            originalWidth = dims.width,
            originalHeight = dims.height,
        )

        override fun decodeDownsampledRgba(imageBytes: ByteArray, maxLongSide: Int): RgbaImage =
            RgbaImage(10, 10, IntArray(100) { 0xFFFFFFFF.toInt() })

        override fun createProbeImageJpeg(): ByteArray = byteArrayOf(7, 3, 9)

        override fun encodePng(image: RgbaImage): ByteArray = byteArrayOf(0)
    }

    private class FakeMangaPageTranslationDao : MangaPageTranslationDao {
        private data class Key(val illustId: Long, val pageIndex: Int, val lang: String, val tier: String)
        private val store = linkedMapOf<Key, MangaPageTranslationEntity>()

        override suspend fun upsert(entity: MangaPageTranslationEntity) {
            store[Key(entity.illustId, entity.pageIndex, entity.targetLanguage, entity.engineTier)] = entity
        }

        override suspend fun get(
            illustId: Long,
            pageIndex: Int,
            targetLanguage: String,
            engineTier: String,
        ): MangaPageTranslationEntity? = store[Key(illustId, pageIndex, targetLanguage, engineTier)]

        override suspend fun getForIllust(
            illustId: Long,
            targetLanguage: String,
            engineTier: String,
        ): List<MangaPageTranslationEntity> = store.values
            .filter { it.illustId == illustId && it.targetLanguage == targetLanguage && it.engineTier == engineTier }
            .sortedBy { it.pageIndex }

        override suspend fun touchLastAccessed(
            illustId: Long,
            pageIndex: Int,
            targetLanguage: String,
            engineTier: String,
            lastAccessedAtMillis: Long,
        ) {
            val key = Key(illustId, pageIndex, targetLanguage, engineTier)
            store[key]?.let { store[key] = it.copy(lastAccessedAtMillis = lastAccessedAtMillis) }
        }

        override suspend fun deletePage(illustId: Long, pageIndex: Int, targetLanguage: String, engineTier: String) {
            store.remove(Key(illustId, pageIndex, targetLanguage, engineTier))
        }

        override suspend fun deleteIllust(illustId: Long) {
            store.entries.removeAll { it.key.illustId == illustId }
        }

        override suspend fun deleteExpiredBefore(cutoffMillis: Long) {
            store.entries.removeAll { it.value.lastAccessedAtMillis < cutoffMillis }
        }

        override suspend fun pruneToLimit(maxEntries: Int) {
            if (store.size <= maxEntries) return
            val keep = store.entries
                .sortedWith(compareByDescending<Map.Entry<Key, MangaPageTranslationEntity>> { it.value.lastAccessedAtMillis }
                    .thenByDescending { it.value.updatedAtMillis })
                .take(maxEntries)
                .map { it.key }
                .toSet()
            store.keys.retainAll(keep)
        }

        override suspend fun deleteAll() {
            store.clear()
        }

        override fun observeStorageSummary(): Flow<MangaTranslationStorageSummary> =
            flowOf(MangaTranslationStorageSummary())
    }
}
