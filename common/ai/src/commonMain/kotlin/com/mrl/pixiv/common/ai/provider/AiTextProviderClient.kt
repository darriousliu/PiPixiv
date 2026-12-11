package com.mrl.pixiv.common.ai.provider

import com.mrl.pixiv.common.ai.AiFinishReason
import com.mrl.pixiv.common.ai.AiTextRequest
import com.mrl.pixiv.common.ai.AiTextResponse
import com.mrl.pixiv.common.ai.AiTokenUsage
import com.mrl.pixiv.common.data.setting.AiProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

sealed interface AiTextStreamEvent {
    /**
     * 推理模型思考期间收到推理增量时发出，只用于存活信号和进度推进。
     * 事件不含任何文本，消费方不得将它拼入译文。
     */
    data object Reasoning : AiTextStreamEvent

    data class Delta(val text: String) : AiTextStreamEvent

    data class Completed(
        val text: String,
        val usage: AiTokenUsage? = null,
        val finishReason: AiFinishReason = AiFinishReason.STOP,
        val rawFinishReason: String? = null,
        val refusalText: String? = null,
    ) : AiTextStreamEvent
}

interface AiTextProviderClient {
    val provider: AiProvider

    suspend fun generateText(request: AiTextRequest): AiTextResponse

    fun generateTextStream(request: AiTextRequest): Flow<AiTextStreamEvent> = flow {
        val response = generateText(request)
        if (response.text.isNotEmpty()) {
            emit(AiTextStreamEvent.Delta(response.text))
        }
        emit(
            AiTextStreamEvent.Completed(
                text = response.text,
                usage = response.usage,
                finishReason = response.finishReason,
                rawFinishReason = response.rawFinishReason,
                refusalText = response.refusalText,
            )
        )
    }
}
