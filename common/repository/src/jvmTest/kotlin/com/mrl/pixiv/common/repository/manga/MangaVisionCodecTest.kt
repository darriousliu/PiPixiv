package com.mrl.pixiv.common.repository.manga

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class MangaVisionCodecTest {
    @Test
    fun resizeImageCompositesTransparentPixelsOnWhiteForRgbAndGrayscaleChw() {
        // 像素 0 为全透明黑（应合成纯白），像素 1 为半透明红（alpha=0x80）。
        val pixels = intArrayOf(0x00_00_00_00, 0x80_FF_00_00.toInt())
        val rgb = MangaVisionCodec.resizeImage(
            argbPixels = pixels,
            width = 2,
            height = 1,
            left = 0,
            top = 0,
            right = 2,
            bottom = 1,
            side = 2,
            gray = false,
        )
        assertEquals(3 * 2 * 2, rgb.size)

        // (0, 0) 与 (0, 1) 均采样自像素 0 -> 纯白 (1f, 1f, 1f)。
        assertAlmostEquals(1f, rgb[0])
        assertAlmostEquals(1f, rgb[4])
        assertAlmostEquals(1f, rgb[8])

        // (1, 0) 采样自像素 1 -> R=255，G/B=255*(1 - 128/255)。
        val expectedGb = (255f + (0f - 255f) * (128f / 255f)) / 255f
        assertAlmostEquals(1f, rgb[1])
        assertAlmostEquals(expectedGb, rgb[5])
        assertAlmostEquals(expectedGb, rgb[9])

        val gray = MangaVisionCodec.resizeImage(
            argbPixels = pixels,
            width = 2,
            height = 1,
            left = 0,
            top = 0,
            right = 2,
            bottom = 1,
            side = 2,
            gray = true,
        )
        // 灰度模式三个通道应完全一致。
        val expectedWhiteGray = (0.299f * 255f + 0.587f * 255f + 0.114f * 255f) / 127.5f - 1f
        val expectedGbChannel = 255f + (0f - 255f) * (128f / 255f)
        val expectedRedGray = (0.299f * 255f + 0.587f * expectedGbChannel + 0.114f * expectedGbChannel) / 127.5f - 1f
        for (channel in 0 until 3) {
            assertAlmostEquals(expectedWhiteGray, gray[channel * 4])
            assertAlmostEquals(expectedRedGray, gray[channel * 4 + 1])
        }
    }

    @Test
    fun resizeImageClampsBilinearCoordinatesAndValidatesBounds() {
        // 2x1 图像：左黑右白，放大到 side=4 时两端坐标应被夹紧至 0 与 1，中间对称插值。
        val pixels = intArrayOf(0xFF_00_00_00.toInt(), 0xFF_FF_FF_FF.toInt())
        val resized = MangaVisionCodec.resizeImage(
            argbPixels = pixels,
            width = 2,
            height = 1,
            left = 0,
            top = 0,
            right = 2,
            bottom = 1,
            side = 4,
            gray = false,
        )
        // sx = [0, 0.25, 0.75, 1] -> 对应 R 通道值为 [0, 0.25, 0.75, 1]。
        assertAlmostEquals(0f, resized[0])
        assertAlmostEquals(0.25f, resized[1])
        assertAlmostEquals(0.75f, resized[2])
        assertAlmostEquals(1f, resized[3])

        assertFailsWith<IllegalArgumentException> {
            MangaVisionCodec.resizeImage(pixels, 0, 1, 0, 0, 1, 1, 2, false)
        }
        assertFailsWith<IllegalArgumentException> {
            MangaVisionCodec.resizeImage(IntArray(1), 2, 1, 0, 0, 2, 1, 2, false)
        }
        assertFailsWith<IllegalArgumentException> {
            MangaVisionCodec.resizeImage(pixels, 2, 1, 1, 0, 1, 1, 2, false)
        }
        assertFailsWith<IllegalArgumentException> {
            MangaVisionCodec.resizeImage(pixels, 2, 1, 0, 0, 3, 1, 2, false)
        }
        assertFailsWith<IllegalArgumentException> {
            MangaVisionCodec.resizeImage(pixels, 2, 1, 0, 0, 2, 1, 0, false)
        }
    }

    @Test
    fun filterDetectionsAppliesClassThresholdClampingDegenerateAndMaxCap() {
        val count = MangaVisionCodec.DETECTOR_CANDIDATE_COUNT
        val labels = LongArray(count)
        val boxes = FloatArray(count * 4)
        val scores = FloatArray(count)

        fun putCandidate(index: Int, label: Long, score: Float, x1: Float, y1: Float, x2: Float, y2: Float) {
            labels[index] = label
            scores[index] = score
            boxes[index * 4] = x1
            boxes[index * 4 + 1] = y1
            boxes[index * 4 + 2] = x2
            boxes[index * 4 + 3] = y2
        }

        // 0: 气泡类别 0 应忽略；1: 分数低于 0.5 忽略；2: NaN 分数忽略；3: 退化框忽略。
        putCandidate(0, 0L, 0.99f, 10f, 10f, 100f, 100f)
        putCandidate(1, 1L, 0.499f, 10f, 10f, 100f, 100f)
        putCandidate(2, 2L, Float.NaN, 10f, 10f, 100f, 100f)
        putCandidate(3, 1L, 0.9f, 100f, 100f, 100f, 200f)
        // 4: 合法类别 1，边界外坐标应夹紧到 [0, 1]；5: 合法类别 2，临界分数 0.5 应保留。
        putCandidate(4, 1L, 0.85f, -32f, 64f, 700f, 320f)
        putCandidate(5, 2L, 0.5f, 160f, 320f, 320f, 640f)

        val result = MangaVisionCodec.filterDetections(labels, boxes, scores)
        assertEquals(10, result.size)
        assertAlmostEquals(0f, result[0])
        assertAlmostEquals(0.1f, result[1])
        assertAlmostEquals(1f, result[2])
        assertAlmostEquals(0.5f, result[3])
        assertAlmostEquals(0.85f, result[4])
        assertAlmostEquals(0.25f, result[5])
        assertAlmostEquals(0.5f, result[6])
        assertAlmostEquals(0.5f, result[7])
        assertAlmostEquals(1f, result[8])
        assertAlmostEquals(0.5f, result[9])

        // 超过 MAX_BOXES 个有效候选框时应截断至 MAX_BOXES。
        for (i in 0 until count) {
            putCandidate(i, 1L, 0.9f, 0f, 0f, 640f, 640f)
        }
        val capped = MangaVisionCodec.filterDetections(labels, boxes, scores)
        assertEquals(MangaVisionCodec.MAX_BOXES * 5, capped.size)
    }

    @Test
    fun selectBestOcrTokenPicksFirstMaxAndRejectsNonFiniteLogits() {
        val logits = FloatArray(MangaVisionCodec.VOCABULARY_SIZE) { -1f }
        logits[42] = 3.5f
        logits[100] = 3.5f
        logits[5] = Float.NEGATIVE_INFINITY
        assertEquals(42, MangaVisionCodec.selectBestOcrToken(logits))

        // 含 NaN 时必须抛错。
        logits[500] = Float.NaN
        assertFailsWith<IllegalStateException> {
            MangaVisionCodec.selectBestOcrToken(logits)
        }

        // 最大值为 +Inf 或全为 -Inf 时必须抛错。
        val posInfLogits = FloatArray(MangaVisionCodec.VOCABULARY_SIZE) { 0f }.apply {
            this[10] = Float.POSITIVE_INFINITY
        }
        assertFailsWith<IllegalStateException> {
            MangaVisionCodec.selectBestOcrToken(posInfLogits)
        }
        val negInfLogits = FloatArray(MangaVisionCodec.VOCABULARY_SIZE) { Float.NEGATIVE_INFINITY }
        assertFailsWith<IllegalStateException> {
            MangaVisionCodec.selectBestOcrToken(negInfLogits)
        }
        assertFailsWith<IllegalArgumentException> {
            MangaVisionCodec.selectBestOcrToken(FloatArray(16))
        }
    }

    private fun assertAlmostEquals(expected: Float, actual: Float, tolerance: Float = 1e-5f) {
        assertTrue(
            abs(expected - actual) <= tolerance,
            "Expected $expected ± $tolerance, but was $actual",
        )
    }
}
