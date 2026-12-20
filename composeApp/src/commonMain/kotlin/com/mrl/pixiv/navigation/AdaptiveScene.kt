package com.mrl.pixiv.navigation

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavMetadataKey
import androidx.navigation3.runtime.get
import androidx.navigation3.runtime.metadata
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import com.mrl.pixiv.common.compose.adaptive.AdaptiveEntryMetadata
import com.mrl.pixiv.common.compose.adaptive.AdaptiveEntryMetadataKey
import com.mrl.pixiv.common.compose.adaptive.AdaptivePanelScene
import com.mrl.pixiv.common.compose.adaptive.AdaptivePanelSceneStrategy
import com.mrl.pixiv.common.compose.adaptive.returnsWithSharedElement
import com.mrl.pixiv.common.compose.layout.PaneInputState
import com.mrl.pixiv.common.compose.layout.SplitPaneState
import com.mrl.pixiv.common.router.NavigationRecord
import com.mrl.pixiv.common.router.paneSpec
import com.mrl.pixiv.common.router.sharedImageFromOpener
import com.mrl.pixiv.common.util.isAndroid
import com.mrl.pixiv.common.util.platform

/** 应用导航层附加的访问记录元数据键（仅限应用接线层读取，不泄漏至通用自适应面板引擎）。 */
internal object NavigationRecordKey : NavMetadataKey<NavigationRecord>

internal val NavEntry<NavigationRecord>.record: NavigationRecord
    get() = checkNotNull(metadata[NavigationRecordKey])

internal typealias AdaptiveScene = AdaptivePanelScene<NavigationRecord>
internal typealias AdaptivePaneTransitionState = com.mrl.pixiv.common.compose.adaptive.AdaptivePaneTransitionState
internal typealias TransitionKind = com.mrl.pixiv.common.compose.adaptive.TransitionKind
internal typealias PredictiveBackCardTransition = com.mrl.pixiv.common.compose.adaptive.PredictiveBackCardTransition

/** 将业务访问记录映射为通用自适应引擎元数据，隔离业务路由类型与底层面板引擎。 */
internal fun NavigationRecord.toAdaptiveEntryMetadata(): AdaptiveEntryMetadata =
    AdaptiveEntryMetadata(
        entryId = entryId,
        ownerEntryId = ownerEntryId,
        paneSpec = destination.paneSpec,
        hasSharedElementFromOpener = destination.sharedImageFromOpener != null,
        destination = destination,
    )

/** 构建同时携带业务访问记录与通用自适应拓扑描述的条目元数据。 */
internal fun navigationRecordMetadata(record: NavigationRecord): Map<String, Any> = metadata {
    put(NavigationRecordKey, record)
    put(AdaptiveEntryMetadataKey, record.toAdaptiveEntryMetadata())
}

/** 面向应用层与测试夹具的场景策略工厂，底层委托至与业务解耦的 [AdaptivePanelSceneStrategy]。 */
@Suppress("FunctionName")
internal fun AdaptiveSceneStrategy(
    availableWidth: Dp,
    availableHeight: Dp,
    splitState: SplitPaneState,
    inputState: PaneInputState,
    paneTransitionState: AdaptivePaneTransitionState,
    allowSplit: Boolean = true,
    motionScheme: MotionScheme = MotionScheme.expressive(),
): AdaptivePanelSceneStrategy<NavigationRecord> = AdaptivePanelSceneStrategy(
    availableWidth = availableWidth,
    availableHeight = availableHeight,
    splitState = splitState,
    inputState = inputState,
    paneTransitionState = paneTransitionState,
    allowSplit = allowSplit,
    motionScheme = motionScheme,
    metadataOf = { entry ->
        entry.metadata[AdaptiveEntryMetadataKey]
            ?: entry.metadata[NavigationRecordKey]?.toAdaptiveEntryMetadata()
    },
)

/** 判断当前场景是否携带来自打开方的共享图片并正在返回打开方。 */
internal fun Scene<*>.returnsWithSharedImage(target: Scene<*>?): Boolean =
    returnsWithSharedElement(target)

/** 兼容同包调用方的预测式返回导航容器转发入口，实际逻辑位于 `:common:ui` 通用引擎。 */
@Composable
internal fun <T : Any> PredictiveBackNavDisplay(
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
    com.mrl.pixiv.common.compose.adaptive.PredictiveBackNavDisplay(
        backStack = backStack,
        onBack = onBack,
        sceneStrategies = sceneStrategies,
        sharedTransitionScope = sharedTransitionScope,
        modifier = modifier,
        entryDecorators = entryDecorators,
        enableQuickBack = enableQuickBack,
        settlesQuickBack = settlesQuickBack,
        entryProvider = entryProvider,
    )
}
