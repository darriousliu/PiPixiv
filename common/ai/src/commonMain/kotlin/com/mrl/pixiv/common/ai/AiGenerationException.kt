package com.mrl.pixiv.common.ai

/**
 * AI 生成因内容安全策略、版权背诵拦截或模型拒答而终止。
 *
 * 属于非瞬时错误，调用方不应触发普通网络重试，而应直接提示或交由降级路径处理。
 */
class AiContentFilteredException(
    val rawReason: String? = null,
    val refusalText: String? = null,
    message: String = buildContentFilteredMessage(rawReason),
) : IllegalStateException(message)

/**
 * AI 生成因触及输出 Token 或上下文窗口上限被截断。
 *
 * 属于非瞬时错误，调用方不应进行原样重试。
 */
class AiOutputTruncatedException(
    val rawReason: String? = null,
    message: String = buildOutputTruncatedMessage(rawReason),
) : IllegalStateException(message)

private fun buildContentFilteredMessage(rawReason: String?): String =
    if (rawReason.isNullOrBlank()) {
        "AI refused or filtered this content."
    } else {
        "AI refused or filtered this content ($rawReason)."
    }

private fun buildOutputTruncatedMessage(rawReason: String?): String =
    if (rawReason.isNullOrBlank()) {
        "AI output was truncated due to token limit."
    } else {
        "AI output was truncated due to token limit ($rawReason)."
    }
