package com.mrl.pixiv.common.repository.offline

import com.mrl.pixiv.common.data.translation.OfflineTranslationLanguageStatus
import com.mrl.pixiv.common.data.translation.OfflineTranslatorIdentity
import com.mrl.pixiv.common.util.AppleTranslationBridge
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import org.koin.mp.KoinPlatform

private val appleBridgeJson = Json { ignoreUnknownKeys = true }

/**
 * iOS 18+ Apple `Translation` 框架的 `OfflineTextTranslator` 适配实现。
 */
internal class IosAppleOfflineTextTranslator(
    private val bridgeProvider: () -> AppleTranslationBridge?,
) : OfflineTextTranslator {
    override val identity: OfflineTranslatorIdentity = OfflineTranslatorIdentity(
        engineId = "apple_system",
        modelId = "apple_translation",
    )

    override val isAvailable: Boolean
        get() = bridgeProvider()?.isSupportedPlatform() == true

    override suspend fun languageStatus(
        sourceLang: String?,
        targetLang: String,
    ): OfflineTranslationLanguageStatus {
        val bridge = bridgeProvider()?.takeIf { it.isSupportedPlatform() }
            ?: return OfflineTranslationLanguageStatus.UNAVAILABLE
        val raw = runCatching { bridge.checkLanguageStatus(sourceLang, targetLang) }.getOrDefault("UNAVAILABLE")
        return when (raw) {
            "INSTALLED" -> OfflineTranslationLanguageStatus.INSTALLED
            "DOWNLOADABLE" -> OfflineTranslationLanguageStatus.DOWNLOADABLE
            "UNSUPPORTED" -> OfflineTranslationLanguageStatus.UNSUPPORTED
            else -> OfflineTranslationLanguageStatus.UNAVAILABLE
        }
    }

    override suspend fun translateBatch(
        texts: List<String>,
        sourceLang: String?,
        targetLang: String,
    ): List<String> {
        if (texts.isEmpty()) return emptyList()
        val bridge = bridgeProvider()?.takeIf { it.isSupportedPlatform() }
            ?: throw IllegalStateException("Apple Translation is unavailable on this iOS version.")
        val requestJson = appleBridgeJson.encodeToString(ListSerializer(String.serializer()), texts)
        val responseJson = bridge.translateBatchJson(
            textsJson = requestJson,
            sourceLang = sourceLang,
            targetLang = targetLang,
        )
        val decoded = appleBridgeJson.decodeFromString(ListSerializer(String.serializer()), responseJson)
        check(decoded.size == texts.size) {
            "Apple Translation returned ${decoded.size} items for ${texts.size} inputs."
        }
        return decoded
    }
}

internal actual fun createPlatformOfflineTextTranslator(): OfflineTextTranslator =
    IosAppleOfflineTextTranslator {
        runCatching { KoinPlatform.getKoin().getOrNull<AppleTranslationBridge>() }.getOrNull()
    }
