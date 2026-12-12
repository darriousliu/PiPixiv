package com.mrl.pixiv.common.repository.manga

import com.mrl.pixiv.common.data.manga.MangaNormalizedRect
import com.mrl.pixiv.common.repository.model.LocalModelManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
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
 * - iOS：零下载直接运行 Apple Vision（`IosVisionLocalMangaOcrEngine`），专用模型就绪后优先使用 Core ML。
 * - Android / Desktop：复用 ONNX Runtime Minimal 和 JNI 推理实现。
 */
interface LocalMangaOcrEngine {
    val capabilities: LocalMangaOcrCapabilities

    /** 当前引擎在设备上是否已就绪（系统内置直接就绪，外置模型需运行时兼容且权重已下载）。 */
    fun isReady(): Boolean

    /** 文件校验、导入或删除后，阅读界面要及时更新可用的翻译方式。 */
    val availability: Flow<Boolean> get() = flowOf(isReady())

    /** 在线识图只需要锚框。能独立检测的平台可跳过文字解码。 */
    suspend fun detect(imageBytes: ByteArray): List<LocalDetectedTextBlock> = detectAndRecognize(imageBytes)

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

/** 未配置识别器时只允许显式在线识图。 */
internal object UnavailableLocalMangaOcrEngine : LocalMangaOcrEngine {
    override val capabilities = LocalMangaOcrCapabilities("unavailable", false, false, true)
    override fun isReady() = false
    override suspend fun detectAndRecognize(imageBytes: ByteArray, recognitionLanguages: List<String>) =
        error("Local manga OCR is not available")

    override fun releaseSession() = Unit
}

private val repeatedDots = Regex("[・.]{2,}")

/** 将专用模型的分词结果还原成日文漫画常见的全角标点和字母。 */
internal fun normalizeMangaOcrText(text: String): String {
    val compact = text.filterNot(Char::isWhitespace).replace("…", "...")
    val normalized = compact.replace(repeatedDots) { ".".repeat(it.value.length) }
    return buildString(normalized.length) {
        for (c in normalized) append(if (c in '!'..'~') c + 0xfee0 else c)
    }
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
