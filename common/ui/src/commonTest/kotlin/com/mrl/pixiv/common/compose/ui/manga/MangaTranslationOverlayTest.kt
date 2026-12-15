package com.mrl.pixiv.common.compose.ui.manga

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import com.mrl.pixiv.common.data.manga.MangaNormalizedRect
import com.mrl.pixiv.common.data.manga.MangaTranslatedBlock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class MangaTranslationOverlayTest {
    @Test
    fun insertsWordJoinerBeforeKinsokuLineStartPunctuation() {
        val processed = applyKinsokuNoLineStart("你好，世界！")
        assertTrue(processed.contains("好\u2060，"))
        assertTrue(processed.contains("界\u2060！"))
        assertEquals("单", applyKinsokuNoLineStart("单"))
        val plain = "无需插入连接符"
        assertSame(plain, applyKinsokuNoLineStart(plain))
    }

    @Test
    fun rebuildPolicySkipsDuringTransformAndRefreshesWhenSettled() {
        // 连续缩放/平移手势期间始终复用既有缓存，避免每帧同步重排。
        assertFalse(
            shouldRebuildBubbleRender(
                measuredWidthPx = 120,
                measuredHeightPx = 80,
                hasVisualOverflow = true,
                targetWidthPx = 360,
                targetHeightPx = 240,
                isTransforming = true,
            )
        )
        // 静止态下 3px 浮点微抖动与小幅变化直接复用。
        assertFalse(
            shouldRebuildBubbleRender(
                measuredWidthPx = 120,
                measuredHeightPx = 80,
                hasVisualOverflow = false,
                targetWidthPx = 123,
                targetHeightPx = 82,
                isTransforming = false,
            )
        )
        // 静止态下倍率显著增大后触发清晰重光栅化。
        assertTrue(
            shouldRebuildBubbleRender(
                measuredWidthPx = 120,
                measuredHeightPx = 80,
                hasVisualOverflow = false,
                targetWidthPx = 200,
                targetHeightPx = 133,
                isTransforming = false,
            )
        )
        // 曾发生省略号截断的气泡在静止放大超过 8% 时即刻刷新以展开更多文字。
        assertTrue(
            shouldRebuildBubbleRender(
                measuredWidthPx = 120,
                measuredHeightPx = 80,
                hasVisualOverflow = true,
                targetWidthPx = 135,
                targetHeightPx = 90,
                isTransforming = false,
            )
        )
    }

    @Test
    fun estimatesReasonableInitialFontSizeWithinBounds() {
        val density = Density(density = 3f, fontScale = 1f)
        val shortTextWeight = estimateWeightedCharCount("好！")
        val longTextWeight = estimateWeightedCharCount("这是一段非常非常长的漫画对白用来验证字号初值估算收敛范围。")
        val shortSp = estimateInitialBubbleFontSp(300, 180, shortTextWeight, density, maxCandidateSp = 24f)
        val longSp = estimateInitialBubbleFontSp(300, 180, longTextWeight, density, maxCandidateSp = 24f)
        assertTrue(shortSp > longSp)
        assertTrue(longSp in 8.5f..24f)
        assertTrue(shortSp in 8.5f..24f)
    }

    @Test
    fun hitTestsSmallestContainingBubbleInDisplayRect() {
        val outer = MangaTranslatedBlock(
            id = 1,
            translatedText = "大框",
            rect = MangaNormalizedRect(0.1f, 0.1f, 0.9f, 0.9f),
        )
        val inner = MangaTranslatedBlock(
            id = 2,
            translatedText = "小框",
            rect = MangaNormalizedRect(0.4f, 0.4f, 0.6f, 0.6f),
        )
        val displayRect = Rect(100f, 50f, 500f, 850f) // width=400, height=800

        // 命中重叠中心区域应优先返回面积较小的气泡 2。
        assertEquals(2, findTappedMangaBlockId(listOf(outer, inner), displayRect, Offset(300f, 450f)))
        // 仅在大框内返回气泡 1。
        assertEquals(1, findTappedMangaBlockId(listOf(outer, inner), displayRect, Offset(180f, 160f)))
        // 画布外部点击返回 null。
        assertNull(findTappedMangaBlockId(listOf(outer, inner), displayRect, Offset(10f, 10f)))
    }

    @Test
    fun buildBoldPlaceholderAnnotatedStringHighlightsExactTargetSpan() {
        val sentinel = "\uE000"
        val path = "设置 > 浏览 > 预览图片质量"
        val annotated = buildBoldPlaceholderAnnotatedString(
            templateWithSentinel = "关闭时：详情页按 $sentinel 所选画质翻译",
            sentinel = sentinel,
            boldText = path,
        )
        assertEquals("关闭时：详情页按 $path 所选画质翻译", annotated.text)
        val styleRange = annotated.spanStyles.single()
        assertEquals(FontWeight.SemiBold, styleRange.item.fontWeight)
        assertEquals(path, annotated.text.substring(styleRange.start, styleRange.end))

        // 占位符缺失时保持原文且不附加多余样式。
        val fallback = buildBoldPlaceholderAnnotatedString("纯文本", sentinel, path)
        assertEquals("纯文本", fallback.text)
        assertTrue(fallback.spanStyles.isEmpty())
    }
}
