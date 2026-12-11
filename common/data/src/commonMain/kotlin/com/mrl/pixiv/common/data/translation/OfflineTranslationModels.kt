package com.mrl.pixiv.common.data.translation

import kotlinx.serialization.Serializable

/** 小说翻译执行模式（参与 Coordinator 任务键，避免同篇小说在线与离线任务撞键）。 */
@Serializable
enum class NovelTranslationMode {
    ONLINE_AI,
    OFFLINE,
}

/** 小说离线译文缓存构成类型。 */
@Serializable
enum class NovelOfflineComposition {
    /** 全文由离线引擎独立翻译。 */
    PURE_OFFLINE,

    /** 前半段保留已完成 AI 分片草稿，遇拒答起后半段改由离线引擎补齐。 */
    MIXED,
}

/** 离线文本翻译引擎身份标识。 */
@Serializable
data class OfflineTranslatorIdentity(
    /** 引擎标识，例如 `"apple_system"` / `"ort_nmt"` / `"mnn_nmt"` / `"local_slm"` / `"unavailable"`。 */
    val engineId: String,
    /** 具体模型或框架版本标识。 */
    val modelId: String,
)

/** 指定语种对在当前离线引擎上的就绪状态。 */
@Serializable
enum class OfflineTranslationLanguageStatus {
    /** 语种包已就绪，可直接离线翻译。 */
    INSTALLED,

    /** 系统或引擎支持该语种对，但需先下载语言包/模型。 */
    DOWNLOADABLE,

    /** 引擎运行正常，但不支持该语种对。 */
    UNSUPPORTED,

    /** 当前平台尚无可用离线翻译引擎。 */
    UNAVAILABLE,
}

/** 离线翻译与降级相关偏好设置。 */
@Serializable
data class OfflineTranslationSettings(
    /** 在线 AI 翻译中途遇内容过滤/软拒答时，是否自动将剩余分片交由离线引擎补齐为混合译文。 */
    val autoFallbackToOfflineOnRefusal: Boolean = false,
)
