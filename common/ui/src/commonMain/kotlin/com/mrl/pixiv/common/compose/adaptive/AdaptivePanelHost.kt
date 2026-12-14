package com.mrl.pixiv.common.compose.adaptive

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.separatingVerticalHingeBounds
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.IntSize
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import com.mrl.pixiv.common.adaptive.canSplitPanes
import com.mrl.pixiv.common.compose.layout.PaneInputState
import com.mrl.pixiv.common.compose.layout.SplitPaneDividerWidth
import com.mrl.pixiv.common.compose.layout.SplitPaneState
import com.mrl.pixiv.common.compose.layout.rememberSplitPaneState
import com.mrl.pixiv.common.util.isAndroid
import com.mrl.pixiv.common.util.platform

private class TopFocusSyncTracker {
    var lastSyncedTopId: String? = null
}

/**
 * 开箱即用的通用自适应单双栏导航宿主组件，与具体业务层路由完全解耦。
 *
 * 统一封装：
 * 1. 无 `SubcomposeLayout` 的安全视口尺寸感知（常规全屏下首帧零二次回写）；
 * 2. 折叠屏物理垂直铰链检测；
 * 3. 左右分栏焦点与键盘事件归属同步；
 * 4. [AdaptivePanelSceneStrategy] 与 [PredictiveBackNavDisplay] 的生命周期记忆化。
 */
@Composable
fun <T : Any> AdaptivePanelHost(
    backStack: List<T>,
    onBack: () -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    entryMetadataOf: (T) -> AdaptiveEntryMetadata,
    modifier: Modifier = Modifier,
    splitState: SplitPaneState = rememberSplitPaneState(),
    inputState: PaneInputState = remember { PaneInputState() },
    paneTransitionState: AdaptivePaneTransitionState = remember { AdaptivePaneTransitionState() },
    entryDecorators: List<NavEntryDecorator<T>> = listOf(rememberSaveableStateHolderNavEntryDecorator()),
    enableQuickBack: Boolean = platform.isAndroid(),
    entryProvider: (key: T, inputState: PaneInputState) -> NavEntry<T>,
) {
    require(backStack.isNotEmpty()) { "Navigation back stack cannot be empty" }

    // 不使用 BoxWithConstraints 包裹 NavDisplay，避免 iOS 后台快照旋转在 Recomposer 帧外调用
    // measureAndLayout() 时触发子组合重组与场景切换竞态。
    val density = LocalDensity.current
    val windowContainerSize = LocalWindowInfo.current.containerSize
    var measuredViewportSize by remember { mutableStateOf<IntSize?>(null) }
    val viewportSize = measuredViewportSize ?: windowContainerSize
    val maxWidth = with(density) { viewportSize.width.toDp() }
    val maxHeight = with(density) { viewportSize.height.toDp() }

    val adaptiveInfo = currentWindowAdaptiveInfoV2()
    val allowSplit = adaptiveInfo.windowPosture.separatingVerticalHingeBounds.isEmpty()

    val topMeta = entryMetadataOf(backStack.last())
    val sourceMeta = remember(backStack, topMeta.ownerEntryId) {
        val ownerId = topMeta.ownerEntryId
        if (ownerId == null) {
            topMeta
        } else {
            var found: AdaptiveEntryMetadata? = null
            for (index in backStack.lastIndex - 1 downTo 0) {
                val candidate = entryMetadataOf(backStack[index])
                if (candidate.entryId == ownerId) {
                    found = candidate
                    break
                }
            }
            found ?: topMeta
        }
    }
    val showsSidePane = topMeta.ownerEntryId != null &&
        sourceMeta.entryId == topMeta.ownerEntryId &&
        canSplitPanes(
            sourceSpec = sourceMeta.paneSpec,
            detailSpec = topMeta.paneSpec,
            availableWidth = maxWidth,
            availableHeight = maxHeight,
            dividerWidth = SplitPaneDividerWidth,
            allowSplit = allowSplit,
        )

    // 栈顶变更或单双栏形态切换时同步焦点归属，使用非快照追踪器免除协程调度与快照写入开销。
    val syncTracker = remember { TopFocusSyncTracker() }
    SideEffect {
        val topChanged = syncTracker.lastSyncedTopId != topMeta.entryId
        if (topChanged) {
            syncTracker.lastSyncedTopId = topMeta.entryId
            inputState.activeEntryId = topMeta.entryId
            inputState.dividerFocused = false
        } else {
            val activeId = inputState.activeEntryId
            if (!showsSidePane || (activeId != sourceMeta.entryId && activeId != topMeta.entryId)) {
                if (inputState.activeEntryId != topMeta.entryId) {
                    inputState.activeEntryId = topMeta.entryId
                }
            }
            if (!showsSidePane && inputState.dividerFocused) {
                inputState.dividerFocused = false
            }
        }
    }

    val motionScheme = MaterialTheme.motionScheme
    val strategy = remember(
        maxWidth,
        maxHeight,
        allowSplit,
        splitState,
        inputState,
        paneTransitionState,
        motionScheme,
    ) {
        AdaptivePanelSceneStrategy<T>(
            availableWidth = maxWidth,
            availableHeight = maxHeight,
            splitState = splitState,
            inputState = inputState,
            paneTransitionState = paneTransitionState,
            allowSplit = allowSplit,
            motionScheme = motionScheme,
        )
    }
    val strategies = remember(strategy) { listOf(strategy) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { size ->
                val currentEffective = measuredViewportSize ?: windowContainerSize
                if (size.width > 0 && size.height > 0 && currentEffective != size) {
                    measuredViewportSize = size
                }
            },
    ) {
        PredictiveBackNavDisplay(
            backStack = backStack,
            onBack = onBack,
            sceneStrategies = strategies,
            sharedTransitionScope = sharedTransitionScope,
            modifier = Modifier.fillMaxSize(),
            entryDecorators = entryDecorators,
            enableQuickBack = enableQuickBack,
            settlesQuickBack = { scene, previous -> scene.returnsWithSharedElement(previous) },
            entryProvider = { key -> entryProvider(key, inputState) },
        )
    }
}
