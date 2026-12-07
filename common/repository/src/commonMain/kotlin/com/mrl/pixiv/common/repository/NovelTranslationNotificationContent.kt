package com.mrl.pixiv.common.repository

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
