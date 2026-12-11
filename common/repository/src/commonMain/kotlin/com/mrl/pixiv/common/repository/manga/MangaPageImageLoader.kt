package com.mrl.pixiv.common.repository.manga

import co.touchlab.kermit.Logger
import coil3.SingletonImageLoader
import com.mrl.pixiv.common.datasource.local.dao.DownloadDao
import com.mrl.pixiv.common.datasource.local.entity.DownloadStatus
import com.mrl.pixiv.common.network.ImageClient
import com.mrl.pixiv.common.network.RoutedHttpClient
import com.mrl.pixiv.common.util.AppUtil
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
import org.koin.core.annotation.Single
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import org.koin.core.qualifier.named

/** 按优先级读取单页漫画字节流：`DownloadDao` 本地原图 → Coil 磁盘缓存 → `ImageClient` 远端拉取。 */
interface MangaPageImageLoader {
    suspend fun loadImageBytes(
        illustId: Long,
        pageIndex: Int,
        imageUrl: String,
        fallbackCacheUrl: String? = null,
    ): ByteArray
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
    ): ByteArray = withContext(Dispatchers.IO) {
        // 1. 优先复用已下载到本地的原图文件，避免重复走网络。
        readDownloadedFile(illustId, pageIndex)?.let { return@withContext it }

        // 2. 尝试命中 Coil 磁盘缓存（优先原图 URL，其次当前预览图 URL）。
        readCoilDiskCache(imageUrl)?.let { return@withContext it }
        if (!fallbackCacheUrl.isNullOrBlank() && fallbackCacheUrl != imageUrl) {
            readCoilDiskCache(fallbackCacheUrl)?.let { return@withContext it }
        }

        // 3. 回退到带 Pixiv Referer 与代理/ECH 路由的 ImageClient 拉取。
        imageHttpClient.withClient { client ->
            val response = client.request {
                url(imageUrl)
            }
            if (!response.status.isSuccess()) {
                throw IllegalStateException("Failed to fetch manga page image (HTTP ${response.status.value}).")
            }
            response.bodyAsChannel().asSource().buffered().use { it.readByteArray() }
        }
    }

    private suspend fun readDownloadedFile(illustId: Long, pageIndex: Int): ByteArray? {
        return try {
            val download = downloadDao.getDownload(illustId, pageIndex) ?: return null
            if (download.status != DownloadStatus.SUCCESS.value) return null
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
