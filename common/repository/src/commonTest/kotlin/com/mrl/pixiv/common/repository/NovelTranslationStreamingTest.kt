package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.ai.AI_REFUSAL_MARKER
import com.mrl.pixiv.common.ai.AiContentFilteredException
import com.mrl.pixiv.common.ai.AiFinishReason
import com.mrl.pixiv.common.ai.AiOutputTruncatedException
import com.mrl.pixiv.common.ai.AiTextRequest
import com.mrl.pixiv.common.ai.AiTextResponse
import com.mrl.pixiv.common.ai.provider.AiTextProviderClient
import com.mrl.pixiv.common.ai.provider.AiTextStreamEvent
import com.mrl.pixiv.common.data.setting.AiProvider
import com.mrl.pixiv.common.data.setting.AiTranslationConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

class NovelTranslationStreamingTest {
    @Test
    fun appendsConcurrentChunksOnlyInSourceOrderAndStreamsSubsequentDeltas() = runTest {
        val second = launchBufferedChunkStream(
            stream = flow {
                delay(20.milliseconds)
                emit(ChunkStreamEvent.Delta("B1"))
                delay(30.milliseconds)
                emit(ChunkStreamEvent.Delta("B2"))
                emit(ChunkStreamEvent.Completed("B1B2"))
            },
            start = CoroutineStart.DEFAULT,
        )
        val third = launchBufferedChunkStream(
            stream = flow {
                delay(1.milliseconds)
                emit(ChunkStreamEvent.Delta("C"))
                emit(ChunkStreamEvent.Completed("C"))
            },
            start = CoroutineStart.DEFAULT,
        )

        val progress = combineTranslatedChunks(
            firstChunk = flowOf(
                ChunkStreamEvent.Delta("A"),
                ChunkStreamEvent.Completed("A"),
            ),
            remainingChunks = listOf(second, third),
            totalChunks = 3,
        ).toList()

        assertEquals("A\nB1B2\nC", progress.last().text)
        assertTrue(progress.last().isComplete)
        // 第 2 片在轮到自己时仍在生成，必须实时吐出增量 B1 再吐出 B1B2；第 3 片已完成则按序追加。
        assertEquals(
            listOf("A", "A\nB1", "A\nB1B2", "A\nB1B2\nC"),
            progress.map { it.text }.distinct(),
        )
    }

    @Test
    fun singleConcurrencyStreamsEveryChunkSequentiallyWithoutBlocking() = runTest {
        val limiter = NovelTranslationLimiter()
        val second = launchBufferedChunkStream(
            stream = flow {
                limiter.withPermit(1) {
                    emit(ChunkStreamEvent.Delta("二前半"))
                    delay(10.milliseconds)
                    emit(ChunkStreamEvent.Delta("二后半"))
                    emit(ChunkStreamEvent.Completed("二前半二后半"))
                }
            },
            start = CoroutineStart.LAZY,
        )

        val progress = combineTranslatedChunks(
            firstChunk = flow {
                limiter.withPermit(1) {
                    second.start()
                    emit(ChunkStreamEvent.Delta("一"))
                    emit(ChunkStreamEvent.Completed("一"))
                }
            },
            remainingChunks = listOf(second),
            totalChunks = 2,
        ).toList()

        assertEquals(
            listOf("一", "一\n二前半", "一\n二前半二后半"),
            progress.map { it.text }.distinct(),
        )
        assertTrue(progress.last().isComplete)
    }

    @Test
    fun resetDropsDisplayedAndBufferedDeltasBeforeRetry() = runTest {
        val second = launchBufferedChunkStream(
            stream = flow {
                emit(ChunkStreamEvent.Delta("旧译文"))
                delay(10.milliseconds)
                emit(ChunkStreamEvent.Delta("应丢弃的缓冲"))
                emit(ChunkStreamEvent.Reset)
                delay(10.milliseconds)
                emit(ChunkStreamEvent.Delta("新译文"))
                delay(10.milliseconds)
                emit(ChunkStreamEvent.Completed("新译文结束"))
            },
            start = CoroutineStart.DEFAULT,
        )

        val progress = combineTranslatedChunks(
            firstChunk = flowOf(ChunkStreamEvent.Completed("已完成")),
            remainingChunks = listOf(second),
            totalChunks = 2,
        ).toList()

        assertEquals(
            listOf("已完成", "已完成\n旧译文", "已完成", "已完成\n新译文", "已完成\n新译文结束"),
            progress.map { it.text },
        )
    }

    @Test
    fun cancellationCancelsPendingChunkRequests() = runTest {
        var firstStreamCancelled = false
        val second = backgroundScope.launchBufferedChunkStream(
            stream = flow { awaitCancellation() },
            start = CoroutineStart.DEFAULT,
        )
        val third = backgroundScope.launchBufferedChunkStream(
            stream = flow { awaitCancellation() },
            start = CoroutineStart.DEFAULT,
        )

        combineTranslatedChunks(
            firstChunk = flow {
                try {
                    emit(ChunkStreamEvent.Delta("A"))
                    awaitCancellation()
                } finally {
                    firstStreamCancelled = true
                }
            },
            remainingChunks = listOf(second, third),
            totalChunks = 3,
        ).take(1).toList()

        assertTrue(firstStreamCancelled)
        assertTrue(second.isCancelled)
        assertTrue(third.isCancelled)
    }

    @Test
    fun incompleteFirstStreamFailsAndCancelsPendingChunks() = runTest {
        val pending = backgroundScope.launchBufferedChunkStream(
            stream = flow { awaitCancellation() },
            start = CoroutineStart.LAZY,
        )

        assertFailsWith<IllegalStateException> {
            combineTranslatedChunks(
                firstChunk = flowOf(ChunkStreamEvent.Delta("partial")),
                remainingChunks = listOf(pending),
                totalChunks = 2,
            ).toList()
        }
        assertTrue(pending.isCancelled)
    }

    @Test
    fun metadataPromptCombinesTitleAndCaptionInOneJsonInput() {
        val title = "Source \"title\""
        val caption = "<a href=\"https://example.com/work?id=1\">Source caption</a>"

        val prompt = buildNovelMetadataTranslationPrompt(
            title = title,
            caption = caption,
            targetLanguage = "简体中文",
        )
        val input = Json.parseToJsonElement(
            prompt.substringAfter("输入 JSON：\n").trim(),
        ).jsonObject

        assertEquals(setOf("title", "caption"), input.keys)
        assertEquals(title, input.getValue("title").jsonPrimitive.content)
        assertEquals(caption, input.getValue("caption").jsonPrimitive.content)
        assertTrue(prompt.contains("完整保留简介中的 HTML 标签、属性和结构"))
        assertTrue(prompt.contains("原样保留所有 URL"))
    }

    @Test
    fun metadataParserAcceptsOnlyTitleAndCaptionStrings() {
        val translated = parseNovelMetadataTranslation(
            """{"title":"译文标题","caption":"<a href=\"https://example.com\">译文简介</a>"}""",
        )

        assertEquals("译文标题", translated.title)
        assertEquals(
            "<a href=\"https://example.com\">译文简介</a>",
            translated.caption,
        )
        assertEquals(
            "",
            parseNovelMetadataTranslation("""{"title":"译文标题","caption":""}""").caption,
        )
    }

    @Test
    fun metadataParserRejectsBlankTitleAndNonContractJson() {
        listOf(
            """{"title":"","caption":"简介"}""",
            """{"title":"标题"}""",
            """{"title":"标题","caption":"简介","tags":[]}""",
            """{"title":"标题","caption":null}""",
            """["标题","简介"]""",
            """```json
                {"title":"标题","caption":"简介"}
            ```""".trimIndent(),
        ).forEach { response ->
            assertFails {
                parseNovelMetadataTranslation(response)
            }
        }
    }

    @Test
    fun bodyAndMetadataCacheWritesPreserveEachOtherForTheSameConfiguration() = runTest {
        val repository = NovelTranslationRepository(FakeNovelTranslationDao())

        awaitAll(
            async {
                repository.saveTranslation(
                    novelId = 2L,
                    targetLanguage = "en",
                    provider = AiProvider.OPENAI,
                    model = "model",
                    configFingerprint = "config",
                    sourceMd5 = "body-hash",
                    translatedText = "translated body",
                )
            },
            async {
                repository.saveMetadataTranslation(
                    novelId = 2L,
                    targetLanguage = "en",
                    provider = AiProvider.OPENAI,
                    model = "model",
                    configFingerprint = "config",
                    metadataSourceMd5 = "metadata-hash",
                    translatedTitle = "translated title",
                    translatedCaption = "translated caption",
                )
            },
        )

        val cached = repository.getTranslation(
            novelId = 2L,
            targetLanguage = "en",
        )
        assertEquals("body-hash", cached?.sourceMd5)
        assertEquals("translated body", cached?.translatedText)
        assertEquals("metadata-hash", cached?.metadataSourceMd5)
        assertEquals("translated title", cached?.translatedTitle)
        assertEquals("translated caption", cached?.translatedCaption)
    }

    @Test
    fun configurationChangeClearsTheIncompatibleCachedFragment() = runTest {
        val repository = NovelTranslationRepository(FakeNovelTranslationDao())
        repository.saveMetadataTranslation(
            novelId = 2L,
            targetLanguage = "en",
            provider = AiProvider.OPENAI,
            model = "old-model",
            configFingerprint = "old-config",
            metadataSourceMd5 = "metadata-hash",
            translatedTitle = "old title",
            translatedCaption = "old caption",
        )

        repository.saveTranslation(
            novelId = 2L,
            targetLanguage = "en",
            provider = AiProvider.CLAUDE,
            model = "new-model",
            configFingerprint = "new-config",
            sourceMd5 = "body-hash",
            translatedText = "new body",
        )

        val cached = repository.getTranslation(
            novelId = 2L,
            targetLanguage = "en",
        )
        assertEquals("new body", cached?.translatedText)
        assertEquals("", cached?.metadataSourceMd5)
        assertEquals("", cached?.translatedTitle)
        assertEquals("", cached?.translatedCaption)

        repository.saveMetadataTranslation(
            novelId = 2L,
            targetLanguage = "en",
            provider = AiProvider.GEMINI,
            model = "latest-model",
            configFingerprint = "latest-config",
            metadataSourceMd5 = "latest-metadata-hash",
            translatedTitle = "latest title",
            translatedCaption = "latest caption",
        )

        val metadataOnly = repository.getTranslation(
            novelId = 2L,
            targetLanguage = "en",
        )
        assertEquals("", metadataOnly?.sourceMd5)
        assertEquals("", metadataOnly?.translatedText)
        assertEquals("latest-metadata-hash", metadataOnly?.metadataSourceMd5)
        assertEquals("latest title", metadataOnly?.translatedTitle)
        assertEquals("latest caption", metadataOnly?.translatedCaption)
    }

    @Test
    fun targetLanguageResolutionRespectsPlatformOverrideAndDisplayLanguage() {
        assertEquals(
            "zh-CN",
            resolveNovelTranslationTargetLanguage(
                appLanguage = "ja",
                currentLocaleTag = "zh-CN",
                useAppLanguageOverride = false,
            ),
        )
        assertEquals(
            "en",
            resolveNovelTranslationTargetLanguage(
                appLanguage = "ja",
                currentLocaleTag = "   ",
                useAppLanguageOverride = false,
            ),
        )
        assertEquals(
            "ja",
            resolveNovelTranslationTargetLanguage(
                appLanguage = "ja",
                currentLocaleTag = "zh-CN",
                useAppLanguageOverride = true,
            ),
        )
        assertEquals(
            "zh-CN",
            resolveNovelTranslationTargetLanguage(
                appLanguage = null,
                currentLocaleTag = "zh-CN",
                useAppLanguageOverride = true,
            ),
        )

        assertEquals("简体中文", toNovelTranslationDisplayLanguage("zh-CN"))
        assertEquals("简体中文", toNovelTranslationDisplayLanguage("zh-Hans-CN"))
        assertEquals("繁体中文", toNovelTranslationDisplayLanguage("zh-Hant-HK"))
        assertEquals("English", toNovelTranslationDisplayLanguage("en-US"))
        assertEquals("Türkçe", toNovelTranslationDisplayLanguage("tr"))
    }

    @Test
    fun refusalAndSoftRefusalFailImmediatelyWithoutSavingDraftOrRetrying() = runTest {
        var attempts = 0
        val completedChunks = mutableListOf<String>()
        val client = object : AiTextProviderClient {
            override val provider: AiProvider = AiProvider.OPENAI

            override suspend fun generateText(request: AiTextRequest): AiTextResponse =
                AiTextResponse(text = AI_REFUSAL_MARKER)

            override fun generateTextStream(request: AiTextRequest): Flow<AiTextStreamEvent> = flow {
                attempts++
                if (attempts == 1) {
                    emit(AiTextStreamEvent.Delta("前半段"))
                    emit(
                        AiTextStreamEvent.Completed(
                            text = "前半段",
                            finishReason = AiFinishReason.REFUSAL,
                            rawFinishReason = "content_filter",
                        )
                    )
                } else {
                    emit(AiTextStreamEvent.Delta(AI_REFUSAL_MARKER))
                    emit(AiTextStreamEvent.Completed(text = AI_REFUSAL_MARKER))
                }
            }
        }
        val service = NovelAiTranslationService(
            clientFor = { client },
            translationLimiter = NovelTranslationLimiter(),
        )
        val config = AiTranslationConfig(
            provider = AiProvider.OPENAI,
            endpoint = "https://api.openai.com/v1",
            apiKey = "key",
            model = "gpt-5",
        )

        val hardRefusal = assertFailsWith<AiContentFilteredException> {
            service.translateStreaming(
                text = "原文段落一\n原文段落二",
                targetLanguageTag = "zh-CN",
                config = config,
                onChunkCompleted = { _, text -> completedChunks += text },
            ).toList()
        }
        assertEquals("content_filter", hardRefusal.rawReason)
        assertEquals(1, attempts)
        assertTrue(completedChunks.isEmpty())

        val softRefusal = assertFailsWith<AiContentFilteredException> {
            service.translateStreaming(
                text = "原文段落一\n原文段落二",
                targetLanguageTag = "zh-CN",
                config = config,
                onChunkCompleted = { _, text -> completedChunks += text },
            ).toList()
        }
        assertEquals("soft_refusal_marker", softRefusal.rawReason)
        assertEquals(2, attempts)
        assertTrue(completedChunks.isEmpty())

        // 元数据返回软拒答标记时也应识别为内容拦截，而非普通 JSON 解析错误。
        assertFailsWith<AiContentFilteredException> {
            service.translateMetadata(
                title = "原标题",
                caption = "原简介",
                targetLanguageTag = "zh-CN",
                config = config,
            )
        }
    }

    @Test
    fun lengthTruncationSplitsChunkInHalfOnceAndFailsWithoutLoopIfHalfStillTruncates() = runTest {
        val prompts = mutableListOf<String>()
        val client = object : AiTextProviderClient {
            override val provider: AiProvider = AiProvider.OPENAI

            override suspend fun generateText(request: AiTextRequest): AiTextResponse =
                AiTextResponse("""{"title":"标题","caption":""}""")

            override fun generateTextStream(request: AiTextRequest): Flow<AiTextStreamEvent> = flow {
                val content = request.messages.last().content
                prompts += content
                val sourcePart = content.substringAfter("原文：\n")
                if (sourcePart.contains("第一段") && sourcePart.contains("第二段")) {
                    emit(AiTextStreamEvent.Delta("被截断的半截"))
                    emit(
                        AiTextStreamEvent.Completed(
                            text = "被截断的半截",
                            finishReason = AiFinishReason.LENGTH,
                            rawFinishReason = "length",
                        )
                    )
                } else if (sourcePart.contains("第一段")) {
                    emit(AiTextStreamEvent.Delta("译文一"))
                    emit(AiTextStreamEvent.Completed(text = "译文一"))
                } else {
                    emit(AiTextStreamEvent.Delta("译文二"))
                    emit(AiTextStreamEvent.Completed(text = "译文二"))
                }
            }
        }
        val service = NovelAiTranslationService(
            clientFor = { client },
            translationLimiter = NovelTranslationLimiter(),
        )
        val config = AiTranslationConfig(
            provider = AiProvider.OPENAI,
            endpoint = "https://api.openai.com/v1",
            apiKey = "key",
            model = "gpt-5",
        )
        val savedChunks = mutableListOf<Pair<Int, String>>()

        val finalProgress = service.translateStreaming(
            text = "第一段内容\n第二段内容",
            targetLanguageTag = "zh-CN",
            config = config,
            onChunkCompleted = { idx, text -> savedChunks += idx to text },
        ).last()

        assertEquals("译文一\n译文二", finalProgress.text)
        assertTrue(finalProgress.isComplete)
        assertEquals(3, prompts.size)
        assertEquals(listOf(0 to "译文一\n译文二"), savedChunks)

        // 若拆分后的子块仍然触及长度上限，不再继续递归拆分或普通重试，直接抛出 AiOutputTruncatedException。
        var persistentLengthCalls = 0
        val alwaysTruncatedClient = object : AiTextProviderClient {
            override val provider: AiProvider = AiProvider.OPENAI
            override suspend fun generateText(request: AiTextRequest): AiTextResponse =
                AiTextResponse(text = "", finishReason = AiFinishReason.LENGTH, rawFinishReason = "max_tokens")

            override fun generateTextStream(request: AiTextRequest): Flow<AiTextStreamEvent> = flow {
                persistentLengthCalls++
                emit(AiTextStreamEvent.Completed(text = "半截", finishReason = AiFinishReason.LENGTH, rawFinishReason = "max_tokens"))
            }
        }
        val failingService = NovelAiTranslationService(
            clientFor = { alwaysTruncatedClient },
            translationLimiter = NovelTranslationLimiter(),
        )
        assertFailsWith<AiOutputTruncatedException> {
            failingService.translateStreaming(
                text = "第一段内容\n第二段内容",
                targetLanguageTag = "zh-CN",
                config = config,
            ).toList()
        }
        // 1 次整块 + 1 次前半子块即终止，不递归拆半也不触发瞬时重试。
        assertEquals(2, persistentLengthCalls)
    }

    @Test
    fun translateMetadataAcceptsValidJsonWithRefusalLikeTitleAndRejectsUnstructuredRefusal() = runTest {
        val responses = ArrayDeque(
            listOf(
                AiTextResponse("""{"title":"「抱歉，我不能继续。」","caption":""}"""),
                AiTextResponse("""{"title":"抱歉，我不能继续","caption":"简短简介"}"""),
                AiTextResponse("抱歉，我无法翻译包含露骨性描写的内容。"),
            )
        )
        val client = object : AiTextProviderClient {
            override val provider: AiProvider = AiProvider.OPENAI
            override suspend fun generateText(request: AiTextRequest): AiTextResponse = responses.removeFirst()
        }
        val service = NovelAiTranslationService(
            clientFor = { client },
            translationLimiter = NovelTranslationLimiter(),
        )
        val config = AiTranslationConfig(
            provider = AiProvider.OPENAI,
            endpoint = "https://api.openai.com/v1",
            apiKey = "key",
            model = "gpt-5",
        )

        val quotedTitle = service.translateMetadata(
            title = "「ごめん、続けられない。」",
            caption = "",
            targetLanguageTag = "zh-CN",
            config = config,
        )
        assertEquals("「抱歉，我不能继续。」", quotedTitle.title)
        assertEquals("", quotedTitle.caption)

        val plainTitle = service.translateMetadata(
            title = "ごめん、続けられない",
            caption = "短い紹介",
            targetLanguageTag = "zh-CN",
            config = config,
        )
        assertEquals("抱歉，我不能继续", plainTitle.title)
        assertEquals("简短简介", plainTitle.caption)

        assertFailsWith<AiContentFilteredException> {
            service.translateMetadata(
                title = "原标题",
                caption = "原简介",
                targetLanguageTag = "zh-CN",
                config = config,
            )
        }
    }
}
