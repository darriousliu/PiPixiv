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

    fun progressNotification(progress: KeepAliveProgress?): Notification {
        val (title, text) = progress.resolveTextsOrDefault()

        val builder = NotificationCompat.Builder(context, PROGRESS_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification_translate)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openAppUri(progress?.deepLinkUri))
            .setDeleteIntent(action(ACTION_DISMISS))
            .addAction(0, getString(RStrings.ai_translation_stop), action(ACTION_STOP))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setRequestPromotedOngoing(true)
        val permille = progress?.progressPermille
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            val style = NotificationCompat.ProgressStyle()
            if (permille == null) {
                style.setProgressIndeterminate(true)
            } else {
                val segmentCount = progress.segmentCount.coerceAtLeast(1)
                style.setProgressSegments(
                    List(segmentCount) { index ->
                        NotificationCompat.ProgressStyle.Segment(NOVEL_TRANSLATION_NOTIFICATION_PROGRESS_MAX)
                            .setId(index + 1)
                    },
                )
                style.setProgress(permille * segmentCount)
            }
            builder.setStyle(style)
            builder.setShortCriticalText(progress?.shortText)
        } else {
            builder.setProgress(NOVEL_TRANSLATION_NOTIFICATION_PROGRESS_MAX, permille ?: 0, permille == null)
        }
        return builder.build()
    }

    fun updateProgress(progress: KeepAliveProgress): Boolean {
        if (!manager.areNotificationsEnabled()) return false
        return post(null, PROGRESS_ID, progressNotification(progress))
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

    private fun openApp(key: NovelTranslationTaskKey?): PendingIntent? =
        openAppUri(key?.let { "pixiv://novels/${it.novelId}?translation=${Uri.encode(it.targetLanguage)}" })

    private fun openAppUri(uriString: String?): PendingIntent? {
        val component = context.packageManager.getLaunchIntentForPackage(context.packageName)?.component ?: return null
        val intent = Intent(Intent.ACTION_VIEW).setComponent(component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (!uriString.isNullOrBlank()) {
            intent.data = Uri.parse(uriString)
        }
        return PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun action(action: String): PendingIntent {
        val intent = Intent(context, NovelTranslationNotificationReceiver::class.java).setAction(action)
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
    }

    private fun NovelTranslationTaskKey.notificationTag() =
        if (mode == com.mrl.pixiv.common.data.translation.NovelTranslationMode.ONLINE_AI) {
            "novel_translation_result:$novelId:$targetLanguage"
        } else {
            "novel_translation_result:$novelId:$targetLanguage:${mode.name}"
        }

    companion object {
        const val PROGRESS_ID = 2301
        private const val RESULT_ID = 2302
        private const val PAUSED_ID = 2303
        private const val PROGRESS_CHANNEL = "ai_translation_progress"
        private const val RESULT_CHANNEL = "ai_translation_result"
    }
}
