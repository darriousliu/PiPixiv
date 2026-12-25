package com.mrl.pixiv.common.repository

import co.touchlab.kermit.Logger
import coil3.annotation.InternalCoilApi
import coil3.util.MimeTypeMap
import com.mrl.pixiv.common.analytics.recordCrashOperation
import com.mrl.pixiv.common.coroutine.withIOContext
import com.mrl.pixiv.common.data.ugoira.UgoiraMetadata
import com.mrl.pixiv.common.datasource.local.dao.DownloadDao
import com.mrl.pixiv.common.datasource.local.entity.DownloadEntity
import com.mrl.pixiv.common.datasource.local.entity.DownloadStatus
import com.mrl.pixiv.common.network.ImageClient
import com.mrl.pixiv.common.network.NetworkSettings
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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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
import java.util.zip.ZipFile
import javax.imageio.ImageIO
import kotlin.time.Duration.Companion.milliseconds

@Single
@OptIn(InternalCoilApi::class)
class JvmDownloadStrategy(
    private val downloadDao: DownloadDao,
    @ImageClient private val httpClient: RoutedHttpClient<HttpClient>
) : DownloadStrategy {

    private data class ActiveJob(
        val createTime: Long,
        val job: Job,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobsLock = Any()
    private val jobs = HashMap<String, ActiveJob>()
    private val defaultDownloadFolder by lazy {
        (FileKit.picturesDir / "PiPixiv").absolutePath()
    }
    private var downloadFolderOverride: String? = null
    private var networkSettingsProvider: () -> NetworkSettings = {
        requireUserPreferenceValue.networkSettings()
    }
    private var fileNameProvider: (DownloadEntity) -> String = { entity ->
        generateFileName(
            entity.illustId,
            entity.title,
            entity.userId,
            entity.userName,
            entity.index
        )
    }
    private var ugoiraMetadataProvider: suspend (Long) -> UgoiraMetadata = { illustId ->
        PixivRepository.getUgoiraMetadata(illustId).ugoiraMetadata
    }
    private var concurrencyLimiter = DownloadConcurrencyControl.sharedLimiter
    private var syncMaxConcurrentDownloads: () -> Unit = {
        DownloadConcurrencyControl.syncMaxConcurrentDownloads(
            requireUserPreferenceValue.maxConcurrentDownloads,
        )
    }

    internal constructor(
        downloadDao: DownloadDao,
        httpClient: RoutedHttpClient<HttpClient>,
        downloadFolder: String,
        networkSettingsProvider: () -> NetworkSettings = { requireUserPreferenceValue.networkSettings() },
        fileNameProvider: (DownloadEntity) -> String = { entity ->
            generateFileName(
                entity.illustId,
                entity.title,
                entity.userId,
                entity.userName,
                entity.index
            )
        },
        ugoiraMetadataProvider: suspend (Long) -> UgoiraMetadata = { illustId ->
            PixivRepository.getUgoiraMetadata(illustId).ugoiraMetadata
        },
        concurrencyLimiter: DownloadConcurrencyLimiter = DownloadConcurrencyLimiter(),
        syncMaxConcurrentDownloads: () -> Unit = {},
    ) : this(downloadDao, httpClient) {
        this.downloadFolderOverride = downloadFolder
        this.networkSettingsProvider = networkSettingsProvider
        this.fileNameProvider = fileNameProvider
        this.ugoiraMetadataProvider = ugoiraMetadataProvider
        this.concurrencyLimiter = concurrencyLimiter
        this.syncMaxConcurrentDownloads = syncMaxConcurrentDownloads
    }

    override val downloadFolder: String
        get() = downloadFolderOverride ?: defaultDownloadFolder

    override suspend fun enqueue(illustId: Long, index: Int, url: String, subFolder: String?) {
        val key = getKey(illustId, index)
        val expectedCreateTime = downloadDao.getDownload(illustId, index)?.createTime ?: return
        var previousJob: Job? = null
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val currentJob = coroutineContext[Job]
            try {
                // 等待被替换的旧任务完全退出后再申请并发许可，避免占用并发名额或与新尝试交叉执行。
                previousJob?.join()
                syncMaxConcurrentDownloads()
                concurrencyLimiter.withDownloadPermit {
                    processDownload(
                        illustId = illustId,
                        index = index,
                        expectedCreateTime = expectedCreateTime,
                        url = url,
                        subFolder = subFolder,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                coroutineContext.ensureActive()
                recordCrashOperation("DownloadFailed")
                Logger.e(throwable = e, tag = "Download") { "Download failed" }
                downloadDao.updateActiveAttempt(
                    illustId = illustId,
                    index = index,
                    createTime = expectedCreateTime,
                    status = DownloadStatus.FAILED.value,
                )
            } finally {
                if (currentJob != null) {
                    synchronized(jobsLock) {
                        if (jobs[key]?.job === currentJob) {
                            jobs.remove(key)
                        }
                    }
                }
            }
        }
        var shouldStart = false
        synchronized(jobsLock) {
            val existing = jobs[key]
            if (existing == null || existing.createTime <= expectedCreateTime) {
                previousJob = existing?.job
                jobs[key] = ActiveJob(expectedCreateTime, job)
                shouldStart = true
            }
        }
        if (shouldStart) {
            previousJob?.cancel()
            job.start()
        } else {
            job.cancel()
        }
    }

    private suspend fun processDownload(
        illustId: Long,
        index: Int,
        expectedCreateTime: Long,
        url: String,
        subFolder: String?
    ) {
        val entity = downloadDao.getDownload(illustId, index) ?: return
        if (entity.createTime != expectedCreateTime) return
        val updated = downloadDao.updateActiveAttempt(
            illustId = entity.illustId,
            index = entity.index,
            createTime = expectedCreateTime,
            status = DownloadStatus.RUNNING.value,
            progress = 0f,
        )
        if (updated == 0) return

        val runningEntity = entity.copy(
            status = DownloadStatus.RUNNING.value,
            progress = 0f,
        )
        recordCrashOperation("DownloadStarted")
        val completed = withNetworkPreference(networkSettingsProvider) {
            if (url.endsWith(".zip")) {
                handleUgoira(runningEntity, url, illustId, subFolder)
            } else {
                handleImage(runningEntity, url, subFolder)
            }
        }
        if (completed) {
            recordCrashOperation("DownloadSucceeded")
        }
    }

    private suspend fun handleImage(
        entity: DownloadEntity,
        url: String,
        subFolder: String?
    ): Boolean = withIOContext {
        val tempFile = File.createTempFile("download_${entity.illustId}_${entity.index}_", ".tmp")
        try {
            val mimeType = downloadToFile(url, entity, tempFile)

            val type = PictureType.fromMimeType(mimeType) ?: PictureType.JPG
            val fileName = fileNameProvider(entity)
            currentCoroutineContext().ensureActive()
            val file = getFile(fileName, type, subFolder)
            Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)

            downloadDao.updateActiveAttempt(
                illustId = entity.illustId,
                index = entity.index,
                createTime = entity.createTime,
                status = DownloadStatus.SUCCESS.value,
                progress = 1f,
                filePath = file.absolutePath.replace("\\", "/"),
                fileUri = file.toURI().toString(),
            ) > 0
        } finally {
            tempFile.delete()
        }
    }

    private suspend fun handleUgoira(
        entity: DownloadEntity,
        url: String,
        illustId: Long,
        subFolder: String?
    ): Boolean = withIOContext {
        val tempZip = File.createTempFile("ugoira_${illustId}_${entity.index}_", ".zip")
        var tempGif: File? = null
        try {
            downloadToFile(url, entity, tempZip)
            val metadata = ugoiraMetadataProvider(illustId)

            val fileName = fileNameProvider(entity)
            val workingGif = File.createTempFile("ugoira_${illustId}_${entity.index}_", ".gif.tmp")
            tempGif = workingGif

            concurrencyLimiter.withUgoiraTransformPermit {
                ZipFile(tempZip).use { zip ->
                    workingGif.outputStream().use { output ->
                        GifEncoder(output.asSink().buffered()).use { encoder ->
                            metadata.frames.forEach { frame ->
                                currentCoroutineContext().ensureActive()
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
            }

            currentCoroutineContext().ensureActive()
            val gifFile = getFile(fileName, PictureType.GIF, subFolder)
            Files.move(workingGif.toPath(), gifFile.toPath(), StandardCopyOption.REPLACE_EXISTING)

            downloadDao.updateActiveAttempt(
                illustId = entity.illustId,
                index = entity.index,
                createTime = entity.createTime,
                status = DownloadStatus.SUCCESS.value,
                progress = 1f,
                filePath = gifFile.absolutePath.replace("\\", "/"),
                fileUri = gifFile.toURI().toString(),
            ) > 0
        } finally {
            tempZip.delete()
            tempGif?.delete()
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
                currentCoroutineContext().ensureActive()
                if (contentLength != null && contentLength > 0) {
                    val progress = (bytesSentTotal.toFloat() / contentLength.toFloat()).coerceIn(0f, 1f)
                    if (progressThrottle.shouldPublish(progress, currentTimeMillis())) {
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

            currentCoroutineContext().ensureActive()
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

    override suspend fun cancel(illustId: Long, index: Int) {
        val key = getKey(illustId, index)
        val activeJob = synchronized(jobsLock) {
            jobs.remove(key)
        }
        activeJob?.job?.cancel()
        val entity = downloadDao.getDownload(illustId, index) ?: return
        downloadDao.updateActiveAttempt(
            illustId = illustId,
            index = index,
            createTime = entity.createTime,
            status = DownloadStatus.FAILED.value,
        )
    }

    override suspend fun cancelAll() {
        val jobsToCancel = synchronized(jobsLock) {
            jobs.values.map { it.job }.also { jobs.clear() }
        }
        jobsToCancel.forEach { it.cancel() }
    }

    override fun getDownloadState(illustId: Long, index: Int): Flow<DownloadState> {
        return downloadDao.getAllDownloads().map { list ->
            val entity = list.find { it.illustId == illustId && it.index == index }
            when (entity?.status) {
                DownloadStatus.PENDING.value -> DownloadState.PENDING
                DownloadStatus.RUNNING.value -> DownloadState.RUNNING
                DownloadStatus.SUCCESS.value -> DownloadState.SUCCEEDED
                DownloadStatus.FAILED.value -> DownloadState.FAILED
                // 记录已被删除时直接返回 FAILED，避免分享/复制监听协程残留并在下次重下时误触发。
                null -> DownloadState.FAILED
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
            return file.toURI().toString() to file.absolutePath.replace("\\", "/")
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
