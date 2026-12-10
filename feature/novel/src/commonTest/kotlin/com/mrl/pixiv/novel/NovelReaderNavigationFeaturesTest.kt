package com.mrl.pixiv.novel

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class NovelReaderNavigationFeaturesTest {
    @Test
    fun extractChaptersAndTrackActiveChapterAcrossParagraphs() {
        val spans = listOf(
            NovelSpanData.Text("序言"),
            NovelSpanData.Chapter("第一章 启程"),
            NovelSpanData.Text("正文一"),
            NovelSpanData.Chapter("   "),
            NovelSpanData.Chapter("第二章 重逢"),
            NovelSpanData.Text("正文二"),
        )
        val chapters = extractNovelChapters(spans)
        assertEquals(
            listOf(
                NovelChapterAnchor(paragraphIndex = 1, title = "第一章 启程", order = 1),
                NovelChapterAnchor(paragraphIndex = 4, title = "第二章 重逢", order = 2),
            ),
            chapters,
        )
        assertNull(activeNovelChapterIndex(chapters, currentParagraphIndex = 0))
        assertEquals(0, activeNovelChapterIndex(chapters, currentParagraphIndex = 1))
        assertEquals(0, activeNovelChapterIndex(chapters, currentParagraphIndex = 3))
        assertEquals(1, activeNovelChapterIndex(chapters, currentParagraphIndex = 4))
        assertEquals(1, activeNovelChapterIndex(chapters, currentParagraphIndex = 5))
    }

    @Test
    fun jumpBackControllerDismissesAfterTimeoutScrollDistanceOrConsume() = runTest {
        val controller = NovelJumpBackController(
            scope = backgroundScope,
            autoDismissScrollDistancePx = 200f,
        )
        val origin = NovelJumpBackAnchor(
            progress = null,
            listItemIndex = 3,
            scrollOffset = 40,
            progressPercent = 42,
        )

        // 超时自动淡出
        controller.recordJump(origin)
        assertEquals(origin, controller.anchor)
        advanceTimeBy(9999)
        runCurrent()
        assertEquals(origin, controller.anchor)
        advanceTimeBy(1)
        runCurrent()
        assertNull(controller.anchor)

        // 手动滚动超过距离阈值自动淡出
        controller.recordJump(origin)
        controller.onUserScrollDelta(-100f)
        assertEquals(origin, controller.anchor)
        controller.onUserScrollDelta(120f)
        assertNull(controller.anchor)

        // 点击返回后消费一次即清空
        controller.recordJump(origin)
        assertEquals(origin, controller.consumeAnchor())
        assertNull(controller.anchor)
    }
}
