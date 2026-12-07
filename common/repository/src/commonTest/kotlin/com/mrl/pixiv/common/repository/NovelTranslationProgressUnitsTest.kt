package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.repository.NovelTranslationProgressUnits.Units
import kotlin.test.Test
import kotlin.test.assertEquals

class NovelTranslationProgressUnitsTest {
    private val progress = NovelTranslationProgressUnits()

    @Test
    fun singleTaskProgressUsesSourceCharacters() {
        assertEquals(Units(0, 1), progress.update(emptyList()))
        assertEquals(Units(20, 100), progress.update(listOf(task(completed = 20))))
        assertEquals(Units(70, 100), progress.update(listOf(task(completed = 70))))
    }

    @Test
    fun nextTaskKeepsSourceCharactersFromFinishedTask() {
        progress.update(listOf(task(completed = 70)))
        assertEquals(Units(100, 100), progress.update(emptyList()))
        assertEquals(Units(110, 300), progress.update(listOf(task(id = 2, completed = 10, total = 200))))
    }

    @Test
    fun returningTaskReplacesItsFinishedTotalWithoutReducingReportedProgress() {
        progress.update(listOf(task(completed = 70)))
        progress.update(emptyList())
        val resumed = task(completed = 30, total = 80)
        assertEquals(Units(100, 100), progress.update(listOf(resumed)))
        assertEquals(Units(100, 130), progress.update(listOf(resumed, task(id = 2, completed = 10, total = 50))))
        assertEquals(Units(130, 130), progress.update(emptyList()))
    }

    private fun task(id: Long = 1, completed: Int, total: Int = 100) = NovelTranslationActiveTask(
        key = NovelTranslationTaskKey(id, "en"),
        title = "小说 $id",
        state = NovelTranslationTaskState.Running(0, 1, completed, total),
        origins = setOf(NovelTranslationOrigin.READER),
    )
}
