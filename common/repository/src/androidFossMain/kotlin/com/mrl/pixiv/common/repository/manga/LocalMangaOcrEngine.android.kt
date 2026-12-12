package com.mrl.pixiv.common.repository.manga

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtException
import ai.onnxruntime.OrtLoggingLevel
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import com.mrl.pixiv.common.repository.model.BuildKonfig
import com.mrl.pixiv.common.util.RgbaImage
import java.nio.ByteBuffer
import java.nio.FloatBuffer
import java.nio.LongBuffer

/** 官方 ONNX Runtime Android 环境单例，延迟初始化并显式关闭遥测。 */
private val ortEnvironment: OrtEnvironment? by lazy {
    try {
        OrtEnvironment.getEnvironment(OrtLoggingLevel.ORT_LOGGING_LEVEL_WARNING, "PiPixiv").also { env ->
            try {
                env.setTelemetry(false)
            } catch (_: Throwable) {
                // 官方 AAR 默认开启遥测钩子，禁用失败时不影响本地离线推理。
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

internal actual val mangaOrtAvailable: Boolean
    get() = ortEnvironment != null

internal actual val mangaOrtRuntimeVersion: String = BuildKonfig.androidFossOrtVersion

internal actual val mangaOrtRuntimeDisplayName: String = "ONNX Runtime"

internal actual fun openMangaVisionSession(
    owner: MangaOrt,
    detector: ByteBuffer,
    encoder: ByteBuffer,
    decoder: ByteBuffer,
): MangaVisionSession = OfficialOrtMangaVisionSession(
    environment = checkNotNull(ortEnvironment) { "ONNX Runtime environment unavailable" },
    detector = detector,
    encoder = encoder,
    decoder = decoder,
)

/**
 * 基于官方 `onnxruntime-android` Java API 的漫画视觉推理会话，适用于 Android FOSS 构建。
 */
private class OfficialOrtMangaVisionSession(
    private val environment: OrtEnvironment,
    detector: ByteBuffer,
    encoder: ByteBuffer,
    decoder: ByteBuffer,
) : MangaVisionSession {
    private val detectorSession: OrtSession
    private val encoderSession: OrtSession
    private val decoderSession: OrtSession
    private var closed = false

    init {
        var openedDetector: OrtSession? = null
        var openedEncoder: OrtSession? = null
        var openedDecoder: OrtSession? = null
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
        detectorSession = checkNotNull(openedDetector)
        encoderSession = checkNotNull(openedEncoder)
        decoderSession = checkNotNull(openedDecoder)
    }

    override fun preparePage(image: RgbaImage): MangaVisionPage {
        check(!closed) { "Manga vision session closed" }
        require(image.width in 1..MangaVisionCodec.MAX_SIDE && image.height in 1..MangaVisionCodec.MAX_SIDE) {
            "Invalid vision image dimensions: ${image.width}x${image.height}"
        }
        return object : MangaVisionPage {
            override fun detect(): FloatArray {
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

            override fun recognize(left: Int, top: Int, right: Int, bottom: Int): IntArray {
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

    private companion object {
        val DETECTOR_IMAGE_SHAPE = longArrayOf(
            1L,
            3L,
            MangaVisionCodec.DETECTOR_SIDE.toLong(),
            MangaVisionCodec.DETECTOR_SIDE.toLong(),
        )
        val DETECTOR_TARGET_SIZE_SHAPE = longArrayOf(1L, 2L)
        val RECOGNITION_IMAGE_SHAPE = longArrayOf(
            1L,
            3L,
            MangaVisionCodec.RECOGNITION_SIDE.toLong(),
            MangaVisionCodec.RECOGNITION_SIDE.toLong(),
        )
        val DETECTOR_OUTPUT_NAMES = setOf("labels", "boxes", "scores")
        val OCR_OUTPUT_NAMES = setOf("result")
    }
}
