package com.mrl.pixiv.report

import com.mrl.pixiv.common.data.report.ReportTopic
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class ReportCommentStateTest {
    private val spam = ReportTopic(topicId = 1, topicTitle = "垃圾信息")
    private val harassment = ReportTopic(topicId = 2, topicTitle = "骚扰")

    @Test
    fun selectingTopicAfterLoadingKeepsTopics() {
        val topics = listOf(spam, harassment)
        val state = ReportCommentState().withTopics(topics).selectTopic(spam.topicId)

        assertEquals(topics, state.topicList)
        assertEquals(spam.topicId, state.selectedTopicId)
    }

    @Test
    fun refreshingTopicsKeepsSelectionWhenIdStillExists() {
        val state = ReportCommentState().withTopics(listOf(spam)).selectTopic(spam.topicId)
        val updatedTopics = listOf(harassment, spam.copy(topicTitle = "垃圾广告"))

        val refreshed = state.withTopics(updatedTopics)

        assertEquals(updatedTopics, refreshed.topicList)
        assertEquals(spam.topicId, refreshed.selectedTopicId)
    }

    @Test
    fun refreshingTopicsClearsSelectionWhenIdIsRemoved() {
        val state = ReportCommentState().withTopics(listOf(spam)).selectTopic(spam.topicId)

        val refreshed = state.withTopics(listOf(harassment))

        assertEquals(listOf(harassment), refreshed.topicList)
        assertNull(refreshed.selectedTopicId)
    }

    @Test
    fun selectingAnotherTopicChangesOnlySelectedId() {
        val state = ReportCommentState()
            .withTopics(listOf(spam, harassment))
            .selectTopic(spam.topicId)

        val updated = state.selectTopic(harassment.topicId)

        assertSame(state.topicList, updated.topicList)
        assertEquals(harassment.topicId, updated.selectedTopicId)
    }
}
