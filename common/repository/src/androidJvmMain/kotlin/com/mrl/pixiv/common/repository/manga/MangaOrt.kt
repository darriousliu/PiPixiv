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

/** 单页漫画的检测与文字区域识别句柄，避免同一页重复转换像素缓冲。 */
internal interface MangaVisionPage {
    fun detect(): FloatArray
    fun recognize(left: Int, top: Int, right: Int, bottom: Int): IntArray
}

/** 漫画视觉推理后端会话，封装底层精简 JNI 或官方 ONNX Runtime 实现。 */
internal interface MangaVisionSession : AutoCloseable {
    fun preparePage(image: RgbaImage): MangaVisionPage
}

/** 当前平台随包提供的 ONNX Runtime 后端是否可用。 */
internal expect val mangaOrtAvailable: Boolean

/** 当前平台随包 ONNX Runtime 版本号。 */
internal expect val mangaOrtRuntimeVersion: String

/** 当前平台随包 ONNX Runtime 展示名称。 */
internal expect val mangaOrtRuntimeDisplayName: String

/** 使用已校验的模型字节缓冲打开平台对应的漫画视觉推理会话。 */
internal expect fun openMangaVisionSession(
    owner: MangaOrt,
    detector: ByteBuffer,
    encoder: ByteBuffer,
    decoder: ByteBuffer,
): MangaVisionSession

/** 仅由识别引擎在持有会话锁时调用。底层会话不持有跨调用的图片缓冲区。 */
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
    private var session: MangaVisionSession? = null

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
            require(vocab.size == MangaVisionCodec.VOCABULARY_SIZE && vocab[2] == "[CLS]" && vocab[3] == "[SEP]")
            val encoder = zip.readBuffer("ocr-enc.ort", 128 shl 20)
            val decoder = zip.readBuffer("ocr-dec.ort", 48 shl 20)
            session = openMangaVisionSession(this, detector, encoder, decoder)
        }
    }

    /** 基于本类 JNI 原生方法创建精简版视觉推理会话。 */
    internal fun openJniVisionSession(
        detector: ByteBuffer,
        encoder: ByteBuffer,
        decoder: ByteBuffer,
    ): MangaVisionSession {
        val handle = nativeOpen(detector, encoder, decoder)
        check(handle != 0L)
        return JniVisionSession(handle)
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
        val activeSession = checkNotNull(session) { "Manga vision session closed" }
        val width = image.width
        val height = image.height
        require(width in 1..MAX_SIDE && height in 1..MAX_SIDE)
        val page = activeSession.preparePage(image)
        val context = currentCoroutineContext()
        context.ensureActive()
        val boxes = page.detect()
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
            val ids = page.recognize(
                floor(rect.left * width).toInt(),
                floor(rect.top * height).toInt(),
                ceil(rect.right * width).toInt(),
                ceil(rect.bottom * height).toInt(),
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
        val closing = session ?: return
        session = null
        closing.close()
    }

    private inner class JniVisionSession(
        private var handle: Long,
    ) : MangaVisionSession {
        private fun activeHandle(): Long = handle.also {
            check(it != 0L) { "Manga vision session closed" }
        }

        override fun preparePage(image: RgbaImage): MangaVisionPage {
            activeHandle()
            val width = image.width
            val height = image.height
            val pixels = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.LITTLE_ENDIAN)
            pixels.asIntBuffer().put(image.argbPixels)
            return object : MangaVisionPage {
                override fun detect(): FloatArray = nativeDetect(activeHandle(), pixels, width, height)

                override fun recognize(left: Int, top: Int, right: Int, bottom: Int): IntArray =
                    nativeRecognize(activeHandle(), pixels, width, height, left, top, right, bottom)
            }
        }

        override fun close() {
            val closing = handle
            if (closing != 0L) {
                handle = 0L
                nativeClose(closing)
            }
        }
    }

    companion object {
        const val MAX_SIDE = MangaVisionCodec.MAX_SIDE
    }
}
