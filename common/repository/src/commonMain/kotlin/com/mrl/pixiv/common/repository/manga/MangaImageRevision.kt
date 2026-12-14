package com.mrl.pixiv.common.repository.manga

import okio.ByteString.Companion.toByteString

private val PIXIV_IMAGE_TIMESTAMP_REGEX = Regex("""/img/(\d{4}/\d{2}/\d{2}/\d{2}/\d{2}/\d{2})/""")

/**
 * 从 Pixiv 图片 URL 提取修订标识，用于检测作者替换已发布作品图片时的缓存失效。
 *
 * 优先提取标准路径中的上传时间戳（`/img/YYYY/MM/DD/hh/mm/ss/`）；
 * 若非标准路径（例如自定义镜像或代理 URL），回退为去除查询参数后的路径 MD5 摘要。
 */
fun extractMangaImageRevision(imageUrl: String): String {
    val trimmed = imageUrl.trim()
    if (trimmed.isEmpty()) return ""
    val match = PIXIV_IMAGE_TIMESTAMP_REGEX.find(trimmed)
    if (match != null) {
        return match.groupValues[1]
    }
    val cleanUrl = trimmed.substringBefore('?').substringBefore('#')
    val pathOnly = cleanUrl.substringAfter("://", cleanUrl).substringAfter('/', cleanUrl)
    return "path:${pathOnly.encodeToByteArray().toByteString().md5().hex()}"
}
