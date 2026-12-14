package com.mrl.pixiv.common.repository.manga

import co.touchlab.kermit.Logger
import com.mrl.pixiv.common.data.manga.MangaNormalizedRect
import com.mrl.pixiv.common.repository.model.LocalModelManager
import com.mrl.pixiv.common.util.VisionMangaOcrBridgeRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.SYSTEM
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID

private val iosVisionJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

@Serializable
private data class IosVisionBlockDto(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val text: String = "",
    val confidence: Float = 1f,
    val isVertical: Boolean = false,
)

/**
 * 专用模型就绪时优先使用 Core ML；iOS 26+ 支持系统文档级 Apple Vision，低于 iOS 26 须先安装专用模型。
 *
 * 通过粗粒度桥接将当前图片写入临时文件并仅向 Swift 传递路径，识别完成后立刻清理临时文件，
 * 解析返回的 0..1 归一化文本框并滤除低置信度噪点。
 */
internal class IosVisionLocalMangaOcrEngine(
    private val manager: LocalModelManager,
) : LocalMangaOcrEngine {
    override val capabilities: LocalMangaOcrCapabilities
        get() = LocalMangaOcrCapabilities(
            engineId = "coreml-vision",
            supportsDetection = true,
            supportsOcr = true,
            requiresModelDownload = !supportsDocumentVision(),
        )

    override val availability: Flow<Boolean> = manager.states
        .map { isReady() }
        .distinctUntilChanged()

    override fun isReady(): Boolean {
        val bridge = VisionMangaOcrBridgeRegistry.bridge ?: return false
        return bridge.isAvailable && (bridge.supportsDocumentVision || manager.mangaModels() != null)
    }

    private fun supportsDocumentVision(): Boolean {
        val bridge = VisionMangaOcrBridgeRegistry.bridge ?: return false
        return bridge.isAvailable && bridge.supportsDocumentVision
    }

    override suspend fun detectAndRecognize(
        imageBytes: ByteArray,
        recognitionLanguages: List<String>,
    ): List<LocalDetectedTextBlock> = runPage(imageBytes, recognitionLanguages, detectOnly = false)

    override suspend fun detect(imageBytes: ByteArray) =
        runPage(imageBytes, LocalMangaOcrEngine.DEFAULT_RECOGNITION_LANGUAGES, detectOnly = true)

    private suspend fun runPage(
        imageBytes: ByteArray,
        recognitionLanguages: List<String>,
        detectOnly: Boolean,
    ): List<LocalDetectedTextBlock> {
        val bridge = VisionMangaOcrBridgeRegistry.bridge
            ?.takeIf { it.isAvailable }
            ?: throw IllegalStateException("Apple Vision OCR bridge is not initialized.")

        val models = manager.awaitMangaModelsOrNull()
        if (models == null && !bridge.supportsDocumentVision) {
            throw IllegalStateException("Local manga models are required on iOS versions below 26.")
        }

        val tempDir = NSTemporaryDirectory().trimEnd('/')
        val tempPath = "$tempDir/pixiv_ocr_${NSUUID().UUIDString}.img".toPath()
        return withContext(Dispatchers.IO) {
            try {
                FileSystem.SYSTEM.write(tempPath) {
                    write(imageBytes)
                }
                val rawJson = bridge.detectAndRecognizeJson(
                    imageFilePath = tempPath.toString(),
                    languagesCsv = recognitionLanguages.joinToString(","),
                    detectorPath = models?.detector.orEmpty(),
                    ocrPath = models?.ocr.orEmpty(),
                    version = models?.version.orEmpty(),
                    detectOnly = detectOnly,
                )
                parseVisionBlocksJson(rawJson, detectOnly, models != null)
            } finally {
                try {
                    if (FileSystem.SYSTEM.exists(tempPath)) {
                        FileSystem.SYSTEM.delete(tempPath)
                    }
                } catch (error: Throwable) {
                    Logger.w(error, tag = "IosVisionMangaOcr") { "Failed to clean up temporary OCR image" }
                }
            }
        }
    }

    override fun releaseSession() {
        VisionMangaOcrBridgeRegistry.bridge?.releaseResources()
    }

    private fun parseVisionBlocksJson(
        rawJson: String,
        detectOnly: Boolean,
        isCoreMl: Boolean,
    ): List<LocalDetectedTextBlock> {
        // 桥接数据损坏属于识别失败，不能当作无字页写入缓存。
        val dtos = iosVisionJson.decodeFromString<List<IosVisionBlockDto>>(rawJson)
        return dtos.mapNotNull { dto ->
            val rect = MangaNormalizedRect(
                left = dto.left.coerceIn(0f, 1f),
                top = dto.top.coerceIn(0f, 1f),
                right = dto.right.coerceIn(0f, 1f),
                bottom = dto.bottom.coerceIn(0f, 1f),
            )
            val text = if (isCoreMl) normalizeMangaOcrText(dto.text) else dto.text.trim()
            if (!rect.isValid || (!detectOnly && text.isEmpty()) || dto.confidence < MIN_CONFIDENCE) {
                return@mapNotNull null
            }
            LocalDetectedTextBlock(
                rect = rect,
                recognizedText = text,
                confidence = dto.confidence,
                isVertical = dto.isVertical,
            )
        }
    }

    private companion object {
        const val MIN_CONFIDENCE = 0.20f
    }
}

internal actual fun createPlatformLocalMangaOcrEngine(
    modelManager: LocalModelManager,
): LocalMangaOcrEngine {
    VisionMangaOcrBridgeRegistry.onMemoryWarning = modelManager::onMemoryPressure
    return IosVisionLocalMangaOcrEngine(modelManager)
}
