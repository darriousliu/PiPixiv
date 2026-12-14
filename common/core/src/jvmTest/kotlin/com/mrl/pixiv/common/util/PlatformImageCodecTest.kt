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

        // 验证超长条图竖向切片裁剪仅输出目标垂直区域。
        val stripWidth = 400
        val stripHeight = 1600
        val stripPixels = IntArray(stripWidth * stripHeight) { idx ->
            val y = idx / stripWidth
            if (y < 800) 0xFFFF0000.toInt() else 0xFF0000FF.toInt()
        }
        val stripPng = DefaultPlatformImageCodec.encodePng(RgbaImage(stripWidth, stripHeight, stripPixels))
        val bottomSlice = DefaultPlatformImageCodec.cropVerticalSlice(
            imageBytes = stripPng,
            topPx = 900,
            sliceHeightPx = 600,
            maxLongSide = 600,
        )
        val sliceDims = assertNotNull(DefaultPlatformImageCodec.readDimensions(bottomSlice))
        assertEquals(400, sliceDims.width)
        assertEquals(600, sliceDims.height)
        val sliceRgba = DefaultPlatformImageCodec.decodeDownsampledRgba(bottomSlice, maxLongSide = 100)
        val centerPixel = sliceRgba.pixelAt(sliceRgba.width / 2, sliceRgba.height / 2)
        val blue = centerPixel and 0xFF
        val red = (centerPixel ushr 16) and 0xFF
        assertTrue(blue > 200 && red < 40, "Expected blue bottom slice, got r=$red b=$blue")
    }

    @Test
    fun bakeMangaTranslationPngPreservesExactOriginalResolutionAndRendersBlocks() {
        // 构造大于 1568px 的原分辨率测试图（1800x2400），验证导出 PNG 不降采样且仅覆盖气泡区域。
        val width = 1800
        val height = 2400
        val baseColor = 0xFF204080.toInt()
        val rawPng = DefaultPlatformImageCodec.encodePng(
            RgbaImage(width, height, IntArray(width * height) { baseColor })
        )

        val bakedPng = DefaultPlatformImageCodec.bakeMangaTranslationPng(
            imageBytes = rawPng,
            blocks = listOf(
                MangaBakeOverlayBlock(
                    left = 0.55f,
                    top = 0.10f,
                    right = 0.90f,
                    bottom = 0.30f,
                    translatedText = "你好，世界！这是一个原分辨率无损导出测试。",
                    backgroundArgb = 0xFFFFFFFF.toInt(),
                    textArgb = 0xFF111111.toInt(),
                    drawScrimBorder = false,
                ),
            ),
        )

        // 验证输出为合法 PNG 且分辨率与原图逐像素一致。
        assertTrue(bakedPng.size > 8)
        assertEquals(0x89.toByte(), bakedPng[0])
        assertEquals(0x50.toByte(), bakedPng[1])
        assertEquals(0x4E.toByte(), bakedPng[2])
        assertEquals(0x47.toByte(), bakedPng[3])

        val bakedDims = assertNotNull(DefaultPlatformImageCodec.readDimensions(bakedPng))
        assertEquals(width, bakedDims.width)
        assertEquals(height, bakedDims.height)

        // 校验气泡外部保持原底色，气泡内部已被白底黑字译文替换。
        val sampled = DefaultPlatformImageCodec.decodeDownsampledRgba(bakedPng, maxLongSide = 600)
        val outside = sampled.pixelAt((sampled.width * 0.1f).toInt(), (sampled.height * 0.8f).toInt())
        val outsideB = outside and 0xFF
        val outsideR = (outside ushr 16) and 0xFF
        assertTrue(outsideB > 100 && outsideR < 60, "Outside pixel should retain blue base color")

        var brightCount = 0
        var darkTextCount = 0
        val xStart = (sampled.width * 0.58f).toInt()
        val xEnd = (sampled.width * 0.87f).toInt()
        val yStart = (sampled.height * 0.13f).toInt()
        val yEnd = (sampled.height * 0.27f).toInt()
        for (y in yStart until yEnd) {
            for (x in xStart until xEnd) {
                val p = sampled.pixelAt(x, y)
                val lum = ((p ushr 16) and 0xFF) + ((p ushr 8) and 0xFF) + (p and 0xFF)
                if (lum > 700) brightCount++
                if (lum < 260) darkTextCount++
            }
        }
        assertTrue(brightCount > 100, "Expected white bubble fill inside rect, got brightCount=$brightCount")
        assertTrue(darkTextCount > 10, "Expected dark rendered text inside rect, got darkTextCount=$darkTextCount")
    }
}
