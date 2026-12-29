package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.data.ugoira.Frame
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class UgoiraTranscodeSupportTest {

    @Test
    fun overlappingAttemptsForSameUgoiraUseIsolatedWorkspacesWithoutTruncatingOrDeletingEachOther() = runBlocking {
        withTimeout(10_000L) {
            val cacheDir = Files.createTempDirectory("pipixiv-ugoira-isolation").toFile()
            try {
                val frames = List(4) { i -> Frame(delay = 40L, file = "00000$i.png") }
                val zipBytes = createTestUgoiraZip(frameCount = frames.size)
                val firstOpenedZip = CompletableDeferred<File>()
                val secondTruncatedAndFinished = CountDownLatch(1)

                val firstAttempt = async {
                    withUgoiraTempWorkspace(baseDir = cacheDir, illustId = 12345L, index = 0) { workspace ->
                        workspace.zipFile.writeBytes(zipBytes)
                        var encodedFrames = 0
                        transcodeUgoiraZipToGif(
                            zipFile = workspace.zipFile,
                            gifFile = workspace.gifFile,
                            frames = frames,
                        ) { input, delay ->
                            val image = ImageIO.read(input)
                            assertTrue(image != null, "第 $encodedFrames 帧解码不应受并发重试影响")
                            val argb = IntArray(image.width * image.height)
                            image.getRGB(0, 0, image.width, image.height, argb, 0, image.width)
                            writeFrame(argb, image.width, image.height, delay)
                            encodedFrames++
                            if (encodedFrames == 1) {
                                // 在 ZipFile 仍打开期间让同作品的新尝试覆写并退出，验证目录隔离与互不删除。
                                firstOpenedZip.complete(workspace.zipFile)
                                assertTrue(secondTruncatedAndFinished.await(5, TimeUnit.SECONDS))
                            }
                        }
                        assertEquals(frames.size, encodedFrames)
                        val header = workspace.gifFile.readBytes().take(6).toByteArray().decodeToString()
                        assertTrue(header == "GIF89a" || header == "GIF87a", "期望有效 GIF 头，实际=$header")
                        workspace.rootDir
                    }
                }

                val firstZipFile = firstOpenedZip.await()
                val secondRootDir = withUgoiraTempWorkspace(baseDir = cacheDir, illustId = 12345L, index = 0) { workspace ->
                    assertNotEquals(firstZipFile.parentFile, workspace.rootDir)
                    assertNotEquals(firstZipFile, workspace.zipFile)
                    // 模拟新尝试通过 FileOutputStream(O_TRUNC) 写入压缩包，不得影响旧尝试已打开的 ZipFile。
                    FileOutputStream(workspace.zipFile).use { output ->
                        output.write(zipBytes)
                    }
                    transcodeUgoiraZipToGif(
                        zipFile = workspace.zipFile,
                        gifFile = workspace.gifFile,
                        frames = frames,
                    ) { input, delay ->
                        val image = ImageIO.read(input)!!
                        val argb = IntArray(image.width * image.height)
                        image.getRGB(0, 0, image.width, image.height, argb, 0, image.width)
                        writeFrame(argb, image.width, image.height, delay)
                    }
                    workspace.rootDir
                }
                secondTruncatedAndFinished.countDown()

                val firstRootDir = firstAttempt.await()
                assertNotEquals(firstRootDir, secondRootDir)
                assertTrue(cacheDir.listFiles().orEmpty().isEmpty(), "两次尝试结束后应清理全部临时目录")
            } finally {
                cacheDir.deleteRecursively()
            }
        }
    }

    @Test
    fun cancellationDuringTranscodingAndEarlyFailureAlwaysCleanWorkspace() = runBlocking {
        withTimeout(10_000L) {
            val cacheDir = Files.createTempDirectory("pipixiv-ugoira-cleanup").toFile()
            try {
                // 场景 1：下载或元数据阶段抛错时，已经创建的临时压缩包必须随工作目录一并清理。
                assertFailsWith<IOException> {
                    withUgoiraTempWorkspace(baseDir = cacheDir, illustId = 54321L, index = 0) { workspace ->
                        workspace.zipFile.writeBytes(byteArrayOf(1, 2, 3))
                        throw IOException("模拟元数据请求失败")
                    }
                }
                assertTrue(cacheDir.listFiles().orEmpty().isEmpty(), "前置阶段异常后不应残留临时压缩包")

                // 场景 2：转码帧循环中被取消时，应立即在下一帧检查点退出并删除工作目录。
                val frames = List(4) { i -> Frame(delay = 50L, file = "00000$i.png") }
                val zipBytes = createTestUgoiraZip(frameCount = frames.size)
                val firstFrameEntered = CompletableDeferred<Unit>()
                val resumeAfterCancel = CountDownLatch(1)
                val decodedCount = AtomicInteger(0)

                val job = launch {
                    withUgoiraTempWorkspace(baseDir = cacheDir, illustId = 54321L, index = 0) { workspace ->
                        workspace.zipFile.writeBytes(zipBytes)
                        transcodeUgoiraZipToGif(
                            zipFile = workspace.zipFile,
                            gifFile = workspace.gifFile,
                            frames = frames,
                        ) { input, delay ->
                            val image = ImageIO.read(input)!!
                            val argb = IntArray(image.width * image.height)
                            image.getRGB(0, 0, image.width, image.height, argb, 0, image.width)
                            writeFrame(argb, image.width, image.height, delay)
                            if (decodedCount.incrementAndGet() == 1) {
                                firstFrameEntered.complete(Unit)
                                assertTrue(resumeAfterCancel.await(5, TimeUnit.SECONDS))
                            }
                        }
                    }
                }

                firstFrameEntered.await()
                job.cancel(CancellationException("模拟 WorkManager 暂停重调"))
                resumeAfterCancel.countDown()
                job.join()

                assertEquals(1, decodedCount.get(), "取消后应在下一帧 ensureActive 检查点退出，不再解码后续帧")
                assertTrue(cacheDir.listFiles().orEmpty().isEmpty(), "转码取消后应回收全部临时文件")
            } finally {
                cacheDir.deleteRecursively()
            }
        }
    }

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
}
