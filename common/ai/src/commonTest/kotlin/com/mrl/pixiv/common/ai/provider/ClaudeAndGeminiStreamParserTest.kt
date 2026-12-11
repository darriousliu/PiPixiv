package com.mrl.pixiv.common.ai.provider

import com.mrl.pixiv.common.ai.AiFinishReason
import com.mrl.pixiv.common.ai.AiMessageRole
import com.mrl.pixiv.common.ai.AiTextMessage
import com.mrl.pixiv.common.ai.AiTextRequest
import com.mrl.pixiv.common.ai.AiTokenUsage
import com.mrl.pixiv.common.ai.TestNetworkFeature
import com.mrl.pixiv.common.ai.internal.AiHttpClientHolder
import com.mrl.pixiv.common.data.setting.AiProvider
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ClaudeAndGeminiStreamParserTest {
    @Test
    fun claudeStreamEmitsReasoningAndTextDeltasAndStopsOnMessageStop() = runTest {
        val events = claudeStreamEvents(
            dataFrames = flow {
                emit("""{"type":"message_start","message":{"id":"msg_1"}}""")
                emit("""{"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"内部推理"}}""")
                emit("""{"type":"content_block_delta","index":1,"delta":{"type":"text_delta","text":"你好"}}""")
                emit("""{"type":"content_block_delta","index":1,"delta":{"type":"text_delta","text":"世界"}}""")
                emit("""{"type":"message_stop"}""")
                awaitCancellation()
            }
        ).toList()

        assertEquals(
            listOf(
                AiTextStreamEvent.Reasoning,
                AiTextStreamEvent.Delta("你好"),
                AiTextStreamEvent.Delta("世界"),
                AiTextStreamEvent.Completed("你好世界"),
            ),
            events,
        )
    }

    @Test
    fun claudeExtraBodyCannotDisableStreamingAndPropagatesErrors() = runTest {
        val client = ClaudeTextClient(AiHttpClientHolder(TestNetworkFeature))
        val body = client.buildRequestBody(
            request = AiTextRequest(
                provider = AiProvider.CLAUDE,
                endpoint = "https://api.anthropic.com",
                apiKey = "key",
                model = "claude-sonnet-4-5",
                messages = listOf(AiTextMessage(AiMessageRole.USER, "hello")),
                extraBody = """{"stream":false,"temperature":0.2}""",
            ),
            streaming = true,
        )

        assertTrue(body.getValue("stream").jsonPrimitive.boolean)
        assertEquals("0.2", body.getValue("temperature").jsonPrimitive.content)

        val error = assertFailsWith<IllegalStateException> {
            claudeStreamEvents(
                dataFrames = flow {
                    emit("""{"type":"error","error":{"type":"overloaded_error","message":"overloaded"}}""")
                }
            ).toList()
        }
        assertEquals("overloaded", error.message)
    }

    @Test
    fun geminiStreamEmitsReasoningAndTextDeltasAndStopsOnFinishReason() = runTest {
        val events = geminiStreamEvents(
            dataFrames = flow {
                emit("""{"candidates":[{"content":{"parts":[{"text":"思考过程","thought":true},{"text":"第一句"}]}}]}""")
                emit("""{"candidates":[{"content":{"parts":[{"text":"第二句"}]},"finishReason":"STOP"}]}""")
                awaitCancellation()
            }
        ).toList()

        assertEquals(
            listOf(
                AiTextStreamEvent.Reasoning,
                AiTextStreamEvent.Delta("第一句"),
                AiTextStreamEvent.Delta("第二句"),
                AiTextStreamEvent.Completed(
                    text = "第一句第二句",
                    finishReason = AiFinishReason.STOP,
                    rawFinishReason = "STOP",
                ),
            ),
            events,
        )
    }

    @Test
    fun geminiStreamingUrlAndErrorHandlingWork() {
        val client = GeminiTextClient(AiHttpClientHolder(TestNetworkFeature))
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:streamGenerateContent?alt=sse",
            client.geminiUrl(
                endpoint = "https://generativelanguage.googleapis.com",
                model = "gemini-2.5-flash",
                streaming = true,
            ),
        )
        assertEquals(
            "quota exceeded",
            parseGeminiStreamFrame("""{"error":{"message":"quota exceeded"}}""").error,
        )
        assertNotNull(parseGeminiStreamFrame("not-json").error)
    }

    @Test
    fun parsesClaudeAndGeminiStreamTokenUsage() = runTest {
        val claudeEvents = claudeStreamEvents(
            dataFrames = flow {
                emit(
                    """{"type":"message_start","message":{"id":"msg_1","usage":{"input_tokens":100,"cache_creation_input_tokens":20,"cache_read_input_tokens":50,"output_tokens":1}}}"""
                )
                emit("""{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"译文"}}""")
                emit("""{"type":"message_delta","delta":{"stop_reason":"end_turn"},"usage":{"output_tokens":42}}""")
                emit("""{"type":"message_stop"}""")
            }
        ).toList()

        assertEquals(
            AiTextStreamEvent.Completed(
                text = "译文",
                usage = AiTokenUsage(
                    inputTokens = 170,
                    outputTokens = 42,
                    totalTokens = 212,
                    cachedInputTokens = 50,
                ),
                finishReason = AiFinishReason.STOP,
                rawFinishReason = "end_turn",
            ),
            claudeEvents.last(),
        )

        val geminiEvents = geminiStreamEvents(
            dataFrames = flow {
                emit("""{"candidates":[{"content":{"parts":[{"text":"片段"}]}}]}""")
                emit(
                    """{"candidates":[{"content":{"parts":[{"text":"完成"}]},"finishReason":"STOP"}],"usageMetadata":{"promptTokenCount":90,"candidatesTokenCount":30,"thoughtsTokenCount":12,"cachedContentTokenCount":25,"totalTokenCount":132}}"""
                )
            }
        ).toList()

        assertEquals(
            AiTextStreamEvent.Completed(
                text = "片段完成",
                usage = AiTokenUsage(
                    inputTokens = 90,
                    outputTokens = 42,
                    totalTokens = 132,
                    cachedInputTokens = 25,
                    reasoningTokens = 12,
                ),
                finishReason = AiFinishReason.STOP,
                rawFinishReason = "STOP",
            ),
            geminiEvents.last(),
        )
    }

    @Test
    fun parsesClaudeRefusalAndLengthStopReasons() = runTest {
        val refusalEvents = claudeStreamEvents(
            dataFrames = flow {
                emit("""{"type":"message_start","message":{"id":"msg_refuse","usage":{"input_tokens":50}}}""")
                emit("""{"type":"message_delta","delta":{"stop_reason":"refusal"},"usage":{"output_tokens":0}}""")
                emit("""{"type":"message_stop"}""")
            }
        ).toList()

        val refusal = refusalEvents.single() as AiTextStreamEvent.Completed
        assertEquals(AiFinishReason.REFUSAL, refusal.finishReason)
        assertEquals("refusal", refusal.rawFinishReason)
        assertEquals("", refusal.text)

        val maxTokensEvents = claudeStreamEvents(
            dataFrames = flow {
                emit("""{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"半截"}}""")
                emit("""{"type":"message_delta","delta":{"stop_reason":"max_tokens"},"usage":{"output_tokens":100}}""")
                emit("""{"type":"message_stop"}""")
            }
        ).toList()

        val truncated = maxTokensEvents.last() as AiTextStreamEvent.Completed
        assertEquals(AiFinishReason.LENGTH, truncated.finishReason)
        assertEquals("max_tokens", truncated.rawFinishReason)
        assertEquals(AiFinishReason.LENGTH, mapClaudeFinishReason("model_context_window_exceeded"))
    }

    @Test
    fun parsesGeminiSafetyRecitationPromptBlockAndMaxTokens() = runTest {
        val promptBlocked = geminiStreamEvents(
            dataFrames = flow {
                emit("""{"promptFeedback":{"blockReason":"SAFETY"},"usageMetadata":{"promptTokenCount":40,"totalTokenCount":40}}""")
            }
        ).toList()

        val blockedCompleted = promptBlocked.single() as AiTextStreamEvent.Completed
        assertEquals(AiFinishReason.REFUSAL, blockedCompleted.finishReason)
        assertEquals("promptFeedback:SAFETY", blockedCompleted.rawFinishReason)
        assertEquals("", blockedCompleted.text)

        val recitationEvents = geminiStreamEvents(
            dataFrames = flow {
                emit("""{"candidates":[{"content":{"parts":[{"text":"开头"}]},"finishReason":"FINISH_REASON_UNSPECIFIED"}]}""")
                emit("""{"candidates":[{"content":{"parts":[]},"finishReason":"RECITATION"}]}""")
            }
        ).toList()

        val recitationCompleted = recitationEvents.last() as AiTextStreamEvent.Completed
        assertEquals(AiFinishReason.REFUSAL, recitationCompleted.finishReason)
        assertEquals("RECITATION", recitationCompleted.rawFinishReason)

        listOf("SAFETY", "RECITATION", "BLOCKLIST", "SPII", "PROHIBITED_CONTENT").forEach { reason ->
            assertEquals(AiFinishReason.REFUSAL, mapGeminiFinishReason(reason))
        }
        assertEquals(AiFinishReason.LENGTH, mapGeminiFinishReason("MAX_TOKENS"))
    }
}
