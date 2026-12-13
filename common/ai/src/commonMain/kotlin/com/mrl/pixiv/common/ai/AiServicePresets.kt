package com.mrl.pixiv.common.ai

import com.mrl.pixiv.common.data.setting.AiProvider
import com.mrl.pixiv.common.data.setting.AiTranslationConfig
import io.ktor.http.Url

/** 在线 AI 服务商预设标识。 */
enum class AiOnlineServicePresetId(val storageId: String) {
    OPENAI("online:openai"),
    ANTHROPIC("online:anthropic"),
    GOOGLE_GEMINI("online:google_gemini"),
    DEEPSEEK("online:deepseek"),
    ALIYUN_BAILIAN("online:aliyun_bailian"),
    VOLCENGINE_ARK("online:volcengine_ark"),
    ZHIPU_BIGMODEL("online:zhipu_bigmodel"),
    MOONSHOT_KIMI("online:moonshot_kimi"),
    MINIMAX("online:minimax"),
    SILICONFLOW("online:siliconflow"),
    TENCENT_HUNYUAN("online:tencent_hunyuan"),
    BAIDU_QIANFAN("online:baidu_qianfan"),
    STEPFUN("online:stepfun"),
    OPENROUTER("online:openrouter"),
}

/** 本地或局域网 LLM 网关预设标识。 */
enum class AiGatewayPresetId(val storageId: String) {
    OLLAMA("gateway:ollama"),
    LM_STUDIO("gateway:lm_studio"),
    MAGPIE("gateway:magpie"),
    CLI_PROXY_API("gateway:cli_proxy_api"),
    LLAMA_SERVER("gateway:llama_server"),
    SUB2API("gateway:sub2api"),
    VLLM("gateway:vllm"),
    SGLANG("gateway:sglang"),
    LITELLM("gateway:litellm"),
    NEW_API("gateway:new_api"),
    NINE_ROUTER("gateway:9router"),
    CLAUDE_CODE_ROUTER("gateway:claude_code_router"),
    DOCKER_MODEL_RUNNER("gateway:docker_model_runner"),
    EXO("gateway:exo"),
    JAN("gateway:jan"),
    XINFERENCE("gateway:xinference"),
    TABBY_API("gateway:tabby_api"),
    KOBOLDCPP("gateway:koboldcpp"),
}

/** 网关在局域网扫描时的优先级分层。 */
enum class AiGatewayScanTier {
    PRIMARY,
    SECONDARY,
}

/** OpenAI 兼容协议端点定义，明确区分是否支持 `/responses` 接口。 */
data class AiOpenAiEndpointSpec(
    val endpointOrPath: String,
    val supportsResponsesApi: Boolean,
)

/** 在线 AI 服务预设。各协议字段为 null 时表示官方未提供该协议，不展示在对应协议的预设中。 */
data class AiOnlineServicePreset(
    val id: AiOnlineServicePresetId,
    val openAi: AiOpenAiEndpointSpec? = null,
    val claudeEndpoint: String? = null,
    val geminiEndpoint: String? = null,
) {
    fun endpointFor(provider: AiProvider): String? = when (provider) {
        AiProvider.OPENAI -> openAi?.endpointOrPath
        AiProvider.CLAUDE -> claudeEndpoint
        AiProvider.GEMINI -> geminiEndpoint
    }

    fun supports(provider: AiProvider): Boolean = endpointFor(provider) != null

    val supportsOpenAiResponsesApi: Boolean
        get() = openAi?.supportsResponsesApi == true
}

/** 本地与局域网 LLM 网关预设。各协议路径字段为 null 时表示不原生支持该协议。 */
data class AiGatewayPreset(
    val id: AiGatewayPresetId,
    val displayName: String,
    val defaultPort: Int,
    val scanTier: AiGatewayScanTier,
    val requiresApiKeyByDefault: Boolean,
    val openAi: AiOpenAiEndpointSpec? = null,
    val claudePath: String? = null,
    val geminiPath: String? = null,
) {
    fun pathFor(provider: AiProvider): String? = when (provider) {
        AiProvider.OPENAI -> openAi?.endpointOrPath
        AiProvider.CLAUDE -> claudePath
        AiProvider.GEMINI -> geminiPath
    }

    fun supports(provider: AiProvider): Boolean = pathFor(provider) != null

    fun endpointFor(
        provider: AiProvider,
        host: String = LOCALHOST_LOOPBACK,
        port: Int = defaultPort,
    ): String? {
        val path = pathFor(provider) ?: return null
        val normalizedHost = if (':' in host && !host.startsWith('[')) "[$host]" else host
        val cleanPath = path.trimEnd('/')
        return "http://$normalizedHost:$port$cleanPath"
    }

    val supportsOpenAiResponsesApi: Boolean
        get() = openAi?.supportsResponsesApi == true

    /** 按目标主机判断该网关是否要求 API Key（Magpie 本机回环免密，局域网需密钥）。 */
    fun requiresApiKeyFor(host: String): Boolean =
        if (id == AiGatewayPresetId.MAGPIE) !isLoopbackHost(host) else requiresApiKeyByDefault
}

/** 当前配置解析出的匹配预设。未匹配时视为自定义，不受预设协议能力限制。 */
sealed interface ResolvedAiServicePreset {
    val storageId: String
    val supportsResponsesApi: Boolean

    data class Online(val preset: AiOnlineServicePreset) : ResolvedAiServicePreset {
        override val storageId: String get() = preset.id.storageId
        override val supportsResponsesApi: Boolean get() = preset.supportsOpenAiResponsesApi
    }

    data class Gateway(
        val preset: AiGatewayPreset,
        val host: String,
        val isLoopback: Boolean,
    ) : ResolvedAiServicePreset {
        override val storageId: String get() = preset.id.storageId
        override val supportsResponsesApi: Boolean get() = preset.supportsOpenAiResponsesApi
    }
}

/**
 * 经官方文档核对的在线服务与本地/局域网 LLM 网关预设目录。
 */
object AiServicePresets {
    val onlinePresets: List<AiOnlineServicePreset> = listOf(
        AiOnlineServicePreset(
            id = AiOnlineServicePresetId.OPENAI,
            openAi = AiOpenAiEndpointSpec("https://api.openai.com/v1", supportsResponsesApi = true),
        ),
        AiOnlineServicePreset(
            id = AiOnlineServicePresetId.ANTHROPIC,
            claudeEndpoint = "https://api.anthropic.com",
        ),
        AiOnlineServicePreset(
            id = AiOnlineServicePresetId.GOOGLE_GEMINI,
            openAi = AiOpenAiEndpointSpec(
                "https://generativelanguage.googleapis.com/v1beta/openai",
                supportsResponsesApi = false,
            ),
            geminiEndpoint = "https://generativelanguage.googleapis.com",
        ),
        AiOnlineServicePreset(
            id = AiOnlineServicePresetId.DEEPSEEK,
            openAi = AiOpenAiEndpointSpec("https://api.deepseek.com", supportsResponsesApi = true),
            claudeEndpoint = "https://api.deepseek.com/anthropic",
        ),
        AiOnlineServicePreset(
            id = AiOnlineServicePresetId.ALIYUN_BAILIAN,
            openAi = AiOpenAiEndpointSpec(
                "https://dashscope.aliyuncs.com/compatible-mode/v1",
                supportsResponsesApi = true,
            ),
            claudeEndpoint = "https://dashscope.aliyuncs.com/apps/anthropic",
        ),
        AiOnlineServicePreset(
            id = AiOnlineServicePresetId.VOLCENGINE_ARK,
            openAi = AiOpenAiEndpointSpec(
                "https://ark.cn-beijing.volces.com/api/v3",
                supportsResponsesApi = true,
            ),
        ),
        AiOnlineServicePreset(
            id = AiOnlineServicePresetId.ZHIPU_BIGMODEL,
            openAi = AiOpenAiEndpointSpec(
                "https://open.bigmodel.cn/api/paas/v4",
                supportsResponsesApi = false,
            ),
            claudeEndpoint = "https://open.bigmodel.cn/api/anthropic",
        ),
        AiOnlineServicePreset(
            id = AiOnlineServicePresetId.MOONSHOT_KIMI,
            openAi = AiOpenAiEndpointSpec("https://api.moonshot.cn/v1", supportsResponsesApi = true),
            claudeEndpoint = "https://api.moonshot.cn/anthropic",
        ),
        AiOnlineServicePreset(
            id = AiOnlineServicePresetId.MINIMAX,
            openAi = AiOpenAiEndpointSpec("https://api.minimaxi.com/v1", supportsResponsesApi = false),
            claudeEndpoint = "https://api.minimaxi.com/anthropic",
        ),
        AiOnlineServicePreset(
            id = AiOnlineServicePresetId.SILICONFLOW,
            openAi = AiOpenAiEndpointSpec("https://api.siliconflow.cn/v1", supportsResponsesApi = false),
            claudeEndpoint = "https://api.siliconflow.cn",
        ),
        AiOnlineServicePreset(
            id = AiOnlineServicePresetId.TENCENT_HUNYUAN,
            openAi = AiOpenAiEndpointSpec(
                "https://api.hunyuan.cloud.tencent.com/v1",
                supportsResponsesApi = false,
            ),
        ),
        AiOnlineServicePreset(
            id = AiOnlineServicePresetId.BAIDU_QIANFAN,
            openAi = AiOpenAiEndpointSpec("https://qianfan.baidubce.com/v2", supportsResponsesApi = true),
            claudeEndpoint = "https://qianfan.baidubce.com/anthropic",
        ),
        AiOnlineServicePreset(
            id = AiOnlineServicePresetId.STEPFUN,
            openAi = AiOpenAiEndpointSpec("https://api.stepfun.com/v1", supportsResponsesApi = true),
            claudeEndpoint = "https://api.stepfun.com",
        ),
        AiOnlineServicePreset(
            id = AiOnlineServicePresetId.OPENROUTER,
            openAi = AiOpenAiEndpointSpec("https://openrouter.ai/api/v1", supportsResponsesApi = true),
            claudeEndpoint = "https://openrouter.ai/api",
        ),
    )

    val gatewayPresets: List<AiGatewayPreset> = listOf(
        AiGatewayPreset(
            id = AiGatewayPresetId.OLLAMA,
            displayName = "Ollama",
            defaultPort = 11434,
            scanTier = AiGatewayScanTier.PRIMARY,
            requiresApiKeyByDefault = false,
            openAi = AiOpenAiEndpointSpec("/v1", supportsResponsesApi = true),
            claudePath = "",
        ),
        AiGatewayPreset(
            id = AiGatewayPresetId.LM_STUDIO,
            displayName = "LM Studio",
            defaultPort = 1234,
            scanTier = AiGatewayScanTier.PRIMARY,
            requiresApiKeyByDefault = false,
            openAi = AiOpenAiEndpointSpec("/v1", supportsResponsesApi = true),
            claudePath = "",
        ),
        AiGatewayPreset(
            id = AiGatewayPresetId.MAGPIE,
            displayName = "Magpie",
            defaultPort = 3425,
            scanTier = AiGatewayScanTier.PRIMARY,
            requiresApiKeyByDefault = false,
            openAi = AiOpenAiEndpointSpec("/v1", supportsResponsesApi = true),
            claudePath = "",
            geminiPath = "",
        ),
        AiGatewayPreset(
            id = AiGatewayPresetId.CLI_PROXY_API,
            displayName = "CLIProxyAPI",
            defaultPort = 8317,
            scanTier = AiGatewayScanTier.PRIMARY,
            requiresApiKeyByDefault = true,
            openAi = AiOpenAiEndpointSpec("/v1", supportsResponsesApi = true),
            claudePath = "",
            geminiPath = "",
        ),
        AiGatewayPreset(
            id = AiGatewayPresetId.LLAMA_SERVER,
            displayName = "llama-server",
            defaultPort = 8080,
            scanTier = AiGatewayScanTier.PRIMARY,
            requiresApiKeyByDefault = false,
            openAi = AiOpenAiEndpointSpec("/v1", supportsResponsesApi = true),
            claudePath = "",
        ),
        AiGatewayPreset(
            id = AiGatewayPresetId.SUB2API,
            displayName = "Sub2API / Bifrost",
            defaultPort = 8080,
            scanTier = AiGatewayScanTier.PRIMARY,
            requiresApiKeyByDefault = true,
            openAi = AiOpenAiEndpointSpec("/v1", supportsResponsesApi = true),
            claudePath = "",
            geminiPath = "",
        ),
        AiGatewayPreset(
            id = AiGatewayPresetId.VLLM,
            displayName = "vLLM / oMLX",
            defaultPort = 8000,
            scanTier = AiGatewayScanTier.PRIMARY,
            requiresApiKeyByDefault = false,
            openAi = AiOpenAiEndpointSpec("/v1", supportsResponsesApi = true),
            claudePath = "",
        ),
        AiGatewayPreset(
            id = AiGatewayPresetId.NEW_API,
            displayName = "New API / One API",
            defaultPort = 3000,
            scanTier = AiGatewayScanTier.PRIMARY,
            requiresApiKeyByDefault = true,
            openAi = AiOpenAiEndpointSpec("/v1", supportsResponsesApi = true),
            claudePath = "",
            geminiPath = "",
        ),
        AiGatewayPreset(
            id = AiGatewayPresetId.LITELLM,
            displayName = "LiteLLM Proxy",
            defaultPort = 4000,
            scanTier = AiGatewayScanTier.PRIMARY,
            requiresApiKeyByDefault = true,
            openAi = AiOpenAiEndpointSpec("/v1", supportsResponsesApi = true),
            claudePath = "",
            geminiPath = "/gemini",
        ),
        AiGatewayPreset(
            id = AiGatewayPresetId.SGLANG,
            displayName = "SGLang",
            defaultPort = 30000,
            scanTier = AiGatewayScanTier.SECONDARY,
            requiresApiKeyByDefault = false,
            openAi = AiOpenAiEndpointSpec("/v1", supportsResponsesApi = true),
            claudePath = "",
        ),
        AiGatewayPreset(
            id = AiGatewayPresetId.NINE_ROUTER,
            displayName = "9Router",
            defaultPort = 20128,
            scanTier = AiGatewayScanTier.SECONDARY,
            requiresApiKeyByDefault = true,
            openAi = AiOpenAiEndpointSpec("/v1", supportsResponsesApi = false),
            claudePath = "",
            geminiPath = "",
        ),
        AiGatewayPreset(
            id = AiGatewayPresetId.CLAUDE_CODE_ROUTER,
            displayName = "Claude Code Router",
            defaultPort = 3456,
            scanTier = AiGatewayScanTier.SECONDARY,
            requiresApiKeyByDefault = false,
            claudePath = "",
        ),
        AiGatewayPreset(
            id = AiGatewayPresetId.DOCKER_MODEL_RUNNER,
            displayName = "Docker Model Runner",
            defaultPort = 12434,
            scanTier = AiGatewayScanTier.SECONDARY,
            requiresApiKeyByDefault = false,
            openAi = AiOpenAiEndpointSpec("/engines/v1", supportsResponsesApi = false),
            claudePath = "",
        ),
        AiGatewayPreset(
            id = AiGatewayPresetId.EXO,
            displayName = "Exo",
            defaultPort = 52415,
            scanTier = AiGatewayScanTier.SECONDARY,
            requiresApiKeyByDefault = false,
            openAi = AiOpenAiEndpointSpec("/v1", supportsResponsesApi = true),
            claudePath = "",
        ),
        AiGatewayPreset(
            id = AiGatewayPresetId.JAN,
            displayName = "Jan",
            defaultPort = 1337,
            scanTier = AiGatewayScanTier.SECONDARY,
            requiresApiKeyByDefault = false,
            openAi = AiOpenAiEndpointSpec("/v1", supportsResponsesApi = false),
            claudePath = "",
        ),
        AiGatewayPreset(
            id = AiGatewayPresetId.XINFERENCE,
            displayName = "Xinference",
            defaultPort = 9997,
            scanTier = AiGatewayScanTier.SECONDARY,
            requiresApiKeyByDefault = false,
            openAi = AiOpenAiEndpointSpec("/v1", supportsResponsesApi = false),
        ),
        AiGatewayPreset(
            id = AiGatewayPresetId.TABBY_API,
            displayName = "TabbyAPI",
            defaultPort = 5000,
            scanTier = AiGatewayScanTier.SECONDARY,
            requiresApiKeyByDefault = true,
            openAi = AiOpenAiEndpointSpec("/v1", supportsResponsesApi = false),
        ),
        AiGatewayPreset(
            id = AiGatewayPresetId.KOBOLDCPP,
            displayName = "KoboldCpp",
            defaultPort = 5001,
            scanTier = AiGatewayScanTier.SECONDARY,
            requiresApiKeyByDefault = false,
            openAi = AiOpenAiEndpointSpec("/v1", supportsResponsesApi = false),
        ),
    )

    private val onlineByStorageId = onlinePresets.associateBy { it.id.storageId }
    private val gatewayByStorageId = gatewayPresets.associateBy { it.id.storageId }

    fun onlinePresetsFor(provider: AiProvider): List<AiOnlineServicePreset> =
        onlinePresets.filter { it.supports(provider) }

    fun gatewayPresetsFor(provider: AiProvider): List<AiGatewayPreset> =
        gatewayPresets.filter { it.supports(provider) }

    fun gatewayPresetById(id: AiGatewayPresetId): AiGatewayPreset =
        gatewayPresets.first { it.id == id }

    fun defaultOnlinePresetId(provider: AiProvider): String = when (provider) {
        AiProvider.OPENAI -> AiOnlineServicePresetId.OPENAI.storageId
        AiProvider.CLAUDE -> AiOnlineServicePresetId.ANTHROPIC.storageId
        AiProvider.GEMINI -> AiOnlineServicePresetId.GOOGLE_GEMINI.storageId
    }

    /**
     * 解析当前配置对应的已知预设。
     *
     * - 若已记录 `endpointPresetId`，校验其仍与当前协议和地址一致后返回该预设。
     * - 否则仅在精确匹配官方在线预设地址时返回在线预设；自定义地址或手动填写的局域网地址返回 null（自定义）。
     */
    fun resolve(config: AiTranslationConfig): ResolvedAiServicePreset? {
        val validation = validateAiEndpoint(config.endpoint)
        val normalized = validation.normalizedEndpoint ?: return null

        val presetId = config.endpointPresetId
        if (presetId != null) {
            onlineByStorageId[presetId]?.let { online ->
                val expected = online.endpointFor(config.provider)
                if (expected != null && endpointsEqual(normalized, expected)) {
                    return ResolvedAiServicePreset.Online(online)
                }
            }
            gatewayByStorageId[presetId]?.let { gateway ->
                val expectedPath = gateway.pathFor(config.provider)
                if (expectedPath != null && validation.isLocalNetwork) {
                    val parsed = runCatching { Url(normalized) }.getOrNull()
                    val actualPath = parsed?.encodedPath?.trimEnd('/').orEmpty()
                    if (parsed != null && actualPath.equals(expectedPath.trimEnd('/'), ignoreCase = true)) {
                        return ResolvedAiServicePreset.Gateway(
                            preset = gateway,
                            host = parsed.host,
                            isLoopback = isLoopbackHost(parsed.host),
                        )
                    }
                }
            }
        }

        val matchedOnline = onlinePresets.firstOrNull { preset ->
            val candidate = preset.endpointFor(config.provider)
            candidate != null && endpointsEqual(normalized, candidate)
        }
        return matchedOnline?.let(ResolvedAiServicePreset::Online)
    }

    /**
     * 判断当前 OpenAI 配置是否允许启用 Responses API。
     *
     * 已知不支持 `/responses` 的在线或网关预设返回 false；支持的预设与用户自定义地址返回 true。
     */
    fun isOpenAiResponsesApiSupported(config: AiTranslationConfig): Boolean {
        if (config.provider != AiProvider.OPENAI) return false
        val resolved = resolve(config) ?: return true
        return resolved.supportsResponsesApi
    }

    /**
     * 结合持久化开关与预设协议能力，计算当前配置实际是否应使用 OpenAI Responses API。
     */
    fun effectiveOpenAiResponsesApi(config: AiTranslationConfig): Boolean =
        config.responseApi && isOpenAiResponsesApiSupported(config)

    /**
     * 应用在线预设，返回更新后的配置。协议、主机或有效端口变化时清空 API Key 避免误发给其他服务。
     */
    fun applyOnlinePreset(
        currentConfig: AiTranslationConfig,
        preset: AiOnlineServicePreset,
    ): AiTranslationConfig {
        val targetEndpoint = requireNotNull(preset.endpointFor(currentConfig.provider)) {
            "Online preset ${preset.id} does not support ${currentConfig.provider}"
        }
        return applyEndpointSelection(
            currentConfig = currentConfig,
            targetEndpoint = targetEndpoint,
            presetId = preset.id.storageId,
            supportsResponsesApi = preset.supportsOpenAiResponsesApi,
            clearApiKeyAlways = false,
        )
    }

    /**
     * 应用本机或局域网网关预设，返回更新后的配置。
     */
    fun applyGatewayPreset(
        currentConfig: AiTranslationConfig,
        preset: AiGatewayPreset,
        host: String = LOCALHOST_LOOPBACK,
        port: Int = preset.defaultPort,
    ): AiTranslationConfig {
        val targetEndpoint = requireNotNull(preset.endpointFor(currentConfig.provider, host, port)) {
            "Gateway preset ${preset.id} does not support ${currentConfig.provider}"
        }
        return applyEndpointSelection(
            currentConfig = currentConfig,
            targetEndpoint = targetEndpoint,
            presetId = preset.id.storageId,
            supportsResponsesApi = preset.supportsOpenAiResponsesApi,
            clearApiKeyAlways = !preset.requiresApiKeyFor(host),
        )
    }

    private fun applyEndpointSelection(
        currentConfig: AiTranslationConfig,
        targetEndpoint: String,
        presetId: String,
        supportsResponsesApi: Boolean,
        clearApiKeyAlways: Boolean,
    ): AiTranslationConfig {
        val sameEndpoint = endpointsEqual(currentConfig.endpoint, targetEndpoint)
        val samePreset = currentConfig.endpointPresetId == null || currentConfig.endpointPresetId == presetId
        val currentOrigin = endpointOrigin(currentConfig.endpoint)
        val targetOrigin = endpointOrigin(targetEndpoint)
        val sameOrigin = currentOrigin != null && currentOrigin == targetOrigin
        val nextApiKey = when {
            sameEndpoint && samePreset -> currentConfig.apiKey
            !samePreset || clearApiKeyAlways || !sameOrigin -> ""
            else -> currentConfig.apiKey
        }
        val nextResponseApi = currentConfig.provider == AiProvider.OPENAI &&
            supportsResponsesApi &&
            currentConfig.responseApi

        return currentConfig.copy(
            endpoint = targetEndpoint,
            apiKey = nextApiKey,
            responseApi = nextResponseApi,
            endpointPresetId = presetId,
        )
    }

    /** 比较两个接口地址是否指向同一规范化终点（忽略大小写差异的 scheme/host 与末尾斜杠）。 */
    fun endpointsEqual(first: String, second: String): Boolean {
        val normalizedFirst = normalizeForCompare(first) ?: return false
        val normalizedSecond = normalizeForCompare(second) ?: return false
        return normalizedFirst == normalizedSecond
    }

    private fun normalizeForCompare(endpoint: String): String? {
        val normalized = validateAiEndpoint(endpoint).normalizedEndpoint ?: return null
        val url = runCatching { Url(normalized) }.getOrNull() ?: return normalized
        val scheme = url.protocol.name.lowercase()
        val host = url.host.lowercase()
        val portPart = if (url.specifiedPort != 0 && url.specifiedPort != url.protocol.defaultPort) {
            ":${url.specifiedPort}"
        } else {
            ""
        }
        val path = url.encodedPath.trimEnd('/')
        return "$scheme://$host$portPart$path"
    }

    private data class EndpointOrigin(
        val scheme: String,
        val host: String,
        val effectivePort: Int,
    )

    /** 提取规范化后的服务来源（协议、主机与有效端口），防止同主机不同服务间复用密钥。 */
    private fun endpointOrigin(endpoint: String): EndpointOrigin? {
        val normalized = validateAiEndpoint(endpoint).normalizedEndpoint ?: return null
        val url = runCatching { Url(normalized) }.getOrNull() ?: return null
        val effectivePort = if (url.specifiedPort != 0) url.specifiedPort else url.protocol.defaultPort
        return EndpointOrigin(
            scheme = url.protocol.name.lowercase(),
            host = url.host.lowercase(),
            effectivePort = effectivePort,
        )
    }
}

internal fun isLoopbackHost(host: String): Boolean {
    val normalized = host.trim().trim('[', ']').lowercase()
    return normalized == "localhost" || normalized == "127.0.0.1" || normalized == "::1"
}

const val LOCALHOST_LOOPBACK = "127.0.0.1"
