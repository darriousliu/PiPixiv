package com.mrl.pixiv.common.repository.manga

import com.mrl.pixiv.common.data.manga.MangaNormalizedRect
import com.mrl.pixiv.common.repository.model.LocalModelManager
import org.koin.core.annotation.Single

/** 本地视觉引擎检出并识别的单个漫画文本框（坐标统一为相对整页的 `0..1` 归一化矩形）。 */
data class LocalDetectedTextBlock(
    val rect: MangaNormalizedRect,
    val recognizedText: String = "",
    val confidence: Float = 1f,
    val isVertical: Boolean = false,
)

/** 本地漫画视觉引擎能力描述。 */
data class LocalMangaOcrCapabilities(
    val engineId: String,
    val supportsDetection: Boolean,
    val supportsOcr: Boolean,
    val requiresModelDownload: Boolean,
)

/**
 * 端侧漫画文本框检测与 OCR 统一窄接口。
 *
 * - iOS：零下载直接运行 Apple Vision（`IosVisionLocalMangaOcrEngine`），后续可扩展挂接 Core ML `.mlpackage`；
 * - Android / Desktop：通过 [LocalModelManager] 挂接阶段 0b 选定的轻量开源视觉运行时（精简 ORT / MNN / ncnn）。
 */
interface LocalMangaOcrEngine {
    val capabilities: LocalMangaOcrCapabilities

    /** 当前引擎在设备上是否已就绪（系统内置直接就绪，外置模型需运行时兼容且权重已下载）。 */
    fun isReady(): Boolean

    /** 检测单张图片（或长图单个切片）中的全部文本框并识别文字。 */
    suspend fun detectAndRecognize(
        imageBytes: ByteArray,
        recognitionLanguages: List<String> = DEFAULT_RECOGNITION_LANGUAGES,
    ): List<LocalDetectedTextBlock>

    /** 释放常驻端侧视觉推理会话（由内存告警或闲置超时触发）。 */
    fun releaseSession()

    companion object {
        val DEFAULT_RECOGNITION_LANGUAGES: List<String> = listOf("ja-JP", "zh-Hans", "zh-Hant", "en-US")
    }
}

/** 尚未内置轻量视觉运行时的平台占位实现（等待阶段 0b 选型构建原生库后接入）。 */
internal class UnavailableLocalMangaOcrEngine(
    engineId: String = "pending-stage-0b",
) : LocalMangaOcrEngine {
    override val capabilities: LocalMangaOcrCapabilities = LocalMangaOcrCapabilities(
        engineId = engineId,
        supportsDetection = false,
        supportsOcr = false,
        requiresModelDownload = true,
    )

    override fun isReady(): Boolean = false

    override suspend fun detectAndRecognize(
        imageBytes: ByteArray,
        recognitionLanguages: List<String>,
    ): List<LocalDetectedTextBlock> {
        throw IllegalStateException("Local manga OCR engine is not ready on this platform yet.")
    }

    override fun releaseSession() = Unit
}

internal expect fun createPlatformLocalMangaOcrEngine(
    modelManager: LocalModelManager,
): LocalMangaOcrEngine

@Single
fun provideLocalMangaOcrEngine(
    modelManager: LocalModelManager,
): LocalMangaOcrEngine = createPlatformLocalMangaOcrEngine(modelManager).also { engine ->
    modelManager.registerMemoryPressureListener(engine::releaseSession)
}
