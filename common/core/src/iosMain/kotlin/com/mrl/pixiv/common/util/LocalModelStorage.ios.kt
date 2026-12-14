@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.mrl.pixiv.common.util

import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDomainMask

actual fun resolveLocalModelsRootDir(): String {
    val fileManager = NSFileManager.defaultManager
    val baseUrl = fileManager.URLForDirectory(
        directory = NSApplicationSupportDirectory,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = true,
        error = null,
    )
    val modelsUrl = baseUrl?.URLByAppendingPathComponent("ml_models", isDirectory = true)
    if (modelsUrl != null) {
        fileManager.createDirectoryAtURL(
            url = modelsUrl,
            withIntermediateDirectories = true,
            attributes = null,
            error = null,
        )
        // 明确排除 iCloud / iTunes 备份，避免数百 MB 端侧模型占用用户云盘配额。
        modelsUrl.setResourceValue(
            value = true,
            forKey = NSURLIsExcludedFromBackupKey,
            error = null,
        )
        modelsUrl.path?.let { return it }
    }
    val fallbackPath = "${NSTemporaryDirectory()}ml_models"
    fileManager.createDirectoryAtPath(
        path = fallbackPath,
        withIntermediateDirectories = true,
        attributes = null,
        error = null,
    )
    return fallbackPath
}
