package com.mrl.pixiv.common.compose.ui.manga

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.mrl.pixiv.common.data.manga.MangaNormalizedRect
import com.mrl.pixiv.common.data.manga.MangaTranslatedBlock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MangaTranslationOverlayTest {
    @Test
    fun insertsWordJoinerBeforeKinsokuLineStartPunctuation() {
        val processed = applyKinsokuNoLineStart("你好，世界！")
        assertTrue(processed.contains("好\u2060，"))
        assertTrue(processed.contains("界\u2060！"))
        assertEquals("单", applyKinsokuNoLineStart("单"))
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
}
