package com.mrl.pixiv.common.compose.layout

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ThreePaneSplitStateTest {
    @Test
    fun defaultFractionsProduceExpectedWidthsAt1080And1440() {
        val widths1080 = calculateThreePaneWidths(
            totalWidth = 1080f,
            dividerWidth = 24f,
            minLeftWidth = 280f,
            minCenterWidth = 420f,
            minRightWidth = 264f,
            leftFraction = DefaultThreePaneLeftFraction,
            rightFraction = DefaultThreePaneRightFraction,
        )
        assertTrue(widths1080.canSplit)
        val pixels1080 = resolveThreePanePixelWidths(1080, widths1080)
        assertEquals(280, pixels1080.leftPx)
        assertEquals(473, pixels1080.centerPx)
        assertEquals(279, pixels1080.rightPx)
        assertEquals(1080, pixels1080.leftPx + pixels1080.centerPx + pixels1080.rightPx + pixels1080.dividerPx * 2)

        val widths1440 = calculateThreePaneWidths(
            totalWidth = 1440f,
            dividerWidth = 24f,
            minLeftWidth = 280f,
            minCenterWidth = 420f,
            minRightWidth = 264f,
            leftFraction = DefaultThreePaneLeftFraction,
            rightFraction = DefaultThreePaneRightFraction,
        )
        assertTrue(widths1440.canSplit)
        val pixels1440 = resolveThreePanePixelWidths(1440, widths1440)
        assertEquals(376, pixels1440.leftPx)
        assertEquals(640, pixels1440.centerPx)
        assertEquals(376, pixels1440.rightPx)
    }

    @Test
    fun excessiveSidePreferencesPreserveAllMinimumsWithoutOverwritingState() {
        val state = ThreePaneSplitState(
            initialLeftFraction = 348f / 1032f,
            initialRightFraction = DefaultThreePaneRightFraction,
        )
        val widths = calculateThreePaneWidths(
            totalWidth = 1080f,
            dividerWidth = 24f,
            minLeftWidth = 280f,
            minCenterWidth = 420f,
            minRightWidth = 264f,
            leftFraction = state.leftFraction,
            rightFraction = state.rightFraction,
        )

        assertTrue(widths.canSplit)
        assertTrue(widths.leftWidth >= 280f)
        assertEquals(420f, widths.centerWidth, 0.01f)
        assertTrue(widths.rightWidth >= 264f)
        assertEquals(348f / 1032f, state.leftFraction, 0.0001f)
        assertEquals(DefaultThreePaneRightFraction, state.rightFraction, 0.0001f)
    }

    @Test
    fun insufficientSpaceFallsBackSafelyInsideContainer() {
        val widths = calculateThreePaneWidths(
            totalWidth = 900f,
            dividerWidth = 24f,
            minLeftWidth = 280f,
            minCenterWidth = 420f,
            minRightWidth = 264f,
            leftFraction = 0.6f,
            rightFraction = 0.6f,
        )

        assertFalse(widths.canSplit)
        assertTrue(widths.leftWidth >= 0f && widths.centerWidth >= 0f && widths.rightWidth >= 0f)
        assertEquals(
            900f,
            widths.leftWidth + widths.centerWidth + widths.rightWidth + widths.dividerWidth * 2f,
            0.01f,
        )
    }

    @Test
    fun resetRestoresBuiltInDefaultInsteadOfInitialPersistedFraction() {
        val state = ThreePaneSplitState(
            initialLeftFraction = 0.21f,
            initialRightFraction = 0.33f,
            defaultLeftFraction = 0.27f,
            defaultRightFraction = 0.27f,
        )

        assertEquals(0.21f, state.leftFraction)
        assertEquals(0.33f, state.rightFraction)

        state.resetLeft()
        assertEquals(0.27f, state.leftFraction)
        assertEquals(0.33f, state.rightFraction)

        state.resetRight()
        assertEquals(0.27f, state.rightFraction)
    }
}
