package com.mrl.pixiv.common.repository.manga

import com.mrl.pixiv.common.data.manga.MangaDisplayHint
import com.mrl.pixiv.common.data.manga.MangaPageBlocksPayload
import com.mrl.pixiv.common.data.manga.MangaReadingDirection
import com.mrl.pixiv.common.data.translation.OfflineTranslatorIdentity
import com.mrl.pixiv.common.repository.offline.OfflineTextTranslator
import com.mrl.pixiv.common.util.DefaultPlatformImageCodec
import com.mrl.pixiv.common.util.PlatformImageCodec
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.core.annotation.Single

/** 模式 M3（全离线漫画翻译）单页产出。 */
data class MangaOfflineTranslationOutput(
    val payload: MangaPageBlocksPayload,
    val sourceImageWidth: Int,
    val sourceImageHeight: Int,
    val ocrEngineId: String,
    val textIdentity: OfflineTranslatorIdentity,
)

/**
 * 阶段 4 全离线漫画翻译服务（模式 M3：本地检测与 OCR → 离线批量文本翻译 → 气泡表面着色）。
 *
 * 全链路零外部网络请求，飞行模式下可用：
 * - 常规页与高宽比 > 3.0 的超长条图均通过 [MangaLongStripSlicer.detectAndRecognizePage] 统一检出；
 * - 批量文本交由跨平台窄接口 [OfflineTextTranslator] 离线翻译（iOS 走 Apple Translation，Android/Desktop 接入阶段 0a 拍板的开源引擎）；
 * - 复用 [ComicBubbleSurfaceAnalyzer] 输出与在线模式完全一致的 0..1 叠加层结构。
 */
class MangaOfflineTranslationService internal constructor(
    private val localOcrEngine: LocalMangaOcrEngine,
    private val offlineTextTranslator: OfflineTextTranslator,
    private val imageCodec: PlatformImageCodec = DefaultPlatformImageCodec,
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    val isAvailable: Boolean
        get() = localOcrEngine.isReady() && offlineTextTranslator.isAvailable

    val identity: OfflineTranslatorIdentity
        get() = offlineTextTranslator.identity

    suspend fun translatePage(
        imageBytes: ByteArray,
        targetLanguageTag: String,
        readingDirection: MangaReadingDirection,
        sourceLanguageTag: String? = null,
    ): MangaOfflineTranslationOutput {
        check(isAvailable) { "Full offline manga translation is not available on this device." }
        val dims = withContext(computeDispatcher) {
            imageCodec.readDimensions(imageBytes)
        } ?: throw IllegalArgumentException("Unable to decode manga image dimensions.")

        val (detectedBlocks, isLongStrip) = MangaLongStripSlicer.detectAndRecognizePage(
            imageBytes = imageBytes,
            imageCodec = imageCodec,
            ocrEngine = localOcrEngine,
            readingDirection = readingDirection,
            requireNonEmptyText = true,
        )

        if (detectedBlocks.isEmpty()) {
            return MangaOfflineTranslationOutput(
                payload = MangaPageBlocksPayload(
                    displayHint = MangaDisplayHint.OVERLAY,
                    isLongStrip = isLongStrip,
                    blocks = emptyList(),
                ),
                sourceImageWidth = dims.width,
                sourceImageHeight = dims.height,
                ocrEngineId = localOcrEngine.capabilities.engineId,
                textIdentity = offlineTextTranslator.identity,
            )
        }

        val sourceTexts = detectedBlocks.map { it.recognizedText }
        val translatedTexts = offlineTextTranslator.translateBatch(
            texts = sourceTexts,
            sourceLang = sourceLanguageTag,
            targetLang = targetLanguageTag,
        )

        val rawBlocks = detectedBlocks.mapIndexedNotNull { index, block ->
            val translated = translatedTexts.getOrElse(index) { "" }.trim()
            if (translated.isEmpty()) return@mapIndexedNotNull null
            RawMangaBlock(
                sourceText = block.recognizedText,
                translatedText = translated,
                rect = block.rect,
            )
        }

        val sampledRgba = if (rawBlocks.isNotEmpty() && !isLongStrip) {
            withContext(computeDispatcher) {
                imageCodec.decodeDownsampledRgba(
                    imageBytes = imageBytes,
                    maxLongSide = PlatformImageCodec.DEFAULT_SURFACE_SAMPLE_MAX_LONG_SIDE,
                )
            }
        } else {
            null
        }

        val payload = ComicBubbleSurfaceAnalyzer.analyzePage(
            rawBlocks = rawBlocks,
            sampledImage = sampledRgba,
            readingDirection = readingDirection,
            groundingReliable = true,
            isLongStrip = isLongStrip,
            allowLongStripOverlay = true,
        )

        return MangaOfflineTranslationOutput(
            payload = payload,
            sourceImageWidth = dims.width,
            sourceImageHeight = dims.height,
            ocrEngineId = localOcrEngine.capabilities.engineId,
            textIdentity = offlineTextTranslator.identity,
        )
    }
}

@Single
fun provideMangaOfflineTranslationService(
    localOcrEngine: LocalMangaOcrEngine,
    offlineTextTranslator: OfflineTextTranslator,
): MangaOfflineTranslationService = MangaOfflineTranslationService(
    localOcrEngine = localOcrEngine,
    offlineTextTranslator = offlineTextTranslator,
)
