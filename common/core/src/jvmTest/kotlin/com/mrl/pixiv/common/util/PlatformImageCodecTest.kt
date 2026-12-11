package com.mrl.pixiv.common.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PlatformImageCodecTest {
    @Test
    fun generatesExactProbeImageAndResizesImagesWithinLongSideLimit() {
        val probeJpeg = DefaultPlatformImageCodec.createProbeImageJpeg()
        assertTrue(probeJpeg.isNotEmpty())
        val probeDims = assertNotNull(DefaultPlatformImageCodec.readDimensions(probeJpeg))
        assertEquals(ProbeGlyphStrokes.PROBE_WIDTH, probeDims.width)
        assertEquals(ProbeGlyphStrokes.PROBE_HEIGHT, probeDims.height)

        // 探针图左上角应为白底，右下目标区应存在绘制的黑色数字笔划。
        val rgba = DefaultPlatformImageCodec.decodeDownsampledRgba(probeJpeg, maxLongSide = 600)
        assertEquals(600, rgba.width)
        assertEquals(400, rgba.height)
        val topLeft = rgba.pixelAt(10, 10)
        assertTrue(((topLeft ushr 16) and 0xFF) > 240)
        var darkPixelsInTarget = 0
        for (y in 320 until 360) {
            for (x in 510 until 570) {
                val pixel = rgba.pixelAt(x, y)
                val lum = ((pixel ushr 16) and 0xFF) + ((pixel ushr 8) and 0xFF) + (pixel and 0xFF)
                if (lum < 300) darkPixelsInTarget++
            }
        }
        assertTrue(darkPixelsInTarget > 20, "Expected visible probe digits inside target box")

        // 构造 2000x1000 测试图并验证 prepareForVlm 降采样与 PNG 编码回环。
        val largePixels = IntArray(2000 * 1000) { 0xFFEEEEEE.toInt() }
        val pngBytes = DefaultPlatformImageCodec.encodePng(RgbaImage(2000, 1000, largePixels))
        val encoded = DefaultPlatformImageCodec.prepareForVlm(
            imageBytes = pngBytes,
            maxLongSide = 1000,
            somBoxes = listOf(SomAnnotationBox(1, 0.1f, 0.1f, 0.3f, 0.3f)),
        )
        assertEquals(2000, encoded.originalWidth)
        assertEquals(1000, encoded.originalHeight)
        assertEquals(1000, encoded.encodedWidth)
        assertEquals(500, encoded.encodedHeight)
        assertTrue(encoded.base64.isNotBlank())
    }
}
