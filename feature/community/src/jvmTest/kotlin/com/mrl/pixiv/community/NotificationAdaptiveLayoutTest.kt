package com.mrl.pixiv.community

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.layout.LocalPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneRole
import com.mrl.pixiv.common.compose.layout.centeredColumnWidth
import com.mrl.pixiv.common.compose.layout.pageViewportPadding
import com.mrl.pixiv.common.data.notification.NotificationContent
import com.mrl.pixiv.common.data.notification.NotificationViewMore
import com.mrl.pixiv.common.data.notification.PixivNotification
import com.mrl.pixiv.common.router.Destination
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds

/**
 * 验证通知中心顶栏全宽、720dp 列表居中收束以及双栏模式下当前展开子通知母项的左栏高亮。
 */
@OptIn(ExperimentalTestApi::class)
class NotificationAdaptiveLayoutTest {
    private val sampleNotifications = listOf(
        PixivNotification(
            id = 901L,
            createdDatetime = "2026-12-16T08:00:00+00:00",
            isRead = false,
            content = NotificationContent(text = "藤原あき 等 12 人收藏了你的作品《星海列车》"),
            viewMore = NotificationViewMore(title = "查看更多", unreadExists = true),
        ),
        PixivNotification(
            id = 902L,
            createdDatetime = "2026-12-16T07:30:00+00:00",
            isRead = true,
            content = NotificationContent(text = "望月けい 等 5 人关注了你"),
            viewMore = NotificationViewMore(title = "查看更多", unreadExists = false),
        ),
        PixivNotification(
            id = 903L,
            createdDatetime = "2026-12-16T06:00:00+00:00",
            isRead = true,
            content = NotificationContent(text = "系统通知：作品投稿活动已开始"),
            viewMore = null,
        ),
    )

    @Test
    fun resolvesActiveSubNotificationIdOnlyForMainList() {
        val subDestination = Destination.Notifications(notificationId = 901L, title = "查看更多")
        assertEquals(901L, resolveActiveSubNotificationId(notificationId = null, activeDetailRoot = subDestination))
        assertNull(resolveActiveSubNotificationId(notificationId = null, activeDetailRoot = Destination.Notifications()))
        assertNull(resolveActiveSubNotificationId(notificationId = null, activeDetailRoot = Destination.ProfileDetail(1L)))
        assertNull(resolveActiveSubNotificationId(notificationId = 901L, activeDetailRoot = subDestination))
    }

    @Test
    fun widePaneKeepsFullWidthTopBarCenters720dpRowsAndHighlightsActiveSubParentInSplit() =
        runDesktopComposeUiTest(width = 1280, height = 800, testTimeout = 30.seconds) {
            var paneWidth by mutableStateOf(1280.dp)
            var isSplit by mutableStateOf(false)
            var activePayloads by mutableStateOf<List<Any>>(emptyList())
            val listState = LazyListState()

            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalPaneLayoutInfo provides PaneLayoutInfo(
                        size = DpSize(paneWidth, 800.dp),
                        role = if (isSplit) PaneRole.Source else PaneRole.Single,
                        isSplit = isSplit,
                        activeDetailPayloads = activePayloads,
                    ),
                ) {
                    MaterialExpressiveTheme {
                        NotificationScaffold(
                            title = "通知中心",
                            modifier = Modifier
                                .width(paneWidth)
                                .fillMaxSize(),
                        ) { padding ->
                            NotificationList(
                                listState = listState,
                                bottomContentPadding = padding.calculateBottomPadding() + 24.dp,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pageViewportPadding(padding),
                            ) { activeSubNotificationId ->
                                items(sampleNotifications.size) { index ->
                                    val item = sampleNotifications[index]
                                    Box(modifier = Modifier.centeredColumnWidth(NotificationListMaxWidth)) {
                                        NotificationRow(
                                            notification = item,
                                            index = index,
                                            count = sampleNotifications.size,
                                            onViewMore = { _, _ -> },
                                            onClick = {},
                                            selected = activeSubNotificationId != null &&
                                                item.viewMore != null &&
                                                item.id == activeSubNotificationId,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 1. 1280dp 宽屏单栏：TopAppBar 保持全宽，通知卡片收束至 720dp 居中且无高亮。
            waitForIdle()
            val wideTopBar = onNodeWithTag(NOTIFICATION_TOP_BAR_TAG).getUnclippedBoundsInRoot()
            assertEquals(1280.dp, wideTopBar.right - wideTopBar.left, "宽屏 TopAppBar 应占满窗格宽度")
            val wideRow = onNodeWithTag("${NOTIFICATION_ROW_TAG_PREFIX}901").getUnclippedBoundsInRoot()
            assertEquals(NotificationListMaxWidth, wideRow.right - wideRow.left, "宽屏通知卡片宽度应上限为 720dp")
            assertEquals(280.dp, wideRow.left, "1280dp 下 720dp 通知卡片应水平居中")
            onNodeWithTag("${NOTIFICATION_ROW_TAG_PREFIX}901").assertIsNotSelected()

            // 2. 440dp 双栏左栏打开子通知 901：卡片填满扣除 16dp 边距后的左栏宽度，且仅 901 高亮。
            runOnIdle {
                paneWidth = 440.dp
                isSplit = true
                activePayloads = listOf(Destination.Notifications(notificationId = 901L, title = "查看更多"))
            }
            waitForIdle()
            val splitRow = onNodeWithTag("${NOTIFICATION_ROW_TAG_PREFIX}901").getUnclippedBoundsInRoot()
            assertEquals(440.dp - 32.dp, splitRow.right - splitRow.left, "440dp 分栏左栏应铺满扣除 16dp 边距后的宽度")
            onNodeWithTag("${NOTIFICATION_ROW_TAG_PREFIX}901").assertIsSelected()
            onNodeWithTag("${NOTIFICATION_ROW_TAG_PREFIX}902").assertIsNotSelected()
            onNodeWithTag("${NOTIFICATION_ROW_TAG_PREFIX}903").assertIsNotSelected()

            // 3. 切换右栏子通知至 902：左栏高亮随之迁移至 902。
            runOnIdle {
                activePayloads = listOf(Destination.Notifications(notificationId = 902L, title = "查看更多"))
            }
            waitForIdle()
            onNodeWithTag("${NOTIFICATION_ROW_TAG_PREFIX}901").assertIsNotSelected()
            onNodeWithTag("${NOTIFICATION_ROW_TAG_PREFIX}902").assertIsSelected()
        }
}
