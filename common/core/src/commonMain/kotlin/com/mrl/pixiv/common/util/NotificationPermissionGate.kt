package com.mrl.pixiv.common.util

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class NotificationPermissionState {
    UNDETERMINED,
    REQUESTED,
    GRANTED,
    DENIED,
}

/** 在当前进程内记录通知权限请求及其结果。 */
object NotificationPermissionGate {
    private val mutableState = MutableStateFlow(NotificationPermissionState.UNDETERMINED)

    val state = mutableState.asStateFlow()

    fun request() {
        mutableState.update(::nextNotificationPermissionState)
    }

    fun resolve(granted: Boolean) {
        mutableState.value = if (granted) {
            NotificationPermissionState.GRANTED
        } else {
            NotificationPermissionState.DENIED
        }
    }
}

internal fun nextNotificationPermissionState(
    current: NotificationPermissionState,
): NotificationPermissionState = when (current) {
    NotificationPermissionState.UNDETERMINED, NotificationPermissionState.REQUESTED ->
        NotificationPermissionState.REQUESTED
    NotificationPermissionState.GRANTED, NotificationPermissionState.DENIED -> current
}
