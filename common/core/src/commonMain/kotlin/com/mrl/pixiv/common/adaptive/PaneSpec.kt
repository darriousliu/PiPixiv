package com.mrl.pixiv.common.adaptive

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 自适应双栏容器的能力规格描述。
 *
 * 该规格仅表达页面的布局能力与最小尺寸约束，不依赖任何具体业务路由类型；
 * 视口尺寸变化只会影响双栏或单栏的呈现方式，绝不会改写导航历史栈。
 */
@Immutable
data class PaneSpec(
    /** 是否允许挂载于前序来源栏右侧作为详情栏展示。 */
    val canShowAsDetail: Boolean = true,
    /** 是否允许在自身右侧承载附属详情栏。 */
    val canHostDetail: Boolean = true,
    /** 作为左侧来源栏时的最小宽度。 */
    val minSourceWidth: Dp = DefaultMinSourceWidth,
    /** 作为右侧详情栏时的最小宽度。 */
    val minDetailWidth: Dp = DefaultMinDetailWidth,
    /** 打开时是否优先独占整个视口宽度（保留下层已有的主从上下文）。 */
    val preferredFullWidth: Boolean = false,
    /** 独立打开时作为来源栏开启新分支；从已有详情栏继续深入时仍留在当前详情分支。 */
    val preferAsSource: Boolean = false,
) {
    companion object {
        val DefaultMinSourceWidth: Dp = 360.dp
        val DefaultMinDetailWidth: Dp = 420.dp
        val DefaultMinSplitHeight: Dp = 480.dp

        /** 默认来源栏规格：独立访问开启新分栏，从已有详情栏深入时留在原详情分支。 */
        val Source = PaneSpec(preferAsSource = true)

        /** 默认详情栏规格：可挂载于来源栏右侧，单栏或独立打开时亦可承载下一级详情。 */
        val Detail = PaneSpec()

        /** 独占全宽规格：既不作为详情栏，也不承载右侧详情栏。 */
        val Exclusive = PaneSpec(
            canShowAsDetail = false,
            canHostDetail = false,
            preferredFullWidth = true,
        )

        /** 全宽宿主规格：进入时占满视口，但在超宽视口下允许右侧挂载附属详情栏。 */
        fun fullWidthHost(
            minSourceWidth: Dp = 840.dp,
            minDetailWidth: Dp = DefaultMinDetailWidth,
        ): PaneSpec = PaneSpec(
            canShowAsDetail = false,
            canHostDetail = true,
            minSourceWidth = minSourceWidth,
            minDetailWidth = minDetailWidth,
            preferredFullWidth = true,
        )
    }
}

/**
 * 判断当前视口宽高、折叠屏姿态约束与分隔条宽度是否满足主从双栏并排展示条件。
 */
fun canSplitPanes(
    sourceSpec: PaneSpec,
    detailSpec: PaneSpec,
    availableWidth: Dp,
    availableHeight: Dp,
    dividerWidth: Dp,
    allowSplit: Boolean = true,
    minSplitHeight: Dp = PaneSpec.DefaultMinSplitHeight,
): Boolean = allowSplit &&
    availableHeight >= minSplitHeight &&
    sourceSpec.canHostDetail &&
    detailSpec.canShowAsDetail &&
    !detailSpec.preferredFullWidth &&
    availableWidth >= sourceSpec.minSourceWidth + dividerWidth + detailSpec.minDetailWidth
