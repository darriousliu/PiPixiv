package com.mrl.pixiv.common.repository.manga

import com.mrl.pixiv.common.repository.model.BuildKonfig
import java.io.File
import java.nio.ByteBuffer

/** 仅加载桌面端随包分发的精简原生视觉运行库。 */
internal actual val mangaOrtAvailable: Boolean by lazy {
    try {
        val root = System.getProperty("compose.application.resources.dir")
            ?: throw UnsatisfiedLinkError("Missing desktop resources")
        val dir = File(root, "composeResources/files/manga-vision/libs")
        if (System.getProperty("os.name").startsWith("Windows")) {
            System.load(File(dir, "onnxruntime.dll").absolutePath)
        }
        System.load(File(dir, System.mapLibraryName("pipixiv_vision")).absolutePath)
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }
}

internal actual val mangaOrtRuntimeVersion: String = BuildKonfig.ortVersion

internal actual val mangaOrtRuntimeDisplayName: String = "ONNX Runtime Minimal"

internal actual fun openMangaVisionSession(
    owner: MangaOrt,
    detector: ByteBuffer,
    encoder: ByteBuffer,
    decoder: ByteBuffer,
): MangaVisionSession = owner.openJniVisionSession(detector, encoder, decoder)
