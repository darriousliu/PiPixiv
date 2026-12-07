package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.util.AppUtil.getString
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.ai_translation_notification_paused_text
import com.mrl.pixiv.strings.ai_translation_notification_paused_title
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNUserNotificationCenter

internal class IosNovelTranslationNotifications {
    private val center = UNUserNotificationCenter.currentNotificationCenter()

    fun postPaused() {
        val content = UNMutableNotificationContent().apply {
            setTitle(getString(RStrings.ai_translation_notification_paused_title))
            setBody(getString(RStrings.ai_translation_notification_paused_text))
        }
        val request = UNNotificationRequest.requestWithIdentifier(PAUSED_ID, content, trigger = null)
        center.addNotificationRequest(request, withCompletionHandler = null)
    }

    fun cancelPaused() {
        val identifiers = listOf(PAUSED_ID)
        center.removeDeliveredNotificationsWithIdentifiers(identifiers)
        center.removePendingNotificationRequestsWithIdentifiers(identifiers)
    }

    private companion object {
        const val PAUSED_ID = "novel_translation_paused"
    }
}
