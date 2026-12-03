package com.mrl.pixiv.common.util

import kotlinx.io.IOException

/**
 * Pixiv 服务端暂时无法处理请求：正在维护，或返回了服务器错误。
 *
 * 继承 [IOException]，沿用"网络类失败可稍后重试"的现有判断。
 * [serverMessage] 是服务端返回的原始说明，只用于日志排查，界面仍使用本地化文案。
 */
class PixivServiceException(
    val statusCode: Int,
    val isMaintenance: Boolean,
    val serverMessage: String? = null,
) : IOException(
    buildString {
        append("Pixiv service unavailable (HTTP $statusCode, maintenance=$isMaintenance)")
        if (serverMessage != null) append(": $serverMessage")
    },
)

/** 沿异常链查找 [PixivServiceException]。 */
fun Throwable.findPixivServiceException(): PixivServiceException? =
    generateSequence(this) { it.cause }.take(8).filterIsInstance<PixivServiceException>().firstOrNull()
