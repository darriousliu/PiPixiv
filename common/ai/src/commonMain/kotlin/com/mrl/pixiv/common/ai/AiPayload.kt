package com.mrl.pixiv.common.ai

import com.mrl.pixiv.common.ai.internal.AI_GENERATION_TIMEOUT_MILLIS
import com.mrl.pixiv.common.data.setting.AiProvider

enum class AiMessageRole {
    SYSTEM,
    USER,
    ASSISTANT,
}

/** 随消息一同发送的多模态图片片段（Base64 编码）。 */
data class AiImageInput(
    val base64Data: String,
    val mimeType: String = "image/jpeg",
    /** OpenAI 兼容接口可选图片细节级别（如 "high"、"auto"）。 */
    val detail: String? = null,
)

data class AiTextMessage(
    val role: AiMessageRole,
    val content: String,
    val images: List<AiImageInput> = emptyList(),
)

data class AiTextRequest(
    val provider: AiProvider,
    val endpoint: String,
    val apiKey: String,
    val model: String,
    val messages: List<AiTextMessage>,
    val maxOutputTokens: Int? = null,
    val responseApi: Boolean = false,
    val extraBody: String = "",
    val generationTimeoutMillis: Long = AI_GENERATION_TIMEOUT_MILLIS,
)

/** 单次 AI 请求返回的 Token 用量明细；未返回的字段为 0。 */
data class AiTokenUsage(
    val inputTokens: Long = 0L,
    val outputTokens: Long = 0L,
    val totalTokens: Long = 0L,
    val cachedInputTokens: Long = 0L,
    val reasoningTokens: Long = 0L,
) {
    /** 是否至少包含一项大于 0 的有效 Token 字段。 */
    val hasAnyTokens: Boolean
        get() = inputTokens > 0L ||
            outputTokens > 0L ||
            totalTokens > 0L ||
            cachedInputTokens > 0L ||
            reasoningTokens > 0L

    /** 优先使用接口返回的总 Token 数，缺省时按输入与输出之和回退。 */
    val resolvedTotalTokens: Long
        get() = if (totalTokens > 0L) totalTokens else (inputTokens + outputTokens)
}

/** AI 单次生成的结构化结束原因。 */
enum class AiFinishReason {
    /** 正常结束（含命中停止词）。 */
    STOP,

    /** 触及输出长度或上下文窗口上限而截断。 */
    LENGTH,

    /** 触发内容审查、版权/背诵拦截或模型显式拒绝。 */
    REFUSAL,

    /** 未知或供应商自定义结束原因。 */
    OTHER,
}

data class AiTextResponse(
    val text: String,
    val usage: AiTokenUsage? = null,
    val finishReason: AiFinishReason = AiFinishReason.STOP,
    val rawFinishReason: String? = null,
    val refusalText: String? = null,
)

data class AiImageRequest(
    val provider: AiProvider,
    val endpoint: String,
    val apiKey: String,
    val model: String,
    val prompt: String,
)

data class AiImageResponse(
    val imageUrls: List<String> = emptyList(),
    val imageBase64List: List<String> = emptyList(),
)
