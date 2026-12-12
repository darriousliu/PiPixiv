package com.mrl.pixiv.common.repository.manga

// 桌面端使用下载记录中的文件路径读取原图，无需查询系统媒体库。
internal actual suspend fun readDownloadedMangaUri(fileUri: String): ByteArray? = null
