package com.mrl.pixiv.common.repository

internal class NovelTranslationProgressUnits {
    data class Units(val completed: Long, val total: Long)

    private var activeTotals = emptyMap<NovelTranslationTaskKey, Long>()
    private val finishedTotals = mutableMapOf<NovelTranslationTaskKey, Long>()
    private var finished = 0L
    private var completed = 0L

    fun update(activeTasks: List<NovelTranslationActiveTask>): Units {
        val currentTotals = activeTasks.associate { it.key to it.state.totalSourceChars.toLong() }
        for ((key, total) in activeTotals) {
            if (key !in currentTotals) {
                finishedTotals[key] = total
                finished += total
            }
        }
        for (key in currentTotals.keys) {
            // 同一篇续译时移回活跃项，避免和上次离开时的字符数一起累计。
            finished -= finishedTotals.remove(key) ?: 0L
        }
        activeTotals = currentTotals
        completed = maxOf(completed, finished + activeTasks.sumOf { it.state.completedSourceChars.toLong() })
        return Units(completed, maxOf(1L, completed, finished + currentTotals.values.sum()))
    }
}
