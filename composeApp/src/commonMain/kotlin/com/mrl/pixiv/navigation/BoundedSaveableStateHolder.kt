package com.mrl.pixiv.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshots.SnapshotMutableState

/** 默认持久化到宿主 SavedState 的最大导航条目数量。 */
internal const val DEFAULT_MAX_PERSISTED_SAVEABLE_ENTRIES = 8

/** 默认持久化到宿主 SavedState 的估算 Parcel 字节上限（64 KB）。 */
internal const val DEFAULT_MAX_PERSISTED_SAVEABLE_BYTES = 64 * 1024

private const val MAX_ESTIMATE_DEPTH = 16

private class SaveableStateHolderBox {
    var holder: SaveableStateHolder? = null
}

/**
 * 创建带持久化体积上限的 [SaveableStateHolder]。
 *
 * 完整复用 Compose 官方 [rememberSaveableStateHolder] 的内存态保存与 `SavedStateRegistryOwner` 能力；
 * 仅在宿主执行 `performSave()`（如 Android `onSaveInstanceState`）时拦截写出的快照副本，
 * 按「当前栈顶 → 根页面 → 最近历史」优先级裁剪条目数量与估算字节体积，避免 Binder 事务超限
 * 引发 `TransactionTooLargeException`，同时不修改进程存活期间内存中的状态缓存。
 */
@Composable
internal fun rememberBoundedSaveableStateHolder(
    activeKeysProvider: () -> List<Any>,
    maxPersistedEntries: Int = DEFAULT_MAX_PERSISTED_SAVEABLE_ENTRIES,
    maxPersistedBytes: Int = DEFAULT_MAX_PERSISTED_SAVEABLE_BYTES,
): SaveableStateHolder {
    val parentRegistry = LocalSaveableStateRegistry.current
    val latestActiveKeys by rememberUpdatedState(activeKeysProvider)
    val boundedRegistry = remember(parentRegistry, maxPersistedEntries, maxPersistedBytes) {
        parentRegistry?.let { parent ->
            BoundedParentSaveableStateRegistry(
                delegate = parent,
                activeKeysProvider = { latestActiveKeys() },
                maxPersistedEntries = maxPersistedEntries,
                maxPersistedBytes = maxPersistedBytes,
            )
        }
    }
    return if (boundedRegistry != null) {
        val holderBox = remember(boundedRegistry) { SaveableStateHolderBox() }
        CompositionLocalProvider(LocalSaveableStateRegistry provides boundedRegistry) {
            holderBox.holder = rememberSaveableStateHolder()
        }
        requireNotNull(holderBox.holder)
    } else {
        rememberSaveableStateHolder()
    }
}

private class BoundedParentSaveableStateRegistry(
    private val delegate: SaveableStateRegistry,
    private val activeKeysProvider: () -> List<Any>,
    private val maxPersistedEntries: Int,
    private val maxPersistedBytes: Int,
) : SaveableStateRegistry {
    override fun consumeRestored(key: String): Any? = delegate.consumeRestored(key)

    override fun registerProvider(
        key: String,
        valueProvider: () -> Any?,
    ): SaveableStateRegistry.Entry = delegate.registerProvider(key) {
        val saved = valueProvider()
        @Suppress("UNCHECKED_CAST")
        val holderStates = saved as? Map<Any, Map<String, List<Any?>>>
        if (holderStates == null) {
            saved
        } else {
            trimSaveableHolderStates(
                savedStates = holderStates,
                activeKeys = activeKeysProvider(),
                maxEntries = maxPersistedEntries,
                maxBytes = maxPersistedBytes,
            ).takeIf { it.isNotEmpty() }
        }
    }

    override fun canBeSaved(value: Any): Boolean = delegate.canBeSaved(value)

    override fun performSave(): Map<String, List<Any?>> = delegate.performSave()
}

/**
 * 从 `SaveableStateHolder` 收集到的全部条目状态中筛选可持久化子集，返回新的可变映射副本而不改动原映射。
 *
 * 优先级：当前栈顶条目 → 根页面条目 → 其余仍处于返回栈中的最近条目；
 * 已不在当前返回栈中的过期条目会被直接丢弃。
 */
internal fun trimSaveableHolderStates(
    savedStates: Map<Any, Map<String, List<Any?>>>,
    activeKeys: List<Any>,
    maxEntries: Int = DEFAULT_MAX_PERSISTED_SAVEABLE_ENTRIES,
    maxBytes: Int = DEFAULT_MAX_PERSISTED_SAVEABLE_BYTES,
): MutableMap<Any, Map<String, List<Any?>>> {
    if (savedStates.isEmpty() || activeKeys.isEmpty() || maxEntries <= 0 || maxBytes <= 0) {
        return LinkedHashMap()
    }
    val prioritizedKeys = LinkedHashSet<Any>(activeKeys.size)
    prioritizedKeys.add(activeKeys.last())
    prioritizedKeys.add(activeKeys.first())
    for (index in activeKeys.lastIndex - 1 downTo 1) {
        prioritizedKeys.add(activeKeys[index])
    }

    val result = LinkedHashMap<Any, Map<String, List<Any?>>>()
    var estimatedBytes = 24
    for (key in prioritizedKeys) {
        if (result.size >= maxEntries) break
        val entryState = savedStates[key] ?: continue
        if (entryState.isEmpty()) continue
        val entryBytes = estimateParcelBytes(key) + estimateParcelBytes(entryState)
        if (estimatedBytes + entryBytes <= maxBytes) {
            result[key] = entryState
            estimatedBytes += entryBytes
        }
    }
    return result
}

/**
 * 保守估算状态对象写入 Android `Parcel` / `Bundle` 后的字节占用。
 *
 * 宁可略微高估也不低估，尤其对 `String`（UTF-16 编码）、`SnapshotMutableState` 包装载荷以及
 * `Enum` / 未知 `Serializable` 对象的序列化头部开销留足安全裕量。
 */
internal fun estimateParcelBytes(value: Any?, depth: Int = 0): Int {
    if (value == null) return 4
    if (depth >= MAX_ESTIMATE_DEPTH) return 256
    return when (value) {
        is SnapshotMutableState<*> -> 128 + estimateParcelBytes(value.value, depth + 1)
        is Boolean, is Byte, is Short, is Int, is Float, is Char -> 8
        is Long, is Double -> 12
        is String -> 12 + value.length * 2
        is CharSequence -> 12 + value.length * 2
        is ByteArray -> 12 + value.size
        is BooleanArray -> 12 + value.size * 4
        is IntArray -> 12 + value.size * 4
        is FloatArray -> 12 + value.size * 4
        is LongArray -> 12 + value.size * 8
        is DoubleArray -> 12 + value.size * 8
        is ShortArray -> 12 + value.size * 4
        is CharArray -> 12 + value.size * 4
        is Array<*> -> {
            var total = 16
            for (item in value) {
                total += estimateParcelBytes(item, depth + 1)
            }
            total
        }

        is Collection<*> -> {
            var total = 16
            for (item in value) {
                total += estimateParcelBytes(item, depth + 1)
            }
            total
        }

        is Map<*, *> -> {
            var total = 24
            for ((k, v) in value) {
                total += estimateParcelBytes(k, depth + 1)
                total += estimateParcelBytes(v, depth + 1)
            }
            total
        }

        is Enum<*> -> 256 + value.name.length * 2
        else -> 256
    }
}
