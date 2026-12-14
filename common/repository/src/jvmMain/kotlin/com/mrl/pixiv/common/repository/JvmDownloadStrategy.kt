package com.mrl.pixiv.common.repository

import co.touchlab.kermit.Logger
import coil3.annotation.InternalCoilApi
import coil3.util.MimeTypeMap
import com.mrl.pixiv.common.analytics.recordCrashOperation
import com.mrl.pixiv.common.coroutine.withIOContext
import com.mrl.pixiv.common.datasource.local.dao.DownloadDao
import com.mrl.pixiv.common.datasource.local.entity.DownloadEntity
import com.mrl.pixiv.common.datasource.local.entity.DownloadStatus
import com.mrl.pixiv.common.network.ImageClient
import com.mrl.pixiv.common.network.RoutedHttpClient
import com.mrl.pixiv.common.network.networkSettings
import com.mrl.pixiv.common.network.withNetworkPreference
import com.mrl.pixiv.common.repository.util.generateFileName
import com.mrl.pixiv.common.util.PictureType
import com.mrl.pixiv.common.util.currentTimeMillis
import com.shakster.gifkt.GifEncoder
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.createDirectories
import io.github.vinceglb.filekit.div
import io.github.vinceglb.filekit.exists
import io.github.vinceglb.filekit.picturesDir
import io.ktor.client.HttpClient
import io.ktor.client.plugins.onDownload
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.utils.io.copyTo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.io.asSink
import kotlinx.io.buffered
import org.koin.core.annotation.Single
import java.io.File
import java.io.FileOutputStream
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile
import javax.imageio.ImageIO
import kotlin.time.Duration.Companion.milliseconds

@Single
@OptIn(InternalCoilApi::class)
class JvmDownloadStrategy(
    private val downloadDao: DownloadDao,
    @ImageClient private val httpClient: RoutedHttpClient<HttpClient>
) : DownloadStrategy {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<String, Job>()
    private val concurrencyLimiter = DownloadConcurrencyLimiter()

    override val downloadFolder = (FileKit.picturesDir / "PiPixiv").absolutePath()

    override suspend fun enqueue(illustId: Long, index: Int, url: String, subFolder: String?) {
        val key = getKey(illustId, index)
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val currentJob = coroutineContext[Job]
            try {
                concurrencyLimiter.withDownloadPermit {
                    withNetworkPreference({ requireUserPreferenceValue.networkSettings() }) {
                        processDownload(illustId, index, url, subFolder)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                recordCrashOperation("DownloadFailed")
                Logger.e(throwable = e, tag = "Download") { "Download failed" }
                updateStatus(illustId, index, DownloadStatus.FAILED)
            } finally {
                if (currentJob != null) {
                    jobs.remove(key, currentJob)
                }
            }
        }
        if (jobs.putIfAbsent(key, job) == null) {
            job.start()
        } else {
            job.cancel()
        }
    }

    private suspend fun processDownload(
        illustId: Long,
        index: Int,
        url: String,
        subFolder: String?
    ) {
        var entity = downloadDao.getDownload(illustId, index) ?: return
        recordCrashOperation("DownloadStarted")
        entity = entity.copy(status = DownloadStatus.RUNNING.value, progress = 0f)
        downloadDao.update(entity)

        if (url.endsWith(".zip")) {
            handleUgoira(entity, url, illustId, subFolder)
        } else {
            handleImage(entity, url, subFolder)
        }
        recordCrashOperation("DownloadSucceeded")
    }

    private suspend fun handleImage(entity: DownloadEntity, url: String, subFolder: String?) = withIOContext {
        val tempFile = File.createTempFile("download_${entity.illustId}_${entity.index}_", ".tmp")
        try {
            val mimeType = downloadToFile(url, entity, tempFile)

            val type = PictureType.fromMimeType(mimeType) ?: PictureType.JPG
            val fileName = generateFileName(
                entity.illustId,
                entity.title,
                entity.userId,
                entity.userName,
                entity.index
            )
            val file = getFile(fileName, type, subFolder)
            Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)

            downloadDao.updateActiveAttempt(
                illustId = entity.illustId,
                index = entity.index,
                createTime = entity.createTime,
                status = DownloadStatus.SUCCESS.value,
                progress = 1f,
                filePath = file.absolutePath.replace("\\", "/"),
                fileUri = "file:///${file.absolutePath.replace("\\", "/")}",
            )
        } finally {
            tempFile.delete()
        }
    }

    private suspend fun handleUgoira(
        entity: DownloadEntity,
        url: String,
        illustId: Long,
        subFolder: String?
    ) = withIOContext {
        val tempZip = File.createTempFile("ugoira_${illustId}_${entity.index}_", ".zip")
        try {
            downloadToFile(url, entity, tempZip)
            val metadata = PixivRepository.getUgoiraMetadata(illustId).ugoiraMetadata

            val fileName = generateFileName(
                entity.illustId,
                entity.title,
                entity.userId,
                entity.userName,
                entity.index
            )
            val gifFile = getFile(fileName, PictureType.GIF, subFolder)

            concurrencyLimiter.withUgoiraTransformPermit {
                ZipFile(tempZip).use { zip ->
                    val sink = gifFile.outputStream().asSink().buffered()
                    GifEncoder(sink).use { encoder ->
                        metadata.frames.forEach { frame ->
                            val entry = zip.getEntry(frame.file)
                            if (entry != null) {
                                zip.getInputStream(entry).use { input ->
                                    val image = ImageIO.read(input)
                                    if (image != null) {
                                        val width = image.width
                                        val height = image.height
                                        val argb = IntArray(width * height)
                                        image.getRGB(0, 0, width, height, argb, 0, width)
                                        encoder.writeFrame(argb, width, height, frame.delay.milliseconds)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            downloadDao.updateActiveAttempt(
                illustId = entity.illustId,
                index = entity.index,
                createTime = entity.createTime,
                status = DownloadStatus.SUCCESS.value,
                progress = 1f,
                filePath = gifFile.absolutePath.replace("\\", "/"),
                fileUri = "file:///${gifFile.absolutePath.replace("\\", "/")}",
            )
        } finally {
            tempZip.delete()
        }
    }

    private suspend fun downloadToFile(
        url: String,
        entity: DownloadEntity,
        outputFile: File,
    ): String = httpClient.withClient { client ->
        val progressThrottle = DownloadProgressThrottle()
        client.prepareGet(url) {
            onDownload { bytesSentTotal, contentLength ->
                if (contentLength != null && contentLength > 0) {
                    val progress = (bytesSentTotal.toFloat() / contentLength.toFloat()).coerceIn(0f, 1f)
                    if (progressThrottle.shouldPublish(progress, currentTimeMillis())) {
                        downloadDao.updateProgress(entity.illustId, entity.index, progress)
                    }
                }
            }
        }.execute { response ->
            if (!response.status.isSuccess()) {
                throw Exception("Request failed: ${response.status.value}")
            }

            var mimeType = response.contentType()?.withoutParameters()?.toString()
            if (mimeType == null) {
                mimeType = MimeTypeMap.getMimeTypeFromUrl(url) ?: "application/octet-stream"
            }

            FileOutputStream(outputFile).channel.use { channel: FileChannel ->
                response.bodyAsChannel().copyTo(channel)
            }

            if (progressThrottle.shouldPublish(1f, currentTimeMillis())) {
                downloadDao.updateProgress(entity.illustId, entity.index, 1f)
            }

            mimeType
        }
    }

    private suspend fun updateStatus(illustId: Long, index: Int, status: DownloadStatus) {
        val entity = downloadDao.getDownload(illustId, index)
        if (entity != null) {
            downloadDao.update(entity.copy(status = status.value))
        }
    }

    override suspend fun cancel(illustId: Long, index: Int) {
        val key = getKey(illustId, index)
        jobs[key]?.cancel()
        updateStatus(illustId, index, DownloadStatus.FAILED)
    }

    override suspend fun cancelAll() {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
    }

    override fun getDownloadState(illustId: Long, index: Int): Flow<DownloadState> {
        return downloadDao.getAllDownloads().map { list ->
            val entity = list.find { it.illustId == illustId && it.index == index }
            when (entity?.status) {
                DownloadStatus.PENDING.value -> DownloadState.PENDING
                DownloadStatus.RUNNING.value -> DownloadState.RUNNING
                DownloadStatus.SUCCESS.value -> DownloadState.SUCCEEDED
                DownloadStatus.FAILED.value -> DownloadState.FAILED
                else -> DownloadState.UNKNOWN
            }
        }
    }

    override suspend fun getExistingFileInfo(
        illustId: Long,
        index: Int,
        fileName: String,
        type: PictureType,
        subFolder: String?
    ): Pair<String, String>? {
        val file = getFile(fileName, type, subFolder)
        if (file.exists()) {
            return "file:///${file.absolutePath}" to file.absolutePath
        }
        return null
    }

    private fun getFile(fileName: String, type: PictureType, subFolder: String?): File {
        val baseDir = downloadFolder
        val folder =
            if (subFolder != null) PlatformFile(baseDir) / subFolder else PlatformFile(baseDir)
        if (!folder.exists()) {
            folder.createDirectories()
        }
        return PlatformFile(folder, "$fileName${type.extension}").file
    }

    private fun getKey(illustId: Long, index: Int) = "${illustId}_${index}"
}
