package com.mrl.pixiv.common.compose.ui.novel

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontWeight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class NovelCaptionTest {
    @Test
    fun convertsSupportedHtmlAndEntities() {
        val caption = novelCaptionToAnnotatedString(
            html = "<strong>粗体 <a href=\"pixiv://novels/42\">链接</a></strong><br>Tom &amp; Jerry",
            linkColor = Color.Blue,
            onLinkClick = {},
        )

        assertEquals("粗体 链接\nTom & Jerry", caption.text)
        assertTrue(caption.spanStyles.any { range ->
            range.item.fontWeight == FontWeight.Bold && range.start == 0 && range.end == 5
        })
        val link = caption.getLinkAnnotations(0, caption.length).single()
        assertEquals(3, link.start)
        assertEquals(5, link.end)
        assertEquals(
            "pixiv://novels/42",
            assertIs<LinkAnnotation.Url>(link.item).url,
        )
    }

    @Test
    fun toleratesMalformedHtml() {
        val caption = novelCaptionToAnnotatedString(
            html = "<strong>未闭合<a href=\"pixiv://users/9\">链接",
            linkColor = Color.Blue,
            onLinkClick = {},
        )

        assertEquals("未闭合链接", caption.text)
    }
}
