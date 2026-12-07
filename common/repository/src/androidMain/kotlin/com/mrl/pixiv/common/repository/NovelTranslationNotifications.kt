package com.mrl.pixiv.common.repository

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import co.touchlab.kermit.Logger
import com.mrl.pixiv.common.repository.NovelTranslationNotificationMode.MULTIPLE
import com.mrl.pixiv.common.repository.NovelTranslationNotificationMode.READ_LATER
import com.mrl.pixiv.common.repository.NovelTranslationNotificationMode.SINGLE
import com.mrl.pixiv.common.repository.NovelTranslationNotificationReceiver.Companion.ACTION_DISMISS
import com.mrl.pixiv.common.repository.NovelTranslationNotificationReceiver.Companion.ACTION_STOP
import com.mrl.pixiv.common.util.AppUtil.getString
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.ai_translation_notification_channel_progress
import com.mrl.pixiv.strings.ai_translation_notification_channel_progress_description
import com.mrl.pixiv.strings.ai_translation_notification_channel_result
import com.mrl.pixiv.strings.ai_translation_notification_channel_result_description
import com.mrl.pixiv.strings.ai_translation_notification_interrupted
import com.mrl.pixiv.strings.ai_translation_notification_paused_text
import com.mrl.pixiv.strings.ai_translation_notification_paused_title
import com.mrl.pixiv.strings.ai_translation_notification_read_later
import com.mrl.pixiv.strings.ai_translation_notification_read_later_current
import com.mrl.pixiv.strings.ai_translation_notification_translating
import com.mrl.pixiv.strings.ai_translation_notification_translating_multiple
import com.mrl.pixiv.strings.ai_translation_stop
import com.mrl.pixiv.strings.ai_translation_success

internal class NovelTranslationNotifications(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    fun createProgressChannel() {
        manager.createNotificationChannel(
            NotificationChannel(
                PROGRESS_CHANNEL,
                getString(RStrings.ai_translation_notification_channel_progress),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(RStrings.ai_translation_notification_channel_progress_description)
            },
        )
    }

    fun progressNotification(content: NovelTranslationNotificationContent?): Notification {
        val task = content?.currentTask
        val title: String
        val text: String?
        when (content?.mode) {
            SINGLE -> {
                val current = requireNotNull(task)
                title = current.title
                text = getString(
                    RStrings.ai_translation_notification_translating,
                    current.state.completedChunks,
                    current.state.totalChunks,
                )
            }

            READ_LATER -> {
                title = getString(
                    RStrings.ai_translation_notification_read_later,
                    requireNotNull(content.readLaterPosition),
                    requireNotNull(content.readLaterQueue).total,
                )
                text = task?.let {
                    val current = getString(RStrings.ai_translation_notification_read_later_current, it.title)
                    "$current · ${it.state.completedChunks}/${it.state.totalChunks}"
                }
            }

            MULTIPLE -> {
                title = getString(RStrings.ai_translation_notification_translating_multiple, content.taskCount)
                text = content.shortText
            }

            null -> {
                title = getString(RStrings.ai_translation_notification_channel_progress)
                text = null
            }
        }

        val builder = NotificationCompat.Builder(context, PROGRESS_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification_translate)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openApp(task?.key))
            .setDeleteIntent(action(ACTION_DISMISS))
            .addAction(0, getString(RStrings.ai_translation_stop), action(ACTION_STOP))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setRequestPromotedOngoing(true)
        val progress = content?.progress
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            val style = NotificationCompat.ProgressStyle()
            if (progress == null) {
                style.setProgressIndeterminate(true)
            } else {
                val segmentCount = content.segmentCount
                style.setProgressSegments(
                    List(segmentCount) { index ->
                        NotificationCompat.ProgressStyle.Segment(NOVEL_TRANSLATION_NOTIFICATION_PROGRESS_MAX)
                            .setId(index + 1)
                    },
                )
                style.setProgress(progress * segmentCount)
            }
            builder.setStyle(style)
            builder.setShortCriticalText(content?.shortText)
        } else {
            builder.setProgress(NOVEL_TRANSLATION_NOTIFICATION_PROGRESS_MAX, progress ?: 0, progress == null)
        }
        return builder.build()
    }

    fun updateProgress(content: NovelTranslationNotificationContent): Boolean {
        if (!manager.areNotificationsEnabled()) return false
        return post(null, PROGRESS_ID, progressNotification(content))
    }

    fun postResult(result: NovelTranslationTaskResult) {
        if (!manager.areNotificationsEnabled()) return
        val text = when (val state = result.state) {
            is NovelTranslationTaskState.Completed -> {
                if (state.fromCache) return
                getString(RStrings.ai_translation_success)
            }

            is NovelTranslationTaskState.Interrupted -> {
                if (state.reason != NovelTranslationInterruptReason.FAILED) return
                getString(RStrings.ai_translation_notification_interrupted, state.draftChunks, state.totalChunks)
            }

            is NovelTranslationTaskState.Running -> return
        }
        post(result.key.notificationTag(), RESULT_ID, resultNotification(result.title, text, result.key))
    }

    fun cancelResult(key: NovelTranslationTaskKey) {
        manager.cancel(key.notificationTag(), RESULT_ID)
    }

    fun postPaused() {
        if (!manager.areNotificationsEnabled()) return
        val notification = resultNotification(
            title = getString(RStrings.ai_translation_notification_paused_title),
            text = getString(RStrings.ai_translation_notification_paused_text),
            key = null,
        )
        post(null, PAUSED_ID, notification)
    }

    fun cancelPaused() {
        manager.cancel(PAUSED_ID)
    }

    private fun resultNotification(title: String, text: String, key: NovelTranslationTaskKey?): Notification {
        manager.createNotificationChannel(
            NotificationChannel(
                RESULT_CHANNEL,
                getString(RStrings.ai_translation_notification_channel_result),
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = getString(RStrings.ai_translation_notification_channel_result_description)
            },
        )
        return NotificationCompat.Builder(context, RESULT_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification_translate)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openApp(key))
            .setAutoCancel(true)
            .build()
    }

    // 各通知入口均在构建通知前通过 areNotificationsEnabled 检查权限。
    @SuppressLint("MissingPermission")
    private fun post(tag: String?, id: Int, notification: Notification): Boolean {
        return try {
            manager.notify(tag, id, notification)
            true
        } catch (error: SecurityException) {
            Logger.w(error, tag = "NovelTranslationNotifications") { "无法发送小说翻译通知" }
            false
        }
    }

    private fun openApp(key: NovelTranslationTaskKey?): PendingIntent? {
        val component = context.packageManager.getLaunchIntentForPackage(context.packageName)?.component ?: return null
        val intent = Intent(Intent.ACTION_VIEW).setComponent(component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (key != null) {
            intent.data = Uri.parse("pixiv://novels/${key.novelId}?translation=${Uri.encode(key.targetLanguage)}")
        }
        return PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun action(action: String): PendingIntent {
        val intent = Intent(context, NovelTranslationNotificationReceiver::class.java).setAction(action)
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
    }

    private fun NovelTranslationTaskKey.notificationTag() = "novel_translation_result:$novelId:$targetLanguage"

    companion object {
        const val PROGRESS_ID = 2301
        private const val RESULT_ID = 2302
        private const val PAUSED_ID = 2303
        private const val PROGRESS_CHANNEL = "ai_translation_progress"
        private const val RESULT_CHANNEL = "ai_translation_result"
    }
}
