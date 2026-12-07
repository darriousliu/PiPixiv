package com.mrl.pixiv.common.repository

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class NovelTranslationNotificationContentTest {
    @Test
    fun singleUsesCharacterProgressAndOpensTheActiveNovel() {
        val task = activeTask()
        val content = assertNotNull(novelTranslationNotificationContent(listOf(task), null))

        assertEquals(NovelTranslationNotificationMode.SINGLE, content.mode)
        assertEquals(task, content.currentTask)
        assertEquals("7/8", content.shortText)
        assertEquals(420, content.progress)
        assertEquals(8, content.segmentCount)
    }

    @Test
    fun onlyTwoThroughTenChunksGetIndividualSegments() {
        for ((chunks, segments) in listOf(1 to 1, 2 to 2, 10 to 10, 11 to 1)) {
            val task = activeTask().let { it.copy(state = it.state.copy(completedChunks = 0, totalChunks = chunks)) }
            val content = assertNotNull(novelTranslationNotificationContent(listOf(task), null))
            assertEquals(segments, content.segmentCount, "分块数 $chunks")
        }
    }

    @Test
    fun readLaterUsesQueuePositionAndOpensTheCurrentNovel() {
        val task = activeTask(origins = setOf(NovelTranslationOrigin.READ_LATER))
        val queue = NovelReadLaterQueueProgress(completed = 2, total = 5)
        val content = assertNotNull(novelTranslationNotificationContent(listOf(task), queue))

        assertEquals(NovelTranslationNotificationMode.READ_LATER, content.mode)
        assertEquals(task, content.currentTask)
        assertEquals("3/5", content.shortText)
        assertEquals(420, content.progress)
        assertEquals(1, content.segmentCount)
    }

    @Test
    fun readLaterBetweenNovelsHasNoTargetOrDeterminateProgress() {
        val queue = NovelReadLaterQueueProgress(completed = 5, total = 5)
        val content = assertNotNull(novelTranslationNotificationContent(emptyList(), queue))

        assertEquals(NovelTranslationNotificationMode.READ_LATER, content.mode)
        assertEquals("5/5", content.shortText)
        assertNull(content.currentTask)
        assertNull(content.progress)
    }

    @Test
    fun multipleNovelsUseTheSumOfSourceCharactersAndOpenTheApp() {
        val first = activeTask(completedSourceChars = 0, totalSourceChars = 100)
        val second = activeTask(id = 2, completedSourceChars = 126, totalSourceChars = 200)
        val content = assertNotNull(novelTranslationNotificationContent(listOf(first, second), null))

        assertEquals(NovelTranslationNotificationMode.MULTIPLE, content.mode)
        assertEquals(2, content.taskCount)
        assertEquals(420, content.progress)
        assertEquals("42%", content.shortText)
        assertEquals(1, content.segmentCount)
        assertNull(content.currentTask)
    }

    @Test
    fun aReaderTaskDuringReadLaterUsesMultipleModeEvenWhenBothShareTheTask() {
        val queue = NovelReadLaterQueueProgress(completed = 0, total = 1)
        val reader = activeTask()
        val shared = reader.copy(origins = setOf(NovelTranslationOrigin.READER, NovelTranslationOrigin.READ_LATER))
        for (task in listOf(reader, shared)) {
            val content = assertNotNull(novelTranslationNotificationContent(listOf(task), queue))
            assertEquals(NovelTranslationNotificationMode.MULTIPLE, content.mode)
            assertEquals(1, content.taskCount)
            assertNull(content.currentTask)
        }
    }

    @Test
    fun idleWorkHasNoNotificationContent() {
        assertNull(novelTranslationNotificationContent(emptyList(), null))
    }

    private fun activeTask(
        id: Long = 1,
        completedSourceChars: Int = 42,
        totalSourceChars: Int = 100,
        origins: Set<NovelTranslationOrigin> = setOf(NovelTranslationOrigin.READER),
    ) = NovelTranslationActiveTask(
        key = NovelTranslationTaskKey(id, "en"),
        title = "小说 $id",
        state = NovelTranslationTaskState.Running(
            completedChunks = 7,
            totalChunks = 8,
            completedSourceChars = completedSourceChars,
            totalSourceChars = totalSourceChars,
        ),
        origins = origins,
    )
}
