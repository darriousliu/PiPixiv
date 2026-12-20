package com.mrl.pixiv.profile.statistics

import androidx.compose.ui.geometry.Offset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StatisticsFormattersTest {
    @Test
    fun monotoneCubicSplineNeverOvershootsPeaksOrZeroPlateaus() {
        // 包含零值平台（y = 200）与尖峰（y = 20）的像素坐标序列
        val points = listOf(
            Offset(0f, 200f),
            Offset(40f, 200f),
            Offset(80f, 20f),
            Offset(120f, 180f),
            Offset(160f, 200f),
            Offset(200f, 200f),
        )
        val segments = computeMonotoneCubicSegments(points)
        assertEquals(points.size - 1, segments.size)

        // 三次贝塞尔曲线位于凸包内：只要两个控制点的 Y 均落在端点区间内，曲线即绝不过冲
        segments.forEachIndexed { index, seg ->
            val p0 = points[index]
            val p1 = points[index + 1]
            val minY = minOf(p0.y, p1.y) - 1e-3f
            val maxY = maxOf(p0.y, p1.y) + 1e-3f
            assertTrue(
                seg.cp1.y in minY..maxY && seg.cp2.y in minY..maxY,
                "Segment $index control points (${seg.cp1.y}, ${seg.cp2.y}) overshot [$minY, $maxY]",
            )
        }
    }

    @Test
    fun numberFormattersGroupThousandsAcrossRanges() {
        assertEquals("0", formatGroupedNumber(0))
        assertEquals("684", formatGroupedNumber(684))
        assertEquals("2,138", formatGroupedNumber(2138))
        assertEquals("11,420", formatGroupedNumber(11420L))
        assertEquals("45.6", formatStatAverage(45.62))
        assertEquals("12", formatStatAverage(12.01))
    }
}
