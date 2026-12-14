package com.mrl.pixiv.common.compose.adaptive

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.IntOffset

/**
 * 预构建并缓存自适应面板的所有转场动画规格。
 *
 * Material 3 [MotionScheme] 内部通过类型擦除的 `spring<Any>()` 缓存弹簧参数，未携带 `IntOffset` 的
 * 1px 可见性阈值（默认退化为 0.01px 亚像素收敛，导致位移弹簧拖尾至 ~650-685ms）。
 * 此处显式恢复 [IntOffset.VisibilityThreshold] 与 `0.01f` 透明度收敛阈值，保留完整的
 * Material 3 Expressive 阻尼与刚度手感，同时将无效亚像素尾帧裁剪至 ~160-220ms。
 */
@Immutable
class AdaptivePanelMotionSpecs(
    motionScheme: MotionScheme,
) {
    val defaultEffectsSpec: FiniteAnimationSpec<Float> = motionScheme.effectsFloatSpec(fast = false)
    val fastEffectsSpec: FiniteAnimationSpec<Float> = motionScheme.effectsFloatSpec(fast = true)
    val defaultSpatialOffsetSpec: FiniteAnimationSpec<IntOffset> =
        motionScheme.spatialOffsetSpec(fast = false)
    val fastSpatialOffsetSpec: FiniteAnimationSpec<IntOffset> =
        motionScheme.spatialOffsetSpec(fast = true)

    /** 双栏模式下右侧详情页前进推入动画：自右侧轻柔滑入并淡入。 */
    val detailForwardEnter: EnterTransition =
        fadeIn(defaultEffectsSpec) + slideInHorizontally(defaultSpatialOffsetSpec) { it / 16 }

    /** 双栏模式下被覆盖的旧详情页底部位移视差：保持不透明避免背景透出。 */
    val detailForwardExit: ExitTransition =
        slideOutHorizontally(defaultSpatialOffsetSpec) { -it / 24 }

    /**
     * 双栏模式下按钮/键盘返回时顶层离开详情页（NavDisplay 在 pop 时赋予更高 zIndex）的退场动画：
     * 首帧立即向右滑出并快速淡出，消除旧实现因 `ExitTransition.None` 造成的 ~685ms 画面冻结。
     */
    val detailPopExit: ExitTransition =
        fadeOut(fastEffectsSpec) + slideOutHorizontally(fastSpatialOffsetSpec) { it / 12 }

    /** 双栏模式下按钮/键盘返回时下层恢复详情页的入场视差：保持完全不透明以杜绝半透明叠影。 */
    val detailPopEnter: EnterTransition =
        slideInHorizontally(fastSpatialOffsetSpec) { -it / 24 }
}

private fun MotionScheme.spatialOffsetSpec(fast: Boolean): FiniteAnimationSpec<IntOffset> {
    val base = if (fast) fastSpatialSpec<IntOffset>() else defaultSpatialSpec()
    return if (base is SpringSpec<*>) {
        spring(
            dampingRatio = base.dampingRatio,
            stiffness = base.stiffness,
            visibilityThreshold = IntOffset.VisibilityThreshold,
        )
    } else {
        base
    }
}

private fun MotionScheme.effectsFloatSpec(fast: Boolean): FiniteAnimationSpec<Float> {
    val base = if (fast) fastEffectsSpec<Float>() else defaultEffectsSpec()
    return if (base is SpringSpec<*>) {
        spring(
            dampingRatio = base.dampingRatio,
            stiffness = base.stiffness,
            visibilityThreshold = 0.01f,
        )
    } else {
        base
    }
}
