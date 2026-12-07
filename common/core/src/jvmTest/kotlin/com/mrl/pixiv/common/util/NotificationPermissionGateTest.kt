package com.mrl.pixiv.common.util

import kotlin.test.Test
import kotlin.test.assertEquals

class NotificationPermissionGateTest {
    @Test
    fun requestDoesNotChangeResolvedPermission() {
        assertEquals(
            NotificationPermissionState.REQUESTED,
            nextNotificationPermissionState(NotificationPermissionState.UNDETERMINED),
        )
        assertEquals(
            NotificationPermissionState.DENIED,
            nextNotificationPermissionState(NotificationPermissionState.DENIED),
        )
        assertEquals(
            NotificationPermissionState.GRANTED,
            nextNotificationPermissionState(NotificationPermissionState.GRANTED),
        )
    }
}
