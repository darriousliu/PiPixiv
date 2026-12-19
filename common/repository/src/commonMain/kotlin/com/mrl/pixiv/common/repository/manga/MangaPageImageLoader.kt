package com.mrl.pixiv.common.repository.manga

import co.touchlab.kermit.Logger
import coil3.SingletonImageLoader
import com.mrl.pixiv.common.datasource.local.dao.DownloadDao
import com.mrl.pixiv.common.datasource.local.entity.DownloadStatus
import com.mrl.pixiv.common.network.ImageClient
import com.mrl.pixiv.common.network.RoutedHttpClient
import com.mrl.pixiv.common.util.AppUtil
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.manga_error_page_not_cached
import io.ktor.client.HttpClient
import io.ktor.client.request.request
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.isSuccess
import io.ktor.utils.io.asSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import okio.FileSystem
import org.jetbrains.compose.resources.getString
import org.koin.core.annotation.Single
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import org.koin.core.qualifier.named

/** 仅从已授权的本机媒体库读取下载记录对应的原图，不请求权限或从云端下载。 */
internal expect suspend fun readDownloadedMangaUri(fileUri: String): ByteArray?

/**
 * 优先读取下载原图与磁盘缓存，只有明确允许联网时才回源。
 *
 * @param imageUrl 作品原图地址，用于校验本地下载文件修订并优先读取原图缓存。
 * @param fallbackCacheUrl 可选预览画质地址；非空时在原图未缓存的情况下优先读取其磁盘缓存，
 *   并在需要联网回源时按该预览地址拉取（用于详情页关闭「使用原图翻译」时按浏览画质取图）。
 */
interface MangaPageImageLoader {
    suspend fun loadImageBytes(
        illustId: Long,
        pageIndex: Int,
        imageUrl: String,
        fallbackCacheUrl: String? = null,
        allowNetwork: Boolean,
    ): ByteArray
}

/**
 * 漫画单页图片字节解析管线：
 * 1. 已下载到本地的原图文件；
 * 2. 磁盘缓存中的原图地址；
 * 3. 若传入了不同的 [fallbackCacheUrl]，读取其磁盘缓存；
 * 4. 允许联网时回源下载（有 [fallbackCacheUrl] 时按预览画质地址拉取，否则拉取原图 [imageUrl]）。
 */
internal suspend fun resolveMangaPageImageBytes(
    imageUrl: String,
    fallbackCacheUrl: String?,
    allowNetwork: Boolean,
    readDownloaded: suspend () -> ByteArray?,
    readDiskCache: (String) -> ByteArray?,
    fetchFromNetwork: suspend (String) -> ByteArray,
    missingCacheMessage: suspend () -> String,
): ByteArray {
    readDownloaded()?.let { return it }

    readDiskCache(imageUrl)?.let { return it }
    val previewUrl = fallbackCacheUrl?.takeIf { it.isNotBlank() && it != imageUrl }
    if (previewUrl != null) {
        readDiskCache(previewUrl)?.let { return it }
    }

    if (!allowNetwork) {
        throw IllegalStateException(missingCacheMessage())
    }
    val networkUrl = previewUrl ?: imageUrl
    return fetchFromNetwork(networkUrl)
}

@Single(binds = [MangaPageImageLoader::class])
class DefaultMangaPageImageLoader(
    private val downloadDao: DownloadDao,
) : MangaPageImageLoader, KoinComponent {
    private val imageHttpClient: RoutedHttpClient<HttpClient> by inject(named<ImageClient>())

    override suspend fun loadImageBytes(
        illustId: Long,
        pageIndex: Int,
        imageUrl: String,
        fallbackCacheUrl: String?,
        allowNetwork: Boolean,
    ): ByteArray = withContext(Dispatchers.IO) {
        resolveMangaPageImageBytes(
            imageUrl = imageUrl,
            fallbackCacheUrl = fallbackCacheUrl,
            allowNetwork = allowNetwork,
            readDownloaded = { readDownloadedFile(illustId, pageIndex, imageUrl) },
            readDiskCache = ::readCoilDiskCache,
            fetchFromNetwork = { targetUrl ->
                // 回退到带 Pixiv Referer 与代理/ECH 路由的 ImageClient 拉取。
                imageHttpClient.withClient { client ->
                    val response = client.request {
                        url(targetUrl)
                    }
                    if (!response.status.isSuccess()) {
                        throw IllegalStateException(
                            "Failed to fetch manga page image (HTTP ${response.status.value})."
                        )
                    }
                    response.bodyAsChannel().asSource().buffered().use { it.readByteArray() }
                }
            },
            missingCacheMessage = { getString(RStrings.manga_error_page_not_cached) },
        )
    }

    private suspend fun readDownloadedFile(illustId: Long, pageIndex: Int, imageUrl: String): ByteArray? {
        return try {
            val download = downloadDao.getDownload(illustId, pageIndex) ?: return null
            if (download.status != DownloadStatus.SUCCESS.value) return null
            // 同作品同页也可能已换图，不能用旧下载文件为新版本生成译文。
            if (extractMangaImageRevision(download.originalUrl) != extractMangaImageRevision(imageUrl)) return null
            if (download.fileUri.isNotBlank()) {
                readDownloadedMangaUri(download.fileUri)?.takeIf { it.isNotEmpty() }?.let { return it }
            }
            val pathStr = download.filePath.trim()
            if (pathStr.isEmpty()) return null
            val path = Path(pathStr)
            if (!SystemFileSystem.exists(path)) return null
            SystemFileSystem.source(path).buffered().use { it.readByteArray() }
                .takeIf { it.isNotEmpty() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Logger.w(error, tag = "MangaPageImageLoader") { "Unable to read downloaded manga file" }
            null
        }
    }

    private fun readCoilDiskCache(url: String): ByteArray? {
        if (url.isBlank()) return null
        return try {
            val diskCache = SingletonImageLoader.get(AppUtil.appContext).diskCache ?: return null
            diskCache.openSnapshot(url)?.use { snapshot ->
                FileSystem.SYSTEM.read(snapshot.data) { readByteArray() }
            }?.takeIf { it.isNotEmpty() }
        } catch (error: Exception) {
            Logger.w(error, tag = "MangaPageImageLoader") { "Unable to read Coil disk cache" }
            null
        }
    }
}
