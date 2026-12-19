package com.mrl.pixiv.profile.statistics

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.theme.groupContainer
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.ui.MetaPill
import com.mrl.pixiv.common.repository.StatisticsTimeRange
import com.mrl.pixiv.common.repository.StatisticsTrendPoint
import com.mrl.pixiv.common.repository.StatisticsTrendSummary
import com.mrl.pixiv.common.repository.TrendBucketKind
import com.mrl.pixiv.common.util.RPlurals
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.statistics_axis_day
import com.mrl.pixiv.strings.statistics_axis_month
import com.mrl.pixiv.strings.statistics_axis_month_day
import com.mrl.pixiv.strings.statistics_axis_today
import com.mrl.pixiv.strings.statistics_chart_semantics
import com.mrl.pixiv.strings.statistics_daily_average
import com.mrl.pixiv.strings.statistics_date_month_day
import com.mrl.pixiv.strings.statistics_date_year_month
import com.mrl.pixiv.strings.statistics_monthly_average
import com.mrl.pixiv.strings.statistics_peak_works
import com.mrl.pixiv.strings.statistics_section_trend
import com.mrl.pixiv.strings.statistics_works_unit
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/**
 * 浏览趋势平滑曲线卡片。
 *
 * 采用单调三次样条绘制连续曲线与实色填充域，支持点击与水平拖拽切换检视节点。
 */
@Composable
internal fun StatisticsTrendCard(
    range: StatisticsTimeRange,
    trend: StatisticsTrendSummary,
    modifier: Modifier = Modifier,
) {
    val points = trend.points
    var selectedIndex by rememberSaveable(range, points.size, trend.defaultSelectedIndex) {
        mutableIntStateOf(
            trend.defaultSelectedIndex.coerceIn(0, (points.size - 1).coerceAtLeast(0))
        )
    }
    val safeSelectedIndex = selectedIndex.coerceIn(0, (points.size - 1).coerceAtLeast(0))
    val selectedPoint = points.getOrNull(safeSelectedIndex)

    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = colors.groupContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(RStrings.statistics_section_trend),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurfaceVariant,
                )

                if (selectedPoint != null) {
                    TrendReadoutHeader(
                        trend = trend,
                        selectedPoint = selectedPoint,
                    )
                }
            }

            if (selectedPoint != null) {
                SmoothTrendCanvas(
                    range = range,
                    points = points,
                    peakCount = trend.peakCount,
                    peakIndex = trend.peakIndex,
                    selectedIndex = safeSelectedIndex,
                    onSelectIndex = { selectedIndex = it },
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .fillMaxWidth()
                        .height(164.dp),
                )
            }
        }
    }
}

@Composable
private fun TrendReadoutHeader(
    trend: StatisticsTrendSummary,
    selectedPoint: StatisticsTrendPoint,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val selectedDateLabel = formatPointFullDate(selectedPoint)
    val averageText = formatStatAverage(trend.averageCount)
    val averagePillLabel = if (trend.bucketKind == TrendBucketKind.MONTH) {
        stringResource(RStrings.statistics_monthly_average, averageText)
    } else {
        stringResource(RStrings.statistics_daily_average, averageText)
    }
    val peakPillLabel = stringResource(
        RStrings.statistics_peak_works,
        formatGroupedNumber(trend.peakCount),
    )

    Layout(
        modifier = modifier.fillMaxWidth(),
        content = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    text = formatGroupedNumber(selectedPoint.count),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Bold,
                    ).tabularNumbers,
                    color = colors.onSurface,
                )
                Text(
                    text = pluralStringResource(
                        RPlurals.statistics_works_unit,
                        selectedPoint.count,
                    ),
                    modifier = Modifier.padding(bottom = 2.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                )
                Text(
                    text = selectedDateLabel,
                    modifier = Modifier.padding(start = 2.dp, bottom = 2.dp),
                    style = MaterialTheme.typography.labelLarge.tabularNumbers,
                    color = colors.onSurfaceVariant,
                )
            }

            IntrinsicWrapRow(
                horizontalSpacing = 6.dp,
                verticalSpacing = 6.dp,
            ) {
                MetaPill(
                    text = averagePillLabel,
                    tabular = true,
                )
                MetaPill(
                    text = peakPillLabel,
                    containerColor = colors.tertiaryContainer,
                    contentColor = colors.onTertiaryContainer,
                    tabular = true,
                )
            }
        },
        measurePolicy = TrendReadoutMeasurePolicy,
    )
}

private object TrendReadoutMeasurePolicy : MeasurePolicy {
    override fun MeasureScope.measure(
        measurables: List<Measurable>,
        constraints: Constraints,
    ): MeasureResult {
        val maxW = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
        val hGap = 8.dp.roundToPx()
        val vGap = 8.dp.roundToPx()

        val leftIntrinsic = measurables[0].maxIntrinsicWidth(Constraints.Infinity)
        val rightIntrinsic = measurables[1].maxIntrinsicWidth(Constraints.Infinity)
        val singleRow = leftIntrinsic + hGap + rightIntrinsic <= maxW

        return if (singleRow) {
            val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
            val rightP = measurables[1].measure(childConstraints)
            val leftMaxW = (maxW - rightP.width - hGap).coerceAtLeast(0)
            val leftP = measurables[0].measure(
                childConstraints.copy(maxWidth = leftMaxW)
            )
            val width = if (constraints.hasBoundedWidth) maxW else leftP.width + hGap + rightP.width
            val height = maxOf(leftP.height, rightP.height)
            layout(width, height) {
                leftP.placeRelative(0, (height - leftP.height) / 2)
                rightP.placeRelative(width - rightP.width, (height - rightP.height) / 2)
            }
        } else {
            val childConstraints = constraints.copy(minWidth = 0, maxWidth = maxW, minHeight = 0)
            val leftP = measurables[0].measure(childConstraints)
            val rightP = measurables[1].measure(childConstraints)
            val width = if (constraints.hasBoundedWidth) maxW else maxOf(leftP.width, rightP.width)
            val height = leftP.height + vGap + rightP.height
            layout(width, height) {
                leftP.placeRelative(0, 0)
                rightP.placeRelative(0, leftP.height + vGap)
            }
        }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(
        measurables: List<IntrinsicMeasurable>,
        height: Int,
    ): Int = 0

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(
        measurables: List<IntrinsicMeasurable>,
        height: Int,
    ): Int = measurables[0].maxIntrinsicWidth(height) +
        8.dp.roundToPx() +
        measurables[1].maxIntrinsicWidth(height)

    override fun IntrinsicMeasureScope.minIntrinsicHeight(
        measurables: List<IntrinsicMeasurable>,
        width: Int,
    ): Int = computeHeight(measurables, width)

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(
        measurables: List<IntrinsicMeasurable>,
        width: Int,
    ): Int = computeHeight(measurables, width)

    private fun IntrinsicMeasureScope.computeHeight(
        measurables: List<IntrinsicMeasurable>,
        width: Int,
    ): Int {
        val maxW = if (width == Constraints.Infinity || width <= 0) Int.MAX_VALUE else width
        val hGap = 8.dp.roundToPx()
        val vGap = 8.dp.roundToPx()
        val leftW = measurables[0].maxIntrinsicWidth(Constraints.Infinity)
        val rightW = measurables[1].maxIntrinsicWidth(Constraints.Infinity)
        return if (leftW + hGap + rightW <= maxW) {
            maxOf(
                measurables[0].minIntrinsicHeight(leftW),
                measurables[1].minIntrinsicHeight(rightW),
            )
        } else {
            measurables[0].minIntrinsicHeight(maxW) + vGap + measurables[1].minIntrinsicHeight(maxW)
        }
    }
}

@Composable
private fun SmoothTrendCanvas(
    range: StatisticsTimeRange,
    points: List<StatisticsTrendPoint>,
    peakCount: Int,
    peakIndex: Int,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val textMeasurer = rememberTextMeasurer()
    val axisTextStyle = MaterialTheme.typography.labelSmall.copy(
        color = colors.onSurfaceVariant,
    ).tabularNumbers

    val yMax = remember(peakCount) { computeChartYAxisMax(peakCount) }
    val yMid = yMax / 2

    val yMaxLabel = remember(yMax) { formatGroupedNumber(yMax) }
    val yMidLabel = remember(yMid) { formatGroupedNumber(yMid) }
    val yZeroLabel = "0"

    val xLabels = points.map { point ->
        if (point.showAxisLabel) {
            formatPointAxisLabel(point = point, range = range)
        } else {
            null
        }
    }

    val selectedPoint = points[selectedIndex]
    val semanticsDescription = stringResource(
        RStrings.statistics_chart_semantics,
        formatPointFullDate(selectedPoint),
        selectedPoint.count,
    )

    val density = LocalDensity.current
    val yLabelMaxWidthPx = remember(textMeasurer, axisTextStyle, yMaxLabel, yMidLabel) {
        maxOf(
            textMeasurer.measure(yMaxLabel, style = axisTextStyle).size.width,
            textMeasurer.measure(yMidLabel, style = axisTextStyle).size.width,
            textMeasurer.measure(yZeroLabel, style = axisTextStyle).size.width,
        )
    }
    val yLabelHeightPx = remember(textMeasurer, axisTextStyle) {
        textMeasurer.measure(yZeroLabel, style = axisTextStyle).size.height
    }

    val labelGapPx = with(density) { 8.dp.toPx() }
    val rightPadPx = with(density) { 10.dp.toPx() }
    val topPadPx = with(density) { 12.dp.toPx() }
    val bottomPadPx = yLabelHeightPx + with(density) { 12.dp.toPx() }
    val plotLeftPx = yLabelMaxWidthPx + labelGapPx

    val currentOnSelectIndex by rememberUpdatedState(onSelectIndex)

    fun resolveNearestIndex(touchX: Float, canvasWidthPx: Float): Int {
        if (points.size <= 1) return 0
        val plotWidth = (canvasWidthPx - plotLeftPx - rightPadPx).coerceAtLeast(1f)
        val fraction = ((touchX - plotLeftPx) / plotWidth).coerceIn(0f, 1f)
        return (fraction * (points.size - 1)).roundToInt().coerceIn(0, points.lastIndex)
    }

    val gridSolidColor = colors.surfaceContainerHighest
    val gridDashedColor = colors.outlineVariant
    val areaFillColor = colors.primaryContainer
    val curveColor = colors.primary
    val activeGuideColor = colors.outline
    val peakFillColor = colors.tertiary
    val cardContainerColor = colors.groupContainer
    val selectedRingColor = colors.onPrimary

    Canvas(
        modifier = modifier
            .semantics {
                contentDescription = semanticsDescription
            }
            .pointerInput(points.size, plotLeftPx, rightPadPx) {
                detectTapGestures { offset ->
                    currentOnSelectIndex(resolveNearestIndex(offset.x, size.width.toFloat()))
                }
            }
            .pointerInput(points.size, plotLeftPx, rightPadPx) {
                detectHorizontalDragGestures(
                    onDragStart = { startOffset ->
                        currentOnSelectIndex(resolveNearestIndex(startOffset.x, size.width.toFloat()))
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        currentOnSelectIndex(
                            resolveNearestIndex(change.position.x, size.width.toFloat())
                        )
                    },
                )
            },
    ) {
        val plotRight = (size.width - rightPadPx).coerceAtLeast(plotLeftPx + 1f)
        val plotWidth = plotRight - plotLeftPx
        val plotTop = topPadPx
        val plotBottom = (size.height - bottomPadPx).coerceAtLeast(plotTop + 1f)
        val plotHeight = plotBottom - plotTop
        val plotMidY = plotTop + plotHeight * 0.5f

        val dashEffect = PathEffect.dashPathEffect(
            intervals = floatArrayOf(4.dp.toPx(), 4.dp.toPx()),
            phase = 0f,
        )
        val gridStrokeWidth = 1.dp.toPx()

        // 1. 绘制 Y 轴三条水平基准线与刻度文本
        drawLine(
            color = gridDashedColor,
            start = Offset(plotLeftPx, plotTop),
            end = Offset(plotRight, plotTop),
            strokeWidth = gridStrokeWidth,
            pathEffect = dashEffect,
        )
        drawLine(
            color = gridSolidColor,
            start = Offset(plotLeftPx, plotMidY),
            end = Offset(plotRight, plotMidY),
            strokeWidth = gridStrokeWidth,
        )
        drawLine(
            color = gridSolidColor,
            start = Offset(plotLeftPx, plotBottom),
            end = Offset(plotRight, plotBottom),
            strokeWidth = gridStrokeWidth,
        )

        listOf(
            yMaxLabel to plotTop,
            yMidLabel to plotMidY,
            yZeroLabel to plotBottom,
        ).forEach { (label, lineY) ->
            val measured = textMeasurer.measure(label, style = axisTextStyle)
            val textX = (plotLeftPx - labelGapPx - measured.size.width).coerceAtLeast(0f)
            val textY = (lineY - measured.size.height * 0.5f)
                .coerceIn(0f, (size.height - measured.size.height).coerceAtLeast(0f))
            drawText(
                textLayoutResult = measured,
                topLeft = Offset(textX, textY),
            )
        }

        // 2. 计算数据点像素坐标
        val coords = points.mapIndexed { index, point ->
            val x = if (points.size == 1) {
                plotLeftPx + plotWidth * 0.5f
            } else {
                plotLeftPx + (index.toFloat() / (points.size - 1).toFloat()) * plotWidth
            }
            val ratio = (point.count.toFloat() / yMax.toFloat()).coerceIn(0f, 1f)
            val y = plotBottom - ratio * plotHeight
            Offset(x = x, y = y)
        }

        // 3. 绘制平滑曲线与下方实色填充域（单调三次样条）
        if (coords.size >= 2) {
            val segments = computeMonotoneCubicSegments(coords)
            val first = coords.first()
            val last = coords.last()

            val linePath = Path().apply {
                moveTo(first.x, first.y)
                for (seg in segments) {
                    cubicTo(
                        seg.cp1.x,
                        seg.cp1.y,
                        seg.cp2.x,
                        seg.cp2.y,
                        seg.end.x,
                        seg.end.y,
                    )
                }
            }

            val areaPath = Path().apply {
                moveTo(first.x, plotBottom)
                lineTo(first.x, first.y)
                for (seg in segments) {
                    cubicTo(
                        seg.cp1.x,
                        seg.cp1.y,
                        seg.cp2.x,
                        seg.cp2.y,
                        seg.end.x,
                        seg.end.y,
                    )
                }
                lineTo(last.x, plotBottom)
                close()
            }

            drawPath(
                path = areaPath,
                color = areaFillColor,
            )

            val selectedCoord = coords[selectedIndex]
            drawLine(
                color = activeGuideColor,
                start = Offset(selectedCoord.x, plotTop),
                end = Offset(selectedCoord.x, plotBottom),
                strokeWidth = 1.2.dp.toPx(),
                pathEffect = dashEffect,
            )

            drawPath(
                path = linePath,
                color = curveColor,
                style = Stroke(
                    width = 2.6.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )
        } else if (coords.size == 1) {
            val single = coords[0]
            drawLine(
                color = activeGuideColor,
                start = Offset(single.x, plotTop),
                end = Offset(single.x, plotBottom),
                strokeWidth = 1.2.dp.toPx(),
                pathEffect = dashEffect,
            )
        }

        // 4. 绘制峰值节点与当前选中节点圆点
        val safePeakIdx = peakIndex.coerceIn(0, coords.lastIndex)
        if (safePeakIdx != selectedIndex && peakCount > 0) {
            val peakCoord = coords[safePeakIdx]
            drawCircle(
                color = cardContainerColor,
                radius = 5.5.dp.toPx(),
                center = peakCoord,
            )
            drawCircle(
                color = peakFillColor,
                radius = 3.8.dp.toPx(),
                center = peakCoord,
            )
        }

        val selectedCoord = coords[selectedIndex]
        drawCircle(
            color = selectedRingColor,
            radius = 6.6.dp.toPx(),
            center = selectedCoord,
        )
        drawCircle(
            color = curveColor,
            radius = 4.6.dp.toPx(),
            center = selectedCoord,
        )

        // 5. 绘制 X 轴底部稀疏刻度文本（两端边界夹紧避免裁切）
        val xLabelTop = plotBottom + 6.dp.toPx()
        var lastRightEdge = -Float.MAX_VALUE
        val minLabelSpacing = 4.dp.toPx()
        xLabels.forEachIndexed { index, label ->
            if (label == null) return@forEachIndexed
            val measured = textMeasurer.measure(label, style = axisTextStyle)
            val centeredX = coords[index].x - measured.size.width * 0.5f
            val clampedX = centeredX.coerceIn(
                plotLeftPx,
                (size.width - measured.size.width).coerceAtLeast(plotLeftPx),
            )
            if (clampedX >= lastRightEdge + minLabelSpacing) {
                drawText(
                    textLayoutResult = measured,
                    topLeft = Offset(
                        x = clampedX,
                        y = xLabelTop.coerceAtMost(
                            (size.height - measured.size.height).coerceAtLeast(0f)
                        ),
                    ),
                )
                lastRightEdge = clampedX + measured.size.width
            }
        }
    }
}

@Composable
private fun formatPointFullDate(point: StatisticsTrendPoint): String =
    when (point.bucketKind) {
        TrendBucketKind.DAY -> stringResource(
            RStrings.statistics_date_month_day,
            point.monthNumber,
            point.dayOfMonth ?: 1,
        )

        TrendBucketKind.MONTH -> stringResource(
            RStrings.statistics_date_year_month,
            point.year,
            point.monthNumber,
        )
    }

@Composable
private fun formatPointAxisLabel(
    point: StatisticsTrendPoint,
    range: StatisticsTimeRange,
): String = when (point.bucketKind) {
    TrendBucketKind.MONTH -> stringResource(RStrings.statistics_axis_month, point.monthNumber)
    TrendBucketKind.DAY -> when {
        range == StatisticsTimeRange.LAST_7_DAYS && point.isToday ->
            stringResource(RStrings.statistics_axis_today)

        range == StatisticsTimeRange.LAST_7_DAYS -> stringResource(
            RStrings.statistics_axis_month_day,
            point.monthNumber.toString().padStart(2, '0'),
            (point.dayOfMonth ?: 1).toString().padStart(2, '0'),
        )

        else -> stringResource(RStrings.statistics_axis_day, point.dayOfMonth ?: 1)
    }
}
