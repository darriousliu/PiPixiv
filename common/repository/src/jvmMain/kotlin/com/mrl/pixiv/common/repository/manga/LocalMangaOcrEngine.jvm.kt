package com.mrl.pixiv.common.repository.manga

import java.io.File

internal actual fun loadMangaVisionLibrary() {
    val root = System.getProperty("compose.application.resources.dir")
        ?: throw UnsatisfiedLinkError("Missing desktop resources")
    val dir = File(root, "composeResources/files/manga-vision/libs")
    if (System.getProperty("os.name").startsWith("Windows")) {
        System.load(File(dir, "onnxruntime.dll").absolutePath)
    }
    System.load(File(dir, System.mapLibraryName("pipixiv_vision")).absolutePath)
}
