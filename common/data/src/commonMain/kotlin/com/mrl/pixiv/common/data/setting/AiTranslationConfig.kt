package com.mrl.pixiv.common.data.setting

import kotlinx.serialization.Serializable

@Serializable
enum class AiProvider {
    OPENAI,
    CLAUDE,
    GEMINI,
}

/**
 * Built-in text models, verified against the provider catalogs on 2026-12-05.
 *
 * https://developers.openai.com/api/docs/models
 * https://platform.claude.com/docs/en/models/overview
 * https://ai.google.dev/gemini-api/docs/models
 */
sealed interface Model {
    val modelId: String

    enum class OpenAI(override val modelId: String) : Model {
        GPT_6_2_ASTRA("gpt-6.2-astra"),
        GPT_6_2_SOL("gpt-6.2-sol"),
        GPT_6_1_TERRA("gpt-6.1-terra"),
        GPT_6_LUNA("gpt-6-luna"),
    }

    enum class Claude(override val modelId: String) : Model {
        CLAUDE_FABLE_5_2("claude-fable-5-2"),
        CLAUDE_OPUS_5_5("claude-opus-5-5"),
        CLAUDE_SONNET_5_5("claude-sonnet-5-5"),
        CLAUDE_HAIKU_5_5("claude-haiku-5-5"),
    }

    enum class Gemini(override val modelId: String) : Model {
        GEMINI_4_CARBON("gemini-4-carbon"),
        GEMINI_4_NEON("gemini-4-neon"),
        GEMINI_4_HYDROGEN("gemini-4-hydrogen"),
        GEMINI_3_5_FLASH_LITE("gemini-3.5-flash-lite"),
    }
}

@Serializable
data class AiTranslationConfig(
    val provider: AiProvider = AiProvider.OPENAI,
    val endpoint: String = defaultEndpoint(AiProvider.OPENAI),
    val apiKey: String = "",
    val model: String = defaultModel(AiProvider.OPENAI).modelId,
    val responseApi: Boolean = false,
    val extraBody: String = "",
    val generationTimeoutSeconds: Int = GENERATION_TIMEOUT_DEFAULT_SECONDS,
    val maxConcurrentRequests: Int = MAX_CONCURRENT_REQUESTS_DEFAULT,
    val enableStoryBibleExtraction: Boolean = false,
    val sequentialCoherenceMode: Boolean = false,
    val endpointPresetId: String? = null,
    /** 仅对本机或局域网地址生效：由用户显式允许空 API Key 发起请求。 */
    val allowEmptyApiKey: Boolean = false,
) {
    companion object {
        const val GENERATION_TIMEOUT_MIN_SECONDS = 30
        const val GENERATION_TIMEOUT_DEFAULT_SECONDS = 180
        const val GENERATION_TIMEOUT_MAX_SECONDS = 1800
        const val MAX_CONCURRENT_REQUESTS_MIN = 1
        const val MAX_CONCURRENT_REQUESTS_DEFAULT = 2

        fun defaultEndpoint(provider: AiProvider): String = when (provider) {
            AiProvider.OPENAI -> "https://api.openai.com/v1"
            AiProvider.CLAUDE -> "https://api.anthropic.com"
            AiProvider.GEMINI -> "https://generativelanguage.googleapis.com"
        }

        fun defaultModel(provider: AiProvider): Model = when (provider) {
            AiProvider.OPENAI -> Model.OpenAI.GPT_6_LUNA
            AiProvider.CLAUDE -> Model.Claude.CLAUDE_HAIKU_5_5
            AiProvider.GEMINI -> Model.Gemini.GEMINI_4_HYDROGEN
        }

        fun suggestedModels(provider: AiProvider): List<Model> = when (provider) {
            AiProvider.OPENAI -> listOf(
                Model.OpenAI.GPT_6_2_ASTRA,
                Model.OpenAI.GPT_6_2_SOL,
                Model.OpenAI.GPT_6_1_TERRA,
                Model.OpenAI.GPT_6_LUNA,
            )
            AiProvider.CLAUDE -> listOf(
                Model.Claude.CLAUDE_FABLE_5_2,
                Model.Claude.CLAUDE_OPUS_5_5,
                Model.Claude.CLAUDE_SONNET_5_5,
                Model.Claude.CLAUDE_HAIKU_5_5,
            )

            AiProvider.GEMINI -> listOf(
                Model.Gemini.GEMINI_4_CARBON,
                Model.Gemini.GEMINI_4_NEON,
                Model.Gemini.GEMINI_4_HYDROGEN,
            )
        }
    }
}
