package com.mrl.pixiv.common.compose.ui.illust

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.Type

/** 多选批量下载摘要信息：动图统一按 1 个 GIF 输出文件计数。 */
@Immutable
data class IllustBatchDownloadSummary(
    val selectedWorkCount: Int = 0,
    val totalOutputCount: Int = 0,
    val ugoiraCount: Int = 0,
) {
    fun effectiveWorkCount(skipUgoira: Boolean): Int =
        if (skipUgoira) (selectedWorkCount - ugoiraCount).coerceAtLeast(0) else selectedWorkCount

    fun effectiveOutputCount(skipUgoira: Boolean): Int =
        if (skipUgoira) (totalOutputCount - ugoiraCount).coerceAtLeast(0) else totalOutputCount
}

/** 估算单个作品批量下载会产出的文件数（动图输出 1 个 GIF）。 */
fun Illust.estimatedDownloadFileCount(): Int =
    if (type == Type.Ugoira) 1 else pageCount.coerceAtLeast(1)

/**
 * 页面级插画多选状态控制器。
 *
 * - 通过可注入的 [isBlocked] 实时过滤离屏已屏蔽作品/作者；
 * - 维护显式插入顺序列表 [selectedOrder]，不依赖 `SnapshotStateMap` 的迭代顺序；
 * - 通过 [snapshotForSubmit] 在退出多选前冻结不可变提交列表，避免异步入队读到空集合。
 */
@Stable
class IllustBatchSelectionController(
    private val isBlocked: (Illust) -> Boolean = { false },
) {
    private data class ItemsProviderEntry(
        val token: Any,
        val provider: () -> List<Illust>,
    )

    var isActive: Boolean by mutableStateOf(false)
        private set

    private val selectedById = mutableStateMapOf<Long, Illust>()
    private val selectedOrder = mutableStateListOf<Long>()
    private val itemsProviders = mutableStateListOf<ItemsProviderEntry>()
    private var lastInteractedId: Long? = null

    val summary: IllustBatchDownloadSummary by derivedStateOf {
        var workCount = 0
        var totalFiles = 0
        var ugoiraCount = 0
        for (id in selectedOrder) {
            val illust = selectedById[id] ?: continue
            workCount++
            totalFiles += illust.estimatedDownloadFileCount()
            if (illust.type == Type.Ugoira) {
                ugoiraCount++
            }
        }
        IllustBatchDownloadSummary(
            selectedWorkCount = workCount,
            totalOutputCount = totalFiles,
            ugoiraCount = ugoiraCount,
        )
    }

    val allSelectableSelected: Boolean by derivedStateOf {
        val selectable = currentSelectableItems()
        selectable.isNotEmpty() && selectable.all { it.id in selectedById }
    }

    fun isSelected(illustId: Long): Boolean = illustId in selectedById

    fun enter() {
        isActive = true
    }

    fun enterAndSelect(illust: Illust) {
        if (isBlocked(illust)) return
        isActive = true
        selectInternal(illust)
        lastInteractedId = illust.id
    }

    fun toggle(illust: Illust) {
        if (!isActive || isBlocked(illust)) return
        if (illust.id in selectedById) {
            selectedById.remove(illust.id)
            selectedOrder.remove(illust.id)
        } else {
            selectInternal(illust)
        }
        lastInteractedId = illust.id
    }

    /** 桌面端 Shift+点击 闭区间连选；锚点不在当前列表中时退化为单项切换。 */
    fun selectRange(toIllust: Illust) {
        if (!isActive || isBlocked(toIllust)) return
        val anchorId = lastInteractedId
        val items = currentSelectableItems()
        val anchorIndex = if (anchorId != null) items.indexOfFirst { it.id == anchorId } else -1
        val targetIndex = items.indexOfFirst { it.id == toIllust.id }
        if (anchorIndex == -1 || targetIndex == -1) {
            toggle(toIllust)
            return
        }
        val range = if (anchorIndex <= targetIndex) anchorIndex..targetIndex else targetIndex..anchorIndex
        for (index in range) {
            selectInternal(items[index])
        }
        lastInteractedId = toIllust.id
    }

    /** 全选当前活跃列表已加载且未屏蔽的作品。 */
    fun selectAll() {
        if (!isActive) return
        val selectable = currentSelectableItems()
        for (illust in selectable) {
            selectInternal(illust)
        }
        lastInteractedId = selectable.lastOrNull()?.id ?: lastInteractedId
    }

    fun clearSelection() {
        selectedById.clear()
        selectedOrder.clear()
        lastInteractedId = null
    }

    fun exit() {
        clearSelection()
        isActive = false
    }

    /** 冻结当前有效选中作品快照，再次复核屏蔽态并按选择顺序去重，供异步入队使用。 */
    fun snapshotForSubmit(skipUgoira: Boolean = false): List<Illust> {
        val result = ArrayList<Illust>(selectedOrder.size)
        val seen = HashSet<Long>(selectedOrder.size)
        for (id in selectedOrder) {
            if (!seen.add(id)) continue
            val illust = selectedById[id] ?: continue
            if (isBlocked(illust)) continue
            if (skipUgoira && illust.type == Type.Ugoira) continue
            result.add(illust)
        }
        return result
    }

    fun registerItemsProvider(token: Any, provider: () -> List<Illust>) {
        val existingIndex = itemsProviders.indexOfFirst { it.token == token }
        if (existingIndex >= 0) {
            itemsProviders.removeAt(existingIndex)
        }
        itemsProviders.add(ItemsProviderEntry(token, provider))
    }

    fun unregisterItemsProvider(token: Any) {
        itemsProviders.removeAll { it.token == token }
    }

    private fun selectInternal(illust: Illust) {
        if (illust.id !in selectedById) {
            selectedOrder.add(illust.id)
        }
        selectedById[illust.id] = illust
    }

    private fun currentSelectableItems(): List<Illust> {
        val raw = itemsProviders.lastOrNull()?.provider?.invoke().orEmpty()
        if (raw.isEmpty()) return emptyList()
        val seen = HashSet<Long>(raw.size)
        return raw.filter { illust ->
            seen.add(illust.id) && !isBlocked(illust)
        }
    }
}

/** 仅向允许批量下载的插画网格/单卡分支局部提供；用户 3 图预览、详情页与小说分支保持 null。 */
val LocalIllustBatchSelectionController = compositionLocalOf<IllustBatchSelectionController?> { null }

/** 仅在明确允许开启批量多选的插画子树上提供控制器，阻断无关子树继承。 */
@Composable
fun ProvideIllustBatchSelection(
    controller: IllustBatchSelectionController?,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalIllustBatchSelectionController provides controller) {
        content()
    }
}

/**
 * 在调用方 Composable 中注册当前活跃列表的已加载作品快照提供器。
 *
 * 通过 [rememberUpdatedState] 始终读取最新 lambda，避免首载前后 token 不变时捕获空列表。
 */
@Composable
fun RegisterIllustBatchItems(
    controller: IllustBatchSelectionController?,
    token: Any,
    active: Boolean = true,
    itemsProvider: () -> List<Illust>,
) {
    if (controller == null) return
    val latestProvider by rememberUpdatedState(itemsProvider)
    DisposableEffect(controller, token, active) {
        if (active) {
            controller.registerItemsProvider(token) { latestProvider() }
        } else {
            controller.unregisterItemsProvider(token)
        }
        onDispose {
            controller.unregisterItemsProvider(token)
        }
    }
}
