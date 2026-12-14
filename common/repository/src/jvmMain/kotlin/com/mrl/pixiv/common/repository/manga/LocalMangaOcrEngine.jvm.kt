package com.mrl.pixiv.common.repository.manga

import com.mrl.pixiv.common.repository.model.BuildKonfig
import java.io.File

/** 桌面打包产物优先从随包原生目录加载 ORT，避免向临时目录解包；本地测试回退到类路径原生库。 */
internal actual fun configureMangaOrtNativeEnvironment() {
    if (!System.getProperty("onnxruntime.native.path").isNullOrBlank()) return
    val root = System.getProperty("compose.application.resources.dir") ?: return
    val dir = File(root, "composeResources/files/manga-vision/libs")
    if (dir.isDirectory) {
        System.setProperty("onnxruntime.native.path", dir.absolutePath)
    }
}

internal actual val mangaOrtRuntimeVersion: String = BuildKonfig.ortVersion

internal actual val mangaOrtRuntimeDisplayName: String = "ONNX Runtime Minimal"
