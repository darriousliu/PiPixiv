package com.mrl.pixiv.common.compose.adaptive

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneInfo
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.rememberSceneState
import androidx.navigation3.ui.NavDisplay
import androidx.navigationevent.NavigationEventTransitionState.InProgress
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.mrl.pixiv.common.util.isAndroid
import com.mrl.pixiv.common.util.platform

// 此阈值仅用于决定手势松手时的收尾策略，不得因分类计时而推迟首帧手势进度渲染。
private const val QuickBackDurationMillis = 120L

private class QuickBackGestureTracker {
    var isLongGesture: Boolean = false
}

/**
 * 支持预测式返回与快速边缘返回裁剪的通用 Navigation 3 显示容器，不依赖任何业务路由类型。
 *
 * @param settlesQuickBack 当前场景返回上一场景时若需完整播放收尾动画（例如共享图片元素归位），
 * 返回 `true` 以保留收尾过渡。
 */
@Composable
fun <T : Any> PredictiveBackNavDisplay(
    backStack: List<T>,
    onBack: () -> Unit,
    sceneStrategies: List<SceneStrategy<T>>,
    sharedTransitionScope: SharedTransitionScope,
    modifier: Modifier = Modifier,
    entryDecorators: List<NavEntryDecorator<T>> = listOf(rememberSaveableStateHolderNavEntryDecorator()),
    enableQuickBack: Boolean = platform.isAndroid(),
    settlesQuickBack: (current: Scene<T>, previous: Scene<T>?) -> Boolean = { _, _ -> false },
    entryProvider: (T) -> NavEntry<T>,
) {
    require(backStack.isNotEmpty()) { "Navigation back stack cannot be empty" }
    // 导航条目及场景状态位于下方 displaySequence key 外部，确保平板双栏中持续可见的来源栏保留 remember 状态。
    val entries = rememberDecoratedNavEntries(backStack, entryDecorators, entryProvider)
    val sceneState = rememberSceneState(
        entries = entries,
        sceneStrategies = sceneStrategies,
        sharedTransitionScope = sharedTransitionScope,
        onBack = onBack,
    )
    val scene = sceneState.currentScene
    val currentInfo = remember(scene) { SceneInfo(scene) }
    val backInfo = remember(sceneState.previousScenes) {
        sceneState.previousScenes.map { SceneInfo(it) }
    }
    val gestureState = rememberNavigationEventState(currentInfo, backInfo)
    // 使用非快照字段记录长按手势标记，避免手指按住跨过 120ms 时触发无意义的容器重组。
    val gestureTracker = remember { QuickBackGestureTracker() }
    var gestureSequence by remember { mutableIntStateOf(0) }
    var displaySequence by remember { mutableIntStateOf(0) }
    // 仅观察 Idle 与 InProgress 的二值切换，连续手势进度交由 NavDisplay 内部消费。
    val inProgress by remember(gestureState) {
        computedStateOf { gestureState.transitionState is InProgress }
    }
    val observedSequence = gestureSequence

    if (enableQuickBack) {
        LaunchedEffect(inProgress, observedSequence) {
            if (inProgress) {
                val startedAt = withFrameMillis { it }
                do {
                    val elapsed = withFrameMillis { it } - startedAt
                } while (elapsed < QuickBackDurationMillis)
                if (gestureSequence == observedSequence && gestureState.transitionState is InProgress) {
                    gestureTracker.isLongGesture = true
                }
            }
        }
    }

    NavigationBackHandler(
        state = gestureState,
        isBackEnabled = scene.previousEntries.isNotEmpty(),
        onBackCancelled = {
            gestureTracker.isLongGesture = false
            // 同一帧内取消并立刻发起新手势时，使上一次计时协程立即失效。
            gestureSequence++
        },
        onBackCompleted = {
            val popCount = (entries.size - scene.previousEntries.size).coerceAtLeast(0)
            if (enableQuickBack && !gestureTracker.isLongGesture && popCount > 0 &&
                !settlesQuickBack(scene, sceneState.previousScenes.lastOrNull())
            ) {
                // 仅递增动画容器 key 以跳过剩余尾帧并直接切换到目标场景，不影响外层缓存的共享条目。
                displaySequence++
            }
            gestureTracker.isLongGesture = false
            gestureSequence++
            repeat(popCount) { onBack() }
        },
    )

    key(displaySequence) {
        NavDisplay(
            sceneState = sceneState,
            // 从首个进度事件起立即跟随手指驱动预览，避免先停顿再跳变。
            navigationEventState = gestureState,
            modifier = modifier,
        )
    }
}
