package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.ImageUrls
import com.mrl.pixiv.common.data.MetaPage
import com.mrl.pixiv.common.data.MetaSinglePage
import com.mrl.pixiv.common.data.Type
import com.mrl.pixiv.common.data.User
import com.mrl.pixiv.common.datasource.local.dao.DownloadDao
import com.mrl.pixiv.common.datasource.local.entity.DownloadEntity
import com.mrl.pixiv.common.datasource.local.entity.DownloadStatus
import com.mrl.pixiv.common.util.PictureType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DownloadBatchAndGroupTest {
    @Test
    fun deleteDownloadsByIllustDeletesDbRowsBeforeCancelingTasks() = runTest {
        val dao = FakeDownloadDao()
        val events = mutableListOf<String>()
        val strategy = RecordingDownloadStrategy(
            onCancel = { illustId, index ->
                // 取消平台任务时数据库行应已清除，防止补位调度拉起同组待删页。
                assertEquals(null, dao.peek(illustId, index))
                events += "cancel:$illustId:$index"
            },
        )
        dao.insertAll(
            listOf(
                downloadEntity(illustId = 100L, index = 0, status = DownloadStatus.RUNNING),
                downloadEntity(illustId = 100L, index = 1, status = DownloadStatus.PENDING),
                downloadEntity(illustId = 200L, index = 0, status = DownloadStatus.PENDING),
            ),
        )

        val manager = DownloadManager(dao, strategy)
        manager.deleteDownloadsByIllust(100L)

        assertTrue(dao.getDownloadsByIllustId(100L).isEmpty())
        assertEquals(1, dao.getDownloadsByIllustId(200L).size)
        assertEquals(listOf("cancel:100:0", "cancel:100:1"), events)
    }

    @Test
    fun retryFailedDownloadsByIllustChecksPermissionOnceAndRetriesOnlyFailedPages() = runTest {
        val dao = FakeDownloadDao()
        val strategy = RecordingDownloadStrategy(prepareResult = true)
        dao.insertAll(
            listOf(
                downloadEntity(illustId = 300L, index = 0, status = DownloadStatus.SUCCESS),
                downloadEntity(illustId = 300L, index = 1, status = DownloadStatus.FAILED),
                downloadEntity(illustId = 300L, index = 2, status = DownloadStatus.FAILED),
            ),
        )
        val manager = DownloadManager(dao, strategy)

        val granted = manager.retryFailedDownloadsByIllust(300L)

        assertTrue(granted)
        assertEquals(1, strategy.prepareCalls)
        assertEquals(listOf(300L to 1, 300L to 2), strategy.enqueuedKeys)
        assertEquals(DownloadStatus.SUCCESS.value, dao.getDownload(300L, 0)?.status)
        assertEquals(DownloadStatus.PENDING.value, dao.getDownload(300L, 1)?.status)
        assertEquals(DownloadStatus.PENDING.value, dao.getDownload(300L, 2)?.status)
    }

    @Test
    fun retryFailedDownloadsByIllustDoesNothingWhenPermissionDenied() = runTest {
        val dao = FakeDownloadDao()
        val strategy = RecordingDownloadStrategy(prepareResult = false)
        dao.insert(downloadEntity(illustId = 301L, index = 0, status = DownloadStatus.FAILED))
        val manager = DownloadManager(dao, strategy)

        val granted = manager.retryFailedDownloadsByIllust(301L)

        assertFalse(granted)
        assertEquals(1, strategy.prepareCalls)
        assertTrue(strategy.enqueuedKeys.isEmpty())
        assertEquals(DownloadStatus.FAILED.value, dao.getDownload(301L, 0)?.status)
    }

    @Test
    fun enqueueIllustsHandlesMixedBatchBlankOriginalUrlAndUgoiraFailures() = runTest {
        val dao = FakeDownloadDao()
        val strategy = RecordingDownloadStrategy(prepareResult = true)
        val manager = DownloadManager(dao, strategy)

        val single = sampleIllust(id = 1L, userId = 10L, pageCount = 1, originalUrl = "https://img/1_p0.png")
        val multiWithBlank = sampleIllust(
            id = 2L,
            userId = 20L,
            pageCount = 3,
            metaPageUrls = listOf("https://img/2_p0.png", "", "https://img/2_p2.png"),
        )
        val ugoiraOk = sampleIllust(id = 3L, userId = 30L, type = Type.Ugoira)
        val ugoiraFail = sampleIllust(id = 4L, userId = 40L, type = Type.Ugoira)

        val result = manager.enqueueIllusts(
            illusts = listOf(single, multiWithBlank, single, ugoiraOk, ugoiraFail),
            skipUgoira = false,
            subFolderByUser = { true },
            fetchUgoiraUrl = { illustId ->
                if (illustId == 3L) "https://img/3_ugoira.zip" else error("429")
            },
            ugoiraDelayMs = 0L,
        )

        assertFalse(result.permissionDenied)
        // single(1) + multi(p0, p2) + ugoiraOk(1) = 4；multi(p1 blank) + ugoiraFail = 2。
        assertEquals(4, result.enqueuedCount)
        assertEquals(0, result.skippedAlreadyDownloadedCount)
        assertEquals(2, result.failedCount)
        assertEquals(1, strategy.prepareCalls)
        assertEquals(
            listOf(1L to 0, 2L to 0, 2L to 2, 3L to 0),
            strategy.enqueuedKeys,
        )
        assertEquals("20", dao.getDownload(2L, 2)?.subFolder)
        assertEquals(null, dao.getDownload(2L, 1))
    }

    @Test
    fun enqueueIllustsSkipUgoiraAndPermissionDeniedBehavior() = runTest {
        val dao = FakeDownloadDao()
        val strategy = RecordingDownloadStrategy(prepareResult = true)
        val manager = DownloadManager(dao, strategy)
        var ugoiraFetched = false

        val skippedResult = manager.enqueueIllusts(
            illusts = listOf(
                sampleIllust(id = 10L, userId = 1L, pageCount = 1, originalUrl = "https://img/10_p0.png"),
                sampleIllust(id = 11L, userId = 1L, type = Type.Ugoira),
            ),
            skipUgoira = true,
            subFolderByUser = { false },
            fetchUgoiraUrl = {
                ugoiraFetched = true
                "https://img/11.zip"
            },
            ugoiraDelayMs = 0L,
        )
        assertFalse(ugoiraFetched)
        assertEquals(1, skippedResult.enqueuedCount)
        assertEquals(0, skippedResult.failedCount)

        val deniedDao = FakeDownloadDao()
        val deniedStrategy = RecordingDownloadStrategy(prepareResult = false)
        val deniedManager = DownloadManager(deniedDao, deniedStrategy)
        val deniedResult = deniedManager.enqueueIllusts(
            illusts = listOf(sampleIllust(id = 12L, userId = 1L, originalUrl = "https://img/12.png")),
            subFolderByUser = { false },
            ugoiraDelayMs = 0L,
        )
        assertTrue(deniedResult.permissionDenied)
        assertEquals(0, deniedResult.enqueuedCount)
        assertTrue(deniedDao.getDownloadsByIllustId(12L).isEmpty())
    }

    private fun downloadEntity(
        illustId: Long,
        index: Int,
        status: DownloadStatus,
    ) = DownloadEntity(
        illustId = illustId,
        index = index,
        title = "Work $illustId",
        userId = 1L,
        userName = "Author",
        thumbnailUrl = "https://img/${illustId}_thumb.png",
        originalUrl = "https://img/${illustId}_p$index.png",
        status = status.value,
        progress = if (status == DownloadStatus.SUCCESS) 1f else 0f,
        filePath = "",
        fileUri = "",
        createTime = 1_000L + index,
    )

    private fun sampleIllust(
        id: Long,
        userId: Long,
        type: Type = Type.Illust,
        pageCount: Int = 1,
        originalUrl: String = "https://img/${id}_p0.png",
        metaPageUrls: List<String>? = null,
    ) = Illust(
        id = id,
        title = "Illust $id",
        type = type,
        imageUrls = ImageUrls(squareMedium = "https://img/${id}_sq.png"),
        user = User(id = userId, name = "Author $userId"),
        width = 800,
        height = 1000,
        pageCount = pageCount,
        metaSinglePage = MetaSinglePage(originalImageURL = originalUrl),
        metaPages = metaPageUrls?.map { url ->
            MetaPage(
                imageUrls = ImageUrls(
                    original = url,
                    squareMedium = "https://img/${id}_page_sq.png",
                ),
            )
        },
        totalView = 10,
        totalBookmarks = 5,
        isBookmarked = false,
    )

    private class RecordingDownloadStrategy(
        private val prepareResult: Boolean = true,
        private val onCancel: (Long, Int) -> Unit = { _, _ -> },
    ) : DownloadStrategy {
        override val downloadFolder: String = ""
        var prepareCalls: Int = 0
        val enqueuedKeys = mutableListOf<Pair<Long, Int>>()

        override suspend fun prepareDownload(): Boolean {
            prepareCalls++
            return prepareResult
        }

        override suspend fun enqueue(illustId: Long, index: Int, url: String, subFolder: String?) {
            enqueuedKeys += illustId to index
        }

        override suspend fun cancel(illustId: Long, index: Int) {
            onCancel(illustId, index)
        }

        override suspend fun cancelAll() = Unit

        override fun getDownloadState(illustId: Long, index: Int): Flow<DownloadState> = emptyFlow()

        override suspend fun getExistingFileInfo(
            illustId: Long,
            index: Int,
            fileName: String,
            type: PictureType,
            subFolder: String?,
        ): Pair<String, String>? = null
    }

    private class FakeDownloadDao : DownloadDao {
        private val rows = LinkedHashMap<Pair<Long, Int>, DownloadEntity>()
        private val flow = MutableStateFlow<List<DownloadEntity>>(emptyList())

        fun peek(illustId: Long, index: Int): DownloadEntity? = rows[illustId to index]

        private fun publish() {
            flow.value = rows.values.sortedByDescending { it.createTime }
        }

        override suspend fun insert(entity: DownloadEntity) {
            rows[entity.illustId to entity.index] = entity
            publish()
        }

        override suspend fun insertAll(entities: List<DownloadEntity>) {
            entities.forEach { rows[it.illustId to it.index] = it }
            publish()
        }

        override suspend fun update(entity: DownloadEntity) {
            rows[entity.illustId to entity.index] = entity
            publish()
        }

        override suspend fun updateProgress(illustId: Long, index: Int, progress: Float) {
            val current = rows[illustId to index] ?: return
            rows[illustId to index] = current.copy(progress = progress)
            publish()
        }

        override suspend fun updateActiveAttempt(
            illustId: Long,
            index: Int,
            createTime: Long,
            status: Int,
            progress: Float?,
            filePath: String?,
            fileUri: String?,
        ): Int {
            val current = rows[illustId to index] ?: return 0
            val active = current.status == DownloadStatus.PENDING.value ||
                current.status == DownloadStatus.RUNNING.value
            if (current.createTime != createTime || !active) return 0
            rows[illustId to index] = current.copy(
                status = status,
                progress = progress ?: current.progress,
                filePath = filePath ?: current.filePath,
                fileUri = fileUri ?: current.fileUri,
            )
            publish()
            return 1
        }

        override suspend fun delete(entity: DownloadEntity) {
            rows.remove(entity.illustId to entity.index)
            publish()
        }

        override suspend fun deleteAll() {
            rows.clear()
            publish()
        }

        override suspend fun deleteByIllustId(illustId: Long) {
            rows.keys.filter { it.first == illustId }.forEach { rows.remove(it) }
            publish()
        }

        override fun getAllDownloads(): Flow<List<DownloadEntity>> = flow

        override fun getDownloadsByStatus(status: Int): Flow<List<DownloadEntity>> =
            flow.map { list -> list.filter { it.status == status } }

        override suspend fun getDownloadsByStatusLimited(status: Int, limit: Int): List<DownloadEntity> =
            rows.values
                .filter { it.status == status }
                .sortedWith(compareBy<DownloadEntity> { it.createTime }.thenBy { it.illustId }.thenBy { it.index })
                .take(limit)

        override suspend fun getDownloadsByIllustId(illustId: Long): List<DownloadEntity> =
            rows.values.filter { it.illustId == illustId }.sortedBy { it.index }

        override suspend fun getDownload(illustId: Long, index: Int): DownloadEntity? =
            rows[illustId to index]
    }
}
