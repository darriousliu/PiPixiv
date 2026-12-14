package com.mrl.pixiv.common.ai.provider

import com.mrl.pixiv.common.ai.TestNetworkFeature

import com.mrl.pixiv.common.ai.AiFinishReason
import com.mrl.pixiv.common.ai.AiMessageRole
import com.mrl.pixiv.common.ai.AiTextMessage
import com.mrl.pixiv.common.ai.AiTextRequest
import com.mrl.pixiv.common.ai.AiTokenUsage
import com.mrl.pixiv.common.ai.internal.AiHttpClientHolder
import com.mrl.pixiv.common.ai.model.OpenAiApiType
import com.mrl.pixiv.common.data.setting.AiProvider
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class OpenAiStreamParserTest {
    @Test
    fun terminalFrameStopsCollectionEvenWhenTransportStaysOpen() = runTest {
        val events = openAiStreamEvents(
            dataFrames = flow {
                emit("""{"choices":[{"delta":{"reasoning_content":"internal","content":"done"},"finish_reason":null}]}""")
                emit("[DONE]")
                awaitCancellation()
            },
            apiType = OpenAiApiType.CHAT_COMPLETIONS,
        ).toList()

        assertEquals(
            listOf(
                AiTextStreamEvent.Reasoning,
                AiTextStreamEvent.Delta("done"),
                AiTextStreamEvent.Completed("done"),
            ),
            events,
        )
    }

    @Test
    fun parsesChatCompletionsDeltaAndFinish() {
        val delta = parseOpenAiStreamFrame(
            data = """{"choices":[{"delta":{"content":"你好"},"finish_reason":null}]}""",
            apiType = OpenAiApiType.CHAT_COMPLETIONS,
        )
        val finished = parseOpenAiStreamFrame(
            data = """{"choices":[{"delta":{},"finish_reason":"stop"}]}""",
            apiType = OpenAiApiType.CHAT_COMPLETIONS,
        )

        assertEquals("你好", delta.delta)
        assertTrue(!delta.completed)
        assertTrue(finished.completed)
    }

    @Test
    fun responsesStreamEmitsReasoningWithoutAddingItToCompletedText() = runTest {
        val events = openAiStreamEvents(
            dataFrames = flow {
                emit("""{"type":"response.reasoning_summary_text.delta","delta":"internal"}""")
                emit("""{"type":"response.output_text.delta","delta":"Hello"}""")
                emit("""{"type":"response.completed"}""")
            },
            apiType = OpenAiApiType.RESPONSES,
        ).toList()

        assertEquals(
            listOf(
                AiTextStreamEvent.Reasoning,
                AiTextStreamEvent.Delta("Hello"),
                AiTextStreamEvent.Completed("Hello"),
            ),
            events,
        )
    }

    @Test
    fun parsesResponsesDeltaAndCompletion() {
        val delta = parseOpenAiStreamFrame(
            data = """{"type":"response.output_text.delta","delta":"Hello"}""",
            apiType = OpenAiApiType.RESPONSES,
        )
        val completed = parseOpenAiStreamFrame(
            data = """{"type":"response.completed","response":{"id":"resp_1"}}""",
            apiType = OpenAiApiType.RESPONSES,
        )

        assertEquals("Hello", delta.delta)
        assertTrue(completed.completed)
    }

    @Test
    fun doneMarkerCompletesEitherApi() {
        assertTrue(
            parseOpenAiStreamFrame("[DONE]", OpenAiApiType.CHAT_COMPLETIONS).completed
        )
        assertTrue(
            parseOpenAiStreamFrame(" [DONE] ", OpenAiApiType.RESPONSES).completed
        )
    }

    @Test
    fun propagatesProviderAndMalformedEventErrors() {
        val providerError = parseOpenAiStreamFrame(
            data = """{"error":{"message":"rate limited"}}""",
            apiType = OpenAiApiType.CHAT_COMPLETIONS,
        )
        val malformed = parseOpenAiStreamFrame(
            data = "not-json",
            apiType = OpenAiApiType.RESPONSES,
        )

        assertEquals("rate limited", providerError.error)
        assertNotNull(malformed.error)
    }

    @Test
    fun extraBodyCannotDisableStreaming() {
        val client = OpenAiTextClient(AiHttpClientHolder(TestNetworkFeature))
        val body = client.buildStreamingBody(
            request = AiTextRequest(
                provider = AiProvider.OPENAI,
                endpoint = "https://example.com",
                apiKey = "key",
                model = "model",
                messages = listOf(AiTextMessage(AiMessageRole.USER, "hello")),
                extraBody = """{"stream":false,"temperature":0.25}""",
            ),
            apiType = OpenAiApiType.CHAT_COMPLETIONS,
        )

        assertTrue(body.getValue("stream").jsonPrimitive.boolean)
        assertEquals("0.25", body.getValue("temperature").jsonPrimitive.content)
        assertEquals(
            true,
            body["stream_options"]?.let { it.toString().contains("\"include_usage\":true") },
        )
    }

    @Test
    fun capturesTrailingChatCompletionsUsageAndResponsesUsage() = runTest {
        val chatEvents = openAiStreamEvents(
            dataFrames = flow {
                emit("""{"choices":[{"delta":{"content":"你好"},"finish_reason":null}]}""")
                emit("""{"choices":[{"delta":{},"finish_reason":"stop"}]}""")
                emit(
                    """{"choices":[],"usage":{"prompt_tokens":120,"completion_tokens":45,"total_tokens":165,"prompt_tokens_details":{"cached_tokens":30},"completion_tokens_details":{"reasoning_tokens":10}}}"""
                )
                awaitCancellation()
            },
            apiType = OpenAiApiType.CHAT_COMPLETIONS,
            waitForUsageAfterFinish = true,
        ).toList()

        assertEquals(
            AiTextStreamEvent.Completed(
                text = "你好",
                usage = AiTokenUsage(
                    inputTokens = 120,
                    outputTokens = 45,
                    totalTokens = 165,
                    cachedInputTokens = 30,
                    reasoningTokens = 10,
                ),
                finishReason = AiFinishReason.STOP,
                rawFinishReason = "stop",
            ),
            chatEvents.last(),
        )

        val responsesEvents = openAiStreamEvents(
            dataFrames = flow {
                emit("""{"type":"response.output_text.delta","delta":"Hello"}""")
                emit(
                    """{"type":"response.completed","response":{"id":"resp_1","usage":{"input_tokens":80,"output_tokens":20,"total_tokens":100,"input_tokens_details":{"cached_tokens":16},"output_tokens_details":{"reasoning_tokens":4}}}}"""
                )
            },
            apiType = OpenAiApiType.RESPONSES,
        ).toList()

        assertEquals(
            AiTextStreamEvent.Completed(
                text = "Hello",
                usage = AiTokenUsage(
                    inputTokens = 80,
                    outputTokens = 20,
                    totalTokens = 100,
                    cachedInputTokens = 16,
                    reasoningTokens = 4,
                ),
            ),
            responsesEvents.last(),
        )
    }

    @Test
    fun completesAfterGraceTimeoutWhenTrailingUsageNeverArrives() = runTest {
        val events = openAiStreamEvents(
            dataFrames = flow {
                emit("""{"choices":[{"delta":{"content":"ok"},"finish_reason":null}]}""")
                emit("""{"choices":[{"delta":{},"finish_reason":"stop"}]}""")
                awaitCancellation()
            },
            apiType = OpenAiApiType.CHAT_COMPLETIONS,
            waitForUsageAfterFinish = true,
            trailingUsageTimeoutMillis = 500L,
        ).toList()

        assertEquals(
            AiTextStreamEvent.Completed(
                text = "ok",
                usage = null,
                finishReason = AiFinishReason.STOP,
                rawFinishReason = "stop",
            ),
            events.last(),
        )
    }

    @Test
    fun parsesChatCompletionsRefusalContentFilterAndLength() = runTest {
        val filteredEvents = openAiStreamEvents(
            dataFrames = flow {
                emit("""{"choices":[{"delta":{"content":"半截译文"},"finish_reason":null}]}""")
                emit("""{"choices":[{"delta":{},"finish_reason":"content_filter"}]}""")
                emit("""{"choices":[],"usage":{"prompt_tokens":10,"completion_tokens":5,"total_tokens":15}}""")
            },
            apiType = OpenAiApiType.CHAT_COMPLETIONS,
            waitForUsageAfterFinish = true,
        ).toList()

        val filteredCompleted = filteredEvents.last() as AiTextStreamEvent.Completed
        assertEquals(AiFinishReason.REFUSAL, filteredCompleted.finishReason)
        assertEquals("content_filter", filteredCompleted.rawFinishReason)
        assertEquals(15L, filteredCompleted.usage?.totalTokens)

        val refusalDeltaEvents = openAiStreamEvents(
            dataFrames = flow {
                emit("""{"choices":[{"delta":{"refusal":"I cannot translate this."},"finish_reason":null}]}""")
                emit("""{"choices":[{"delta":{},"finish_reason":"stop"}]}""")
            },
            apiType = OpenAiApiType.CHAT_COMPLETIONS,
        ).toList()

        assertTrue(refusalDeltaEvents.none { it is AiTextStreamEvent.Delta })
        val refusalCompleted = refusalDeltaEvents.single() as AiTextStreamEvent.Completed
        assertEquals(AiFinishReason.REFUSAL, refusalCompleted.finishReason)
        assertEquals("refusal", refusalCompleted.rawFinishReason)
        assertEquals("", refusalCompleted.text)
        assertEquals("I cannot translate this.", refusalCompleted.refusalText)

        val lengthEvents = openAiStreamEvents(
            dataFrames = flow {
                emit("""{"choices":[{"delta":{"content":"截断"},"finish_reason":"length"}]}""")
            },
            apiType = OpenAiApiType.CHAT_COMPLETIONS,
        ).toList()
        val lengthCompleted = lengthEvents.last() as AiTextStreamEvent.Completed
        assertEquals(AiFinishReason.LENGTH, lengthCompleted.finishReason)
        assertEquals("length", lengthCompleted.rawFinishReason)
    }

    @Test
    fun parsesResponsesIncompleteAndRefusalEvents() = runTest {
        val lengthEvents = openAiStreamEvents(
            dataFrames = flow {
                emit("""{"type":"response.output_text.delta","delta":"半截"}""")
                emit(
                    """{"type":"response.incomplete","response":{"status":"incomplete","incomplete_details":{"reason":"max_output_tokens"},"usage":{"input_tokens":50,"output_tokens":100,"total_tokens":150}}}"""
                )
            },
            apiType = OpenAiApiType.RESPONSES,
        ).toList()

        val lengthCompleted = lengthEvents.last() as AiTextStreamEvent.Completed
        assertEquals(AiFinishReason.LENGTH, lengthCompleted.finishReason)
        assertEquals("max_output_tokens", lengthCompleted.rawFinishReason)
        assertEquals(150L, lengthCompleted.usage?.totalTokens)

        val contentFilterEvents = openAiStreamEvents(
            dataFrames = flow {
                emit(
                    """{"type":"response.incomplete","response":{"status":"incomplete","incomplete_details":{"reason":"content_filter"}}}"""
                )
            },
            apiType = OpenAiApiType.RESPONSES,
        ).toList()

        val filterCompleted = contentFilterEvents.single() as AiTextStreamEvent.Completed
        assertEquals(AiFinishReason.REFUSAL, filterCompleted.finishReason)
        assertEquals("content_filter", filterCompleted.rawFinishReason)

        val refusalEvents = openAiStreamEvents(
            dataFrames = flow {
                emit("""{"type":"response.refusal.delta","delta":"Sorry, "}""")
                emit("""{"type":"response.refusal.done","refusal":"Sorry, I cannot assist."}""")
                emit("""{"type":"response.completed","response":{"status":"completed"}}""")
            },
            apiType = OpenAiApiType.RESPONSES,
        ).toList()

        assertTrue(refusalEvents.none { it is AiTextStreamEvent.Delta })
        val refusalCompleted = refusalEvents.single() as AiTextStreamEvent.Completed
        assertEquals(AiFinishReason.REFUSAL, refusalCompleted.finishReason)
        assertEquals("refusal", refusalCompleted.rawFinishReason)
        assertEquals("Sorry, I cannot assist.", refusalCompleted.refusalText)
    }
}
