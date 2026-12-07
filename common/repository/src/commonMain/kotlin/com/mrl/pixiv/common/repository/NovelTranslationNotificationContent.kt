package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.util.AppUtil.getString
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.ai_translation_notification_channel_progress
import com.mrl.pixiv.strings.ai_translation_notification_read_later
import com.mrl.pixiv.strings.ai_translation_notification_read_later_current
import com.mrl.pixiv.strings.ai_translation_notification_translating
import com.mrl.pixiv.strings.ai_translation_notification_translating_multiple

internal const val NOVEL_TRANSLATION_NOTIFICATION_PROGRESS_MAX = 1000

internal enum class NovelTranslationNotificationMode { SINGLE, READ_LATER, MULTIPLE }

internal data class NovelTranslationNotificationContent(
    val mode: NovelTranslationNotificationMode,
    val currentTask: NovelTranslationActiveTask?,
    val taskCount: Int,
    val readLaterQueue: NovelReadLaterQueueProgress?,
    val progress: Int?,
    val segmentCount: Int,
) {
    val readLaterPosition: Int?
        get() = readLaterQueue?.let { if (it.completed < it.total) it.completed + 1 else it.total }

    val shortText: String?
        get() = when (mode) {
            NovelTranslationNotificationMode.SINGLE -> currentTask?.state?.let {
                "${it.completedChunks}/${it.totalChunks}"
            }
            NovelTranslationNotificationMode.READ_LATER -> readLaterQueue?.let {
                "$readLaterPosition/${it.total}"
            }
            NovelTranslationNotificationMode.MULTIPLE -> progress?.let { "${it / 10}%" }
        }
}

internal data class NovelTranslationNotificationTexts(val title: String, val text: String?)

internal fun NovelTranslationNotificationContent?.texts(): NovelTranslationNotificationTexts = when (this?.mode) {
    NovelTranslationNotificationMode.SINGLE -> {
        val task = requireNotNull(currentTask)
        NovelTranslationNotificationTexts(
            title = task.title,
            text = getString(
                RStrings.ai_translation_notification_translating,
                task.state.completedChunks,
                task.state.totalChunks,
            ),
        )
    }

    NovelTranslationNotificationMode.READ_LATER -> NovelTranslationNotificationTexts(
        title = getString(
            RStrings.ai_translation_notification_read_later,
            requireNotNull(readLaterPosition),
            requireNotNull(readLaterQueue).total,
        ),
        text = currentTask?.let {
            val current = getString(RStrings.ai_translation_notification_read_later_current, it.title)
            "$current · ${it.state.completedChunks}/${it.state.totalChunks}"
        },
    )

    NovelTranslationNotificationMode.MULTIPLE -> NovelTranslationNotificationTexts(
        title = getString(RStrings.ai_translation_notification_translating_multiple, taskCount),
        text = shortText,
    )

    null -> NovelTranslationNotificationTexts(
        title = getString(RStrings.ai_translation_notification_channel_progress),
        text = null,
    )
}

internal fun novelTranslationNotificationContent(
    activeTasks: List<NovelTranslationActiveTask>,
    readLaterQueue: NovelReadLaterQueueProgress?,
): NovelTranslationNotificationContent? {
    if (activeTasks.isEmpty() && readLaterQueue == null) return null

    val mode = when {
        readLaterQueue == null && activeTasks.size == 1 -> NovelTranslationNotificationMode.SINGLE
        readLaterQueue != null && activeTasks.size <= 1 &&
            activeTasks.all { it.origins == setOf(NovelTranslationOrigin.READ_LATER) } ->
            NovelTranslationNotificationMode.READ_LATER
        else -> NovelTranslationNotificationMode.MULTIPLE
    }
    val totalSourceChars = activeTasks.sumOf { it.state.totalSourceChars.toLong() }
    val progress = if (totalSourceChars > 0) {
        val completedSourceChars = activeTasks.sumOf { it.state.completedSourceChars.toLong() }
        (completedSourceChars * NOVEL_TRANSLATION_NOTIFICATION_PROGRESS_MAX / totalSourceChars)
            .coerceIn(0, NOVEL_TRANSLATION_NOTIFICATION_PROGRESS_MAX.toLong())
            .toInt()
    } else {
        null
    }
    val currentTask = activeTasks.singleOrNull()?.takeUnless { mode == NovelTranslationNotificationMode.MULTIPLE }
    val segmentCount = currentTask?.state?.totalChunks?.takeIf {
        mode == NovelTranslationNotificationMode.SINGLE && it in 2..10
    } ?: 1
    return NovelTranslationNotificationContent(
        mode = mode,
        currentTask = currentTask,
        taskCount = activeTasks.size,
        readLaterQueue = readLaterQueue,
        progress = progress,
        segmentCount = segmentCount,
    )
}
