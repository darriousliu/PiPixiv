package com.mrl.pixiv.profile.statistics

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToLong
import kotlin.math.sqrt

/** 三次贝塞尔曲线段控制点与终点，供 Compose `Path.cubicTo` 直接消费。 */
internal data class MonotoneCubicSegment(
    val cp1: Offset,
    val cp2: Offset,
    val end: Offset,
)

/** 将非负或有符号整数格式化为带千分位分隔符的跨平台文本（不依赖 JVM `String.format`）。 */
internal fun formatGroupedNumber(value: Long): String {
    if (value == Long.MIN_VALUE) return "-9,223,372,036,854,775,808"
    val negative = value < 0L
    val digits = abs(value).toString()
    if (digits.length <= 3) return if (negative) "-$digits" else digits

    val sb = StringBuilder(digits.length + digits.length / 3 + 1)
    if (negative) sb.append('-')
    val firstGroupLen = digits.length % 3
    var index = 0
    if (firstGroupLen > 0) {
        sb.append(digits, 0, firstGroupLen)
        index = firstGroupLen
    }
    while (index < digits.length) {
        if (index > 0) sb.append(',')
        sb.append(digits, index, index + 3)
        index += 3
    }
    return sb.toString()
}

internal fun formatGroupedNumber(value: Int): String = formatGroupedNumber(value.toLong())

/** 将均值格式化为最多保留 1 位小数的紧凑文本（尾数为 `.0` 时保留整数或 1 位小数：如 `45.6`、`12`）。 */
internal fun formatStatAverage(value: Double): String {
    if (!value.isFinite() || value <= 0.0) return "0"
    val tenths = (value * 10.0).roundToLong()
    val whole = tenths / 10L
    val frac = (tenths % 10L).toInt()
    val groupedWhole = formatGroupedNumber(whole)
    return if (frac == 0) groupedWhole else "$groupedWhole.$frac"
}

/** 计算平滑趋势图的 Y 轴上限刻度，留出顶部余量并向上对齐到整洁步长。 */
internal fun computeChartYAxisMax(peakCount: Int): Int {
    if (peakCount <= 4) return 4
    val padded = ceil(peakCount * 1.12).toInt()
    val step = when {
        padded <= 10 -> 2
        padded <= 50 -> 5
        padded <= 200 -> 10
        padded <= 1000 -> 50
        else -> 100
    }
    return ((padded + step - 1) / step) * step
}

/**
 * 基于 Fritsch-Carlson 单调三次埃尔米特样条计算平滑曲线控制点。
 *
 * 严格穿过每个采样点，且在局部极值点与零值平台处切线水平，保证曲线不产生上下过冲。
 */
internal fun computeMonotoneCubicSegments(points: List<Offset>): List<MonotoneCubicSegment> {
    val n = points.size
    if (n < 2) return emptyList()

    val dx = FloatArray(n - 1)
    val dy = FloatArray(n - 1)
    val delta = FloatArray(n - 1)
    for (i in 0 until n - 1) {
        val spanX = points[i + 1].x - points[i].x
        val spanY = points[i + 1].y - points[i].y
        dx[i] = spanX
        dy[i] = spanY
        delta[i] = if (spanX != 0f) spanY / spanX else 0f
    }

    val tangents = FloatArray(n)
    tangents[0] = delta[0]
    tangents[n - 1] = delta[n - 2]
    for (i in 1 until n - 1) {
        val prev = delta[i - 1]
        val next = delta[i]
        tangents[i] = if (prev * next <= 0f) {
            0f
        } else {
            (prev + next) * 0.5f
        }
    }

    for (i in 0 until n - 1) {
        val slope = delta[i]
        if (slope == 0f) {
            tangents[i] = 0f
            tangents[i + 1] = 0f
        } else {
            val alpha = tangents[i] / slope
            val beta = tangents[i + 1] / slope
            val sumSq = alpha * alpha + beta * beta
            if (sumSq > 9f) {
                val tau = 3f / sqrt(sumSq)
                tangents[i] = tau * alpha * slope
                tangents[i + 1] = tau * beta * slope
            }
        }
    }

    val segments = ArrayList<MonotoneCubicSegment>(n - 1)
    for (i in 0 until n - 1) {
        val p0 = points[i]
        val p1 = points[i + 1]
        val step = dx[i] / 3f
        val cp1 = Offset(
            x = p0.x + step,
            y = p0.y + tangents[i] * step,
        )
        val cp2 = Offset(
            x = p1.x - step,
            y = p1.y - tangents[i + 1] * step,
        )
        segments += MonotoneCubicSegment(
            cp1 = cp1,
            cp2 = cp2,
            end = p1,
        )
    }
    return segments
}
