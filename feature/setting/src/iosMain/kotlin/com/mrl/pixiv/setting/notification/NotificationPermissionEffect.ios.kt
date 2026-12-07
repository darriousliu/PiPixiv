package com.mrl.pixiv.setting.notification

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.mrl.pixiv.common.util.NotificationPermissionGate
import com.mrl.pixiv.common.util.NotificationPermissionState
import kotlinx.cinterop.ExperimentalForeignApi
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNAuthorizationStatusAuthorized
import platform.UserNotifications.UNAuthorizationStatusDenied
import platform.UserNotifications.UNAuthorizationStatusEphemeral
import platform.UserNotifications.UNAuthorizationStatusNotDetermined
import platform.UserNotifications.UNAuthorizationStatusProvisional
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun NotificationPermissionEffect() {
    val state by NotificationPermissionGate.state.collectAsState()
    LaunchedEffect(state) {
        if (state != NotificationPermissionState.REQUESTED) return@LaunchedEffect

        val center = UNUserNotificationCenter.currentNotificationCenter()
        val mainQueue = dispatch_get_main_queue()
        center.getNotificationSettingsWithCompletionHandler { settings ->
            dispatch_async(mainQueue) {
                when (settings?.authorizationStatus) {
                    UNAuthorizationStatusAuthorized,
                    UNAuthorizationStatusProvisional,
                    UNAuthorizationStatusEphemeral,
                        -> NotificationPermissionGate.resolve(granted = true)

                    UNAuthorizationStatusDenied -> NotificationPermissionGate.resolve(granted = false)
                    UNAuthorizationStatusNotDetermined -> center.requestAuthorizationWithOptions(
                        UNAuthorizationOptionAlert or UNAuthorizationOptionSound,
                    ) { granted, _ ->
                        dispatch_async(mainQueue) { NotificationPermissionGate.resolve(granted) }
                    }

                    else -> NotificationPermissionGate.resolve(granted = false)
                }
            }
        }
    }
}
