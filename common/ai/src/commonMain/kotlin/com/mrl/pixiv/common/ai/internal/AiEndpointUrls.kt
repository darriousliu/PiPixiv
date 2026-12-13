package com.mrl.pixiv.common.ai.internal

import io.ktor.http.Url

private val API_VERSION_SEGMENT_REGEX = Regex("^v\\d+(?:alpha|beta)?$", RegexOption.IGNORE_CASE)

/**
 * 为 OpenAI 兼容接口构造最终请求地址。
 *
 * 已包含完整终点路径时直接返回；已包含显式版本路径段（如 `/v1`、`/v2`、`/api/v3`、`/api/paas/v4`、`/v1beta/openai`）时
 * 直接追加 [route]，避免重复拼接 `/v1` 导致 404；仅在缺少版本路径时补充 `/v1/[route]`。
 */
internal fun resolveOpenAiApiUrl(endpoint: String, route: String): String {
    val base = normalizeBaseUrl(endpoint)
    val cleanRoute = route.trimStart('/')
    if (cleanRoute == "models") {
        if (base.endsWith("/models")) return base
    } else if (base.endsWith("/responses") || base.endsWith("/chat/completions")) {
        return base
    }

    val hasVersionSegment = runCatching { Url(base).segments }
        .getOrDefault(emptyList())
        .any { segment -> API_VERSION_SEGMENT_REGEX.matches(segment) }

    return if (hasVersionSegment) {
        "$base/$cleanRoute"
    } else {
        "$base/v1/$cleanRoute"
    }
}

/** 为 Anthropic Messages 兼容接口构造最终请求地址。 */
internal fun resolveClaudeApiUrl(endpoint: String, route: String): String {
    val base = normalizeBaseUrl(endpoint)
    val cleanRoute = route.trimStart('/')
    return when {
        base.endsWith("/$cleanRoute") -> base
        base.endsWith("/v1") -> "$base/$cleanRoute"
        else -> "$base/v1/$cleanRoute"
    }
}

/**
 * 为 Gemini 原生接口构造带版本段的基础地址。
 *
 * 保留网关自带路径前缀（例如 LiteLLM 的 `/gemini`），避免覆盖原有路径。
 */
internal fun resolveGeminiVersionedBaseUrl(endpoint: String): String {
    val base = normalizeBaseUrl(endpoint)
    return when {
        base.endsWith("/v1beta") || base.endsWith("/v1") -> base
        else -> "$base/v1beta"
    }
}
