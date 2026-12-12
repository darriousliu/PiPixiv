package com.mrl.pixiv.common.repository.manga

import com.mrl.pixiv.common.data.manga.MangaBubbleSurfaceStyle
import com.mrl.pixiv.common.data.manga.MangaDisplayHint
import com.mrl.pixiv.common.data.manga.MangaNormalizedRect
import com.mrl.pixiv.common.data.manga.MangaReadingDirection
import com.mrl.pixiv.common.data.manga.MangaTranslatedBlock
import com.mrl.pixiv.common.util.RgbaImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ComicBubbleSurfaceAnalyzerTest {
    @Test
    fun samplesLightDarkAndNoisyBubbleSurfacesCorrectly() {
        val width = 120
        val height = 120
        val pixels = IntArray(width * height) { idx ->
            val x = idx % width
            val y = idx / width
            when {
                // 左上白气泡
                x < 60 && y < 60 -> 0xFFFFFFFF.toInt()
                // 右上黑气泡
                x >= 60 && y < 60 -> 0xFF101010.toInt()
                // 下半高噪点复杂背景（黑白棋盘格）
                else -> if ((x + y) % 2 == 0) 0xFFFFFFFF.toInt() else 0xFF101010.toInt()
            }
        }
        val image = RgbaImage(width, height, pixels)

        val light = ComicBubbleSurfaceAnalyzer.sampleBubbleSurface(
            image,
            MangaNormalizedRect(0.05f, 0.05f, 0.45f, 0.45f),
        )
        assertEquals(MangaBubbleSurfaceStyle.SOLID_BUBBLE, light.style)
        assertEquals(MangaTranslatedBlock.DEFAULT_DARK_TEXT_ARGB, light.textArgb)

        val dark = ComicBubbleSurfaceAnalyzer.sampleBubbleSurface(
            image,
            MangaNormalizedRect(0.55f, 0.05f, 0.95f, 0.45f),
        )
        assertEquals(MangaBubbleSurfaceStyle.SOLID_BUBBLE, dark.style)
        assertEquals(MangaTranslatedBlock.DEFAULT_LIGHT_TEXT_ARGB, dark.textArgb)

        val noisy = ComicBubbleSurfaceAnalyzer.sampleBubbleSurface(
            image,
            MangaNormalizedRect(0.10f, 0.55f, 0.90f, 0.95f),
        )
        assertEquals(MangaBubbleSurfaceStyle.TRANSLUCENT_SCRIM, noisy.style)
    }

    @Test
    fun verticalBubbleKeepsTheOutlineOutsideTheMask() {
        val pixels = IntArray(100 * 200) { -1 }
        // 右下角的气泡边线进入检测框，末行笔画到第 177 行为止。
        for (y in 22..177) pixels[y * 100 + 50] = 0xFF000000.toInt()
        for (y in 182..190) pixels[y * 100 + 66] = 0xFF000000.toInt()
        val page = ComicBubbleSurfaceAnalyzer.analyzePage(
            rawBlocks = listOf(RawMangaBlock("待って", "等一下", MangaNormalizedRect(0.30f, 0.05f, 0.70f, 0.95f))),
            sampledImage = RgbaImage(100, 200, pixels),
            readingDirection = MangaReadingDirection.RTL,
            groundingReliable = true,
        )
        val rect = requireNotNull(page.blocks.single().rect)
        assertTrue(rect.top in 0.09f..0.11f && rect.bottom in 0.89f..0.91f)
    }

    @Test
    fun spreadFinishesOnePageBeforeStartingTheNext() {
        val blocks = listOf(
            RawMangaBlock("左上", "A", MangaNormalizedRect(0.20f, 0.10f, 0.30f, 0.24f)),
            RawMangaBlock("右上", "B", MangaNormalizedRect(0.70f, 0.12f, 0.80f, 0.28f)),
            RawMangaBlock("左下", "C", MangaNormalizedRect(0.12f, 0.64f, 0.25f, 0.80f)),
            RawMangaBlock("右下", "D", MangaNormalizedRect(0.58f, 0.62f, 0.72f, 0.84f)),
        )
        val page = ComicBubbleSurfaceAnalyzer.analyzePage(
            rawBlocks = blocks,
            sampledImage = null,
            readingDirection = MangaReadingDirection.RTL,
            groundingReliable = true,
            isSpread = true,
        )
        assertEquals(listOf("B", "D", "A", "C"), page.blocks.map { it.translatedText })
        val ltr = ComicBubbleSurfaceAnalyzer.reorderBlocks(page, MangaReadingDirection.LTR)
        assertEquals(listOf("A", "C", "B", "D"), ltr.map { it.translatedText })
    }

    @Test
    fun sortsBlocksInRtlAndLtrReadingOrderAndFallsBackWhenCoordinatesAreBroken() {
        val raw = listOf(
            RawMangaBlock("左1", "左1译", MangaNormalizedRect(0.10f, 0.10f, 0.35f, 0.30f)),
            RawMangaBlock("右1", "右1译", MangaNormalizedRect(0.65f, 0.12f, 0.90f, 0.32f)),
            RawMangaBlock("下1", "下1译", MangaNormalizedRect(0.30f, 0.65f, 0.70f, 0.85f)),
        )
        val rtl = ComicBubbleSurfaceAnalyzer.analyzePage(
            rawBlocks = raw,
            sampledImage = null,
            readingDirection = MangaReadingDirection.RTL,
            groundingReliable = true,
        )
        assertEquals(MangaDisplayHint.OVERLAY, rtl.displayHint)
        assertEquals(listOf("右1译", "左1译", "下1译"), rtl.blocks.map { it.translatedText })

        val ltr = ComicBubbleSurfaceAnalyzer.reorderBlocks(rtl.blocks, MangaReadingDirection.LTR)
        assertEquals(listOf("左1译", "右1译", "下1译"), ltr.map { it.translatedText })

        // 若模型返回大面积重叠的垃圾框，应自动退回列表面板而非乱画遮罩。
        val overlapped = listOf(
            RawMangaBlock("A", "译A", MangaNormalizedRect(0.10f, 0.10f, 0.50f, 0.50f)),
            RawMangaBlock("B", "译B", MangaNormalizedRect(0.11f, 0.11f, 0.50f, 0.50f)),
            RawMangaBlock("C", "译C", MangaNormalizedRect(0.12f, 0.12f, 0.51f, 0.51f)),
        )
        val fallback = ComicBubbleSurfaceAnalyzer.analyzePage(
            rawBlocks = overlapped,
            sampledImage = null,
            readingDirection = MangaReadingDirection.RTL,
            groundingReliable = true,
        )
        assertEquals(MangaDisplayHint.LIST_PANEL, fallback.displayHint)
        assertEquals("excessive_box_overlap", fallback.fallbackReason)

        // 探针未达标或超长图强制走列表面板。
        val unreliableProbe = ComicBubbleSurfaceAnalyzer.analyzePage(
            rawBlocks = raw,
            sampledImage = null,
            readingDirection = MangaReadingDirection.RTL,
            groundingReliable = false,
        )
        assertEquals(MangaDisplayHint.LIST_PANEL, unreliableProbe.displayHint)
        assertEquals("probe_unreliable", unreliableProbe.fallbackReason)
    }

    @Test
    fun whiteBubbleTouchingBlackPanelFrameAndInteriorStrokesStaysOpaqueWhite() {
        val width = 120
        val height = 160
        val pixels = IntArray(width * height) { idx ->
            val x = idx % width
            val y = idx / width
            when {
                // 模拟气泡外沿紧贴 6px 粗分镜黑框与气泡黑描边
                x < 6 || x >= width - 6 || y < 6 || y >= height - 6 -> 0xFF000000.toInt()
                // 模拟气泡内部约 18% 黑色日文笔画
                x in 35..85 && y in 25..135 && (x % 6 == 0 || y % 12 == 0) -> 0xFF101010.toInt()
                else -> 0xFFFFFFFF.toInt()
            }
        }
        val sample = ComicBubbleSurfaceAnalyzer.sampleBubbleSurface(
            image = RgbaImage(width, height, pixels),
            rect = MangaNormalizedRect(0f, 0f, 1f, 1f),
        )
        assertEquals(MangaBubbleSurfaceStyle.SOLID_BUBBLE, sample.style)
        assertEquals(0xFF, (sample.backgroundArgb ushr 24) and 0xFF)
        assertEquals(MangaTranslatedBlock.DEFAULT_DARK_TEXT_ARGB, sample.textArgb)
    }

    @Test
    fun stackedLinesInSameRtlColumnStayTopToBottomDespiteVaryingWidths() {
        val raw = listOf(
            // 右侧通栏竖排大气泡
            RawMangaBlock("右气泡", "右气泡", MangaNormalizedRect(0.70f, 0.63f, 0.93f, 0.85f)),
            // 左侧同框四行横排对白（第 1 行更窄导致 centerX 更偏左）
            RawMangaBlock("第1行", "第1行", MangaNormalizedRect(0.12f, 0.67f, 0.24f, 0.70f)),
            RawMangaBlock("第2行", "第2行", MangaNormalizedRect(0.12f, 0.74f, 0.30f, 0.77f)),
            RawMangaBlock("第3行", "第3行", MangaNormalizedRect(0.12f, 0.81f, 0.28f, 0.84f)),
            RawMangaBlock("第4行", "第4行", MangaNormalizedRect(0.12f, 0.88f, 0.36f, 0.91f)),
        )
        val rtl = ComicBubbleSurfaceAnalyzer.analyzePage(
            rawBlocks = raw,
            sampledImage = null,
            readingDirection = MangaReadingDirection.RTL,
            groundingReliable = true,
        )
        assertEquals(
            listOf("右气泡", "第1行", "第2行", "第3行", "第4行"),
            rtl.blocks.map { it.translatedText },
        )
    }
}
