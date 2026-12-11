package com.mrl.pixiv.common.ai.provider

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
                AiTextStreamEvent.Completed("第一句第二句"),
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
            ),
            geminiEvents.last(),
        )
    }
}
