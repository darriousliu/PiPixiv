package com.mrl.pixiv.common.repository.manga

import com.mrl.pixiv.common.repository.model.BuildKonfig
import java.nio.ByteBuffer

/** 仅加载应用随包构建的精简原生视觉运行库。 */
internal actual val mangaOrtAvailable: Boolean by lazy {
    try {
        System.loadLibrary("pipixiv_vision")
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
