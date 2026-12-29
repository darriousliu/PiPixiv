package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.data.ugoira.Frame
import com.shakster.gifkt.GifEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.io.asSink
import kotlinx.io.buffered
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.util.zip.ZipFile
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * 单次动图下载与转码尝试独占的临时工作目录。
 *
 * 每次执行分配独立目录，避免 WorkManager 暂停重调或同作品重入队时，
 * 新尝试以 `O_TRUNC` 覆写旧尝试仍在 `ZipFile` 内存映射中读取的压缩包而触发原生 `SIGBUS`。
 */
internal class UgoiraTempWorkspace(
    val rootDir: File,
    val zipFile: File = File(rootDir, "source.zip"),
    val gifFile: File = File(rootDir, "output.gif"),
)

/**
 * 为单次动图处理分配独立临时工作目录，并在正常结束、异常或协程取消时统一回收全部临时文件。
 */
internal suspend fun <T> withUgoiraTempWorkspace(
    baseDir: File?,
    illustId: Long,
    index: Int,
    block: suspend (UgoiraTempWorkspace) -> T,
): T {
    val rootDir = withContext(Dispatchers.IO) {
        val prefix = "ugoira_${illustId}_${index}_"
        if (baseDir != null) {
            if (!baseDir.exists()) {
                baseDir.mkdirs()
            }
            Files.createTempDirectory(baseDir.toPath(), prefix).toFile()
        } else {
            Files.createTempDirectory(prefix).toFile()
        }
    }
    return try {
        block(UgoiraTempWorkspace(rootDir))
    } finally {
        withContext(NonCancellable + Dispatchers.IO) {
            rootDir.deleteRecursively()
        }
    }
}

/**
 * 按帧元数据顺序将动图压缩包流式转码为 GIF。
 *
 * 在打开压缩包前和每一帧读取前执行 `ensureActive()` 检查点，确保协程取消时尽早停止访问
 * `ZipFile` 并释放转码并发许可；同时使用 `.use {}` 确定性关闭 `ZipFile`、输出流与编码器。
 */
internal suspend fun transcodeUgoiraZipToGif(
    zipFile: File,
    gifFile: File,
    frames: List<Frame>,
    encodeFrame: suspend GifEncoder.(input: InputStream, delay: Duration) -> Unit,
) {
    withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        ZipFile(zipFile).use { zip ->
            gifFile.outputStream().use { output ->
                GifEncoder(output.asSink().buffered()).use { encoder ->
                    frames.forEach { frame ->
                        currentCoroutineContext().ensureActive()
                        val entry = zip.getEntry(frame.file)
                        if (entry != null && !entry.isDirectory) {
                            zip.getInputStream(entry).buffered().use { input ->
                                encoder.encodeFrame(input, frame.delay.milliseconds)
                            }
                        }
                    }
                }
            }
        }
    }
}
