package com.mrl.pixiv.common.repository.manga

import com.mrl.pixiv.common.data.manga.MangaNormalizedRect
import com.mrl.pixiv.common.repository.model.MangaModelFiles
import com.mrl.pixiv.common.util.RgbaImage
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile
import kotlin.math.ceil
import kotlin.math.floor

/** 仅加载应用随包构建的运行库。模型包内不允许包含可执行代码。 */
internal expect fun loadMangaVisionLibrary()

internal val mangaOrtAvailable: Boolean by lazy {
    try {
        loadMangaVisionLibrary()
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }
}

/** 仅由识别引擎在持有会话锁时调用。原生层不持有 JVM 对象或图片缓冲区。 */
internal class MangaOrt(files: MangaModelFiles) : AutoCloseable {
    private external fun nativeOpen(detector: ByteBuffer, encoder: ByteBuffer, decoder: ByteBuffer): Long
    private external fun nativeClose(id: Long)
    private external fun nativeDetect(id: Long, pixels: ByteBuffer, width: Int, height: Int): FloatArray
    private external fun nativeRecognize(
        id: Long,
        pixels: ByteBuffer,
        width: Int,
        height: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ): IntArray

    private val vocab: List<String>
    private var handle: Long

    init {
        check(mangaOrtAvailable)
        val detector = ZipFile(files.detector).use { it.readBuffer("detect.ort", 32 shl 20) }
        ZipFile(files.ocr).use { zip ->
            vocab = if (zip.getEntry("vocab.txt") != null) {
                val words = zip.readBuffer("vocab.txt", 128 shl 10)
                Charsets.UTF_8.decode(words).toString().trimEnd().lines()
            } else {
                val words = File(File(files.ocr).parentFile, "vocab.txt")
                require(words.length() in 1..131072L)
                words.readLines(Charsets.UTF_8)
            }
            require(vocab.size == 6144 && vocab[2] == "[CLS]" && vocab[3] == "[SEP]")
            val encoder = zip.readBuffer("ocr-enc.ort", 128 shl 20)
            val decoder = zip.readBuffer("ocr-dec.ort", 48 shl 20)
            handle = nativeOpen(detector, encoder, decoder)
            check(handle != 0L)
        }
    }

    private fun ZipFile.readBuffer(name: String, limit: Int): ByteBuffer {
        val entry = requireNotNull(getEntry(name))
        require(entry.size in 1L..limit.toLong())
        val buffer = ByteBuffer.allocateDirect(entry.size.toInt())
        getInputStream(entry).use { input ->
            val chunk = ByteArray(64 * 1024)
            while (buffer.hasRemaining()) {
                val count = input.read(chunk, 0, minOf(chunk.size, buffer.remaining()))
                check(count > 0)
                buffer.put(chunk, 0, count)
            }
            check(input.read() == -1)
        }
        buffer.flip()
        return buffer
    }

    suspend fun recognize(image: RgbaImage, detectOnly: Boolean): List<LocalDetectedTextBlock> {
        val width = image.width
        val height = image.height
        require(width in 1..MAX_SIDE && height in 1..MAX_SIDE)
        val pixels = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.LITTLE_ENDIAN)
        pixels.asIntBuffer().put(image.argbPixels)
        val context = currentCoroutineContext()
        context.ensureActive()
        val boxes = nativeDetect(handle, pixels, width, height)
        check(boxes.size % 5 == 0)
        val detected = (boxes.indices step 5).map { i ->
            val rect = MangaNormalizedRect(boxes[i], boxes[i + 1], boxes[i + 2], boxes[i + 3])
            LocalDetectedTextBlock(
                rect = rect,
                confidence = boxes[i + 4],
                isVertical = rect.height * height > rect.width * width,
            )
        }
        val distinct = MangaLongStripSlicer.mergeOverlappingDetectedBlocks(detected)
        if (detectOnly) return distinct
        return distinct.map { block ->
            context.ensureActive()
            val rect = block.rect
            val ids = nativeRecognize(
                handle, pixels, width, height,
                floor(rect.left * width).toInt(), floor(rect.top * height).toInt(),
                ceil(rect.right * width).toInt(), ceil(rect.bottom * height).toInt(),
            )
            val text = buildString {
                ids.forEach { id ->
                    if (id >= 15) append(vocab[id].removePrefix("##"))
                }
            }
            block.copy(recognizedText = normalizeMangaOcrText(text))
        }
    }

    override fun close() {
        if (handle != 0L) {
            nativeClose(handle)
            handle = 0
        }
    }

    companion object {
        const val MAX_SIDE = 2560
    }
}
