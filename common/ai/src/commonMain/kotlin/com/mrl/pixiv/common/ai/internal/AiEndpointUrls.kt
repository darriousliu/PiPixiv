package com.mrl.pixiv.common.ai.internal

import io.ktor.http.Url

private val API_VERSION_SEGMENT_REGEX = Regex("^v\\d+(?:alpha|beta)?$", RegexOption.IGNORE_CASE)

/**
 * 为 OpenAI 兼容接口构造最终请求地址。
 *
 * 已包含完整终点路径时直接返回；仅当路径末尾为显式版本段（如 `/v1`、`/v2`、`/api/v3`、`/api/paas/v4`）
 * 或明确支持的兼容后缀（如 `/v1beta/openai`、`/v1alpha/openai`）时直接追加 [route]，
 * 避免误把自定义反向代理中间段的版本前缀（例如 `/v2/tenant-a/openai`）当作模型 API 版本。
 */
internal fun resolveOpenAiApiUrl(endpoint: String, route: String): String {
    val base = normalizeBaseUrl(endpoint)
    val cleanRoute = route.trimStart('/')
    if (cleanRoute == "models") {
        if (base.endsWith("/models")) return base
    } else if (base.endsWith("/responses") || base.endsWith("/chat/completions")) {
        return base
    }

    val segments = runCatching { Url(base).segments.filter { it.isNotEmpty() } }
        .getOrDefault(emptyList())

    return if (hasOpenAiVersionSuffix(segments)) {
        "$base/$cleanRoute"
    } else {
        "$base/v1/$cleanRoute"
    }
}

private fun hasOpenAiVersionSuffix(segments: List<String>): Boolean {
    val last = segments.lastOrNull() ?: return false
    if (API_VERSION_SEGMENT_REGEX.matches(last)) return true
    val previous = segments.getOrNull(segments.size - 2) ?: return false
    return last.equals("openai", ignoreCase = true) &&
        (previous.equals("v1beta", ignoreCase = true) || previous.equals("v1alpha", ignoreCase = true))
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
