package com.mrl.pixiv.common.util

import java.io.File

actual fun resolveLocalModelsRootDir(): String {
    val root = File(AppUtil.appContext.noBackupFilesDir, "ml_models")
    if (!root.exists()) {
        root.mkdirs()
    }
    return root.absolutePath
}
