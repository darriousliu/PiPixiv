package com.mrl.pixiv.manga

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MangaSeriesUiLogicTest {
    @Test
    fun headerTitleIsHiddenWhenTheHeaderIsOutsideTheViewport() {
        assertFalse(isMangaSeriesHeaderTitleVisible(null, 48, 0))
    }

    @Test
    fun headerTitleIsVisibleBeforeMeasurementWhenTheHeaderIsVisible() {
        assertTrue(isMangaSeriesHeaderTitleVisible(0, null, 0))
    }

    @Test
    fun headerTitleRemainsVisibleUntilItsBottomReachesTheViewportStart() {
        assertTrue(isMangaSeriesHeaderTitleVisible(-47, 48, 0))
        assertFalse(isMangaSeriesHeaderTitleVisible(-48, 48, 0))
    }

    @Test
    fun headerTitleVisibilityUsesTheViewportStartOffset() {
        assertTrue(isMangaSeriesHeaderTitleVisible(-55, 48, -8))
        assertFalse(isMangaSeriesHeaderTitleVisible(-56, 48, -8))
    }

    @Test
    fun topBarTitleRequiresDetailAndAHeaderTitleOutsideTheViewport() {
        assertFalse(shouldShowMangaSeriesTopBarTitle(hasDetail = false, headerTitleVisible = false))
        assertFalse(shouldShowMangaSeriesTopBarTitle(hasDetail = false, headerTitleVisible = true))
        assertTrue(shouldShowMangaSeriesTopBarTitle(hasDetail = true, headerTitleVisible = false))
        assertFalse(shouldShowMangaSeriesTopBarTitle(hasDetail = true, headerTitleVisible = true))
    }
}
