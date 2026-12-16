package com.mrl.pixiv.common.compose.adaptive

import androidx.compose.runtime.Immutable
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavMetadataKey
import androidx.navigation3.runtime.get
import com.mrl.pixiv.common.adaptive.PaneSpec

/**
 * 自适应面板引擎消费的通用条目拓扑元数据，不含任何业务层路由或数据模型依赖。
 */
@Immutable
data class AdaptiveEntryMetadata(
    /** 本次访问的唯一标识。 */
    val entryId: String,
    /** 所属左侧来源栏访问的唯一标识；独立页面或来源栏自身为 `null`。 */
    val ownerEntryId: String? = null,
    /** 当前页面的单双栏布局能力规格。 */
    val paneSpec: PaneSpec = PaneSpec.Detail,
    /** 当前页面是否携带来自打开方页面的共享元素（手势快速返回时需保留收尾帧）。 */
    val hasSharedElementFromOpener: Boolean = false,
    /** 当前条目承载的路由标识载荷（例如业务层的 Destination），供分栏来源页感知右侧详情分支。 */
    val destination: Any? = null,
)

/** 在 [NavEntry.metadata] 中挂载通用自适应元数据的标准键。 */
object AdaptiveEntryMetadataKey : NavMetadataKey<AdaptiveEntryMetadata>

internal val NavEntry<*>.adaptiveMetadata: AdaptiveEntryMetadata?
    get() = metadata[AdaptiveEntryMetadataKey]
