package com.mrl.pixiv.common.util

import java.io.File
import java.net.URI

private val WINDOWS_DRIVE_PATH_REGEX = Regex("^[A-Za-z]:[\\\\/].*")

actual fun isImageExists(
    fileName: String,
    type: PictureType,
    subFolder: String?,
    fileUri: String
): Boolean {
    if (fileUri.isBlank()) return false
    val parsedFile = runCatching {
        val uri = URI(fileUri)
        if (uri.scheme.equals("file", ignoreCase = true)) File(uri) else null
    }.getOrNull()
    if (parsedFile != null) {
        return parsedFile.exists()
    }
    // 兼容旧版本未做 URI 编码的手拼 file:/// 路径（例如作品标题包含空格或特殊字符）。
    val legacyPath = fileUri.removePrefix("file:///").takeIf { it != fileUri }
        ?: fileUri.removePrefix("file://").takeIf { it != fileUri }
        ?: return false
    val normalizedPath = if (legacyPath.startsWith("/") || WINDOWS_DRIVE_PATH_REGEX.matches(legacyPath)) {
        legacyPath
    } else {
        "/$legacyPath"
    }
    return File(normalizedPath).exists()
}
