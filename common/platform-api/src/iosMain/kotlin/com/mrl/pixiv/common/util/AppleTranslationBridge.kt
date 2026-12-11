package com.mrl.pixiv.common.util

/**
 * 由 Swift 宿主接入的 iOS 18+ Apple `Translation` 框架桥接基类。
 *
 * 采用 JSON 字符串粗粒度传递批量段落与译文，契合 Kotlin Swift Export 约束并避免跨边界集合装箱开销。
 */
open class AppleTranslationBridge {
    /** 当前运行系统是否支持 Apple `Translation`（iOS 18.0+）。 */
    open fun isSupportedPlatform(): Boolean = false

    /**
     * 检查指定语种对的可用性，返回：
     * `"INSTALLED"` | `"DOWNLOADABLE"` | `"UNSUPPORTED"` | `"UNAVAILABLE"`。
     */
    open suspend fun checkLanguageStatus(
        sourceLang: String?,
        targetLang: String,
    ): String = "UNAVAILABLE"

    /**
     * 批量离线翻译：输入 JSON 字符串数组（如 `["段1","段2"]`），返回等长译文 JSON 字符串数组。
     * iOS 26+ 对已安装语种对走无头 `TranslationSession`；iOS 18–25 及需下载语种包时走 SwiftUI 宿主会话。
     */
    open suspend fun translateBatchJson(
        textsJson: String,
        sourceLang: String?,
        targetLang: String,
    ): String = error("AppleTranslationBridge must be implemented in Swift")
}
