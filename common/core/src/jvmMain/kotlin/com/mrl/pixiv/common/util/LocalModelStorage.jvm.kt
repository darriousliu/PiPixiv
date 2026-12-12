package com.mrl.pixiv.common.util

import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.filesDir
import java.io.File

actual fun resolveLocalModelsRootDir(): String {
    val baseDir = runCatching { FileKit.filesDir.file }.getOrElse {
        File(System.getProperty("java.io.tmpdir"), "pipixiv")
    }
    val root = File(baseDir, "ml_models")
    if (!root.exists()) {
        root.mkdirs()
    }
    return root.absolutePath
}
