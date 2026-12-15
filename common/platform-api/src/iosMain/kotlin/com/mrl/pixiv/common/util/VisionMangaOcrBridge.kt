package com.mrl.pixiv.common.util

/**
 * iOS Apple Vision / Core ML 粗粒度漫画检测与 OCR 桥接基类（Kotlin 2.5 Swift Export 导出给 Swift 子类化）。
 *
 * 桥接边界只传递已校验的模型包路径、临时图片路径和紧凑 JSON 字符串，避免跨越 Kotlin/Swift 传递大尺寸 RGBA 像素数组。
 */
open class VisionMangaOcrBridge {
    open val isAvailable: Boolean = false

    /** 当前系统是否支持面向日漫竖排的文档级 Vision 识别（iOS 26+ `RecognizeDocumentsRequest`）。 */
    open val supportsDocumentVision: Boolean = false

    /**
     * 对指定路径的图片执行本地文本检测与 OCR，返回 JSON 数组：
     * `[{"left":0.1,"top":0.2,"right":0.4,"bottom":0.5,"text":"...","confidence":0.95,"isVertical":true}]`
     * 坐标统一采用左上角为原点的 `0..1` 相对整页归一化坐标系。
     */
    open suspend fun detectAndRecognizeJson(
        imageFilePath: String,
        languagesCsv: String,
        detectorPath: String,
        ocrPath: String,
        version: String,
        detectOnly: Boolean,
    ): String = "[]"

    /** 收到系统内存告警或闲置释放时回收端侧视觉模型缓存。 */
    open fun releaseResources() {}
}

/** iOS 原生视觉桥接注册点，由 `iOSApp.swift` 启动时注入。 */
object VisionMangaOcrBridgeRegistry {
    @kotlin.concurrent.Volatile
    var bridge: VisionMangaOcrBridge? = null

    /** 当 iOS 触发内存告警时，顺带回调给 Kotlin 侧 `LocalModelManager.onMemoryPressure()`。 */
    @kotlin.concurrent.Volatile
    var onMemoryWarning: (() -> Unit)? = null

    fun notifyMemoryWarning() {
        onMemoryWarning?.invoke() ?: bridge?.releaseResources()
    }
}
