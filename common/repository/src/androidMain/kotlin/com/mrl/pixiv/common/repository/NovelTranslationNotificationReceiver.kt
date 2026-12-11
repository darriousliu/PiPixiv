package com.mrl.pixiv.common.repository

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.koin.core.component.KoinComponent
import org.koin.core.component.get

class NovelTranslationNotificationReceiver : BroadcastReceiver(), KoinComponent {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_STOP -> get<KeepAliveCoordinatorRegistry>().stopAllFromNotification()
            ACTION_DISMISS -> get<AndroidBackgroundTaskHost>().onProgressDismissed()
        }
    }

    internal companion object {
        const val ACTION_STOP = "com.mrl.pixiv.novel_translation.STOP"
        const val ACTION_DISMISS = "com.mrl.pixiv.novel_translation.DISMISS"
    }
}
