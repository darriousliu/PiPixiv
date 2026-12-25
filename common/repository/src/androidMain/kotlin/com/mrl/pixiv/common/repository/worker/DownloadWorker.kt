package com.mrl.pixiv.common.repository.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import co.touchlab.kermit.Logger
import coil3.annotation.InternalCoilApi
import coil3.util.MimeTypeMap
import com.mrl.pixiv.common.analytics.recordCrashOperation
import com.mrl.pixiv.common.datasource.local.dao.DownloadDao
import com.mrl.pixiv.common.datasource.local.entity.DownloadEntity
import com.mrl.pixiv.common.datasource.local.entity.DownloadStatus
import com.mrl.pixiv.common.datasource.local.migration.DatabaseStartupGate
import com.mrl.pixiv.common.network.ImageClient
import com.mrl.pixiv.common.network.RoutedHttpClient
import com.mrl.pixiv.common.network.networkSettings
import com.mrl.pixiv.common.network.withNetworkPreference
import com.mrl.pixiv.common.repository.DownloadConcurrencyControl
import com.mrl.pixiv.common.repository.DownloadProgressThrottle
import com.mrl.pixiv.common.repository.PixivRepository
import com.mrl.pixiv.common.repository.requireUserPreferenceValue
import com.mrl.pixiv.common.repository.util.generateFileName
import com.mrl.pixiv.common.util.PictureType
import com.mrl.pixiv.common.util.currentTimeMillis
import com.mrl.pixiv.common.util.saveToAlbum
import com.mrl.pixiv.common.util.toBitmap
import com.shakster.gifkt.GifEncoder
import io.ktor.client.HttpClient
import io.ktor.client.plugins.onDownload
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.utils.io.copyTo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.asSink
import kotlinx.io.buffered
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import org.koin.core.qualifier.named
import java.io.File
import java.io.FileOutputStream
import java.nio.channels.FileChannel
import java.util.zip.ZipFile
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(InternalCoilApi::class)
class DownloadWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params), KoinComponent {

    private val downloadDao: DownloadDao by inject()
    private val imageHttpClient: RoutedHttpClient<HttpClient> by inject(named<ImageClient>())

    override suspend fun doWork(): Result {
        val illustId = inputData.getLong("illustId", -1L)
        val index = inputData.getInt("index", -1)
        val url = inputData.getString("url") ?: return Result.failure()
        val subFolder = inputData.getString("subFolder")

        if (illustId == -1L || index == -1) return Result.failure()
        if (!DatabaseStartupGate.prepareInBackground()) return Result.retry()

        // 限制同时执行的 WorkManager 协程下载数量，避免批量任务或重启恢复时瞬间并发拉满堆内存触发 OOM。
        DownloadConcurrencyControl.syncMaxConcurrentDownloads(
            requireUserPreferenceValue.maxConcurrentDownloads,
        )
        return concurrencyLimiter.withDownloadPermit {
            val initialEntity = downloadDao.getDownload(illustId, index) ?: return@withDownloadPermit Result.success()
            if (initialEntity.status == DownloadStatus.SUCCESS.value) {
                return@withDownloadPermit Result.success()
            }
            val started = downloadDao.updateActiveAttempt(
                illustId = illustId,
                index = index,
                createTime = initialEntity.createTime,
                status = DownloadStatus.RUNNING.value,
                progress = 0f,
            )
            if (started == 0) {
                return@withDownloadPermit Result.success()
            }
            val entity = initialEntity.copy(status = DownloadStatus.RUNNING.value, progress = 0f)

            recordCrashOperation("DownloadStarted")
            try {
                val completed = withNetworkPreference({ requireUserPreferenceValue.networkSettings() }) {
                    if (url.endsWith(".zip")) {
                        handleUgoira(entity, url, illustId, subFolder)
                    } else {
                        handleImage(entity, url, illustId, subFolder)
                    }
                }
                if (completed) {
                    recordCrashOperation("DownloadSucceeded")
                }
                Result.success()
            } catch (e: CancellationException) {
                // WorkManager 因网络约束变化、10 分钟时间窗或系统回收暂停任务时，恢复为等待态并向上抛出取消异常以允许自动续传。
                withContext(NonCancellable) {
                    downloadDao.updateActiveAttempt(
                        illustId = illustId,
                        index = index,
                        createTime = entity.createTime,
                        status = DownloadStatus.PENDING.value,
                    )
                }
                throw e
            } catch (e: Exception) {
                recordCrashOperation("DownloadFailed")
                Logger.e(throwable = e, tag = "Download") { "Download failed" }
                val nextStatus = if (runAttemptCount < 1) DownloadStatus.PENDING else DownloadStatus.FAILED
                downloadDao.updateActiveAttempt(
                    illustId = illustId,
                    index = index,
                    createTime = entity.createTime,
                    status = nextStatus.value,
                )
                if (runAttemptCount < 1) {
                    Result.retry()
                } else {
                    Result.failure()
                }
            }
        }
    }

    private suspend fun handleUgoira(
        entity: DownloadEntity,
        url: String,
        illustId: Long,
        subFolder: String?
    ): Boolean {
        val zipFile = File(applicationContext.cacheDir, "temp_${illustId}_${entity.index}.zip")
        downloadToFile(url, entity, zipFile)
        val metadata = PixivRepository.getUgoiraMetadata(illustId).ugoiraMetadata

        val unzipDir = File(applicationContext.cacheDir, "temp_${illustId}_${entity.index}_unzip")
        unzipDir.mkdirs()
        val gifFile = File(applicationContext.cacheDir, "temp_${illustId}_${entity.index}.gif")

        try {
            concurrencyLimiter.withUgoiraTransformPermit {
                withContext(Dispatchers.IO) {
                    ZipFile(zipFile).use { zip ->
                        val sink = gifFile.outputStream().asSink().buffered()
                        val encoder = GifEncoder(sink)

                        encoder.use { encoder ->
                            metadata.frames.forEach { frame ->
                                val entry = zip.getEntry(frame.file) ?: return@forEach
                                val file = File(unzipDir, frame.file)
                                if (!file.exists()) {
                                    zip.getInputStream(entry).use { input ->
                                        FileOutputStream(file).use { output ->
                                            input.copyTo(output)
                                        }
                                    }
                                }

                                val bitmap = file.toBitmap()
                                if (bitmap != null) {
                                    try {
                                        encoder.writeFrame(bitmap, frame.delay.milliseconds)
                                    } finally {
                                        bitmap.recycle()
                                    }
                                }
                                file.delete()
                            }
                        }
                    }
                }
            }

            val fileName =
                generateFileName(illustId, entity.title, entity.userId, entity.userName, entity.index)
            val gifPair = saveToAlbum(gifFile, fileName, PictureType.GIF.mimeType, subFolder)

            if (gifPair != null) {
                val [fileUri, filePath] = gifPair
                val updated = downloadDao.updateActiveAttempt(
                    illustId = illustId,
                    index = entity.index,
                    createTime = entity.createTime,
                    status = DownloadStatus.SUCCESS.value,
                    progress = 1f,
                    filePath = filePath,
                    fileUri = fileUri,
                )
                return updated > 0
            } else {
                throw Exception("Save GIF failed")
            }
        } finally {
            zipFile.delete()
            gifFile.delete()
            unzipDir.deleteRecursively()
        }
    }

    private suspend fun handleImage(
        entity: DownloadEntity,
        url: String,
        illustId: Long,
        subFolder: String?
    ): Boolean {
        val imageFile = withContext(Dispatchers.IO) {
            File.createTempFile(
                "download_${illustId}_${entity.index}_",
                ".tmp",
                applicationContext.cacheDir
            )
        }
        try {
            val mimeType = downloadToFile(url, entity, imageFile)
            val fileName =
                generateFileName(illustId, entity.title, entity.userId, entity.userName, entity.index)
            val imagePair = saveToAlbum(imageFile, fileName, mimeType, subFolder)
            if (imagePair != null) {
                val [fileUri, filePath] = imagePair
                val updated = downloadDao.updateActiveAttempt(
                    illustId = illustId,
                    index = entity.index,
                    createTime = entity.createTime,
                    status = DownloadStatus.SUCCESS.value,
                    progress = 1f,
                    filePath = filePath,
                    fileUri = fileUri,
                )
                return updated > 0
            } else {
                throw Exception("Save failed")
            }
        } finally {
            imageFile.delete()
        }
    }

    private suspend fun downloadToFile(
        url: String,
        entity: DownloadEntity,
        outputFile: File
    ): String {
        val progressThrottle = DownloadProgressThrottle()
        val result = withTimeoutOrNull(60.seconds) {
            imageHttpClient.withClient { client ->
                client.prepareGet(url) {
                    onDownload { bytesSentTotal, contentLength ->
                        if (contentLength != null && contentLength > 0) {
                            val progress = (bytesSentTotal.toFloat() / contentLength.toFloat()).coerceIn(0f, 1f)
                            if (progressThrottle.shouldPublish(progress, currentTimeMillis())) {
                                Logger.d(tag = "DownloadWorker") { "Downloading $bytesSentTotal/$contentLength: $progress" }
                                downloadDao.updateActiveAttempt(
                                    illustId = entity.illustId,
                                    index = entity.index,
                                    createTime = entity.createTime,
                                    status = DownloadStatus.RUNNING.value,
                                    progress = progress,
                                )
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
                        downloadDao.updateActiveAttempt(
                            illustId = entity.illustId,
                            index = entity.index,
                            createTime = entity.createTime,
                            status = DownloadStatus.RUNNING.value,
                            progress = 1f,
                        )
                    }

                    mimeType
                }
            }
        }
        return result ?: throw Exception("Timeout")
    }

    private companion object {
        val concurrencyLimiter = DownloadConcurrencyControl.sharedLimiter
    }
}
