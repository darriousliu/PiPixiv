package com.mrl.pixiv.novel

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

@OptIn(ExperimentalCoroutinesApi::class)
class NovelReaderChromeTest {
    @Test
    fun toggleBeforeContentKeepsToolbar() = runTest {
        val controller = NovelReaderChromeController(backgroundScope)
        assertEquals(NovelReaderChromeMode.Toolbar, controller.mode)

        controller.onToggleRequest()

        assertEquals(NovelReaderChromeMode.Toolbar, controller.mode)
        assertFalse(controller.isManuallyExpanded)
    }

    @Test
    fun enteringContentShowsCapsuleAndScrollingWithinContentKeepsIt() = runTest {
        val controller = NovelReaderChromeController(backgroundScope)
        controller.onContentBoundaryChanged(true)
        assertEquals(NovelReaderChromeMode.Capsule, controller.mode)

        controller.onContentBoundaryChanged(true)

        assertEquals(NovelReaderChromeMode.Capsule, controller.mode)
    }

    @Test
    fun manualExpansionCollapsesAfterThreeSeconds() = runTest {
        val controller = NovelReaderChromeController(backgroundScope)
        controller.onContentBoundaryChanged(true)
        controller.onToggleRequest()
        assertEquals(NovelReaderChromeMode.Toolbar, controller.mode)

        advanceTimeBy(2999)
        runCurrent()
        controller.onContentBoundaryChanged(true)
        assertEquals(NovelReaderChromeMode.Toolbar, controller.mode)

        advanceTimeBy(1)
        runCurrent()
        assertEquals(NovelReaderChromeMode.Capsule, controller.mode)
    }

    @Test
    fun interactionRestartsIdleTimer() = runTest {
        val controller = NovelReaderChromeController(backgroundScope)
        controller.onContentBoundaryChanged(true)
        controller.onToggleRequest()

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
        controller.onContentBoundaryChanged(true)
        controller.onToggleRequest()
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
    fun secondToggleCollapsesImmediatelyAndCancelsIdleTimer() = runTest {
        val controller = NovelReaderChromeController(backgroundScope)
        controller.onContentBoundaryChanged(true)
        controller.onToggleRequest()
        advanceTimeBy(1000)

        controller.onToggleRequest()
        assertEquals(NovelReaderChromeMode.Capsule, controller.mode)

        controller.onToggleRequest()
        advanceTimeBy(2000)
        runCurrent()
        assertEquals(NovelReaderChromeMode.Toolbar, controller.mode)

        advanceTimeBy(1000)
        runCurrent()
        assertEquals(NovelReaderChromeMode.Capsule, controller.mode)
    }

    @Test
    fun leavingContentClearsManualExpansionAndCancelsIdleTimer() = runTest {
        val controller = NovelReaderChromeController(backgroundScope)
        controller.onContentBoundaryChanged(true)
        controller.onToggleRequest()
        advanceTimeBy(1000)

        controller.onContentBoundaryChanged(false)
        assertEquals(NovelReaderChromeMode.Toolbar, controller.mode)
        assertFalse(controller.isManuallyExpanded)

        controller.onContentBoundaryChanged(true)
        assertEquals(NovelReaderChromeMode.Capsule, controller.mode)
        controller.onToggleRequest()

        advanceTimeBy(2000)
        runCurrent()
        assertEquals(NovelReaderChromeMode.Toolbar, controller.mode)

        advanceTimeBy(1000)
        runCurrent()
        assertEquals(NovelReaderChromeMode.Capsule, controller.mode)
    }

    @Test
    fun disposeCancelsIdleTimer() = runTest {
        val controller = NovelReaderChromeController(backgroundScope)
        controller.onContentBoundaryChanged(true)
        controller.onToggleRequest()
        advanceTimeBy(1000)

        controller.dispose()
        advanceTimeBy(3000)
        runCurrent()

        assertEquals(NovelReaderChromeMode.Toolbar, controller.mode)
    }

    @Test
    fun chapterActionsReflectAvailableNeighbors() {
        assertEquals(
            NovelReaderToolbarActions(
                showChapterButtons = false,
                canGoPrevious = false,
                canGoNext = false,
                canScrollToTop = false,
            ),
            novelReaderToolbarActions(null, null, canScrollBack = false, isTranslationRequestRunning = false),
        )
        assertEquals(
            NovelReaderToolbarActions(
                showChapterButtons = true,
                canGoPrevious = false,
                canGoNext = true,
                canScrollToTop = true,
            ),
            novelReaderToolbarActions(null, 2L, canScrollBack = true, isTranslationRequestRunning = false),
        )
        assertEquals(
            NovelReaderToolbarActions(
                showChapterButtons = true,
                canGoPrevious = true,
                canGoNext = false,
                canScrollToTop = true,
            ),
            novelReaderToolbarActions(2L, null, canScrollBack = true, isTranslationRequestRunning = false),
        )
        assertEquals(
            NovelReaderToolbarActions(
                showChapterButtons = true,
                canGoPrevious = true,
                canGoNext = true,
                canScrollToTop = false,
            ),
            novelReaderToolbarActions(1L, 3L, canScrollBack = true, isTranslationRequestRunning = true),
        )
    }

    @Test
    fun toolbarModeRequiresChapterButtonsOrAnEnabledBackToTopAction() {
        val atTop = novelReaderToolbarActions(null, null, canScrollBack = false, isTranslationRequestRunning = false)
        val scrolled = novelReaderToolbarActions(null, null, canScrollBack = true, isTranslationRequestRunning = false)
        val chapterAtTop = novelReaderToolbarActions(null, 2L, canScrollBack = false, isTranslationRequestRunning = true)

        assertEquals(
            NovelReaderBottomChrome.Hidden,
            resolveNovelReaderBottomChrome(NovelReaderChromeMode.Toolbar, atTop, tracksParagraphProgress = true),
        )
        assertEquals(
            NovelReaderBottomChrome.Toolbar,
            resolveNovelReaderBottomChrome(NovelReaderChromeMode.Toolbar, scrolled, tracksParagraphProgress = true),
        )
        assertEquals(
            NovelReaderBottomChrome.Toolbar,
            resolveNovelReaderBottomChrome(NovelReaderChromeMode.Toolbar, chapterAtTop, tracksParagraphProgress = false),
        )
    }

    @Test
    fun capsuleModeHidesProgressDuringTranslation() {
        val reading = novelReaderToolbarActions(1L, 3L, canScrollBack = true, isTranslationRequestRunning = false)
        val translating = novelReaderToolbarActions(1L, 3L, canScrollBack = true, isTranslationRequestRunning = true)

        assertEquals(
            NovelReaderBottomChrome.Capsule,
            resolveNovelReaderBottomChrome(NovelReaderChromeMode.Capsule, reading, tracksParagraphProgress = true),
        )
        assertEquals(
            NovelReaderBottomChrome.Hidden,
            resolveNovelReaderBottomChrome(NovelReaderChromeMode.Capsule, translating, tracksParagraphProgress = false),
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
