package com.mrl.pixiv.novel

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class NovelReaderChromeTest {
    @Test
    fun startsExpandedAndAutoCollapsesAfterThreeSeconds() = runTest {
        val controller = NovelReaderChromeController(backgroundScope)
        assertTrue(controller.isExpanded)
        assertEquals(NovelReaderChromeMode.Toolbar, controller.mode)

        advanceTimeBy(2999)
        runCurrent()
        assertEquals(NovelReaderChromeMode.Toolbar, controller.mode)

        advanceTimeBy(1)
        runCurrent()
        assertFalse(controller.isExpanded)
        assertEquals(NovelReaderChromeMode.Capsule, controller.mode)
    }

    @Test
    fun userDragCollapsesImmediatelyUnlessPaused() = runTest {
        val controller = NovelReaderChromeController(backgroundScope)
        controller.setPaused(true)
        controller.onUserDragStart()
        assertEquals(NovelReaderChromeMode.Toolbar, controller.mode)

        controller.setPaused(false)
        controller.onUserDragStart()
        assertEquals(NovelReaderChromeMode.Capsule, controller.mode)
    }

    @Test
    fun toggleWorksInEitherStateAndRestartsIdleTimerOnExpand() = runTest {
        val controller = NovelReaderChromeController(backgroundScope)
        controller.onToggleRequest()
        assertEquals(NovelReaderChromeMode.Capsule, controller.mode)

        advanceTimeBy(10_000)
        runCurrent()
        assertEquals(NovelReaderChromeMode.Capsule, controller.mode)

        controller.onToggleRequest()
        assertEquals(NovelReaderChromeMode.Toolbar, controller.mode)
        advanceTimeBy(2999)
        runCurrent()
        assertEquals(NovelReaderChromeMode.Toolbar, controller.mode)

        advanceTimeBy(1)
        runCurrent()
        assertEquals(NovelReaderChromeMode.Capsule, controller.mode)
    }

    @Test
    fun interactionRestartsIdleTimer() = runTest {
        val controller = NovelReaderChromeController(backgroundScope)
        advanceTimeBy(2000)
        controller.onInteraction()
        advanceTimeBy(2900)
        runCurrent()
        assertEquals(NovelReaderChromeMode.Toolbar, controller.mode)

        advanceTimeBy(100)
        runCurrent()
        assertEquals(NovelReaderChromeMode.Capsule, controller.mode)
    }

    @Test
    fun resumingAfterPauseStartsFullIdleTimeout() = runTest {
        val controller = NovelReaderChromeController(backgroundScope)
        advanceTimeBy(1000)

        controller.setPaused(true)
        advanceTimeBy(10_000)
        runCurrent()
        assertEquals(NovelReaderChromeMode.Toolbar, controller.mode)

        controller.setPaused(false)
        advanceTimeBy(2999)
        runCurrent()
        assertEquals(NovelReaderChromeMode.Toolbar, controller.mode)

        advanceTimeBy(1)
        runCurrent()
        assertEquals(NovelReaderChromeMode.Capsule, controller.mode)
    }

    @Test
    fun disposeCancelsIdleTimer() = runTest {
        val controller = NovelReaderChromeController(backgroundScope)
        advanceTimeBy(1000)

        controller.dispose()
        advanceTimeBy(3000)
        runCurrent()

        assertEquals(NovelReaderChromeMode.Toolbar, controller.mode)
    }

    @Test
    fun chapterActionsReflectAvailableNeighborsAndToc() {
        assertEquals(
            NovelReaderToolbarActions(
                showChapterButtons = false,
                canGoPrevious = false,
                canGoNext = false,
                hasTableOfContents = false,
            ),
            novelReaderToolbarActions(null, null, hasTableOfContents = false),
        )
        assertEquals(
            NovelReaderToolbarActions(
                showChapterButtons = true,
                canGoPrevious = false,
                canGoNext = true,
                hasTableOfContents = true,
            ),
            novelReaderToolbarActions(null, 2L, hasTableOfContents = true),
        )
        assertEquals(
            NovelReaderToolbarActions(
                showChapterButtons = true,
                canGoPrevious = true,
                canGoNext = false,
                hasTableOfContents = true,
            ),
            novelReaderToolbarActions(2L, null, hasTableOfContents = true),
        )
    }

    @Test
    fun bottomChromeRespectsImmersiveStatusBarMutualExclusionAndTranslationState() {
        assertEquals(
            NovelReaderBottomChrome.Toolbar,
            resolveNovelReaderBottomChrome(
                mode = NovelReaderChromeMode.Toolbar,
                tracksParagraphProgress = false,
                showImmersiveStatusBar = true,
            ),
        )
        assertEquals(
            NovelReaderBottomChrome.Capsule,
            resolveNovelReaderBottomChrome(
                mode = NovelReaderChromeMode.Capsule,
                tracksParagraphProgress = true,
                showImmersiveStatusBar = false,
            ),
        )
        assertEquals(
            NovelReaderBottomChrome.Hidden,
            resolveNovelReaderBottomChrome(
                mode = NovelReaderChromeMode.Capsule,
                tracksParagraphProgress = true,
                showImmersiveStatusBar = true,
            ),
        )
        assertEquals(
            NovelReaderBottomChrome.Hidden,
            resolveNovelReaderBottomChrome(
                mode = NovelReaderChromeMode.Capsule,
                tracksParagraphProgress = false,
                showImmersiveStatusBar = false,
            ),
        )
    }

    @Test
    fun readingProgressPercentRoundsAndClamps() {
        assertEquals(0, readingProgressPercent(-0.1f))
        assertEquals(0, readingProgressPercent(0.004f))
        assertEquals(1, readingProgressPercent(0.005f))
        assertEquals(100, readingProgressPercent(1.2f))
    }
}
