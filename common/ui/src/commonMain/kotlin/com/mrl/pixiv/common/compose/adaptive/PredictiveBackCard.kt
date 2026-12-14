package com.mrl.pixiv.common.compose.adaptive

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigationevent.NavigationEvent
import com.mrl.pixiv.common.compose.LocalNavigationSharedContentEnabled

/**
 * 通过实例身份区分同一对导航场景之间连续发生的预测式返回手势会话。
 */
@Stable
class PredictiveBackCardTransition(
    private val initialKey: Any,
    private val targetKey: Any,
    val swipeEdge: Int,
) {
    fun contains(key: Any): Boolean = key == initialKey || key == targetKey

    fun isTarget(key: Any): Boolean = key == targetKey

    fun matches(initial: Any, target: Any): Boolean =
        initial == initialKey && target == targetKey
}

/**
 * 单栏预测式返回卡片容器。
 *
 * 空闲态（`card == null`）不挂载 `animateFloat`、`graphicsLayer`、`drawWithContent` 或透明背景绘制节点，
 * 同时保持单一稳定的 `Box` 组合插槽，确保手势开始或取消时页面 `remember` 状态绝不丢失。
 */
@Composable
fun PredictiveBackCard(
    sceneKey: Any,
    card: PredictiveBackCardTransition?,
    isActive: (PredictiveBackCardTransition) -> Boolean,
    onFinished: (PredictiveBackCardTransition) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val activeCard = card
    val exitProgress = if (activeCard != null) {
        val transition = LocalNavAnimatedContentScope.current.transition
        transition.animateFloat(
            transitionSpec = { tween(300, easing = LinearEasing) },
            label = "predictiveBackCardExit",
        ) { state ->
            if (state == EnterExitState.PostExit) 1f else 0f
        }
    } else {
        null
    }

    if (activeCard != null) {
        // Nav3 会保留两个场景直到子动画结束；确认或取消返回移除对应场景时清理手势会话。
        DisposableEffect(activeCard) {
            onDispose { onFinished(activeCard) }
        }
    }

    // 按住手势到 100% 时目标场景已进入 Visible 状态，通过场景标识识别返回目的地以持续保留对比蒙层。
    val showDestinationScrim = activeCard?.isTarget(sceneKey) == true
    val background = MaterialTheme.colorScheme.background
    // 使用主题对比色在浅色背景上压暗、在深色背景上微提亮，确保两个同色页面在手势预览中边界清晰。
    val destinationScrim = MaterialTheme.colorScheme.onBackground

    CompositionLocalProvider(LocalNavigationSharedContentEnabled provides (activeCard == null)) {
        val cardModifier = if (activeCard != null && exitProgress != null) {
            modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = exitProgress.value
                    scaleX = 1f - 0.1f * p
                    scaleY = scaleX
                    val direction = when (activeCard.swipeEdge) {
                        NavigationEvent.EDGE_LEFT -> 1f
                        NavigationEvent.EDGE_RIGHT -> -1f
                        else -> 0f
                    }
                    translationX = direction * 12.dp.toPx() * p
                    if (p > 0f) {
                        shape = RoundedCornerShape(32.dp * p)
                        clip = true
                    } else {
                        shape = RectangleShape
                        clip = false
                    }
                }
                .drawWithContent {
                    drawContent()
                    // 离开场景可在本帧组合结束时清理手势；绘制阶段读取最新激活状态，避免目的页多画一帧蒙层。
                    if (showDestinationScrim && isActive(activeCard)) {
                        drawRect(color = destinationScrim, alpha = 0.18f)
                    }
                }
                .background(background)
        } else {
            modifier.fillMaxSize()
        }

        Box(
            modifier = cardModifier,
            propagateMinConstraints = true,
        ) {
            content()
        }
    }
}
