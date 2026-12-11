package com.mrl.pixiv.common.ai

import com.mrl.pixiv.common.ai.internal.jsonArrayOrNull
import com.mrl.pixiv.common.ai.internal.jsonObjectOrNull
import com.mrl.pixiv.common.ai.internal.stringOrNull
import com.mrl.pixiv.common.ai.provider.ClaudeTextClient
import com.mrl.pixiv.common.ai.provider.GeminiTextClient
import com.mrl.pixiv.common.ai.provider.OpenAiTextClient
import com.mrl.pixiv.common.data.setting.AiProvider
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AiVisionProbeTest {
    @Test
    fun buildsMultimodalRequestBodiesAcrossAllThreeProviders() {
        val request = AiVisionProbe.buildProbeRequest(
            provider = AiProvider.OPENAI,
            endpoint = "https://api.openai.com/v1",
            apiKey = "key",
            model = "gpt-6-luna",
            probeImageBase64 = "QUJD",
        )

        val holder = com.mrl.pixiv.common.ai.internal.AiHttpClientHolder(TestNetworkFeature)
        val openAiClient = OpenAiTextClient(httpClientHolder = holder)
        val chatBody = openAiClient.buildChatCompletionsBody(request)
        val chatContent = chatBody["messages"]?.jsonArrayOrNull()?.single()?.jsonObjectOrNull()?.get("content")?.jsonArrayOrNull()
        assertEquals(2, chatContent?.size)
        assertEquals("text", chatContent?.get(0)?.jsonObjectOrNull()?.get("type").stringOrNull())
        assertEquals("image_url", chatContent?.get(1)?.jsonObjectOrNull()?.get("type").stringOrNull())
        val imageUrlObj = chatContent?.get(1)?.jsonObjectOrNull()?.get("image_url")?.jsonObjectOrNull()
        assertEquals("data:image/jpeg;base64,QUJD", imageUrlObj?.get("url").stringOrNull())
        assertEquals("high", imageUrlObj?.get("detail").stringOrNull())

        val responsesBody = openAiClient.buildResponsesBody(request)
        val responsesContent = responsesBody["input"]?.jsonArrayOrNull()?.single()?.jsonObjectOrNull()?.get("content")?.jsonArrayOrNull()
        assertEquals(2, responsesContent?.size)
        assertEquals("input_text", responsesContent?.get(0)?.jsonObjectOrNull()?.get("type").stringOrNull())
        assertEquals("input_image", responsesContent?.get(1)?.jsonObjectOrNull()?.get("type").stringOrNull())
        assertEquals("data:image/jpeg;base64,QUJD", responsesContent?.get(1)?.jsonObjectOrNull()?.get("image_url").stringOrNull())

        val claudeRequest = AiVisionProbe.buildProbeRequest(
            provider = AiProvider.CLAUDE,
            endpoint = "https://api.anthropic.com",
            apiKey = "key",
            model = "claude-haiku-5-5",
            probeImageBase64 = "QUJD",
        )
        val claudeBody = ClaudeTextClient(httpClientHolder = holder)
            .buildRequestBody(claudeRequest, streaming = false)
        val claudeContent = claudeBody["messages"]?.jsonArrayOrNull()?.single()?.jsonObjectOrNull()?.get("content")?.jsonArrayOrNull()
        assertEquals(2, claudeContent?.size)
        assertEquals("image", claudeContent?.get(0)?.jsonObjectOrNull()?.get("type").stringOrNull())
        val claudeSource = claudeContent?.get(0)?.jsonObjectOrNull()?.get("source")?.jsonObjectOrNull()
        assertEquals("base64", claudeSource?.get("type").stringOrNull())
        assertEquals("image/jpeg", claudeSource?.get("media_type").stringOrNull())
        assertEquals("QUJD", claudeSource?.get("data").stringOrNull())
        assertEquals("text", claudeContent?.get(1)?.jsonObjectOrNull()?.get("type").stringOrNull())

        val geminiRequest = AiVisionProbe.buildProbeRequest(
            provider = AiProvider.GEMINI,
            endpoint = "https://generativelanguage.googleapis.com",
            apiKey = "key",
            model = "gemini-4-hydrogen",
            probeImageBase64 = "QUJD",
        )
        val geminiBody = GeminiTextClient(httpClientHolder = holder)
            .buildRequestBody(geminiRequest)
        val geminiParts = geminiBody["contents"]?.jsonArrayOrNull()?.single()?.jsonObjectOrNull()?.get("parts")?.jsonArrayOrNull()
        assertEquals(2, geminiParts?.size)
        val inlineData = geminiParts?.get(0)?.jsonObjectOrNull()?.get("inline_data")?.jsonObjectOrNull()
        assertEquals("image/jpeg", inlineData?.get("mime_type").stringOrNull())
        assertEquals("QUJD", inlineData?.get("data").stringOrNull())
        assertNotNull(geminiParts?.get(1)?.jsonObjectOrNull()?.get("text").stringOrNull())
    }

    @Test
    fun evaluatesXy1000AndGeminiYx1000ProbeResponsesAccurately() {
        val openAiOk = AiVisionProbe.evaluateResponse(
            provider = AiProvider.OPENAI,
            responseText = """```json
                {"text":"739","box":[850,800,950,900]}
                ```""".trimIndent(),
        )
        assertTrue(openAiOk.supported)
        assertTrue(openAiOk.obeysNormalizedFormat)
        assertTrue(openAiOk.groundingReliable)
        assertEquals(1f, openAiOk.measuredIou, 0.001f)
        assertEquals(AiVisionBoxConvention.XY_1000, openAiOk.boxConvention)

        val geminiOk = AiVisionProbe.evaluateResponse(
            provider = AiProvider.GEMINI,
            responseText = """{"text":"739","box_2d":[800,850,900,950]}""",
        )
        assertTrue(geminiOk.supported)
        assertTrue(geminiOk.obeysNormalizedFormat)
        assertTrue(geminiOk.groundingReliable)
        assertEquals(1f, geminiOk.measuredIou, 0.001f)
        assertEquals(AiVisionBoxConvention.YX_1000, geminiOk.boxConvention)

        // 若模型忽视归一化返回像素坐标（含 > 1000 值），判定不遵从归一化约定但支持视觉读取，应走列表面板兜底。
        val pixelResponse = AiVisionProbe.evaluateResponse(
            provider = AiProvider.OPENAI,
            responseText = """{"text":"739","box":[1020,640,1140,720]}""",
        )
        assertTrue(pixelResponse.supported)
        assertFalse(pixelResponse.obeysNormalizedFormat)
        assertFalse(pixelResponse.groundingReliable)

        // 若模型把 Gemini YX 坐标写成了 XY 导致框错位，IoU 不足应判不可靠。
        val swappedAxis = AiVisionProbe.evaluateResponse(
            provider = AiProvider.GEMINI,
            responseText = """{"text":"739","box_2d":[850,800,950,900]}""",
        )
        assertTrue(swappedAxis.supported)
        assertTrue(swappedAxis.obeysNormalizedFormat)
        assertFalse(swappedAxis.groundingReliable)
        assertTrue(swappedAxis.measuredIou < AiVisionProbe.MIN_RELIABLE_IOU)

        // 未读出目标数字判定不支持视觉。
        val unreadable = AiVisionProbe.evaluateResponse(
            provider = AiProvider.CLAUDE,
            responseText = """{"text":"123","box":[850,800,950,900]}""",
        )
        assertFalse(unreadable.supported)
        assertFalse(unreadable.groundingReliable)
    }

    @Test
    fun rejectsOutOfBoundsAndDegenerateNormalizedRects() {
        assertNull(AiVisionProbe.parseNormalized1000Rect(listOf(900.0, 800.0, 850.0, 900.0), AiVisionBoxConvention.XY_1000))
        assertNull(AiVisionProbe.parseNormalized1000Rect(listOf(-1.0, 800.0, 950.0, 900.0), AiVisionBoxConvention.XY_1000))
        assertNull(AiVisionProbe.parseNormalized1000Rect(listOf(850.0, 800.0, 1020.0, 900.0), AiVisionBoxConvention.XY_1000))
        assertTrue(
            AiVisionProbe.isUnsupportedVisionError(
                AiHttpStatusException(400, "Model does not support image input")
            )
        )
        assertFalse(
            AiVisionProbe.isUnsupportedVisionError(
                AiHttpStatusException(500, "Internal server error")
            )
        )
    }
}
