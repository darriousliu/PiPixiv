package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.data.Constants
import com.mrl.pixiv.common.data.setting.UserPreference.BypassSetting
import com.mrl.pixiv.common.data.ugoira.Frame
import com.mrl.pixiv.common.data.ugoira.UgoiraMetadata
import com.mrl.pixiv.common.data.ugoira.ZipUrls
import com.mrl.pixiv.common.datasource.local.dao.DownloadDao
import com.mrl.pixiv.common.datasource.local.entity.DownloadEntity
import com.mrl.pixiv.common.datasource.local.entity.DownloadStatus
import com.mrl.pixiv.common.network.NetworkSettings
import com.mrl.pixiv.common.network.RoutedHttpClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class JvmDownloadStrategyTest {

    @Test
    fun reenqueueReplacesInFlightAttemptWaitsForExitAndPreventsStaleFailurePollution() = runBlocking {
        withTimeout(10_000L) {
            val downloadDir = Files.createTempDirectory("pipixiv-jvm-download-reenqueue").toFile()
            val dao = InMemoryDownloadDao()
            val firstStarted = CompletableDeferred<Unit>()
            val firstExited = AtomicBoolean(false)
            val secondSawFirstExited = AtomicBoolean(false)
            val requestCount = AtomicInteger(0)
            val secondPayload = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
            val httpClient = createMockRoutedClient { _ ->
                val attempt = requestCount.incrementAndGet()
                if (attempt == 1) {
                    firstStarted.complete(Unit)
                    try {
                        // 挂起等待被新尝试取消，并在取消路径抛出非 CancellationException 的 IOException，
                        // 验证旧任务既不会写 FAILED 污染新尝试，也会在退出后才让新尝试继续执行。
                        CompletableDeferred<Unit>().await()
                        error("不可达")
                    } catch (_: CancellationException) {
                        firstExited.set(true)
                        throw IOException("旧连接在取消时被中断")
                    }
                } else {
                    secondSawFirstExited.set(firstExited.get())
                    respond(
                        content = secondPayload,
                        status = HttpStatusCode.OK,
                        headers = headersOf(
                            HttpHeaders.ContentType to listOf(ContentType.Image.PNG.toString()),
                            HttpHeaders.ContentLength to listOf(secondPayload.size.toString()),
                        ),
                    )
                }
            }
            val strategy = createStrategy(dao = dao, httpClient = httpClient, downloadDir = downloadDir)
            val manager = DownloadManager(dao, strategy)
            try {
                assertTrue(
                    manager.enqueueDownload(
                        illustId = 1001L,
                        index = 0,
                        title = "Test",
                        userId = 7L,
                        userName = "Author",
                        thumbnailUrl = "https://example.com/thumb.png",
                        originalUrl = "https://example.com/1001_p0.png",
                    )
                )
                firstStarted.await()

                val completedEntity = CompletableDeferred<DownloadEntity?>()
                assertTrue(
                    manager.enqueueDownload(
                        illustId = 1001L,
                        index = 0,
                        title = "Test",
                        userId = 7L,
                        userName = "Author",
                        thumbnailUrl = "https://example.com/thumb.png",
                        originalUrl = "https://example.com/1001_p0.png",
                    ) { entity ->
                        completedEntity.complete(entity)
                    }
                )

                val result = completedEntity.await()
                assertNotNull(result)
                assertEquals(DownloadStatus.SUCCESS.value, result.status)
                assertEquals(1f, result.progress)
                assertTrue(secondSawFirstExited.get(), "新尝试应在旧任务退出后再执行下载")
                val savedFile = File(result.filePath)
                assertTrue(savedFile.exists())
                assertContentEquals(secondPayload, savedFile.readBytes())
                assertEquals(DownloadStatus.SUCCESS.value, dao.getDownload(1001L, 0)?.status)
            } finally {
                strategy.cancelAll()
                downloadDir.deleteRecursively()
            }
        }
    }

    @Test
    fun cancelDuringUgoiraEncodingLeavesNoPartialGifReleasesPermitAndAllowsImmediateRedownload() = runBlocking {
        withTimeout(15_000L) {
            val downloadDir = Files.createTempDirectory("pipixiv-jvm-download-ugoira-cancel").toFile()
            val dao = InMemoryDownloadDao()
            val zipBytes = createTestUgoiraZip(frameCount = 4)
            val httpClient = createMockRoutedClient {
                respond(
                    content = zipBytes,
                    status = HttpStatusCode.OK,
                    headers = headersOf(
                        HttpHeaders.ContentType to listOf("application/zip"),
                        HttpHeaders.ContentLength to listOf(zipBytes.size.toString()),
                    ),
                )
            }
            val metadataCalls = AtomicInteger(0)
            val firstFrameEncoded = CompletableDeferred<Unit>()
            val allowFirstToContinue = CountDownLatch(1)
            val firstFramesVisited = AtomicInteger(0)
            val baseFrames = List(4) { i -> Frame(delay = 50L, file = "00000$i.png") }

            val strategy = createStrategy(
                dao = dao,
                httpClient = httpClient,
                downloadDir = downloadDir,
                ugoiraMetadataProvider = {
                    val call = metadataCalls.incrementAndGet()
                    val frames = if (call == 1) {
                        // 在第 0 帧写入临时文件后暂停，模拟删除正在同步编码的动图任务并立即重下。
                        object : AbstractList<Frame>() {
                            override val size: Int = baseFrames.size
                            override fun get(index: Int): Frame {
                                firstFramesVisited.incrementAndGet()
                                if (index == 1) {
                                    firstFrameEncoded.complete(Unit)
                                    assertTrue(allowFirstToContinue.await(5, TimeUnit.SECONDS))
                                }
                                return baseFrames[index]
                            }
                        }
                    } else {
                        baseFrames
                    }
                    UgoiraMetadata(frames = frames, zipUrls = ZipUrls("https://example.com/2002.zip"))
                },
            )
            val manager = DownloadManager(dao, strategy)
            try {
                assertTrue(
                    manager.enqueueDownload(
                        illustId = 2002L,
                        index = 0,
                        title = "Ugoira",
                        userId = 8L,
                        userName = "Author",
                        thumbnailUrl = "https://example.com/thumb.jpg",
                        originalUrl = "https://example.com/2002.zip",
                    )
                )
                firstFrameEncoded.await()

                val firstEntity = assertNotNull(dao.getDownload(2002L, 0))
                manager.deleteDownload(firstEntity)
                assertTrue(
                    downloadDir.listFiles().orEmpty().isEmpty(),
                    "取消正在编码的动图时不应在最终目录残留半成品 .gif",
                )

                val retryCompleted = CompletableDeferred<DownloadEntity?>()
                assertTrue(
                    manager.enqueueDownload(
                        illustId = 2002L,
                        index = 0,
                        title = "Ugoira",
                        userId = 8L,
                        userName = "Author",
                        thumbnailUrl = "https://example.com/thumb.jpg",
                        originalUrl = "https://example.com/2002.zip",
                    ) { entity ->
                        retryCompleted.complete(entity)
                    }
                )
                allowFirstToContinue.countDown()

                val result = retryCompleted.await()
                assertNotNull(result)
                assertEquals(DownloadStatus.SUCCESS.value, result.status)
                assertEquals(1f, result.progress)
                assertTrue(
                    firstFramesVisited.get() <= 2,
                    "取消后应在帧循环中尽早退出编码，实际访问帧数=${firstFramesVisited.get()}",
                )
                val gifFile = File(result.filePath)
                assertTrue(gifFile.exists())
                val header = gifFile.readBytes().take(6).toByteArray().decodeToString()
                assertTrue(header == "GIF89a" || header == "GIF87a", "生成的动图应为完整 GIF，实际头部=$header")
                assertEquals(listOf(gifFile.name), downloadDir.listFiles().orEmpty().map { it.name })
            } finally {
                allowFirstToContinue.countDown()
                strategy.cancelAll()
                downloadDir.deleteRecursively()
            }
        }
    }

    @Test
    fun failedUgoiraEncodingMarksFailedWithoutLeavingPartialGif() = runBlocking {
        withTimeout(10_000L) {
            val downloadDir = Files.createTempDirectory("pipixiv-jvm-download-ugoira-fail").toFile()
            val dao = InMemoryDownloadDao()
            val zipBytes = createTestUgoiraZip(frameCount = 2)
            val httpClient = createMockRoutedClient {
                respond(
                    content = zipBytes,
                    status = HttpStatusCode.OK,
                    headers = headersOf(
                        HttpHeaders.ContentType to listOf("application/zip"),
                        HttpHeaders.ContentLength to listOf(zipBytes.size.toString()),
                    ),
                )
            }
            val strategy = createStrategy(
                dao = dao,
                httpClient = httpClient,
                downloadDir = downloadDir,
                ugoiraMetadataProvider = {
                    val frames = object : AbstractList<Frame>() {
                        override val size: Int = 2
                        override fun get(index: Int): Frame {
                            if (index == 1) throw IOException("模拟编码中途失败")
                            return Frame(delay = 50L, file = "000000.png")
                        }
                    }
                    UgoiraMetadata(frames = frames, zipUrls = ZipUrls("https://example.com/3003.zip"))
                },
            )
            val manager = DownloadManager(dao, strategy)
            try {
                assertTrue(
                    manager.enqueueDownload(
                        illustId = 3003L,
                        index = 0,
                        title = "BrokenUgoira",
                        userId = 9L,
                        userName = "Author",
                        thumbnailUrl = "https://example.com/thumb.jpg",
                        originalUrl = "https://example.com/3003.zip",
                    )
                )

                val failedEntity = dao.getAllDownloads()
                    .map { list -> list.find { it.illustId == 3003L && it.index == 0 } }
                    .first { it?.status == DownloadStatus.FAILED.value }
                assertNotNull(failedEntity)
                assertFalse(
                    downloadDir.listFiles().orEmpty().any { it.extension == "gif" },
                    "编码失败后最终目录不应残留损坏的 .gif 文件",
                )
            } finally {
                strategy.cancelAll()
                downloadDir.deleteRecursively()
            }
        }
    }

    private fun createStrategy(
        dao: DownloadDao,
        httpClient: RoutedHttpClient<HttpClient>,
        downloadDir: File,
        ugoiraMetadataProvider: suspend (Long) -> UgoiraMetadata = { error("不应调用动图元数据接口") },
    ): JvmDownloadStrategy = JvmDownloadStrategy(
        downloadDao = dao,
        httpClient = httpClient,
        downloadFolder = downloadDir.absolutePath,
        networkSettingsProvider = { NetworkSettings(BypassSetting.System, Constants.IMAGE_HOST) },
        fileNameProvider = { entity -> "${entity.illustId}_p${entity.index}" },
        ugoiraMetadataProvider = ugoiraMetadataProvider,
        concurrencyLimiter = DownloadConcurrencyLimiter(
            maxConcurrentDownloads = 1,
            maxConcurrentUgoiraTransforms = 1,
        ),
    )

    private fun createMockRoutedClient(
        handler: suspend io.ktor.client.engine.mock.MockRequestHandleScope.(
            io.ktor.client.request.HttpRequestData
        ) -> io.ktor.client.request.HttpResponseData,
    ): RoutedHttpClient<HttpClient> = RoutedHttpClient(
        readSetting = { BypassSetting.System },
        create = { HttpClient(MockEngine(handler)) },
        close = HttpClient::close,
    )

    private fun createTestUgoiraZip(frameCount: Int): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            repeat(frameCount) { index ->
                val image = BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB)
                val graphics = image.createGraphics()
                graphics.color = if (index % 2 == 0) Color.RED else Color.BLUE
                graphics.fillRect(0, 0, 8, 8)
                graphics.dispose()
                val pngBytes = ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
                zip.putNextEntry(ZipEntry("00000$index.png"))
                zip.write(pngBytes)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    private class InMemoryDownloadDao : DownloadDao {
        private val lock = Any()
        private val rows = LinkedHashMap<Pair<Long, Int>, DownloadEntity>()
        private val flow = MutableStateFlow<List<DownloadEntity>>(emptyList())

        private fun publishLocked() {
            flow.value = rows.values.sortedByDescending { it.createTime }
        }

        override suspend fun insert(entity: DownloadEntity) {
            synchronized(lock) {
                rows[entity.illustId to entity.index] = entity
                publishLocked()
            }
        }

        override suspend fun insertAll(entities: List<DownloadEntity>) {
            synchronized(lock) {
                entities.forEach { rows[it.illustId to it.index] = it }
                publishLocked()
            }
        }

        override suspend fun update(entity: DownloadEntity) {
            synchronized(lock) {
                val key = entity.illustId to entity.index
                if (key in rows) {
                    rows[key] = entity
                    publishLocked()
                }
            }
        }

        override suspend fun updateProgress(illustId: Long, index: Int, progress: Float) {
            synchronized(lock) {
                val key = illustId to index
                val current = rows[key] ?: return
                rows[key] = current.copy(progress = progress)
                publishLocked()
            }
        }

        override suspend fun updateActiveAttempt(
            illustId: Long,
            index: Int,
            createTime: Long,
            status: Int,
            progress: Float?,
            filePath: String?,
            fileUri: String?,
        ): Int = synchronized(lock) {
            val key = illustId to index
            val current = rows[key] ?: return 0
            val isActive =
                current.status == DownloadStatus.PENDING.value || current.status == DownloadStatus.RUNNING.value
            if (current.createTime != createTime || !isActive) {
                return 0
            }
            rows[key] = current.copy(
                status = status,
                progress = progress ?: current.progress,
                filePath = filePath ?: current.filePath,
                fileUri = fileUri ?: current.fileUri,
            )
            publishLocked()
            1
        }

        override suspend fun delete(entity: DownloadEntity) {
            synchronized(lock) {
                if (rows.remove(entity.illustId to entity.index) != null) {
                    publishLocked()
                }
            }
        }

        override suspend fun deleteAll() {
            synchronized(lock) {
                rows.clear()
                publishLocked()
            }
        }

        override fun getAllDownloads(): Flow<List<DownloadEntity>> = flow

        override fun getDownloadsByStatus(status: Int): Flow<List<DownloadEntity>> =
            flow.map { list -> list.filter { it.status == status } }

        override suspend fun getDownload(illustId: Long, index: Int): DownloadEntity? =
            synchronized(lock) { rows[illustId to index] }
    }
}
