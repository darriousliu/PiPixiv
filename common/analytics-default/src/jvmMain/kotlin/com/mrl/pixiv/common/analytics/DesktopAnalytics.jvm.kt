package com.mrl.pixiv.common.analytics

import io.sentry.SentryEvent
import io.sentry.SentryLevel
import io.sentry.exception.ExceptionMechanismException
import io.sentry.protocol.Mechanism

fun captureDesktopFatalException(
    error: Throwable,
    mechanismType: String = "TaoFatalError",
    tags: Map<String, String> = emptyMap(),
    extra: Map<String, Any> = emptyMap(),
) {
    val mechanism = Mechanism().apply {
        type = mechanismType
        isHandled = false
    }
    val event = SentryEvent(ExceptionMechanismException(mechanism, error, Thread.currentThread()))
        .apply {
            level = SentryLevel.FATAL
            tags.forEach { (key, value) -> setTag(key, value) }
            extra.forEach { (key, value) -> setExtra(key, value) }
        }
    // 桌面端 SDK 会应用与非致命错误相同的应用及运行时上下文。
    io.sentry.Sentry.captureEvent(event)
}

fun flushDesktopAnalytics(timeoutMillis: Long) {
    io.sentry.Sentry.flush(timeoutMillis)
}
