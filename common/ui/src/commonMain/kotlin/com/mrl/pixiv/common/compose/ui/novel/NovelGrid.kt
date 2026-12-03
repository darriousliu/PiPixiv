package com.mrl.pixiv.common.compose.ui.novel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.IllustGridSpacing
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo

/** 按实际内容宽度加列；下一列尚放不下时限制卡宽，由网格居中分配余量。 */
private object NovelGridCells : GridCells {
    private val adaptive = GridCells.Adaptive(360.dp)

    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val maxWidth = 440.dp.roundToPx()
        return with(adaptive) { calculateCrossAxisCellSizes(availableSize, spacing) }
            .map { it.coerceAtMost(maxWidth) }
    }
}

@Composable
fun NovelGrid(
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    content: LazyGridScope.() -> Unit,
) {
    val gap = IllustGridSpacing.cardGap(currentPaneLayoutInfo().size.width)
    LazyVerticalGrid(
        columns = NovelGridCells,
        modifier = modifier,
        state = state,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(gap),
        content = content,
    )
}

/** 主页的短预览随外层页面滚动，末行与上方网格列对齐。 */
@Composable
fun NovelPreviewGrid(
    itemCount: Int,
    modifier: Modifier = Modifier,
    content: @Composable (Int) -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        val gap = IllustGridSpacing.cardGap(maxWidth)
        val density = LocalDensity.current
        val widths = with(NovelGridCells) {
            with(density) { calculateCrossAxisCellSizes(constraints.maxWidth, gap.roundToPx()) }
        }
        val gridWidth = with(density) { (widths.sum() + (widths.size - 1) * gap.roundToPx()).toDp() }
        FlowRow(
            modifier = Modifier.width(gridWidth),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
            maxItemsInEachRow = widths.size,
        ) {
            repeat(itemCount) { index ->
                Box(Modifier.width(with(density) { widths[index % widths.size].toDp() })) {
                    content(index)
                }
            }
        }
    }
}
