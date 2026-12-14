package com.mrl.pixiv.common.analytics

@Suppress("UNUSED_PARAMETER")
fun captureDesktopFatalException(
    error: Throwable,
    mechanismType: String = "TaoFatalError",
    tags: Map<String, String> = emptyMap(),
    extra: Map<String, Any> = emptyMap(),
) = Unit

@Suppress("UNUSED_PARAMETER")
fun flushDesktopAnalytics(timeoutMillis: Long) = Unit
