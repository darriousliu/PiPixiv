package com.mrl.pixiv.common.repository.offline

import com.mrl.pixiv.common.data.translation.OfflineTranslationLanguageStatus
import com.mrl.pixiv.common.data.translation.OfflineTranslatorIdentity
import org.koin.core.annotation.Single

/**
 * 离线文本翻译统一窄接口（同时服务小说离线/混合翻译与后续漫画 M3 离线翻译）。
 *
 * 各端可按自身最优引擎实现（如 iOS 走 Apple `Translation`，Android/Desktop 在阶段 4 接入轻量开源引擎），
 * 上层协调器与 UI 不耦合具体推理运行时或框架细节。
 */
interface OfflineTextTranslator {
    val identity: OfflineTranslatorIdentity

    /** 当前离线引擎是否可用（至少支持一个语种对或可按需触发系统语言包下载）。 */
    val isAvailable: Boolean

    /**
     * 该引擎在离线翻译期间是否可稳定保留 Story Bible 专有名词占位符而不将其改写破坏。
     * 阶段 2 默认保守设为 false，待阶段 0a 实测验证通过后按引擎开启。
     */
    val supportsStoryBiblePlaceholders: Boolean
        get() = false

    suspend fun languageStatus(
        sourceLang: String?,
        targetLang: String,
    ): OfflineTranslationLanguageStatus

    suspend fun isReady(
        sourceLang: String?,
        targetLang: String,
    ): Boolean = languageStatus(sourceLang, targetLang) == OfflineTranslationLanguageStatus.INSTALLED

    /** 批量离线翻译段落/气泡文本，返回与输入等长的译文列表。 */
    suspend fun translateBatch(
        texts: List<String>,
        sourceLang: String?,
        targetLang: String,
    ): List<String>
}

/** 尚未接入离线引擎平台使用的空实现占位。 */
object UnavailableOfflineTextTranslator : OfflineTextTranslator {
    override val identity: OfflineTranslatorIdentity = OfflineTranslatorIdentity(
        engineId = "unavailable",
        modelId = "none",
    )

    override val isAvailable: Boolean = false

    override suspend fun languageStatus(
        sourceLang: String?,
        targetLang: String,
    ): OfflineTranslationLanguageStatus = OfflineTranslationLanguageStatus.UNAVAILABLE

    override suspend fun translateBatch(
        texts: List<String>,
        sourceLang: String?,
        targetLang: String,
    ): List<String> {
        throw IllegalStateException("Offline text translator is not available on this platform yet.")
    }
}

/** 平台级离线文本翻译器提供入口（由 Koin 注入各端具体实现）。 */
internal expect fun createPlatformOfflineTextTranslator(): OfflineTextTranslator

@Single
fun provideOfflineTextTranslator(): OfflineTextTranslator = createPlatformOfflineTextTranslator()
