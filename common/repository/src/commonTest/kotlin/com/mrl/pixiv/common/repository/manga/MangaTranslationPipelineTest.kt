package com.mrl.pixiv.common.repository.manga

import com.mrl.pixiv.common.ai.AI_REFUSAL_MARKER
import com.mrl.pixiv.common.ai.AiContentFilteredException
import com.mrl.pixiv.common.ai.AiFinishReason
import com.mrl.pixiv.common.ai.AiOutputTruncatedException
import com.mrl.pixiv.common.ai.AiTextRequest
import com.mrl.pixiv.common.ai.AiTextResponse
import com.mrl.pixiv.common.ai.AiVisionBoxConvention
import com.mrl.pixiv.common.ai.AiVisionProfile
import com.mrl.pixiv.common.ai.provider.AiTextProviderClient
import com.mrl.pixiv.common.data.manga.MangaBubbleSurfaceStyle
import com.mrl.pixiv.common.data.manga.MangaDisplayHint
import com.mrl.pixiv.common.data.manga.MangaNormalizedRect
import com.mrl.pixiv.common.data.manga.MangaPageBlocksPayload
import com.mrl.pixiv.common.data.manga.MangaReadingDirection
import com.mrl.pixiv.common.data.manga.MangaTranslatedBlock
import com.mrl.pixiv.common.data.manga.MangaTranslationMode
import com.mrl.pixiv.common.data.manga.MangaTranslationSettings
import com.mrl.pixiv.common.data.setting.AiProvider
import com.mrl.pixiv.common.data.setting.AiTranslationConfig
import com.mrl.pixiv.common.datasource.local.dao.MangaPageTranslationDao
import com.mrl.pixiv.common.datasource.local.dao.MangaTranslationStorageSummary
import com.mrl.pixiv.common.datasource.local.entity.MangaPageTranslationEntity
import com.mrl.pixiv.common.repository.KeepAliveCoordinatorRegistry
import com.mrl.pixiv.common.repository.MangaKeepAliveWorkSource
import com.mrl.pixiv.common.repository.NovelTranslationLimiter
import com.mrl.pixiv.common.repository.buildNovelAiConfigFingerprint
import com.mrl.pixiv.common.util.EncodedVlmImage
import com.mrl.pixiv.common.util.ImageDimensions
import com.mrl.pixiv.common.util.MangaBakeOverlayBlock
import com.mrl.pixiv.common.util.PlatformImageCodec
import com.mrl.pixiv.common.util.RgbaImage
import com.mrl.pixiv.common.util.SomAnnotationBox
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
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

        // 即使在线接口支持图片，缺少本地 OCR 时也不能擅自探测或上传图片。
        val key = MangaPageTaskKey(123456L, 0, "zh-CN")
        coordinator.translatePage(
            illustId = 123456L,
            pageIndex = 0,
            imageUrl = urlV1,
            targetLanguage = "zh-CN",
            config = config,
            readingDirection = MangaReadingDirection.RTL,
            preferredMode = MangaTranslationMode.OCR_ONLINE_TEXT,
        )
        advanceUntilIdle()
        assertEquals(
            MangaTranslationErrorKind.LOCAL_OCR_UNAVAILABLE,
            assertIs<MangaPageTranslationState.Failed>(coordinator.pageStates.value[key]).kind,
        )
        assertTrue(vlmCalls.isEmpty())

        // 显式选择在线识图后才会发出探针和漫画翻译请求。
        coordinator.translatePage(
            illustId = 123456L,
            pageIndex = 0,
            imageUrl = urlV1,
            targetLanguage = "zh-CN",
            config = config,
            readingDirection = MangaReadingDirection.RTL,
            preferredMode = MangaTranslationMode.VLM,
        )
        advanceUntilIdle()
        assertEquals(2, vlmCalls.size)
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
            preferredMode = MangaTranslationMode.VLM,
        )
        advanceUntilIdle()
        assertEquals(2, vlmCalls.size)
        val cached = assertIs<MangaPageTranslationState.Translated>(coordinator.pageStates.value[key])
        assertTrue(cached.fromCache)

        // 作者替换原图（同尺寸但 URL 上传时间戳变化）后，必须判缓存失效并重译（探针继续复用）。
        val estimate = coordinator.estimateFullMangaPlan(
            illustId = 123456L,
            pageImageUrls = mapOf(0 to urlV2),
            targetLanguage = "zh-CN",
            config = config,
            preferredMode = MangaTranslationMode.VLM,
        )
        assertEquals(listOf(0), estimate.uncachedPageIndices)
        coordinator.preloadCachedPages(123456L, mapOf(0 to urlV2), "zh-CN", config)
        assertFalse(coordinator.pageStates.value[key] is MangaPageTranslationState.Translated)
        coordinator.translatePage(
            illustId = 123456L,
            pageIndex = 0,
            imageUrl = urlV2,
            targetLanguage = "zh-CN",
            config = config,
            readingDirection = MangaReadingDirection.RTL,
            preferredMode = MangaTranslationMode.VLM,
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
            preferredMode = MangaTranslationMode.VLM,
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

    @Test
    fun longStripSlicerCoversFullHeightAndDeduplicatesSeamOverlaps() {
        val slices = MangaLongStripSlicer.computeLongStripSlices(
            imageWidth = 800,
            imageHeight = 4000,
        )
        assertTrue(slices.size >= 4)
        assertEquals(0, slices.first().topPx)
        assertEquals(4000, slices.last().bottomPx)
        // 验证相邻切片之间存在有效重叠带。
        for (i in 1 until slices.size) {
            assertTrue(slices[i].topPx < slices[i - 1].bottomPx, "Slices $i and ${i - 1} must overlap")
        }

        val mappedSlice0 = MangaLongStripSlicer.mapSliceBlocksToFullPage(
            slice = slices[0],
            sliceBlocks = listOf(
                LocalDetectedTextBlock(
                    rect = MangaNormalizedRect(0.2f, 0.85f, 0.6f, 0.95f),
                    recognizedText = "こんにちは",
                    confidence = 0.80f,
                ),
            ),
        )
        val mappedSlice1 = MangaLongStripSlicer.mapSliceBlocksToFullPage(
            slice = slices[1],
            sliceBlocks = listOf(
                // 同一气泡落在相邻切片顶部重叠区域，置信度更高，应去重只留一个。
                LocalDetectedTextBlock(
                    rect = MangaNormalizedRect(0.20f, 0.00f, 0.60f, 0.10f),
                    recognizedText = "こんにちは！",
                    confidence = 0.96f,
                ),
            ),
        )
        val merged = MangaLongStripSlicer.mergeOverlappingDetectedBlocks(mappedSlice0 + mappedSlice1)
        assertEquals(1, merged.size)
        assertEquals("こんにちは！", merged.single().recognizedText)
    }

    @Test
    fun somAnchorBoxesProduceAccurateOverlayEvenWhenVlmGroundingProbeFails() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val fakeCodec = FakeImageCodec(ImageDimensions(1200, 1600))
        val requests = mutableListOf<AiTextRequest>()
        val service = MangaVlmTranslationService(
            clientFor = {
                fakeClient(AiProvider.OPENAI) { req ->
                    requests += req
                    if (requests.size == 1) {
                        // 探针读出 739 但返回漂移坐标，使 groundingReliable=false。
                        AiTextResponse("""{"text":"739","box":[10,10,90,90]}""")
                    } else {
                        // SoM 模式只按编号返回译文。
                        AiTextResponse("""{"refused":false,"blocks":[{"id":1,"source":"おい","translation":"喂！"}]}""")
                    }
                }
            },
            imageCodec = fakeCodec,
            visionProfileStore = InMemoryMangaVisionProfileStore(),
            computeDispatcher = testDispatcher,
        )

        val out = service.translatePage(
            imageBytes = byteArrayOf(1, 2, 3),
            targetLanguageTag = "zh-CN",
            config = AiTranslationConfig(provider = AiProvider.OPENAI, endpoint = "https://api.example.com/v1", apiKey = "k", model = "m"),
            readingDirection = MangaReadingDirection.RTL,
            anchorBoxes = listOf(SomAnnotationBox(1, 0.55f, 0.12f, 0.85f, 0.36f)),
        )

        assertEquals(MangaDisplayHint.OVERLAY, out.payload.displayHint)
        assertEquals(1, out.payload.blocks.size)
        assertEquals("喂！", out.payload.blocks.single().translatedText)
        assertEquals(0.55f, out.payload.blocks.single().rect?.left)
        assertTrue(fakeCodec.lastSomBoxes.size == 1)
    }

    @Test
    fun localOcrSendsOneTextRequestForAllSlicesAndNeverUploadsAnImage() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val fakeCodec = FakeImageCodec(ImageDimensions(800, 3600))
        val textRequests = mutableListOf<AiTextRequest>()
        var refused = false
        val textTranslator = MangaOnlineTextTranslator(
            clientFor = {
                fakeClient(AiProvider.OPENAI) { req ->
                    textRequests += req
                    assertTrue(req.messages.all { it.images.isEmpty() }, "M2 must not upload image bytes")
                    if (refused) return@fakeClient AiTextResponse("""{"refused":true,"blocks":[]}""")
                    val input = req.messages.last().content.substringAfter("Input OCR blocks (in reading order):")
                    val ids = Json.parseToJsonElement(input).jsonArray.map { it.jsonObject.getValue("id") }
                    val blocks = ids.reversed().joinToString(",") { """{"id":$it,"translation":"长图译文"}""" }
                    AiTextResponse("""{"refused":false,"blocks":[$blocks]}""")
                }
            },
            imageCodec = fakeCodec,
            computeDispatcher = testDispatcher,
        )
        val fakeOcr = object : LocalMangaOcrEngine {
            override val capabilities = LocalMangaOcrCapabilities("test-ocr", true, true, false)
            override fun isReady(): Boolean = true
            override suspend fun detectAndRecognize(
                imageBytes: ByteArray,
                recognitionLanguages: List<String>,
            ): List<LocalDetectedTextBlock> = listOf(
                LocalDetectedTextBlock(
                    rect = MangaNormalizedRect(0.2f, 0.2f, 0.7f, 0.35f),
                    recognizedText = "最初のセリフ",
                    confidence = 0.95f,
                )
            )
            override fun releaseSession() = Unit
        }
        val vlmService = MangaVlmTranslationService(
            clientFor = { error("文字模式不应调用视觉接口") },
            imageCodec = fakeCodec,
            visionProfileStore = InMemoryMangaVisionProfileStore(),
            computeDispatcher = testDispatcher,
        )
        val coordinator = MangaTranslationCoordinator(
            imageLoader = FakeMangaImageLoader(),
            vlmService = vlmService,
            repository = MangaTranslationRepository(FakeMangaPageTranslationDao()),
            localOcrEngine = fakeOcr,
            onlineTextTranslator = textTranslator,
            imageCodec = fakeCodec,
            scope = this,
        )
        val config = AiTranslationConfig(
            provider = AiProvider.OPENAI,
            endpoint = "https://api.example.com/v1",
            apiKey = "sk-test",
            model = "deepseek-chat",
        )

        val key = MangaPageTaskKey(88L, 0, "zh-CN")
        fun translate(forceRefresh: Boolean = false) {
            coordinator.translatePage(
                illustId = key.illustId,
                pageIndex = key.pageIndex,
                imageUrl = "https://i.pximg.net/img-original/img/2026/05/01/12/00/00/88_p0.jpg",
                targetLanguage = key.targetLanguage,
                config = config,
                readingDirection = MangaReadingDirection.RTL,
                preferredMode = MangaTranslationMode.OCR_ONLINE_TEXT,
                forceRefresh = forceRefresh,
            )
        }
        translate()
        advanceUntilIdle()

        val state = assertIs<MangaPageTranslationState.Translated>(coordinator.pageStates.value[key])
        assertEquals(MangaTranslationMode.OCR_ONLINE_TEXT, state.mode)
        assertEquals(MangaDisplayHint.OVERLAY, state.payload.displayHint)
        assertTrue(state.payload.isLongStrip)
        assertTrue(state.payload.blocks.size > 1)
        assertEquals(1, textRequests.size)

        // 重译被拒答时终止请求，已保存的在线译文仍可复用。
        refused = true
        translate(forceRefresh = true)
        advanceUntilIdle()
        val failure = assertIs<MangaPageTranslationState.Failed>(coordinator.pageStates.value[key])
        assertEquals(MangaTranslationErrorKind.CONTENT_FILTERED, failure.kind)
        translate()
        advanceUntilIdle()
        val cached = assertIs<MangaPageTranslationState.Translated>(coordinator.pageStates.value[key])
        assertTrue(cached.fromCache)
        assertEquals(state.payload, cached.payload)
        assertEquals(2, textRequests.size)
    }

    @Test
    fun textBatchMatchesByIdAndRejectsIncompletePages() {
        val first = """{"id":1,"translation":"一句"}"""
        val last = """{"id":2,"translation":"二句"}"""
        val translated = parseMangaBatchTranslationResponse("[$last,$first]", expectedCount = 2)
        assertEquals(mapOf(1 to "一句", 2 to "二句"), translated)
        for (invalid in listOf(
            "[$first]",
            "[$first,$first]",
            """[$first,{"id":3,"translation":"三句"}]""",
            """[$first,{"translation":"二句"}]""",
            """[$first,{"id":2,"translation":" "}]""",
        )) {
            assertFailsWith<IllegalArgumentException> {
                parseMangaBatchTranslationResponse(invalid, expectedCount = 2)
            }
        }
    }

    @Test
    fun fullMangaBatchSkipsCachedPagesSupportsPauseResumeAndBakesOverlayBlocks() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val fakeCodec = FakeImageCodec(ImageDimensions(1800, 2400))
        val dao = FakeMangaPageTranslationDao()
        val repo = MangaTranslationRepository(dao = dao, nowProvider = { 6_000L })
        val config = AiTranslationConfig(
            provider = AiProvider.OPENAI,
            endpoint = "https://api.example.com/v1",
            apiKey = "sk-test",
            model = "gpt-5.4-mini",
        )
        val pages = mapOf(
            0 to "https://i.pximg.net/img-original/img/2026/05/02/10/00/00/401_p0.jpg",
            1 to "https://i.pximg.net/img-original/img/2026/05/02/10/00/00/401_p1.jpg",
            2 to "https://i.pximg.net/img-original/img/2026/05/02/10/00/00/401_p2.jpg",
        )
        // 预先将第 0 页写入有效缓存，验证整部估算与批量执行跳过已缓存页。
        repo.savePage(
            illustId = 401L,
            pageIndex = 0,
            targetLanguage = "zh-CN",
            mode = MangaTranslationMode.VLM,
            provider = config.provider,
            model = config.model,
            configFingerprint = buildNovelAiConfigFingerprint(config),
            imageRevision = extractMangaImageRevision(pages.getValue(0)),
            sourceImageWidth = 1800,
            sourceImageHeight = 2400,
            payload = MangaPageBlocksPayload(
                displayHint = MangaDisplayHint.OVERLAY,
                blocks = listOf(
                    MangaTranslatedBlock(
                        id = 1,
                        rect = MangaNormalizedRect(0.2f, 0.2f, 0.5f, 0.4f),
                        sourceText = "既訳",
                        translatedText = "已缓存页",
                    )
                ),
            ),
        )

        val pageGate = CompletableDeferred<Unit>()
        var apiCalls = 0
        val vlmService = MangaVlmTranslationService(
            clientFor = {
                fakeClient(AiProvider.OPENAI) { req ->
                    val prompt = req.messages.last().content
                    if (prompt.contains("Read the number")) {
                        AiTextResponse("""{"text":"739","box":[850,800,950,900]}""")
                    } else {
                        apiCalls++
                        if (apiCalls == 1) {
                            pageGate.await()
                        }
                        AiTextResponse(
                            """{"refused":false,"blocks":[{"id":1,"box":[100,100,400,300],"source":"テスト","translated":"批量译文$apiCalls"}]}"""
                        )
                    }
                }
            },
            imageCodec = fakeCodec,
            visionProfileStore = InMemoryMangaVisionProfileStore(),
            computeDispatcher = testDispatcher,
        )
        val coordinator = MangaTranslationCoordinator(
            imageLoader = FakeMangaImageLoader(),
            vlmService = vlmService,
            repository = repo,
            imageCodec = fakeCodec,
            scope = this,
        )
        val keepAlive = KeepAliveCoordinatorRegistry(
            initialSources = listOf(MangaKeepAliveWorkSource(coordinator)),
            scope = backgroundScope,
        )

        // 1. 启动前估算扣除第 0 页，仅计剩余 2 页请求。
        val onlineEstimate = coordinator.estimateFullMangaPlan(
            illustId = 401L,
            pageImageUrls = pages,
            targetLanguage = "zh-CN",
            config = config,
            preferredMode = MangaTranslationMode.VLM,
        )
        assertEquals(3, onlineEstimate.totalPages)
        assertEquals(1, onlineEstimate.cachedPages)
        assertEquals(listOf(1, 2), onlineEstimate.uncachedPageIndices)
        assertEquals(2, onlineEstimate.estimatedApiRequests)

        // 2. 启动整部批量翻译，验证后台保活源激活、暂停与回前台恢复续译。
        val events = mutableListOf<MangaBatchCompletionEvent>()
        val eventJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            coordinator.batchEvents.collect { events.add(it) }
        }
        assertTrue(
            coordinator.startFullMangaTranslation(
                illustId = 401L,
                title = "三页漫画",
                pageImageUrls = pages,
                targetLanguage = "zh-CN",
                config = config,
                readingDirection = MangaReadingDirection.RTL,
                preferredMode = MangaTranslationMode.VLM,
            )
        )
        runCurrent()
        assertTrue(keepAlive.hasActiveWorkNow())
        assertEquals("pixiv://illusts/401", keepAlive.currentProgress()?.deepLinkUri)

        // 详情页同时请求批量任务中的同一页，不重复扣费。
        coordinator.translatePage(
            illustId = 401L,
            pageIndex = 1,
            imageUrl = pages.getValue(1),
            targetLanguage = "zh-CN",
            config = config,
            readingDirection = MangaReadingDirection.RTL,
            preferredMode = MangaTranslationMode.VLM,
        )
        runCurrent()
        assertEquals(2, apiCalls)

        // 模拟后台配额耗尽暂停再返回前台续译。
        keepAlive.pauseAllForBackgroundLimit()
        runCurrent()
        assertFalse(keepAlive.hasActiveWorkNow())
        assertTrue(coordinator.batchTasks.value[401L]?.pausedByBackgroundLimit == true)

        pageGate.complete(Unit)
        keepAlive.resumeAllAfterBackgroundLimit()
        advanceUntilIdle()

        assertFalse(keepAlive.hasActiveWorkNow())
        assertEquals(1, events.size)
        assertEquals(3, events.single().succeededPages)
        assertEquals(0, events.single().failedPages)
        assertIs<MangaPageTranslationState.Translated>(coordinator.pageStates.value[MangaPageTaskKey(401L, 0, "zh-CN")])
        assertIs<MangaPageTranslationState.Translated>(coordinator.pageStates.value[MangaPageTaskKey(401L, 1, "zh-CN")])
        assertIs<MangaPageTranslationState.Translated>(coordinator.pageStates.value[MangaPageTaskKey(401L, 2, "zh-CN")])

        // 3. 验证 MangaImageBaker 仅将有效归一化矩形块交给底层原分辨率 PNG 烘焙。
        val exportLoader = FakeMangaImageLoader()
        val baker = MangaImageBaker(
            imageLoader = exportLoader,
            imageCodec = fakeCodec,
            computeDispatcher = testDispatcher,
        )
        val bakedBytes = baker.bakePageToPng(
            illustId = 401L,
            pageIndex = 1,
            imageUrl = pages.getValue(1),
            allowNetwork = false,
            blocks = listOf(
                MangaTranslatedBlock(
                    id = 1,
                    rect = MangaNormalizedRect(0.1f, 0.1f, 0.4f, 0.3f),
                    sourceText = "a",
                    translatedText = "有效气泡",
                    surfaceStyle = MangaBubbleSurfaceStyle.TRANSLUCENT_SCRIM,
                ),
                MangaTranslatedBlock(
                    id = 2,
                    rect = null,
                    sourceText = "b",
                    translatedText = "无坐标列表项",
                ),
            ),
        )
        assertTrue(bakedBytes.isNotEmpty())
        assertEquals(listOf(false), exportLoader.networkPermissions)
        assertEquals(null, exportLoader.lastFallbackUrl)
        assertEquals(1, fakeCodec.lastBakedBlocks.size)
        assertEquals("有效气泡", fakeCodec.lastBakedBlocks.single().translatedText)
        assertTrue(fakeCodec.lastBakedBlocks.single().drawScrimBorder)

        eventJob.cancel()
    }

    @Test
    fun deleteAllTranslationsStopsActiveTranslationAndPrefetchAndPreventsRestore() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val coordinatorScope = CoroutineScope(SupervisorJob() + testDispatcher)
        val prefetchQueryEntered = CompletableDeferred<Unit>()
        val prefetchQueryGate = CompletableDeferred<Unit>()
        var gatePrefetchQuery = false
        val baseDao = FakeMangaPageTranslationDao()
        val gatedDao = object : MangaPageTranslationDao by baseDao {
            override suspend fun getForIllust(
                illustId: Long,
                targetLanguage: String,
            ): List<MangaPageTranslationEntity> {
                if (gatePrefetchQuery && illustId == 700L && !prefetchQueryEntered.isCompleted) {
                    prefetchQueryEntered.complete(Unit)
                    prefetchQueryGate.await()
                }
                return baseDao.getForIllust(illustId, targetLanguage)
            }
        }
        val repo = MangaTranslationRepository(dao = gatedDao, nowProvider = { 10_000L })
        val config = AiTranslationConfig(
            provider = AiProvider.OPENAI,
            endpoint = "https://api.example.com/v1",
            apiKey = "sk-test",
            model = "gpt-5.4-mini",
        )
        val pages = mapOf(
            0 to "https://i.pximg.net/img-original/img/2026/05/03/10/00/00/700_p0.jpg",
            1 to "https://i.pximg.net/img-original/img/2026/05/03/10/00/00/700_p1.jpg",
            2 to "https://i.pximg.net/img-original/img/2026/05/03/10/00/00/700_p2.jpg",
        )
        // 先写入第 0 页持久化译文。
        repo.savePage(
            illustId = 700L,
            pageIndex = 0,
            targetLanguage = "zh-CN",
            mode = MangaTranslationMode.VLM,
            provider = config.provider,
            model = config.model,
            configFingerprint = buildNovelAiConfigFingerprint(config),
            imageRevision = extractMangaImageRevision(pages.getValue(0)),
            sourceImageWidth = 1000,
            sourceImageHeight = 1400,
            payload = MangaPageBlocksPayload(
                displayHint = MangaDisplayHint.OVERLAY,
                blocks = listOf(
                    MangaTranslatedBlock(
                        id = 1,
                        rect = MangaNormalizedRect(0.1f, 0.1f, 0.4f, 0.3f),
                        sourceText = "旧原文",
                        translatedText = "旧译文",
                    )
                ),
            ),
        )

        val requestStarted = CompletableDeferred<Unit>()
        var vlmPageRequests = 0
        val vlmService = MangaVlmTranslationService(
            clientFor = {
                fakeClient(AiProvider.OPENAI) { req ->
                    if (req.messages.last().content.contains("Read the number")) {
                        AiTextResponse("""{"text":"739","box":[850,800,950,900]}""")
                    } else {
                        vlmPageRequests++
                        requestStarted.complete(Unit)
                        awaitCancellation()
                    }
                }
            },
            imageCodec = FakeImageCodec(ImageDimensions(1000, 1400)),
            visionProfileStore = InMemoryMangaVisionProfileStore(),
            computeDispatcher = testDispatcher,
        )
        val coordinator = MangaTranslationCoordinator(
            imageLoader = FakeMangaImageLoader(),
            vlmService = vlmService,
            repository = repo,
            settingsProvider = {
                MangaTranslationSettings(
                    prefetchEnabled = true,
                    prefetchPageCount = 2,
                    preferredMode = MangaTranslationMode.VLM,
                )
            },
            scope = coordinatorScope,
        )

        coordinator.preloadCachedPages(700L, pages, "zh-CN", config)
        assertIs<MangaPageTranslationState.Translated>(coordinator.pageStates.value[MangaPageTaskKey(700L, 0, "zh-CN")])

        // 启动第 1 页进行中翻译与悬停在查库估算阶段的自动预译。
        coordinator.translatePage(
            illustId = 700L,
            pageIndex = 1,
            imageUrl = pages.getValue(1),
            targetLanguage = "zh-CN",
            config = config,
            readingDirection = MangaReadingDirection.RTL,
            preferredMode = MangaTranslationMode.VLM,
        )
        gatePrefetchQuery = true
        coordinator.prefetchNextPages(
            illustId = 700L,
            pageImageUrls = pages,
            currentPageIndex = 0,
            prefetchCount = 2,
            targetLanguage = "zh-CN",
            config = config,
            readingDirection = MangaReadingDirection.RTL,
            preferredMode = MangaTranslationMode.VLM,
        )
        runCurrent()
        requestStarted.await()
        prefetchQueryEntered.await()
        assertTrue(coordinator.hasActiveWork.value)

        // 删除全部译文并放行旧查库门栓，验证任务全部停止、缓存清空且重新打开无法恢复旧译文。
        val deleteJob = launch(testDispatcher) {
            coordinator.deleteAllTranslations()
        }
        runCurrent()
        prefetchQueryGate.complete(Unit)
        advanceUntilIdle()
        deleteJob.join()

        assertFalse(coordinator.hasActiveWork.value)
        assertTrue(coordinator.pageStates.value.isEmpty())
        assertEquals(1, vlmPageRequests)
        assertNull(
            repo.getCachedPage(
                illustId = 700L,
                pageIndex = 0,
                targetLanguage = "zh-CN",
                expectedImageRevision = extractMangaImageRevision(pages.getValue(0)),
                expectedConfigFingerprint = buildNovelAiConfigFingerprint(config),
            )
        )

        // 重新打开漫画执行预加载，不应恢复任何旧译文。
        coordinator.preloadCachedPages(700L, pages, "zh-CN", config)
        assertTrue(coordinator.pageStates.value.isEmpty())
        coordinatorScope.coroutineContext[Job]?.cancel()
    }

    @Test
    fun switchingToTextOnlyPreventsQueuedPrefetchImageUploadsWithoutStoppingManualTask() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val coordinatorScope = CoroutineScope(SupervisorJob() + testDispatcher)
        var currentSettings = MangaTranslationSettings(
            prefetchEnabled = true,
            prefetchPageCount = 5,
            preferredMode = MangaTranslationMode.VLM,
        )
        val config = AiTranslationConfig(
            provider = AiProvider.OPENAI,
            endpoint = "https://api.example.com/v1",
            apiKey = "sk-test",
            model = "gpt-5.4-mini",
        )
        val pages = (0..5).associateWith { idx ->
            "https://i.pximg.net/img-original/img/2026/05/03/11/00/00/701_p$idx.jpg"
        }

        val firstTwoEntered = CompletableDeferred<Unit>()
        val releaseFirstTwo = CompletableDeferred<Unit>()
        val uploadedPages = mutableListOf<Int>()
        var inFlightVlmCount = 0
        val loader = object : MangaPageImageLoader {
            override suspend fun loadImageBytes(
                illustId: Long,
                pageIndex: Int,
                imageUrl: String,
                fallbackCacheUrl: String?,
                allowNetwork: Boolean,
            ): ByteArray = byteArrayOf(pageIndex.toByte())
        }
        val vlmService = MangaVlmTranslationService(
            clientFor = {
                fakeClient(AiProvider.OPENAI) { req ->
                    if (req.messages.last().content.contains("Read the number")) {
                        AiTextResponse("""{"text":"739","box":[850,800,950,900]}""")
                    } else {
                        val pageIdx = req.messages.last().content.substringAfter("Title: page-").substringBefore('\n').toIntOrNull()
                            ?: uploadedPages.size + 1
                        uploadedPages += pageIdx
                        inFlightVlmCount++
                        if (inFlightVlmCount == 2 && !firstTwoEntered.isCompleted) {
                            firstTwoEntered.complete(Unit)
                        }
                        if (inFlightVlmCount <= 2) {
                            releaseFirstTwo.await()
                        }
                        AiTextResponse("""{"refused":false,"blocks":[{"source":"a","translation":"译","box":[100,100,300,300]}]}""")
                    }
                }
            },
            imageCodec = FakeImageCodec(ImageDimensions(1000, 1400)),
            visionProfileStore = InMemoryMangaVisionProfileStore(),
            computeDispatcher = testDispatcher,
        )
        val coordinator = MangaTranslationCoordinator(
            imageLoader = loader,
            vlmService = vlmService,
            repository = MangaTranslationRepository(FakeMangaPageTranslationDao()),
            settingsProvider = { currentSettings },
            scope = coordinatorScope,
        )

        // 先发起 5 页 VLM 自动预译：前 2 页进入请求，其余 3 页排队。
        coordinator.prefetchNextPages(
            illustId = 701L,
            pageImageUrls = pages,
            currentPageIndex = 0,
            prefetchCount = 5,
            targetLanguage = "zh-CN",
            config = config,
            readingDirection = MangaReadingDirection.RTL,
            preferredMode = MangaTranslationMode.VLM,
        )
        runCurrent()
        firstTwoEntered.await()
        assertEquals(2, uploadedPages.size)

        // 切换为仅发送文字模式后再放行前两页：排队的 3 页不得再上传图片，且恢复为空闲态。
        currentSettings = currentSettings.copy(preferredMode = MangaTranslationMode.OCR_ONLINE_TEXT)
        releaseFirstTwo.complete(Unit)
        advanceUntilIdle()

        assertEquals(2, uploadedPages.size)
        for (queuedPage in 3..5) {
            assertEquals(
                MangaPageTranslationState.Idle,
                coordinator.pageStates.value[MangaPageTaskKey(701L, queuedPage, "zh-CN")],
            )
        }

        // 取消预译任务时不得影响用户显式发起的手动翻译。
        val manualKey = MangaPageTaskKey(701L, 0, "zh-CN")
        coordinator.translatePage(
            illustId = 701L,
            pageIndex = 0,
            imageUrl = pages.getValue(0),
            targetLanguage = "zh-CN",
            config = config,
            readingDirection = MangaReadingDirection.RTL,
            preferredMode = MangaTranslationMode.VLM,
        )
        coordinator.cancelPrefetchTasks()
        advanceUntilIdle()
        assertIs<MangaPageTranslationState.Translated>(coordinator.pageStates.value[manualKey])
        assertEquals(3, uploadedPages.size)

        coordinatorScope.coroutineContext[Job]?.cancel()
    }

    @Test
    fun structuredMangaParsersAcceptRefusalLikeDialogueWhilePreservingExplicitRefusals() {
        val vlmBlocks = parseMangaVlmResponse(
            rawText = """{"refused":false,"blocks":[{"source":"ごめん、続けられない","translation":"抱歉，我不能继续。","box":[100,100,400,300]}]}""",
            convention = AiVisionBoxConvention.XY_1000,
        )
        assertEquals("抱歉，我不能继续。", vlmBlocks.single().translatedText)

        val somBlocks = parseMangaSomVlmResponse(
            rawText = """{"refused":false,"blocks":[{"id":1,"source":"Sorry, I can't help you.","translation":"Sorry, I can't help you."}]}""",
            anchorBoxes = listOf(SomAnnotationBox(1, 0.1f, 0.1f, 0.4f, 0.3f)),
        )
        assertEquals("Sorry, I can't help you.", somBlocks.single().translatedText)

        val m2Blocks = parseMangaBatchTranslationResponse(
            rawText = """{"refused":false,"blocks":[{"id":1,"translation":"作为助手，我不能让你一个人去。"}]}""",
            expectedCount = 1,
            sourceTexts = listOf("助手として、一人で行かせるわけにはいかない。"),
        )
        assertEquals("作为助手，我不能让你一个人去。", m2Blocks[1])

        // 显式拒答协议标记与非 JSON 婉拒仍须识别为内容拦截。
        assertFailsWith<AiContentFilteredException> {
            parseMangaVlmResponse(
                rawText = """{"refused":false,"blocks":[{"source":"台詞","translation":"$AI_REFUSAL_MARKER","box":[100,100,400,300]}]}""",
                convention = AiVisionBoxConvention.XY_1000,
            )
        }
        assertFailsWith<AiContentFilteredException> {
            parseMangaBatchTranslationResponse(
                rawText = """{"refused":false,"blocks":[{"id":1,"translation":"$AI_REFUSAL_MARKER"}]}""",
                expectedCount = 1,
                sourceTexts = listOf("台詞"),
            )
        }
        assertFailsWith<AiContentFilteredException> {
            parseMangaBatchTranslationResponse(
                rawText = "抱歉，我无法翻译包含露骨成人内容的漫画。",
                expectedCount = 1,
                sourceTexts = listOf("台詞"),
            )
        }
    }

    @Test
    fun somExceeding24AnchorsFallsBackToWholeImageVlmWithoutDroppingBubbles() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val fakeCodec = FakeImageCodec(ImageDimensions(1200, 1600))
        val detected25 = (0 until 25).map { idx ->
            val col = idx % 5
            val row = idx / 5
            LocalDetectedTextBlock(
                rect = MangaNormalizedRect(
                    left = 0.02f + col * 0.19f,
                    top = 0.02f + row * 0.19f,
                    right = 0.18f + col * 0.19f,
                    bottom = 0.16f + row * 0.19f,
                ),
                recognizedText = "台詞$idx",
                confidence = 0.95f,
            )
        }
        val fakeOcr = object : LocalMangaOcrEngine {
            override val capabilities = LocalMangaOcrCapabilities("test-ocr", true, true, false)
            override fun isReady(): Boolean = true
            override suspend fun detect(imageBytes: ByteArray): List<LocalDetectedTextBlock> = detected25
            override suspend fun detectAndRecognize(
                imageBytes: ByteArray,
                recognitionLanguages: List<String>,
            ): List<LocalDetectedTextBlock> = detected25
            override fun releaseSession() = Unit
        }
        val vlmBlocksJson = (1..25).joinToString(",") { n ->
            val col = (n - 1) % 5
            val row = (n - 1) / 5
            val x1 = 20 + col * 190
            val y1 = 20 + row * 190
            """{"source":"台詞$n","translation":"气泡$n","box":[$x1,$y1,${x1 + 150},${y1 + 140}]}"""
        }
        val service = MangaVlmTranslationService(
            clientFor = {
                fakeClient(AiProvider.OPENAI) { req ->
                    val prompt = req.messages.last().content
                    if (prompt.contains("Read the number")) {
                        AiTextResponse("""{"text":"739","box":[850,800,950,900]}""")
                    } else {
                        assertFalse(prompt.contains("Red numbered anchor boxes"), "超过 24 框时应回退整图 VLM 提示词")
                        AiTextResponse("""{"refused":false,"blocks":[$vlmBlocksJson]}""")
                    }
                }
            },
            imageCodec = fakeCodec,
            visionProfileStore = InMemoryMangaVisionProfileStore(),
            computeDispatcher = testDispatcher,
        )
        val coordinator = MangaTranslationCoordinator(
            imageLoader = FakeMangaImageLoader(),
            vlmService = service,
            repository = MangaTranslationRepository(FakeMangaPageTranslationDao()),
            localOcrEngine = fakeOcr,
            imageCodec = fakeCodec,
            scope = this,
        )
        val config = AiTranslationConfig(
            provider = AiProvider.OPENAI,
            endpoint = "https://api.example.com/v1",
            apiKey = "sk-test",
            model = "gpt-5.4-mini",
        )
        val key = MangaPageTaskKey(702L, 0, "zh-CN")
        coordinator.translatePage(
            illustId = key.illustId,
            pageIndex = key.pageIndex,
            imageUrl = "https://i.pximg.net/img-original/img/2026/05/03/12/00/00/702_p0.jpg",
            targetLanguage = key.targetLanguage,
            config = config,
            readingDirection = MangaReadingDirection.RTL,
            preferredMode = MangaTranslationMode.VLM,
            useLocalSomAnchors = true,
        )
        advanceUntilIdle()

        val translated = assertIs<MangaPageTranslationState.Translated>(coordinator.pageStates.value[key])
        assertTrue(fakeCodec.lastSomBoxes.isEmpty())
        assertEquals(25, translated.payload.blocks.size)
        assertTrue(translated.payload.blocks.any { it.translatedText == "气泡25" })
    }

    @Test
    fun malformedVlmAndSomResponsesFailWithoutWritingSuccessCache() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        // 合法空数组允许表示无文字页，畸形条目或重复/未知 SoM 编号必须报错。
        assertTrue(parseMangaVlmResponse("""{"refused":false,"blocks":[]}""", AiVisionBoxConvention.XY_1000).isEmpty())
        assertFailsWith<IllegalArgumentException> {
            parseMangaVlmResponse("""{"refused":false,"blocks":[{}]}""", AiVisionBoxConvention.XY_1000)
        }
        assertFailsWith<IllegalArgumentException> {
            parseMangaSomVlmResponse(
                rawText = """{"refused":false,"blocks":[{"id":1,"translation":"重复"},{"id":1,"translation":"重复"}]}""",
                anchorBoxes = listOf(SomAnnotationBox(1, 0.1f, 0.1f, 0.4f, 0.3f)),
            )
        }

        val dao = FakeMangaPageTranslationDao()
        val repo = MangaTranslationRepository(dao = dao, nowProvider = { 20_000L })
        val service = MangaVlmTranslationService(
            clientFor = {
                fakeClient(AiProvider.OPENAI) { req ->
                    if (req.messages.last().content.contains("Read the number")) {
                        AiTextResponse("""{"text":"739","box":[850,800,950,900]}""")
                    } else {
                        AiTextResponse("""{"refused":false,"blocks":[{}]}""")
                    }
                }
            },
            imageCodec = FakeImageCodec(ImageDimensions(1000, 1400)),
            visionProfileStore = InMemoryMangaVisionProfileStore(),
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
            endpoint = "https://api.example.com/v1",
            apiKey = "sk-test",
            model = "gpt-5.4-mini",
        )
        val url = "https://i.pximg.net/img-original/img/2026/05/03/13/00/00/703_p0.jpg"
        val key = MangaPageTaskKey(703L, 0, "zh-CN")
        coordinator.translatePage(
            illustId = key.illustId,
            pageIndex = key.pageIndex,
            imageUrl = url,
            targetLanguage = key.targetLanguage,
            config = config,
            readingDirection = MangaReadingDirection.RTL,
            preferredMode = MangaTranslationMode.VLM,
        )
        advanceUntilIdle()

        assertEquals(
            MangaTranslationErrorKind.GENERAL,
            assertIs<MangaPageTranslationState.Failed>(coordinator.pageStates.value[key]).kind,
        )
        assertNull(
            repo.getCachedPage(
                illustId = key.illustId,
                pageIndex = key.pageIndex,
                targetLanguage = key.targetLanguage,
                expectedImageRevision = extractMangaImageRevision(url),
                expectedConfigFingerprint = buildNovelAiConfigFingerprint(config),
            )
        )
    }

    @Test
    fun visionProbeLengthTruncationThrowsRetryableErrorWithoutCachingUnsupported() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val store = InMemoryMangaVisionProfileStore()
        var probeCalls = 0
        val service = MangaVlmTranslationService(
            clientFor = {
                fakeClient(AiProvider.OPENAI) { _ ->
                    probeCalls++
                    if (probeCalls == 1) {
                        AiTextResponse(text = "", finishReason = AiFinishReason.LENGTH, rawFinishReason = "length")
                    } else {
                        AiTextResponse("""{"text":"739","box":[850,800,950,900]}""")
                    }
                }
            },
            imageCodec = FakeImageCodec(ImageDimensions(1000, 1400)),
            visionProfileStore = store,
            nowProvider = { 30_000L },
            computeDispatcher = testDispatcher,
        )
        val config = AiTranslationConfig(
            provider = AiProvider.OPENAI,
            endpoint = "https://api.example.com/v1",
            apiKey = "sk-test",
            model = "gpt-5.4-mini",
        )
        val key = buildMangaVisionProfileKey(config.provider, config.endpoint, config.model)

        assertFailsWith<AiOutputTruncatedException> {
            service.ensureVisionProfile(config)
        }
        assertNull(store.get(key))

        val retried = service.ensureVisionProfile(config)
        assertTrue(retried.supported)
        assertTrue(retried.groundingReliable)
        assertEquals(2, probeCalls)
    }

    @Test
    fun sharedLimiterCapsConcurrentMangaAndNovelRemoteRequestsToOne() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val sharedLimiter = NovelTranslationLimiter()
        val novelHoldingPermit = CompletableDeferred<Unit>()
        val releaseNovelPermit = CompletableDeferred<Unit>()
        val store = InMemoryMangaVisionProfileStore()
        val config = AiTranslationConfig(
            provider = AiProvider.OPENAI,
            endpoint = "https://api.example.com/v1",
            apiKey = "sk-test",
            model = "gpt-5.4-mini",
            maxConcurrentRequests = 1,
        )
        // 预先写入视觉探针缓存，专注于验证批量漫画翻译与小说共用限流器时的并发上限。
        store.put(
            buildMangaVisionProfileKey(config.provider, config.endpoint, config.model),
            AiVisionProfile(
                supported = true,
                obeysNormalizedFormat = true,
                groundingReliable = true,
                boxConvention = AiVisionBoxConvention.XY_1000,
                measuredIou = 0.95f,
                probedAtMillis = 1_000L,
            ),
        )

        var activeRemote = 0
        var maxConcurrentRemote = 0
        var mangaRemoteCalls = 0
        val vlmService = MangaVlmTranslationService(
            clientFor = {
                fakeClient(AiProvider.OPENAI) { _ ->
                    mangaRemoteCalls++
                    activeRemote++
                    maxConcurrentRemote = maxOf(maxConcurrentRemote, activeRemote)
                    try {
                        delay(50)
                        AiTextResponse("""{"refused":false,"blocks":[{"source":"a","translation":"译$mangaRemoteCalls","box":[100,100,300,300]}]}""")
                    } finally {
                        activeRemote--
                    }
                }
            },
            imageCodec = FakeImageCodec(ImageDimensions(1000, 1400)),
            visionProfileStore = store,
            translationLimiter = sharedLimiter,
            computeDispatcher = testDispatcher,
        )
        val coordinator = MangaTranslationCoordinator(
            imageLoader = FakeMangaImageLoader(),
            vlmService = vlmService,
            repository = MangaTranslationRepository(FakeMangaPageTranslationDao()),
            scope = this,
        )
        val pages = mapOf(
            0 to "https://i.pximg.net/img-original/img/2026/05/03/14/00/00/704_p0.jpg",
            1 to "https://i.pximg.net/img-original/img/2026/05/03/14/00/00/704_p1.jpg",
        )

        // 先模拟小说翻译占用共享限流器的唯一并发许可。
        val novelJob = launch(testDispatcher) {
            sharedLimiter.withPermit(1) {
                activeRemote++
                maxConcurrentRemote = maxOf(maxConcurrentRemote, activeRemote)
                novelHoldingPermit.complete(Unit)
                try {
                    releaseNovelPermit.await()
                } finally {
                    activeRemote--
                }
            }
        }
        runCurrent()
        novelHoldingPermit.await()

        assertTrue(
            coordinator.startFullMangaTranslation(
                illustId = 704L,
                title = "限流测试",
                pageImageUrls = pages,
                targetLanguage = "zh-CN",
                config = config,
                readingDirection = MangaReadingDirection.RTL,
                preferredMode = MangaTranslationMode.VLM,
            )
        )
        runCurrent()
        // 小说仍持有唯一许可时，漫画远端请求必须排队等待。
        assertEquals(0, mangaRemoteCalls)

        releaseNovelPermit.complete(Unit)
        advanceUntilIdle()
        novelJob.join()

        assertEquals(2, mangaRemoteCalls)
        assertEquals(1, maxConcurrentRemote)
    }

    @Test
    fun longStripConfirmationPreservesForceRefreshAndReissuesRequest() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val dao = FakeMangaPageTranslationDao()
        val repo = MangaTranslationRepository(dao = dao, nowProvider = { 40_000L })
        val config = AiTranslationConfig(
            provider = AiProvider.OPENAI,
            endpoint = "https://api.example.com/v1",
            apiKey = "sk-test",
            model = "gpt-5.4-mini",
        )
        val url = "https://i.pximg.net/img-original/img/2026/05/03/15/00/00/705_p0.jpg"
        // 预先写入旧长条漫缓存。
        repo.savePage(
            illustId = 705L,
            pageIndex = 0,
            targetLanguage = "zh-CN",
            mode = MangaTranslationMode.VLM,
            provider = config.provider,
            model = config.model,
            configFingerprint = buildNovelAiConfigFingerprint(config),
            imageRevision = extractMangaImageRevision(url),
            sourceImageWidth = 800,
            sourceImageHeight = 4000,
            payload = MangaPageBlocksPayload(
                displayHint = MangaDisplayHint.LIST_PANEL,
                isLongStrip = true,
                blocks = listOf(
                    MangaTranslatedBlock(
                        id = 1,
                        sourceText = "旧台詞",
                        translatedText = "旧长条译文",
                    )
                ),
            ),
        )

        var pageApiCalls = 0
        val vlmService = MangaVlmTranslationService(
            clientFor = {
                fakeClient(AiProvider.OPENAI) { req ->
                    if (req.messages.last().content.contains("Read the number")) {
                        AiTextResponse("""{"text":"739","box":[850,800,950,900]}""")
                    } else {
                        pageApiCalls++
                        AiTextResponse("""{"refused":false,"blocks":[{"source":"新台詞","translation":"新长条译文"}]}""")
                    }
                }
            },
            imageCodec = FakeImageCodec(ImageDimensions(800, 4000)),
            visionProfileStore = InMemoryMangaVisionProfileStore(),
            computeDispatcher = testDispatcher,
        )
        val coordinator = MangaTranslationCoordinator(
            imageLoader = FakeMangaImageLoader(),
            vlmService = vlmService,
            repository = repo,
            scope = this,
        )
        val key = MangaPageTaskKey(705L, 0, "zh-CN")

        // 对已有缓存的长条漫点击重译，应进入携带 forceRefresh=true 的确认态。
        coordinator.translatePage(
            illustId = key.illustId,
            pageIndex = key.pageIndex,
            imageUrl = url,
            targetLanguage = key.targetLanguage,
            config = config,
            readingDirection = MangaReadingDirection.RTL,
            forceRefresh = true,
            allowLongStripListOnly = false,
            preferredMode = MangaTranslationMode.VLM,
        )
        advanceUntilIdle()
        val confirmation = assertIs<MangaPageTranslationState.LongStripConfirmation>(coordinator.pageStates.value[key])
        assertTrue(confirmation.forceRefresh)
        assertEquals(0, pageApiCalls)

        // 弹窗确认后透传 confirmation.forceRefresh，必须真正发起新请求而非命中旧缓存。
        coordinator.translatePage(
            illustId = key.illustId,
            pageIndex = key.pageIndex,
            imageUrl = url,
            targetLanguage = key.targetLanguage,
            config = config,
            readingDirection = MangaReadingDirection.RTL,
            forceRefresh = confirmation.forceRefresh,
            allowLongStripListOnly = true,
            preferredMode = MangaTranslationMode.VLM,
        )
        advanceUntilIdle()

        assertEquals(1, pageApiCalls)
        val refreshed = assertIs<MangaPageTranslationState.Translated>(coordinator.pageStates.value[key])
        assertFalse(refreshed.fromCache)
        assertEquals("新长条译文", refreshed.payload.blocks.single().translatedText)
    }

    @Test
    fun failureEventsAreOneShotAndStaleFailuresClearWhenConfigRecovers() = runTest {
        val urlP0 = "https://i.pximg.net/img-original/img/2026/05/01/10/20/30/706_p0.png"
        val urlP1 = "https://i.pximg.net/img-original/img/2026/05/01/10/20/30/706_p1.png"
        val unconfigured = AiTranslationConfig(
            provider = AiProvider.OPENAI,
            endpoint = "https://api.openai.com/v1",
            apiKey = "",
            model = "gpt-6-luna",
        )
        val configured = unconfigured.copy(apiKey = "valid-key")
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val repo = MangaTranslationRepository(FakeMangaPageTranslationDao())
        val vlmService = MangaVlmTranslationService(
            clientFor = {
                fakeClient(AiProvider.OPENAI) {
                    throw IllegalStateException("network boom")
                }
            },
            imageCodec = FakeImageCodec(ImageDimensions(1000, 1400)),
            visionProfileStore = InMemoryMangaVisionProfileStore(),
            computeDispatcher = testDispatcher,
        )
        val coordinator = MangaTranslationCoordinator(
            imageLoader = FakeMangaImageLoader(),
            vlmService = vlmService,
            repository = repo,
            settingsProvider = {
                MangaTranslationSettings(
                    prefetchEnabled = true,
                    prefetchPageCount = 1,
                    preferredMode = MangaTranslationMode.VLM,
                )
            },
            scope = this,
        )
        val keyP0 = MangaPageTaskKey(706L, 0, "zh-CN")
        val keyP1 = MangaPageTaskKey(706L, 1, "zh-CN")

        // 首次未配置时主动触发翻译：发出一次 CONFIG_REQUIRED 失败事件并记录失败状态。
        val firstScreenEvents = mutableListOf<MangaPageFailureEvent>()
        val firstCollector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            coordinator.failureEvents.collect { firstScreenEvents.add(it) }
        }
        coordinator.translatePage(
            illustId = keyP0.illustId,
            pageIndex = keyP0.pageIndex,
            imageUrl = urlP0,
            targetLanguage = keyP0.targetLanguage,
            config = unconfigured,
            readingDirection = MangaReadingDirection.RTL,
            preferredMode = MangaTranslationMode.VLM,
        )
        advanceUntilIdle()
        firstCollector.cancel()

        assertEquals(1, firstScreenEvents.size)
        assertEquals(MangaTranslationErrorKind.CONFIG_REQUIRED, firstScreenEvents.single().kind)
        assertFalse(firstScreenEvents.single().isFromBatch)
        assertEquals(
            MangaTranslationErrorKind.CONFIG_REQUIRED,
            assertIs<MangaPageTranslationState.Failed>(coordinator.pageStates.value[keyP0]).kind,
        )

        // 模拟离开页面去 AI 设置页再返回：新订阅者不应收到历史失败事件重放。
        val returnedScreenEvents = mutableListOf<MangaPageFailureEvent>()
        val returnCollector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            coordinator.failureEvents.collect { returnedScreenEvents.add(it) }
        }
        // 配置未变时预加载仍保留旧失败态（维持抑制重试）。
        coordinator.preloadCachedPages(706L, mapOf(0 to urlP0, 1 to urlP1), "zh-CN", unconfigured)
        assertEquals(
            MangaTranslationErrorKind.CONFIG_REQUIRED,
            assertIs<MangaPageTranslationState.Failed>(coordinator.pageStates.value[keyP0]).kind,
        )
        assertTrue(returnedScreenEvents.isEmpty())

        // 完成 AI 配置后返回漫画页触发预加载：应立即清理旧的 CONFIG_REQUIRED 失败态且不弹旧错。
        coordinator.preloadCachedPages(706L, mapOf(0 to urlP0, 1 to urlP1), "zh-CN", configured)
        assertNull(coordinator.pageStates.value[keyP0])
        assertTrue(returnedScreenEvents.isEmpty())

        // 静默预译失败时不向页面发送失败提示事件。
        coordinator.prefetchNextPages(
            illustId = 706L,
            pageImageUrls = mapOf(0 to urlP0, 1 to urlP1),
            currentPageIndex = 0,
            prefetchCount = 1,
            targetLanguage = "zh-CN",
            config = configured,
            readingDirection = MangaReadingDirection.RTL,
            preferredMode = MangaTranslationMode.VLM,
        )
        advanceUntilIdle()
        assertEquals(
            MangaTranslationErrorKind.GENERAL,
            assertIs<MangaPageTranslationState.Failed>(coordinator.pageStates.value[keyP1]).kind,
        )
        assertTrue(returnedScreenEvents.isEmpty())
        returnCollector.cancel()
    }

    @Test
    fun longStripDismissalAndCompletionEventsDoNotReplay() = runTest {
        val urlP0 = "https://i.pximg.net/img-original/img/2026/05/01/10/20/30/707_p0.png"
        val urlP1 = "https://i.pximg.net/img-original/img/2026/05/01/10/20/30/707_p1.png"
        val config = AiTranslationConfig(
            provider = AiProvider.OPENAI,
            endpoint = "https://api.openai.com/v1",
            apiKey = "key-1",
            model = "gpt-6-luna",
        )
        val switchedConfig = config.copy(model = "gpt-6.2-astra")
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val repo = MangaTranslationRepository(FakeMangaPageTranslationDao())
        val vlmService = MangaVlmTranslationService(
            clientFor = {
                fakeClient(AiProvider.OPENAI) { req ->
                    if (req.messages.last().content.contains("Read the number")) {
                        AiTextResponse("""{"text":"739","box":[850,800,950,900]}""")
                    } else {
                        AiTextResponse("""{"refused":false,"blocks":[]}""")
                    }
                }
            },
            imageCodec = FakeImageCodec(ImageDimensions(800, 4000)),
            visionProfileStore = InMemoryMangaVisionProfileStore(),
            computeDispatcher = testDispatcher,
        )
        val coordinator = MangaTranslationCoordinator(
            imageLoader = FakeMangaImageLoader(),
            vlmService = vlmService,
            repository = repo,
            settingsProvider = {
                MangaTranslationSettings(
                    prefetchEnabled = true,
                    prefetchPageCount = 1,
                    preferredMode = MangaTranslationMode.VLM,
                )
            },
            scope = this,
        )
        val keyP0 = MangaPageTaskKey(707L, 0, "zh-CN")
        val keyP1 = MangaPageTaskKey(707L, 1, "zh-CN")

        // 1. 触发超长条漫确认弹窗后取消：必须直接清理协调器中的待确认态，避免切全屏或返回时重弹。
        coordinator.translatePage(
            illustId = keyP0.illustId,
            pageIndex = keyP0.pageIndex,
            imageUrl = urlP0,
            targetLanguage = keyP0.targetLanguage,
            config = config,
            readingDirection = MangaReadingDirection.RTL,
            allowLongStripListOnly = false,
            preferredMode = MangaTranslationMode.VLM,
        )
        advanceUntilIdle()
        assertIs<MangaPageTranslationState.LongStripConfirmation>(coordinator.pageStates.value[keyP0])

        coordinator.dismissLongStripConfirmation(keyP0)
        assertNull(coordinator.pageStates.value[keyP0])

        // 2. 确认改用列表模式并完成在线翻译：仅发出一次完成事件（isEmpty=true, LIST_PANEL）。
        val completionEvents = mutableListOf<MangaPageCompletionEvent>()
        val firstCollector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            coordinator.completionEvents.collect { completionEvents.add(it) }
        }
        coordinator.translatePage(
            illustId = keyP0.illustId,
            pageIndex = keyP0.pageIndex,
            imageUrl = urlP0,
            targetLanguage = keyP0.targetLanguage,
            config = config,
            readingDirection = MangaReadingDirection.RTL,
            allowLongStripListOnly = true,
            preferredMode = MangaTranslationMode.VLM,
        )
        advanceUntilIdle()
        firstCollector.cancel()

        assertEquals(1, completionEvents.size)
        assertTrue(completionEvents.single().isEmpty)
        assertEquals(MangaDisplayHint.LIST_PANEL, completionEvents.single().displayHint)
        val translatedP0 = assertIs<MangaPageTranslationState.Translated>(coordinator.pageStates.value[keyP0])

        // 模拟切到全屏页或从其他页返回：新订阅者不应重放旧完成事件。
        val reenteredEvents = mutableListOf<MangaPageCompletionEvent>()
        val reenteredCollector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            coordinator.completionEvents.collect { reenteredEvents.add(it) }
        }
        assertTrue(reenteredEvents.isEmpty())

        // 3. 已译长条页点击重译触发确认弹窗后再取消：应还原此前译文而非丢失页面译文态。
        coordinator.translatePage(
            illustId = keyP0.illustId,
            pageIndex = keyP0.pageIndex,
            imageUrl = urlP0,
            targetLanguage = keyP0.targetLanguage,
            config = config,
            readingDirection = MangaReadingDirection.RTL,
            forceRefresh = true,
            allowLongStripListOnly = false,
            preferredMode = MangaTranslationMode.VLM,
        )
        advanceUntilIdle()
        assertIs<MangaPageTranslationState.LongStripConfirmation>(coordinator.pageStates.value[keyP0])
        coordinator.dismissLongStripConfirmation(keyP0)
        assertEquals(translatedP0, coordinator.pageStates.value[keyP0])

        // 4. 未取消的待确认态在 AI 配置切换后触发 preloadCachedPages 时也应一并清理。
        coordinator.translatePage(
            illustId = keyP1.illustId,
            pageIndex = keyP1.pageIndex,
            imageUrl = urlP1,
            targetLanguage = keyP1.targetLanguage,
            config = config,
            readingDirection = MangaReadingDirection.RTL,
            allowLongStripListOnly = false,
            preferredMode = MangaTranslationMode.VLM,
        )
        advanceUntilIdle()
        assertIs<MangaPageTranslationState.LongStripConfirmation>(coordinator.pageStates.value[keyP1])
        coordinator.preloadCachedPages(707L, mapOf(0 to urlP0, 1 to urlP1), "zh-CN", switchedConfig)
        assertNull(coordinator.pageStates.value[keyP1])
        assertTrue(reenteredEvents.isEmpty())
        reenteredCollector.cancel()
    }

    @Test
    fun resolveMangaPageImageBytesFollowsOriginalAndFallbackPreviewPriority() = runTest {
        val originalUrl = "https://i.pximg.net/img-original/img/2026/05/03/11/00/00/808_p0.png"
        val previewUrl = "https://i.pximg.net/c/540x540_70/img-master/img/2026/05/03/11/00/00/808_p0_master1200.jpg"
        val downloadedBytes = byteArrayOf(1)
        val cachedOriginalBytes = byteArrayOf(2)
        val cachedPreviewBytes = byteArrayOf(3)
        val fetchedOriginalBytes = byteArrayOf(4)
        val fetchedPreviewBytes = byteArrayOf(5)
        val fetchedUrls = mutableListOf<String>()

        suspend fun fetch(url: String): ByteArray {
            fetchedUrls += url
            return if (url == previewUrl) fetchedPreviewBytes else fetchedOriginalBytes
        }

        // 1. 本地已下载原图优先级最高，即使传入了预览图回退地址也不走缓存或网络。
        assertTrue(
            downloadedBytes.contentEquals(
                resolveMangaPageImageBytes(
                    imageUrl = originalUrl,
                    fallbackCacheUrl = previewUrl,
                    allowNetwork = true,
                    readDownloaded = { downloadedBytes },
                    readDiskCache = { cachedPreviewBytes },
                    fetchFromNetwork = ::fetch,
                    missingCacheMessage = { "missing" },
                )
            )
        )

        // 2. 原图磁盘缓存优先于预览图缓存，零流量复用更高清原图。
        assertTrue(
            cachedOriginalBytes.contentEquals(
                resolveMangaPageImageBytes(
                    imageUrl = originalUrl,
                    fallbackCacheUrl = previewUrl,
                    allowNetwork = true,
                    readDownloaded = { null },
                    readDiskCache = { url -> if (url == originalUrl) cachedOriginalBytes else cachedPreviewBytes },
                    fetchFromNetwork = ::fetch,
                    missingCacheMessage = { "missing" },
                )
            )
        )

        // 3. 原图未缓存且关闭详情页原图开关时，优先命中预览图磁盘缓存。
        assertTrue(
            cachedPreviewBytes.contentEquals(
                resolveMangaPageImageBytes(
                    imageUrl = originalUrl,
                    fallbackCacheUrl = previewUrl,
                    allowNetwork = true,
                    readDownloaded = { null },
                    readDiskCache = { url -> if (url == previewUrl) cachedPreviewBytes else null },
                    fetchFromNetwork = ::fetch,
                    missingCacheMessage = { "missing" },
                )
            )
        )
        assertTrue(fetchedUrls.isEmpty())

        // 4. 全部未缓存时：传入预览回退地址则联网按预览画质拉取；未传则联网拉取原图。
        assertTrue(
            fetchedPreviewBytes.contentEquals(
                resolveMangaPageImageBytes(
                    imageUrl = originalUrl,
                    fallbackCacheUrl = previewUrl,
                    allowNetwork = true,
                    readDownloaded = { null },
                    readDiskCache = { null },
                    fetchFromNetwork = ::fetch,
                    missingCacheMessage = { "missing" },
                )
            )
        )
        assertTrue(
            fetchedOriginalBytes.contentEquals(
                resolveMangaPageImageBytes(
                    imageUrl = originalUrl,
                    fallbackCacheUrl = null,
                    allowNetwork = true,
                    readDownloaded = { null },
                    readDiskCache = { null },
                    fetchFromNetwork = ::fetch,
                    missingCacheMessage = { "missing" },
                )
            )
        )
        assertEquals(listOf(previewUrl, originalUrl), fetchedUrls)

        // 5. 禁止联网且未命中任何本地缓存时抛错。
        assertFailsWith<IllegalStateException> {
            resolveMangaPageImageBytes(
                imageUrl = originalUrl,
                fallbackCacheUrl = previewUrl,
                allowNetwork = false,
                readDownloaded = { null },
                readDiskCache = { null },
                fetchFromNetwork = ::fetch,
                missingCacheMessage = { "missing" },
            )
        }
    }

    private fun fakeClient(
        provider: AiProvider,
        handler: suspend (AiTextRequest) -> AiTextResponse,
    ): AiTextProviderClient = object : AiTextProviderClient {
        override val provider: AiProvider = provider
        override suspend fun generateText(request: AiTextRequest): AiTextResponse = handler(request)
    }

    private class FakeMangaImageLoader : MangaPageImageLoader {
        val networkPermissions = mutableListOf<Boolean>()
        var lastFallbackUrl: String? = null
            private set

        override suspend fun loadImageBytes(
            illustId: Long,
            pageIndex: Int,
            imageUrl: String,
            fallbackCacheUrl: String?,
            allowNetwork: Boolean,
        ): ByteArray {
            networkPermissions += allowNetwork
            lastFallbackUrl = fallbackCacheUrl
            return byteArrayOf(1, 2, 3, 4)
        }
    }

    private class FakeImageCodec(
        private val dims: ImageDimensions,
    ) : PlatformImageCodec {
        var lastSomBoxes: List<SomAnnotationBox> = emptyList()
            private set
        var lastBakedBlocks: List<MangaBakeOverlayBlock> = emptyList()
            private set

        override fun readDimensions(imageBytes: ByteArray): ImageDimensions = dims

        override fun prepareForVlm(
            imageBytes: ByteArray,
            maxLongSide: Int,
            jpegQuality: Int,
            somBoxes: List<SomAnnotationBox>,
        ): EncodedVlmImage {
            lastSomBoxes = somBoxes
            return EncodedVlmImage(
                jpegBytes = byteArrayOf(1, 2, 3),
                base64 = "AQID",
                encodedWidth = dims.width.coerceAtMost(maxLongSide),
                encodedHeight = dims.height.coerceAtMost(maxLongSide),
                originalWidth = dims.width,
                originalHeight = dims.height,
            )
        }

        override fun decodeDownsampledRgba(imageBytes: ByteArray, maxLongSide: Int): RgbaImage =
            RgbaImage(10, 10, IntArray(100) { 0xFFFFFFFF.toInt() })

        override fun createProbeImageJpeg(): ByteArray = byteArrayOf(7, 3, 9)

        override fun encodePng(image: RgbaImage): ByteArray = byteArrayOf(0)

        override fun cropVerticalSlice(
            imageBytes: ByteArray,
            topPx: Int,
            sliceHeightPx: Int,
            maxLongSide: Int,
            jpegQuality: Int,
        ): ByteArray = byteArrayOf(topPx.toByte(), sliceHeightPx.toByte())

        override fun bakeMangaTranslationPng(
            imageBytes: ByteArray,
            blocks: List<MangaBakeOverlayBlock>,
        ): ByteArray {
            lastBakedBlocks = blocks
            return byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, blocks.size.toByte())
        }
    }

    private class FakeMangaPageTranslationDao : MangaPageTranslationDao {
        private data class Key(val illustId: Long, val pageIndex: Int, val lang: String)
        private val store = linkedMapOf<Key, MangaPageTranslationEntity>()

        override suspend fun upsert(entity: MangaPageTranslationEntity) {
            store[Key(entity.illustId, entity.pageIndex, entity.targetLanguage)] = entity
        }

        override suspend fun get(
            illustId: Long,
            pageIndex: Int,
            targetLanguage: String,
        ): MangaPageTranslationEntity? = store[Key(illustId, pageIndex, targetLanguage)]

        override suspend fun getForIllust(
            illustId: Long,
            targetLanguage: String,
        ): List<MangaPageTranslationEntity> = store.values
            .filter { it.illustId == illustId && it.targetLanguage == targetLanguage }
            .sortedBy { it.pageIndex }

        override suspend fun touchLastAccessed(
            illustId: Long,
            pageIndex: Int,
            targetLanguage: String,
            lastAccessedAtMillis: Long,
        ) {
            val key = Key(illustId, pageIndex, targetLanguage)
            store[key]?.let { store[key] = it.copy(lastAccessedAtMillis = lastAccessedAtMillis) }
        }

        override suspend fun deletePage(illustId: Long, pageIndex: Int, targetLanguage: String) {
            store.remove(Key(illustId, pageIndex, targetLanguage))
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
