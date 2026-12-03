package com.mrl.pixiv.community

import com.mrl.pixiv.common.data.notification.NotificationViewMore
import com.mrl.pixiv.common.data.notification.PixivNotification
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class NotificationListStateTest {
    @Test
    fun refreshesOnResumeOnlyWhenListIsAtTop() {
        assertTrue(shouldRefreshNotificationsOnResume(itemCount = 30, firstVisibleItemIndex = 0))
        assertFalse(shouldRefreshNotificationsOnResume(itemCount = 30, firstVisibleItemIndex = 12))
        assertFalse(shouldRefreshNotificationsOnResume(itemCount = 0, firstVisibleItemIndex = 0))
    }

    @Test
    fun openedNotificationIsShownAsRead() {
        val notification = PixivNotification(
            id = 7,
            isRead = false,
            viewMore = NotificationViewMore(title = "more", unreadExists = true),
        )

        val shown = notification.withLocalReadState(setOf(7))

        assertTrue(shown.isRead)
        assertEquals(NotificationViewMore(title = "more", unreadExists = false), shown.viewMore)
    }

    @Test
    fun unopenedNotificationKeepsServerState() {
        val notification = PixivNotification(id = 8, isRead = false)

        assertSame(notification, notification.withLocalReadState(setOf(7)))
    }
}
