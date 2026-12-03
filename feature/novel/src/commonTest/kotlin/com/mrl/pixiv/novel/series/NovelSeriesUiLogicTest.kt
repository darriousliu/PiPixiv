package com.mrl.pixiv.novel.series

import com.mrl.pixiv.common.repository.NovelSeriesReadingProgress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NovelSeriesUiLogicTest {
    @Test
    fun headerTitleIsVisibleUntilItsBottomReachesTheViewportStart() {
        assertFalse(isSeriesHeaderTitleVisible(null, 48, -8))
        assertTrue(isSeriesHeaderTitleVisible(-55, 48, -8))
        assertFalse(isSeriesHeaderTitleVisible(-56, 48, -8))
        assertFalse(isSeriesHeaderTitleVisible(-57, 48, -8))
    }

    @Test
    fun unmeasuredHeaderTitleFollowsHeaderVisibility() {
        assertTrue(isSeriesHeaderTitleVisible(0, null, 0))
        assertTrue(isSeriesHeaderTitleVisible(-500, null, 0))
        assertFalse(isSeriesHeaderTitleVisible(null, null, 0))
    }

    @Test
    fun topBarTitleRequiresDetailAndAHeaderTitleOutsideTheViewport() {
        assertFalse(shouldShowSeriesTopBarTitle(hasDetail = false, headerTitleVisible = false))
        assertFalse(shouldShowSeriesTopBarTitle(hasDetail = true, headerTitleVisible = true))
        assertTrue(shouldShowSeriesTopBarTitle(hasDetail = true, headerTitleVisible = false))
    }

    @Test
    fun continueReadingRequiresDetailAndAnAccessibleChapter() {
        val progress = NovelSeriesReadingProgress(novelId = 7, title = "Chapter", fraction = 0.42f)

        assertEquals(progress, continueReadingTarget(progress, true, setOf(8L), false))
        assertNull(continueReadingTarget(progress, false, emptySet(), false))
        assertNull(continueReadingTarget(progress, true, setOf(7L), false))
        assertNull(continueReadingTarget(progress, true, emptySet(), true))
        assertNull(continueReadingTarget(null, true, emptySet(), false))
    }

    @Test
    fun continueReadingIsHiddenWhenTheRecordedChapterIsOpenInTheReader() {
        val progress = NovelSeriesReadingProgress(novelId = 7, title = "Chapter", fraction = 0.42f)

        assertNull(continueReadingTarget(progress, true, emptySet(), false, currentNovelId = 7L))
        assertEquals(progress, continueReadingTarget(progress, true, emptySet(), false, currentNovelId = 8L))
    }

    @Test
    fun currentChapterMarkTakesPriorityOverLastRead() {
        assertEquals(NovelSeriesChapterMark.Current, novelSeriesChapterMark(7, currentNovelId = 7, lastReadNovelId = 7))
        assertEquals(NovelSeriesChapterMark.LastRead, novelSeriesChapterMark(5, currentNovelId = 7, lastReadNovelId = 5))
        assertNull(novelSeriesChapterMark(3, currentNovelId = 7, lastReadNovelId = 5))
        assertEquals(NovelSeriesChapterMark.LastRead, novelSeriesChapterMark(5, currentNovelId = null, lastReadNovelId = 5))
    }

    @Test
    fun initialScrollKeepsThePreviousChapterAboveTheCurrentOne() {
        assertNull(novelSeriesInitialScrollIndex(chapterIndex = -1, firstChapterItemIndex = 1))
        assertNull(novelSeriesInitialScrollIndex(chapterIndex = 0, firstChapterItemIndex = 1))
        assertEquals(1, novelSeriesInitialScrollIndex(chapterIndex = 1, firstChapterItemIndex = 1))
        assertEquals(11, novelSeriesInitialScrollIndex(chapterIndex = 10, firstChapterItemIndex = 2))
    }

    @Test
    fun hiddenChapterExplanationRequiresACompletedRefreshAndOnlyHiddenChapters() {
        assertTrue(shouldExplainHiddenChapters(refreshDone = true, visibleCount = 0, hiddenCount = 1))
        assertFalse(shouldExplainHiddenChapters(refreshDone = false, visibleCount = 0, hiddenCount = 1))
        assertFalse(shouldExplainHiddenChapters(refreshDone = true, visibleCount = 1, hiddenCount = 1))
        assertFalse(shouldExplainHiddenChapters(refreshDone = true, visibleCount = 0, hiddenCount = 0))
    }
}
