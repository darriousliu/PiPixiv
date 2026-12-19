package com.mrl.pixiv.common.adaptive

import kotlin.uuid.Uuid

/**
 * 自适应主从导航栈中的单次访问记录抽象，完全解耦具体业务路由类型。
 */
interface AdaptiveNavEntryRecord<out D : Any> {
    /** 单次访问的唯一标识；即使目标参数完全一致，不同访问也拥有各自独立的标识。 */
    val entryId: String

    /** 本次访问携带的目标载荷。 */
    val destination: D

    /** 所属左侧来源栏访问的 [entryId]；独立页面或来源栏自身为 `null`。 */
    val ownerEntryId: String?
}

/**
 * 纯泛型自适应主从返回栈拓扑引擎。
 *
 * 统一封装主从归属推导、来源栏重选替换详情分支、全宽页面保留下层主从上下文、
 * 已退场条目过期回调防护，以及状态快照恢复时的拓扑合法性校验。
 */
class AdaptiveBackStackEngine<D : Any, R : AdaptiveNavEntryRecord<D>>(
    @PublishedApi internal val specOf: (D) -> PaneSpec,
    @PublishedApi internal val createRecord: (entryId: String, destination: D, ownerEntryId: String?) -> R,
    @PublishedApi internal val generateId: () -> String = { Uuid.random().toHexString() },
    private val maxHistorySize: Int = Int.MAX_VALUE,
) {
    init {
        require(maxHistorySize >= 3) { "导航栈最大深度至少需要 3 条记录（根页面与当前主从上下文）" }
    }

    /**
     * 查找给定作用域条目（[scopedEntryId]）在当前活跃栈顶上下文中的记录下标。
     * 若条目已不在当前栈顶主从上下文（例如已被替换或被上层全宽页面覆盖），返回 `-1` 以忽略过期回调。
     */
    fun activeSourceIndex(records: List<R>, scopedEntryId: String?): Int {
        if (records.isEmpty()) return -1
        if (scopedEntryId == null) return records.lastIndex
        val top = records.last()
        if (scopedEntryId != top.entryId && scopedEntryId != top.ownerEntryId) return -1
        for (index in records.lastIndex downTo 0) {
            if (records[index].entryId == scopedEntryId) return index
        }
        return -1
    }

    /** 创建无归属的独立根/全宽访问记录。 */
    fun newRootRecord(destination: D): R = createRecord(generateId(), destination, null)

    /**
     * 压入新的访问记录：
     * - 从来源栏再次选择详情时，自动替换该来源栏旧的详情分支；
     * - 打开 `preferredFullWidth` 页面时，完整保留下层双栏访问记录；
     * - 从已有详情栏继续深入时，新页面继承同一 `ownerEntryId` 留在右侧详情分支。
     */
    inline fun push(
        records: List<R>,
        scopedEntryId: String?,
        buildDestination: (entryId: String) -> D,
    ): List<R> {
        val sourceIndex = activeSourceIndex(records, scopedEntryId)
        if (scopedEntryId != null && sourceIndex < 0) return records
        val source = records.getOrNull(sourceIndex)
        val entryId = generateId()
        val destination = buildDestination(entryId)
        return appendDestination(records, sourceIndex, source, entryId, destination)
    }

    @PublishedApi
    internal fun appendDestination(
        records: List<R>,
        sourceIndex: Int,
        source: R?,
        entryId: String,
        destination: D,
    ): List<R> {
        val spec = specOf(destination)
        val ownerEntryId = when {
            spec.preferredFullWidth -> null
            source?.ownerEntryId != null && spec.canShowAsDetail -> source.ownerEntryId
            source != null && specOf(source.destination).canHostDetail &&
                spec.canShowAsDetail && !spec.preferAsSource -> source.entryId

            else -> null
        }
        // 打开全宽页保留完整前序双栏上下文；从来源栏重新选择非全宽项时替换其旧详情分支。
        val baseSize = if (
            !spec.preferredFullWidth &&
            source != null &&
            source.ownerEntryId == null &&
            records.lastOrNull()?.ownerEntryId == source.entryId
        ) {
            sourceIndex + 1
        } else {
            records.size
        }
        val next = ArrayList<R>(baseSize + 1)
        for (i in 0 until baseSize) {
            next.add(records[i])
        }
        next.add(createRecord(entryId, destination, ownerEntryId))
        return trimHistory(next)
    }

    /**
     * 执行返回出栈：
     * - 来源栏自身的返回动作会一并关闭该来源栏及其整条右侧详情分支；
     * - 根级返回或右侧详情栏自身的返回动作每次仅回退一层访问。
     */
    fun pop(records: List<R>, scopedEntryId: String?): List<R> {
        if (records.size <= 1) return records
        val sourceIndex = activeSourceIndex(records, scopedEntryId)
        if (sourceIndex < 0) return records
        val source = records[sourceIndex]
        val keepCount = if (scopedEntryId != null && source.entryId == records.last().ownerEntryId) {
            sourceIndex.coerceAtLeast(1)
        } else {
            records.lastIndex
        }
        return records.subList(0, keepCount).toList()
    }

    /** 将当前活跃条目显式复制为新的独立全宽访问（例如从右侧详情切换为全屏阅读）。 */
    fun openIndependent(records: List<R>, scopedEntryId: String?): List<R> {
        val sourceIndex = activeSourceIndex(records, scopedEntryId)
        if (sourceIndex < 0) return records
        val source = records[sourceIndex]
        val next = ArrayList<R>(records.size + 1)
        next.addAll(records)
        next.add(createRecord(generateId(), source.destination, null))
        return trimHistory(next)
    }

    /**
     * 在保持主从归属合法性的前提下将历史记录裁剪至不超过 [maxSize] 条。
     *
     * 始终保留根页面（索引 0）、当前栈顶页面以及栈顶所属的来源栏页面，
     * 优先淘汰最早被压在底部的非根历史记录，并在淘汰来源栏时一并移除其附属详情分支。
     */
    fun trimHistory(records: List<R>, maxSize: Int = maxHistorySize): List<R> {
        if (records.size <= maxSize || maxSize < 2 || records.size <= 2) return records
        val mutable = ArrayList(records)
        val topId = mutable.last().entryId
        val topOwnerId = mutable.last().ownerEntryId
        while (mutable.size > maxSize) {
            val candidate = mutable[1]
            if (candidate.entryId == topId) break
            when {
                // 索引 1 为当前活跃栈顶的所属来源栏，保留该来源栏并淘汰其最早的中间详情条目。
                candidate.entryId == topOwnerId -> {
                    if (mutable.size <= 3) break
                    mutable.removeAt(2)
                }

                // 归属于根页面的最早详情条目可直接移除，剩余同属详情仍合法挂载于根页面。
                candidate.ownerEntryId != null -> {
                    mutable.removeAt(1)
                }

                // 独立的旧来源栏/全宽页面：将其自身及紧随其后的整条附属详情分支一并移除。
                else -> {
                    var endExclusive = 2
                    while (
                        endExclusive < mutable.lastIndex &&
                        mutable[endExclusive].ownerEntryId == candidate.entryId
                    ) {
                        endExclusive++
                    }
                    mutable.subList(1, endExclusive).clear()
                }
            }
        }
        return mutable
    }

    /** 关闭指定来源栏位于当前栈顶的详情分支；若上方已存在其他全宽访问则保持原栈不变。 */
    fun closeDetailBranch(records: List<R>, ownerEntryId: String): List<R> {
        if (records.lastOrNull()?.ownerEntryId != ownerEntryId) return records
        for (index in records.lastIndex downTo 0) {
            if (records[index].entryId == ownerEntryId) {
                return if (index + 1 == records.size) records else records.subList(0, index + 1).toList()
            }
        }
        return records
    }

    /** 当来源栏内部切换内容但未压入新页面时，关闭当前上下文所属的详情分支。 */
    fun closeCurrentDetailBranch(records: List<R>, scopedEntryId: String?): List<R> {
        val sourceIndex = activeSourceIndex(records, scopedEntryId)
        if (sourceIndex < 0) return records
        val source = records[sourceIndex]
        return closeDetailBranch(records, source.ownerEntryId ?: source.entryId)
    }

    /** 校验反序列化恢复的记录列表是否满足非空、标识唯一及不跨全宽边界配对的约束。 */
    fun validateRestoredRecords(records: List<R>) {
        require(records.isNotEmpty()) { "Navigation state must contain a root entry" }
        val seenIds = HashSet<String>(records.size)
        var currentSource: R? = null
        for (record in records) {
            require(record.entryId.isNotBlank() && seenIds.add(record.entryId)) {
                "Navigation entry IDs must be non-empty and unique"
            }
            val ownerId = record.ownerEntryId
            if (ownerId == null) {
                currentSource = record
            } else {
                val source = currentSource
                require(
                    source != null &&
                        ownerId == source.entryId &&
                        specOf(source.destination).canHostDetail &&
                        specOf(record.destination).canShowAsDetail
                ) {
                    "A detail must belong to its preceding source without crossing a full-width entry"
                }
            }
        }
    }
}
