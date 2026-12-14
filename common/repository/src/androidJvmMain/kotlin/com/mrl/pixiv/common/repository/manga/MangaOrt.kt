package com.mrl.pixiv.common.repository.manga

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtException
import ai.onnxruntime.OrtLoggingLevel
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import com.mrl.pixiv.common.data.manga.MangaNormalizedRect
import com.mrl.pixiv.common.repository.model.MangaModelFiles
import com.mrl.pixiv.common.util.RgbaImage
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.nio.ByteBuffer
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.util.zip.ZipFile
import kotlin.math.ceil
import kotlin.math.floor

/** 在初始化全局 ONNX Runtime 环境前，按平台配置原生运行库加载环境。 */
internal expect fun configureMangaOrtNativeEnvironment()

/** 当前平台随包 ONNX Runtime 版本号。 */
internal expect val mangaOrtRuntimeVersion: String

/** 当前平台随包 ONNX Runtime 展示名称。 */
internal expect val mangaOrtRuntimeDisplayName: String

/** 全局 ONNX Runtime 环境单例，延迟初始化并显式关闭遥测。 */
private val ortEnvironment: OrtEnvironment? by lazy {
    try {
        configureMangaOrtNativeEnvironment()
        OrtEnvironment.getEnvironment(OrtLoggingLevel.ORT_LOGGING_LEVEL_WARNING, "PiPixiv").also { env ->
            try {
                env.setTelemetry(false)
            } catch (_: Throwable) {
                // 禁用遥测失败时不影响本地离线推理。
            }
        }
    } catch (_: UnsatisfiedLinkError) {
        null
    } catch (_: ExceptionInInitializerError) {
        null
    } catch (_: IllegalStateException) {
        null
    } catch (_: OrtException) {
        null
    }
}

/** 当前平台随包提供的 ONNX Runtime 后端是否可用。 */
internal val mangaOrtAvailable: Boolean
    get() = ortEnvironment != null

/**
 * 基于统一 ONNX Runtime Java API 的本地漫画视觉推理会话。
 *
 * 仅由识别引擎在持有会话锁时调用；底层会话不持有跨调用的图片缓冲区。
 */
internal class MangaOrt(files: MangaModelFiles) : AutoCloseable {
    private val environment: OrtEnvironment =
        checkNotNull(ortEnvironment) { "ONNX Runtime environment unavailable" }
    private val vocab: List<String>
    private val detectorSession: OrtSession
    private val encoderSession: OrtSession
    private val decoderSession: OrtSession
    private var closed = false

    init {
        val detector = ZipFile(files.detector).use { it.readBuffer("detect.ort", 32 shl 20) }
        var openedDetector: OrtSession? = null
        var openedEncoder: OrtSession? = null
        var openedDecoder: OrtSession? = null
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
            try {
                OrtSession.SessionOptions().use { options ->
                    options.setIntraOpNumThreads(4)
                    options.setInterOpNumThreads(1)
                    // 动态长度解码不为每个前缀建立内存模式，也不长期持有检测器的最大工作区。
                    options.setMemoryPatternOptimization(false)
                    options.setCPUArenaAllocator(false)
                    options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.NO_OPT)
                    options.addConfigEntry("session.intra_op.allow_spinning", "0")
                    options.addConfigEntry("session.inter_op.allow_spinning", "0")
                    options.addConfigEntry("session.load_model_format", "ORT")
                    openedDetector = environment.createSession(detector.duplicate(), options)
                    openedEncoder = environment.createSession(encoder.duplicate(), options)
                    openedDecoder = environment.createSession(decoder.duplicate(), options)
                }
            } catch (t: Throwable) {
                listOfNotNull(openedDecoder, openedEncoder, openedDetector).forEach { session ->
                    try {
                        session.close()
                    } catch (closeError: Throwable) {
                        t.addSuppressed(closeError)
                    }
                }
                throw t
            }
        }
        detectorSession = checkNotNull(openedDetector)
        encoderSession = checkNotNull(openedEncoder)
        decoderSession = checkNotNull(openedDecoder)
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
        check(!closed) { "Manga vision session closed" }
        val width = image.width
        val height = image.height
        require(width in 1..MAX_SIDE && height in 1..MAX_SIDE) {
            "Invalid vision image dimensions: ${width}x$height"
        }
        val context = currentCoroutineContext()
        context.ensureActive()
        val boxes = detect(image)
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
            val ids = recognizeRegion(
                image = image,
                left = floor(rect.left * width).toInt(),
                top = floor(rect.top * height).toInt(),
                right = ceil(rect.right * width).toInt(),
                bottom = ceil(rect.bottom * height).toInt(),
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
        if (closed) return
        closed = true
        var failure: Throwable? = null
        // 仅释放当前会话的三个模型，切勿关闭全局 OrtEnvironment 单例。
        for (session in listOf(decoderSession, encoderSession, detectorSession)) {
            try {
                session.close()
            } catch (t: Throwable) {
                if (failure == null) {
                    failure = t
                } else {
                    failure.addSuppressed(t)
                }
            }
        }
        if (failure != null) throw failure
    }

    private fun detect(image: RgbaImage): FloatArray {
        check(!closed) { "Manga vision session closed" }
        val input = MangaVisionCodec.resizeImage(
            argbPixels = image.argbPixels,
            width = image.width,
            height = image.height,
            left = 0,
            top = 0,
            right = image.width,
            bottom = image.height,
            side = MangaVisionCodec.DETECTOR_SIDE,
            gray = false,
        )
        val targetSize = longArrayOf(
            MangaVisionCodec.DETECTOR_SIDE.toLong(),
            MangaVisionCodec.DETECTOR_SIDE.toLong(),
        )
        return OnnxTensor.createTensor(
            environment,
            FloatBuffer.wrap(input),
            DETECTOR_IMAGE_SHAPE,
        ).use { imageTensor ->
            OnnxTensor.createTensor(
                environment,
                LongBuffer.wrap(targetSize),
                DETECTOR_TARGET_SIZE_SHAPE,
            ).use { sizeTensor ->
                val inputs = mapOf(
                    "images" to imageTensor,
                    "orig_target_sizes" to sizeTensor,
                )
                detectorSession.run(inputs, DETECTOR_OUTPUT_NAMES).use { result ->
                    val labels = result.readLongTensor("labels", MangaVisionCodec.DETECTOR_CANDIDATE_COUNT)
                    val boxes = result.readFloatTensor("boxes", MangaVisionCodec.DETECTOR_CANDIDATE_COUNT * 4)
                    val scores = result.readFloatTensor("scores", MangaVisionCodec.DETECTOR_CANDIDATE_COUNT)
                    MangaVisionCodec.filterDetections(labels, boxes, scores)
                }
            }
        }
    }

    private fun recognizeRegion(
        image: RgbaImage,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ): IntArray {
        check(!closed) { "Manga vision session closed" }
        val input = MangaVisionCodec.resizeImage(
            argbPixels = image.argbPixels,
            width = image.width,
            height = image.height,
            left = left,
            top = top,
            right = right,
            bottom = bottom,
            side = MangaVisionCodec.RECOGNITION_SIDE,
            gray = true,
        )
        val encoderResult = OnnxTensor.createTensor(
            environment,
            FloatBuffer.wrap(input),
            RECOGNITION_IMAGE_SHAPE,
        ).use { imgTensor ->
            encoderSession.run(mapOf("src" to imgTensor), OCR_OUTPUT_NAMES)
        }
        return encoderResult.use { encoded ->
            val memory = encoded.get("result").orElse(null) as? OnnxTensor
                ?: throw IllegalStateException("Unexpected model output")
            val ids = LongArray(MangaVisionCodec.MAX_TOKENS)
            ids[0] = MangaVisionCodec.BOS_TOKEN_ID
            val tokens = IntArray(MangaVisionCodec.MAX_TOKENS)
            var tokenCount = 0
            for (n in 1..MangaVisionCodec.MAX_TOKENS) {
                val token = OnnxTensor.createTensor(
                    environment,
                    LongBuffer.wrap(ids.copyOf(n)),
                    longArrayOf(1L, n.toLong()),
                ).use { idsTensor ->
                    val decoderInputs = mapOf(
                        "ids" to idsTensor,
                        "memory" to memory,
                    )
                    decoderSession.run(decoderInputs, OCR_OUTPUT_NAMES).use { decoderResult ->
                        val logits = decoderResult.readFloatTensor(
                            name = "result",
                            expectedCount = MangaVisionCodec.VOCABULARY_SIZE,
                        )
                        MangaVisionCodec.selectBestOcrToken(logits)
                    }
                }
                if (token == MangaVisionCodec.EOS_TOKEN_ID) break
                tokens[tokenCount++] = token
                if (n < MangaVisionCodec.MAX_TOKENS) {
                    ids[n] = token.toLong()
                }
            }
            tokens.copyOf(tokenCount)
        }
    }

    private fun OrtSession.Result.requireOutputTensor(
        name: String,
        expectedType: OnnxJavaType,
        expectedCount: Int,
    ): OnnxTensor {
        val tensor = get(name).orElse(null) as? OnnxTensor
            ?: throw IllegalStateException("Unexpected model output")
        val info: TensorInfo = tensor.info
        if (info.type != expectedType || info.numElements != expectedCount.toLong()) {
            throw IllegalStateException("Unexpected model output")
        }
        return tensor
    }

    private fun OrtSession.Result.readFloatTensor(name: String, expectedCount: Int): FloatArray {
        val tensor = requireOutputTensor(name, OnnxJavaType.FLOAT, expectedCount)
        val buffer = checkNotNull(tensor.floatBuffer) { "Unexpected model output" }
        check(buffer.remaining() == expectedCount) { "Unexpected model output" }
        return FloatArray(expectedCount).also { buffer.get(it) }
    }

    private fun OrtSession.Result.readLongTensor(name: String, expectedCount: Int): LongArray {
        val tensor = requireOutputTensor(name, OnnxJavaType.INT64, expectedCount)
        val buffer = checkNotNull(tensor.longBuffer) { "Unexpected model output" }
        check(buffer.remaining() == expectedCount) { "Unexpected model output" }
        return LongArray(expectedCount).also { buffer.get(it) }
    }

    companion object {
        const val MAX_SIDE = MangaVisionCodec.MAX_SIDE

        private val DETECTOR_IMAGE_SHAPE = longArrayOf(
            1L,
            3L,
            MangaVisionCodec.DETECTOR_SIDE.toLong(),
            MangaVisionCodec.DETECTOR_SIDE.toLong(),
        )
        private val DETECTOR_TARGET_SIZE_SHAPE = longArrayOf(1L, 2L)
        private val RECOGNITION_IMAGE_SHAPE = longArrayOf(
            1L,
            3L,
            MangaVisionCodec.RECOGNITION_SIDE.toLong(),
            MangaVisionCodec.RECOGNITION_SIDE.toLong(),
        )
        private val DETECTOR_OUTPUT_NAMES = setOf("labels", "boxes", "scores")
        private val OCR_OUTPUT_NAMES = setOf("result")
    }
}
