package com.mrl.pixiv.common.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.layout.PaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastExpanded
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastMedium
import com.mrl.pixiv.common.compose.layout.isWidthCompact
import com.mrl.pixiv.common.repository.SettingRepository.collectAsStateWithLifecycle
import com.mrl.pixiv.common.repository.requireUserPreferenceFlow

object IllustGridSpacing {
    val Thumbnail = 8.dp

    /** 贴边缩略图行的间隔：缩略图不单独裁切，由所在容器的圆角统一裁切。 */
    val Seamless = 2.dp

    fun cardGap(paneWidth: Dp): Dp = if (paneWidth >= 600.dp) 12.dp else 8.dp

    /** 按窗格响应式断点获取卡片间距，避免拖拽分隔条时因连续像素宽度变化触发列表重组。 */
    fun cardGap(paneInfo: PaneLayoutInfo): Dp =
        if (paneInfo.sizeClass.isWidthAtLeastMedium) 12.dp else 8.dp

    fun edgePadding(paneInfo: PaneLayoutInfo): Dp =
        if (paneInfo.sizeClass.isWidthAtLeastMedium) 24.dp else 16.dp
}

/** 小说、用户、漫画等整体卡片列表的页边距与条目间距，和同页的插画网格对齐。 */
object CardListSpacing {
    /** 列表水平内边距，按所在窗格取值。 */
    @Composable
    fun edgePadding(): Dp = IllustGridSpacing.edgePadding(currentPaneLayoutInfo())

    /** 条目之间的垂直间距，按所在窗格响应式断点取值。 */
    @Composable
    fun itemArrangement(): Arrangement.Vertical =
        Arrangement.spacedBy(IllustGridSpacing.cardGap(currentPaneLayoutInfo()))
}

@Stable
data class GridLayoutParams(
    val gridCells: GridCells,
    val horizontalArrangement: Arrangement.Horizontal,
    val verticalArrangement: Arrangement.Vertical,
    val edgePadding: Dp,
)

@Stable
data class StaggeredGridLayoutParams(
    val gridCells: StaggeredGridCells,
    val horizontalArrangement: Arrangement.Horizontal,
    val verticalArrangement: Arrangement.Vertical,
    val edgePadding: Dp,
)

object RecommendGridDefaults {
    @Composable
    fun coverLayoutParameters(paneInfo: PaneLayoutInfo = currentPaneLayoutInfo()): StaggeredGridLayoutParams {
        val spanCountPortrait by requireUserPreferenceFlow.collectAsStateWithLifecycle { spanCountPortrait }
        val spanCountLandscape by requireUserPreferenceFlow.collectAsStateWithLifecycle { spanCountLandscape }
        return coverLayoutParameters(paneInfo, spanCountPortrait, spanCountLandscape)
    }

    internal fun coverLayoutParameters(
        paneInfo: PaneLayoutInfo,
        spanCountPortrait: Int,
        spanCountLandscape: Int,
    ): StaggeredGridLayoutParams {
        val spanCount = if (spanCountPortrait == spanCountLandscape) {
            spanCountPortrait
        } else {
            val isPortrait = paneInfo.size.height >= paneInfo.size.width
            if (isPortrait) spanCountPortrait else spanCountLandscape
        }
        val cardGap = IllustGridSpacing.cardGap(paneInfo)

        return StaggeredGridLayoutParams(
            gridCells = when {
                spanCount < 0 -> StaggeredGridCells.Adaptive(minSize = 150.dp)
                paneInfo.isSplit -> ConstrainedStaggeredGridCells(preferredCount = spanCount, minSize = 150.dp)
                else -> StaggeredGridCells.Fixed(spanCount.coerceAtLeast(1))
            },
            horizontalArrangement = Arrangement.spacedBy(cardGap),
            verticalArrangement = Arrangement.spacedBy(cardGap),
            edgePadding = IllustGridSpacing.edgePadding(paneInfo),
        )
    }
}

object IllustGridDefaults {
    @Composable
    fun relatedLayoutParameters(paneInfo: PaneLayoutInfo = currentPaneLayoutInfo()): GridLayoutParams {
        val spanCountPortrait by requireUserPreferenceFlow.collectAsStateWithLifecycle { spanCountPortrait }
        val spanCountLandscape by requireUserPreferenceFlow.collectAsStateWithLifecycle { spanCountLandscape }
        return relatedLayoutParameters(paneInfo, spanCountPortrait, spanCountLandscape)
    }

    internal fun relatedLayoutParameters(
        paneInfo: PaneLayoutInfo,
        spanCountPortrait: Int,
        spanCountLandscape: Int,
    ): GridLayoutParams {
        val spanCount = if (spanCountPortrait == spanCountLandscape) {
            spanCountPortrait
        } else {
            val isPortrait = paneInfo.size.height >= paneInfo.size.width
            if (isPortrait) spanCountPortrait else spanCountLandscape
        }

        return GridLayoutParams(
            gridCells = when {
                spanCount < 0 -> GridCells.Adaptive(minSize = 150.dp)
                paneInfo.isSplit -> ConstrainedGridCells(preferredCount = spanCount, minSize = 150.dp)
                else -> GridCells.Fixed(spanCount.coerceAtLeast(1))
            },
            horizontalArrangement = Arrangement.spacedBy(IllustGridSpacing.Thumbnail),
            verticalArrangement = Arrangement.spacedBy(IllustGridSpacing.Thumbnail),
            edgePadding = IllustGridSpacing.edgePadding(paneInfo),
        )
    }

    @Composable
    fun threePaneRelatedLayoutParameters(paneInfo: PaneLayoutInfo = currentPaneLayoutInfo()): GridLayoutParams {
        val spanCountPortrait by requireUserPreferenceFlow.collectAsStateWithLifecycle { spanCountPortrait }
        val spanCountLandscape by requireUserPreferenceFlow.collectAsStateWithLifecycle { spanCountLandscape }
        return threePaneRelatedLayoutParameters(paneInfo, spanCountPortrait, spanCountLandscape)
    }

    /**
     * 作品详情三栏右栏专用相关作品网格参数：
     * - 沿用外层窗格横竖屏口径解析用户列数偏好；
     * - 配合无底栏标签的紧凑方卡（`showLabel = false`）使用 110dp 最小单卡宽，确保 264dp~376dp 稳排 2 列，拖宽至 382dp 起升 3 列。
     */
    fun threePaneRelatedLayoutParameters(
        paneInfo: PaneLayoutInfo,
        spanCountPortrait: Int,
        spanCountLandscape: Int,
    ): GridLayoutParams {
        val spanCount = if (spanCountPortrait == spanCountLandscape) {
            spanCountPortrait
        } else {
            val isPortrait = paneInfo.size.height >= paneInfo.size.width
            if (isPortrait) spanCountPortrait else spanCountLandscape
        }

        return GridLayoutParams(
            gridCells = when {
                spanCount < 0 -> GridCells.Adaptive(minSize = 110.dp)
                else -> ConstrainedGridCells(preferredCount = spanCount, minSize = 110.dp)
            },
            horizontalArrangement = Arrangement.spacedBy(IllustGridSpacing.Thumbnail),
            verticalArrangement = Arrangement.spacedBy(IllustGridSpacing.Thumbnail),
            edgePadding = 16.dp,
        )
    }

    fun userWorkCells(): GridCells = GridCells.Adaptive(minSize = 96.dp)

    /** 作品详情三栏窄左栏作者其他作品缩略图列数规则：280dp 排 3 张，333~376dp 排 4 张。 */
    fun compactUserWorkCells(): GridCells = GridCells.Adaptive(minSize = 72.dp)

    @Composable
    fun userFollowingParameters(paneInfo: PaneLayoutInfo = currentPaneLayoutInfo()): GridLayoutParams {
        val windowSizeClass = paneInfo.sizeClass
        val cardGap = IllustGridSpacing.cardGap(paneInfo)
        return GridLayoutParams(
            gridCells = when {
                windowSizeClass.isWidthAtLeastExpanded -> ConstrainedGridCells(3, minSize = 260.dp)
                windowSizeClass.isWidthAtLeastMedium -> ConstrainedGridCells(2, minSize = 260.dp)
                windowSizeClass.isWidthCompact -> GridCells.Fixed(1)
                else -> GridCells.Fixed(1)
            },
            horizontalArrangement = Arrangement.spacedBy(cardGap),
            verticalArrangement = Arrangement.spacedBy(cardGap),
            edgePadding = IllustGridSpacing.edgePadding(paneInfo),
        )
    }
}

/** Treat a fixed-column preference as an upper bound when a grid is in a narrower pane. */
private data class ConstrainedGridCells(
    val preferredCount: Int,
    val minSize: Dp,
) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val count = constrainedColumnCount(availableSize, spacing, minSize.roundToPx(), preferredCount)
        return with(GridCells.Fixed(count)) { calculateCrossAxisCellSizes(availableSize, spacing) }
    }
}

private data class ConstrainedStaggeredGridCells(
    val preferredCount: Int,
    val minSize: Dp,
) : StaggeredGridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): IntArray {
        val count = constrainedColumnCount(availableSize, spacing, minSize.roundToPx(), preferredCount)
        return with(StaggeredGridCells.Fixed(count)) {
            calculateCrossAxisCellSizes(availableSize, spacing)
        }
    }
}

private fun constrainedColumnCount(
    availableSize: Int,
    spacing: Int,
    minSize: Int,
    preferredCount: Int,
): Int = ((availableSize + spacing) / (minSize + spacing).coerceAtLeast(1))
    .coerceAtLeast(1)
    .coerceAtMost(preferredCount.coerceAtLeast(1))
