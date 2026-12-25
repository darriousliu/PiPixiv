package com.mrl.pixiv.common.repository

import co.touchlab.kermit.Logger
import coil3.annotation.InternalCoilApi
import coil3.util.MimeTypeMap
import com.mrl.pixiv.common.analytics.recordCrashOperation
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.Type
import com.mrl.pixiv.common.datasource.local.dao.DownloadDao
import com.mrl.pixiv.common.datasource.local.entity.DownloadEntity
import com.mrl.pixiv.common.datasource.local.entity.DownloadStatus
import com.mrl.pixiv.common.repository.util.generateFileName
import com.mrl.pixiv.common.util.PictureType
import com.mrl.pixiv.common.util.currentTimeMillis
import com.mrl.pixiv.common.util.isImageExists
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.koin.core.annotation.Single

data class BatchDownloadEnqueueResult(
    val permissionDenied: Boolean = false,
    val enqueuedCount: Int = 0,
    val skippedAlreadyDownloadedCount: Int = 0,
    val failedCount: Int = 0,
)

internal data class DownloadPageCandidate(
    val index: Int,
    val originalUrl: String,
    val thumbnailUrl: String,
)

/**
 * 提取普通插画/多页漫画按原始页码索引对应的下载信息；
 * 保留原始页码索引，空原图交由入队流程记失败，避免页码偏移。
 */
internal fun Illust.extractOriginalDownloadPages(): List<DownloadPageCandidate> {
    val count = pageCount.coerceAtLeast(1)
    return (0 until count).map { index ->
        val originalUrl = if (pageCount > 1) {
            metaPages?.getOrNull(index)?.imageUrls?.original.orEmpty()
        } else {
            metaSinglePage.originalImageURL
        }
        val thumbnailUrl = if (pageCount > 1) {
            metaPages?.getOrNull(index)?.imageUrls?.squareMedium
                ?.ifBlank { imageUrls.squareMedium }
                ?: imageUrls.squareMedium
        } else {
            imageUrls.squareMedium
        }
        DownloadPageCandidate(
            index = index,
            originalUrl = originalUrl,
            thumbnailUrl = thumbnailUrl,
        )
    }
}

@OptIn(InternalCoilApi::class)
@Single
class DownloadManager(
    private val downloadDao: DownloadDao,
    private val downloadStrategy: DownloadStrategy
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val downloadChanges = Mutex()
    private val batchEnqueueMutex = Mutex()

    fun getAllDownloads(): Flow<List<DownloadEntity>> = downloadDao.getAllDownloads()

    fun getDownloadsByStatus(status: Int): Flow<List<DownloadEntity>> =
        downloadDao.getDownloadsByStatus(status)

    suspend fun enqueueDownload(
        illustId: Long,
        index: Int,
        title: String,
        userId: Long,
        userName: String,
        thumbnailUrl: String,
        originalUrl: String,
        subFolder: String? = null,
        downloadManagerListener: DownloadManagerListener? = null
    ): Boolean {
        recordCrashOperation("DownloadRequested")
        if (!downloadStrategy.prepareDownload()) {
            recordCrashOperation("DownloadPermissionDenied")
            downloadManagerListener?.onDownloadCompleted(null)
            return false
        }
        val [outcome, existingDownload] = downloadChanges.withLock {
            enqueueSinglePageLocked(
                illustId = illustId,
                index = index,
                title = title,
                userId = userId,
                userName = userName,
                thumbnailUrl = thumbnailUrl,
                originalUrl = originalUrl,
                subFolder = subFolder,
            )
        }
        if (outcome == SingleDownloadEnqueueOutcome.SKIPPED_ALREADY_DOWNLOADED && existingDownload != null) {
            downloadManagerListener?.onDownloadCompleted(existingDownload)
            return true
        }
        if (outcome == SingleDownloadEnqueueOutcome.FAILED) {
            downloadManagerListener?.onDownloadCompleted(null)
            return false
        }

        if (downloadManagerListener != null) {
            val exceptionHandler = CoroutineExceptionHandler { _, error ->
                Logger.e(throwable = error, tag = "Download") { "Unable to deliver the download result" }
            }
            scope.launch(exceptionHandler) {
                downloadStrategy.getDownloadState(illustId, index).collect { state ->
                    when (state) {
                        DownloadState.SUCCEEDED -> {
                            val newEntity = downloadDao.getDownload(illustId, index)
                            downloadManagerListener.onDownloadCompleted(newEntity)
                            this.cancel()
                        }

                        DownloadState.FAILED -> {
                            downloadManagerListener.onDownloadCompleted(null)
                            this.cancel()
                        }

                        else -> Unit
                    }
                }
            }
        }
        return true
    }

    /** 仅在持有 [downloadChanges] 锁且已完成前置权限检查后调用，避免 Mutex 重入死锁。 */
    internal suspend fun enqueueSinglePageLocked(
        illustId: Long,
        index: Int,
        title: String,
        userId: Long,
        userName: String,
        thumbnailUrl: String,
        originalUrl: String,
        subFolder: String? = null,
    ): Pair<SingleDownloadEnqueueOutcome, DownloadEntity?> {
        if (originalUrl.isBlank()) {
            return SingleDownloadEnqueueOutcome.FAILED to null
        }
        val existing = downloadDao.getDownload(illustId, index)
        if (existing != null && existing.status == DownloadStatus.SUCCESS.value) {
            val fileName = generateFileName(illustId, title, userId, userName, index)
            val type = resolveExpectedPictureType(originalUrl)
            val candidateFileUri = existing.fileUri.ifEmpty {
                existing.filePath.takeIf { it.isNotEmpty() }?.let { "file:///$it" }.orEmpty()
            }
            if (type != null && isImageExists(fileName, type, subFolder, candidateFileUri)) {
                val fileInfo =
                    downloadStrategy.getExistingFileInfo(illustId, index, fileName, type, subFolder)
                if (fileInfo != null) {
                    val [fileUri, filePath] = fileInfo
                    val updated = if (existing.filePath != filePath || existing.fileUri != fileUri) {
                        existing.copy(filePath = filePath, fileUri = fileUri).also {
                            downloadDao.update(it)
                        }
                    } else {
                        existing
                    }
                    return SingleDownloadEnqueueOutcome.SKIPPED_ALREADY_DOWNLOADED to updated
                }
            }
        }

        val entity = existing?.copy(
            title = title,
            userId = userId,
            userName = userName,
            thumbnailUrl = thumbnailUrl,
            originalUrl = originalUrl,
            subFolder = subFolder,
            status = DownloadStatus.PENDING.value,
            progress = 0f,
            createTime = maxOf(currentTimeMillis(), existing.createTime + 1)
        ) ?: DownloadEntity(
            illustId = illustId,
            index = index,
            title = title,
            userId = userId,
            userName = userName,
            thumbnailUrl = thumbnailUrl,
            originalUrl = originalUrl,
            subFolder = subFolder,
            status = DownloadStatus.PENDING.value,
            progress = 0f,
            filePath = "",
            fileUri = "",
            createTime = currentTimeMillis()
        )
        downloadDao.insert(entity)

        recordCrashOperation("DownloadQueued")
        downloadStrategy.enqueue(illustId, index, originalUrl, subFolder)
        return SingleDownloadEnqueueOutcome.ENQUEUED to null
    }

    private fun resolveExpectedPictureType(originalUrl: String): PictureType? {
        if (originalUrl.endsWith(".zip", ignoreCase = true)) {
            return PictureType.GIF
        }
        val mimeType = MimeTypeMap.getMimeTypeFromUrl(originalUrl)
        return PictureType.fromMimeType(mimeType)
    }

    suspend fun deleteDownload(entity: DownloadEntity) = downloadChanges.withLock {
        downloadDao.delete(entity)
        downloadStrategy.cancel(entity.illustId, entity.index)
    }

    /** 仅移除指定作品的全部下载记录并停止进行中任务，不删除已保存到本地的文件。 */
    suspend fun deleteDownloadsByIllust(illustId: Long) = downloadChanges.withLock {
        val entities = downloadDao.getDownloadsByIllustId(illustId)
        if (entities.isEmpty()) return@withLock
        // 先删库再取消，避免 iOS 取消先删页触发补位调度时拉起同作品的待删页。
        downloadDao.deleteByIllustId(illustId)
        entities.forEach { entity ->
            downloadStrategy.cancel(entity.illustId, entity.index)
        }
    }

    suspend fun deleteAllDownloads() = downloadChanges.withLock {
        downloadStrategy.cancelAll()
        downloadDao.deleteAll()
    }

    suspend fun retryDownload(entity: DownloadEntity) {
        enqueueDownload(
            entity.illustId,
            entity.index,
            entity.title,
            entity.userId,
            entity.userName,
            entity.thumbnailUrl,
            entity.originalUrl,
            entity.subFolder
        )
    }

    /** 仅重试指定作品下当前处于失败态的页面，不影响已完成页。 */
    suspend fun retryFailedDownloadsByIllust(illustId: Long): Boolean {
        recordCrashOperation("DownloadRequested")
        if (!downloadStrategy.prepareDownload()) {
            recordCrashOperation("DownloadPermissionDenied")
            return false
        }
        downloadChanges.withLock {
            val failedEntities = downloadDao.getDownloadsByIllustId(illustId)
                .filter { it.status == DownloadStatus.FAILED.value }
            failedEntities.forEach { entity ->
                enqueueSinglePageLocked(
                    illustId = entity.illustId,
                    index = entity.index,
                    title = entity.title,
                    userId = entity.userId,
                    userName = entity.userName,
                    thumbnailUrl = entity.thumbnailUrl,
                    originalUrl = entity.originalUrl,
                    subFolder = entity.subFolder,
                )
            }
        }
        return true
    }

    /** 批量下载前置单次权限校验，被拒时不写库且由调用方保留当前选择态。 */
    suspend fun prepareBatchDownload(): Boolean {
        recordCrashOperation("DownloadRequested")
        val granted = downloadStrategy.prepareDownload()
        if (!granted) {
            recordCrashOperation("DownloadPermissionDenied")
        }
        return granted
    }

    /** 批量入队（包含前置单次权限校验），供直接调用及测试使用。 */
    suspend fun enqueueIllusts(
        illusts: List<Illust>,
        skipUgoira: Boolean = false,
        subFolderByUser: () -> Boolean = { requireUserPreferenceValue.downloadSubFolderByUser },
        fetchUgoiraUrl: suspend (Long) -> String? = { illustId ->
            PixivRepository.getUgoiraMetadata(illustId).ugoiraMetadata.zipUrls.medium
        },
        ugoiraDelayMs: Long = 150L,
    ): BatchDownloadEnqueueResult {
        if (illusts.isEmpty()) return BatchDownloadEnqueueResult()
        if (!prepareBatchDownload()) {
            return BatchDownloadEnqueueResult(permissionDenied = true)
        }
        return enqueueIllustsPrepared(
            illusts = illusts,
            skipUgoira = skipUgoira,
            subFolderByUser = subFolderByUser,
            fetchUgoiraUrl = fetchUgoiraUrl,
            ugoiraDelayMs = ugoiraDelayMs,
        )
    }

    /**
     * 在已完成前置权限校验的前提下批量展开并入队作品。
     * 动图元数据拉取与节流位于 [downloadChanges] 锁外，避免阻塞单页下载与删除操作。
     */
    suspend fun enqueueIllustsPrepared(
        illusts: List<Illust>,
        skipUgoira: Boolean = false,
        subFolderByUser: () -> Boolean = { requireUserPreferenceValue.downloadSubFolderByUser },
        fetchUgoiraUrl: suspend (Long) -> String? = { illustId ->
            PixivRepository.getUgoiraMetadata(illustId).ugoiraMetadata.zipUrls.medium
        },
        ugoiraDelayMs: Long = 150L,
    ): BatchDownloadEnqueueResult = batchEnqueueMutex.withLock {
        if (illusts.isEmpty()) return@withLock BatchDownloadEnqueueResult()
        val useSubFolderByUser = subFolderByUser()
        val uniqueIllusts = illusts.distinctBy { it.id }
        var enqueuedCount = 0
        var skippedCount = 0
        var failedCount = 0
        var fetchedUgoiraCount = 0

        for (illust in uniqueIllusts) {
            currentCoroutineContext().ensureActive()
            val subFolder = if (useSubFolderByUser) illust.user.id.toString() else null
            if (illust.type == Type.Ugoira) {
                if (skipUgoira) continue
                if (fetchedUgoiraCount > 0 && ugoiraDelayMs > 0L) {
                    delay(ugoiraDelayMs)
                }
                fetchedUgoiraCount++
                val zipUrl = try {
                    fetchUgoiraUrl(illust.id)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    Logger.e(throwable = e, tag = "Download") {
                        "Unable to fetch ugoira metadata for ${illust.id}"
                    }
                    failedCount++
                    continue
                }
                if (zipUrl.isNullOrBlank()) {
                    failedCount++
                    continue
                }
                val [outcome, _] = downloadChanges.withLock {
                    enqueueSinglePageLocked(
                        illustId = illust.id,
                        index = 0,
                        title = illust.title,
                        userId = illust.user.id,
                        userName = illust.user.name,
                        thumbnailUrl = illust.imageUrls.squareMedium,
                        originalUrl = zipUrl,
                        subFolder = subFolder,
                    )
                }
                when (outcome) {
                    SingleDownloadEnqueueOutcome.ENQUEUED -> enqueuedCount++
                    SingleDownloadEnqueueOutcome.SKIPPED_ALREADY_DOWNLOADED -> skippedCount++
                    SingleDownloadEnqueueOutcome.FAILED -> failedCount++
                }
            } else {
                val pages = illust.extractOriginalDownloadPages()
                for (page in pages) {
                    currentCoroutineContext().ensureActive()
                    if (page.originalUrl.isBlank()) {
                        failedCount++
                        continue
                    }
                    val [outcome, _] = downloadChanges.withLock {
                        enqueueSinglePageLocked(
                            illustId = illust.id,
                            index = page.index,
                            title = illust.title,
                            userId = illust.user.id,
                            userName = illust.user.name,
                            thumbnailUrl = page.thumbnailUrl,
                            originalUrl = page.originalUrl,
                            subFolder = subFolder,
                        )
                    }
                    when (outcome) {
                        SingleDownloadEnqueueOutcome.ENQUEUED -> enqueuedCount++
                        SingleDownloadEnqueueOutcome.SKIPPED_ALREADY_DOWNLOADED -> skippedCount++
                        SingleDownloadEnqueueOutcome.FAILED -> failedCount++
                    }
                }
            }
        }

        BatchDownloadEnqueueResult(
            permissionDenied = false,
            enqueuedCount = enqueuedCount,
            skippedAlreadyDownloadedCount = skippedCount,
            failedCount = failedCount,
        )
    }

    internal enum class SingleDownloadEnqueueOutcome {
        ENQUEUED,
        SKIPPED_ALREADY_DOWNLOADED,
        FAILED,
    }

    fun interface DownloadManagerListener {
        suspend fun onDownloadCompleted(entity: DownloadEntity?)
    }
}
