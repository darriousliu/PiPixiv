package com.mrl.pixiv.profile.statistics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 具备精确固有高度（`minIntrinsicHeight` / `maxIntrinsicHeight`）与零最小固有宽度下限的自适应换行流式行。
 *
 * 解决标准 `FlowRow` 在 `FlexBox(FlexAlignItems.Stretch)` 固有尺寸测量阶段按无限宽单行估算高度，
 * 进而在窄屏多行换行时导致父卡片高度不足、裁切底部内容的问题。
 */
@Composable
internal fun IntrinsicWrapRow(
    modifier: Modifier = Modifier,
    horizontalSpacing: Dp = 6.dp,
    verticalSpacing: Dp = 6.dp,
    content: @Composable () -> Unit,
) {
    val policy = remember(horizontalSpacing, verticalSpacing) {
        IntrinsicWrapRowMeasurePolicy(
            horizontalSpacing = horizontalSpacing,
            verticalSpacing = verticalSpacing,
        )
    }
    Layout(
        content = content,
        modifier = modifier,
        measurePolicy = policy,
    )
}

private class IntrinsicWrapRowMeasurePolicy(
    private val horizontalSpacing: Dp,
    private val verticalSpacing: Dp,
) : MeasurePolicy {
    override fun MeasureScope.measure(
        measurables: List<Measurable>,
        constraints: Constraints,
    ): MeasureResult {
        if (measurables.isEmpty()) {
            return layout(constraints.minWidth, constraints.minHeight) {}
        }
        val hGap = horizontalSpacing.roundToPx()
        val vGap = verticalSpacing.roundToPx()
        val maxW = if (constraints.hasBoundedWidth) constraints.maxWidth else Int.MAX_VALUE
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)

        val placeables = measurables.map { it.measure(childConstraints) }
        val positions = ArrayList<IntArray>(placeables.size)

        var lineX = 0
        var lineY = 0
        var lineHeight = 0
        var maxUsedWidth = 0

        for (placeable in placeables) {
            if (lineX > 0 && lineX + hGap + placeable.width > maxW) {
                maxUsedWidth = maxOf(maxUsedWidth, lineX)
                lineY += lineHeight + vGap
                lineX = 0
                lineHeight = 0
            }
            val x = if (lineX == 0) 0 else lineX + hGap
            positions += intArrayOf(x, lineY, placeable.height)
            lineX = x + placeable.width
            lineHeight = maxOf(lineHeight, placeable.height)
        }
        maxUsedWidth = maxOf(maxUsedWidth, lineX)
        val totalHeight = (lineY + lineHeight).coerceIn(constraints.minHeight, constraints.maxHeight)
        val totalWidth = if (constraints.hasBoundedWidth) {
            maxOf(constraints.minWidth, minOf(maxUsedWidth, constraints.maxWidth))
        } else {
            maxOf(constraints.minWidth, maxUsedWidth)
        }

        return layout(totalWidth, totalHeight) {
            // 逐行垂直居中对齐同一行内的胶囊元素
            var start = 0
            while (start < placeables.size) {
                val rowTop = positions[start][1]
                var end = start + 1
                var rowH = positions[start][2]
                while (end < placeables.size && positions[end][1] == rowTop) {
                    rowH = maxOf(rowH, positions[end][2])
                    end++
                }
                for (i in start until end) {
                    val p = placeables[i]
                    val yOffset = rowTop + (rowH - p.height) / 2
                    p.placeRelative(positions[i][0], yOffset)
                }
                start = end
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
    ): Int {
        if (measurables.isEmpty()) return 0
        val hGap = horizontalSpacing.roundToPx()
        return measurables.sumOf { it.maxIntrinsicWidth(height) } + hGap * (measurables.size - 1)
    }

    override fun IntrinsicMeasureScope.minIntrinsicHeight(
        measurables: List<IntrinsicMeasurable>,
        width: Int,
    ): Int = computeWrappedIntrinsicHeight(measurables, width)

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(
        measurables: List<IntrinsicMeasurable>,
        width: Int,
    ): Int = computeWrappedIntrinsicHeight(measurables, width)

    private fun IntrinsicMeasureScope.computeWrappedIntrinsicHeight(
        measurables: List<IntrinsicMeasurable>,
        width: Int,
    ): Int {
        if (measurables.isEmpty()) return 0
        val hGap = horizontalSpacing.roundToPx()
        val vGap = verticalSpacing.roundToPx()
        val maxW = if (width == Constraints.Infinity || width <= 0) Int.MAX_VALUE else width

        var lineX = 0
        var totalY = 0
        var lineHeight = 0
        for (m in measurables) {
            val itemW = m.maxIntrinsicWidth(Constraints.Infinity).coerceAtMost(maxW)
            val itemH = m.minIntrinsicHeight(itemW)
            if (lineX > 0 && lineX + hGap + itemW > maxW) {
                totalY += lineHeight + vGap
                lineX = 0
                lineHeight = 0
            }
            val x = if (lineX == 0) 0 else lineX + hGap
            lineX = x + itemW
            lineHeight = maxOf(lineHeight, itemH)
        }
        return totalY + lineHeight
    }
}
