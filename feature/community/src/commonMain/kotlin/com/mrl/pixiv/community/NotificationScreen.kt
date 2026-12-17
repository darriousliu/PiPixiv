package com.mrl.pixiv.community

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.unfilled.Notifications
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import com.mrl.pixiv.common.compose.IllustGridSpacing
import com.mrl.pixiv.common.compose.layout.centeredColumnWidth
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.pageViewportPadding
import com.mrl.pixiv.common.compose.theme.groupContainer
import com.mrl.pixiv.common.compose.theme.groupInset
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.ui.ContentPullToRefreshBox
import com.mrl.pixiv.common.compose.ui.PagingAppendState
import com.mrl.pixiv.common.compose.ui.PagingContentState
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.compose.ui.image.LoadingImage
import com.mrl.pixiv.common.data.notification.PixivNotification
import com.mrl.pixiv.common.repository.CommunityRepository
import com.mrl.pixiv.common.repository.NotificationTarget
import com.mrl.pixiv.common.repository.requireUserInfoFlow
import com.mrl.pixiv.common.repository.resolveNotificationTarget
import com.mrl.pixiv.common.router.Destination
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.convertUtcStringToLocalDateTime
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.community_empty_notifications
import com.mrl.pixiv.strings.community_notification
import com.mrl.pixiv.strings.community_notifications
import com.mrl.pixiv.strings.community_refresh
import com.mrl.pixiv.strings.community_unknown_link
import com.mrl.pixiv.strings.community_unread_failed
import com.mrl.pixiv.strings.retry
import com.mrl.pixiv.strings.view_more
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

internal const val NOTIFICATION_TOP_BAR_TAG = "notification_top_bar"
internal const val NOTIFICATION_ROW_TAG_PREFIX = "notification_row_"
internal val NotificationListMaxWidth = 720.dp

/** 主通知中心处于双栏左栏时，解析右侧详情分支当前展示的聚合子通知 ID。 */
internal fun resolveActiveSubNotificationId(
    notificationId: Long?,
    activeDetailRoot: Destination?,
): Long? = if (notificationId == null) {
    (activeDetailRoot as? Destination.Notifications)?.notificationId
} else {
    null
}

@Composable
fun NotificationScreen(
    onViewMore: (Long, String?) -> Unit,
    modifier: Modifier = Modifier,
    notificationId: Long? = null,
    title: String? = null,
    viewModel: NotificationViewModel = koinViewModel(key = "notifications-$notificationId") {
        parametersOf(notificationId)
    },
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val notifications = viewModel.notifications.collectAsLazyPagingItems()
    val openedIds by viewModel.openedIds.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val unread by CommunityRepository.unreadState.collectAsStateWithLifecycle()
    val userInfo by requireUserInfoFlow.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    val unavailableMessage = stringResource(RStrings.community_unknown_link)
    val refresh = {
        notifications.refresh()
        viewModel.refreshUnread()
    }
    LifecycleResumeEffect(userInfo.user.id) {
        // 返回时同步服务端已读状态，但游标分页刷新只会重载第一页；
        // 列表已滚动时刷新会把位置重置到顶部，此时改由本地记录显示已打开的通知。
        if (shouldRefreshNotificationsOnResume(notifications.itemCount, listState.firstVisibleItemIndex)) {
            notifications.refresh()
        }
        viewModel.refreshUnread()
        onPauseOrDispose {}
    }
    NotificationScaffold(
        title = title?.takeIf(String::isNotBlank)
            ?: stringResource(RStrings.community_notifications),
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbar) },
        onBack = navigationManager::popBackStack,
        onRefresh = refresh,
    ) { padding ->
        ContentPullToRefreshBox(
            scrollableState = listState,
            isRefreshing = notifications.loadState.refresh is LoadState.Loading,
            hasContent = notifications.itemCount > 0,
            onRefresh = refresh,
            modifier = Modifier
                .fillMaxSize()
                .pageViewportPadding(padding),
        ) {
            NotificationList(
                listState = listState,
                bottomContentPadding = padding.calculateBottomPadding() + 24.dp,
                notificationId = notificationId,
            ) { activeSubNotificationId ->
                if (unread.accountId == userInfo.user.id && unread.failed) {
                    item(key = "unread-error") {
                        Row(
                            modifier = Modifier.centeredColumnWidth(NotificationListMaxWidth),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(RStrings.community_unread_failed),
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = viewModel::refreshUnread,
                                shapes = ButtonDefaults.shapes(),
                                contentPadding = ButtonDefaults.TextButtonContentPadding,
                            ) {
                                Text(
                                    stringResource(
                                        RStrings.retry
                                    )
                                )
                            }
                        }
                    }
                }
                if (notifications.itemCount > 0 && notifications.loadState.refresh is LoadState.Error) {
                    item(key = "refresh-state") {
                        PagingContentState(
                            loadStates = notifications.loadState,
                            itemCount = notifications.itemCount,
                            onRetry = notifications::retry,
                            modifier = Modifier.centeredColumnWidth(NotificationListMaxWidth),
                        )
                    }
                }
                items(
                    count = notifications.itemCount,
                    key = { index -> "notification-$index-${notifications.peek(index)?.id}" },
                ) { index ->
                    notifications[index]?.let { notification ->
                        Box(modifier = Modifier.centeredColumnWidth(NotificationListMaxWidth)) {
                            NotificationRow(
                                notification = notification.withLocalReadState(openedIds),
                                index = index,
                                count = notifications.itemCount,
                                onViewMore = { id, moreTitle ->
                                    viewModel.markOpened(id)
                                    onViewMore(id, moreTitle)
                                },
                                onClick = {
                                    val opened = when (val target =
                                        resolveNotificationTarget(notification.targetUrl)) {
                                        is NotificationTarget.Illust -> {
                                            navigationManager.navigateToSinglePictureScreen(target.id)
                                            true
                                        }

                                        is NotificationTarget.Novel -> {
                                            navigationManager.navigateToNovelDetailScreen(target.id)
                                            true
                                        }

                                        is NotificationTarget.User -> {
                                            navigationManager.navigateToProfileDetailScreen(target.id)
                                            true
                                        }

                                        is NotificationTarget.Web ->
                                            runCatching { uriHandler.openUri(target.url) }.isSuccess

                                        null -> false
                                    }
                                    if (opened) {
                                        viewModel.markOpened(notification.id)
                                    } else {
                                        scope.launch { snackbar.showSnackbar(unavailableMessage) }
                                    }
                                },
                                selected = activeSubNotificationId != null &&
                                    notification.viewMore != null &&
                                    notification.id == activeSubNotificationId,
                            )
                        }
                    }
                }
                if (notifications.itemCount > 0 && notifications.loadState.refresh is LoadState.NotLoading && notifications.loadState.append !is LoadState.NotLoading) {
                    item(key = "append-state") {
                        PagingAppendState(
                            loadStates = notifications.loadState,
                            itemCount = notifications.itemCount,
                            onRetry = notifications::retry,
                            modifier = Modifier.centeredColumnWidth(NotificationListMaxWidth),
                        )
                    }
                }
            }
            if (notifications.itemCount == 0) {
                PagingContentState(
                    loadStates = notifications.loadState,
                    itemCount = notifications.itemCount,
                    onRetry = notifications::retry,
                    modifier = Modifier.padding(bottom = padding.calculateBottomPadding()),
                    emptyMessage = stringResource(RStrings.community_empty_notifications),
                )
            }
        }
    }
}

/** 仅在列表停在顶部时自动刷新，避免游标分页重载第一页后丢失滚动位置。 */
internal fun shouldRefreshNotificationsOnResume(itemCount: Int, firstVisibleItemIndex: Int): Boolean =
    itemCount > 0 && firstVisibleItemIndex == 0

/** 将本地已打开的通知显示为已读，直到下次刷新拿到服务端状态。 */
internal fun PixivNotification.withLocalReadState(openedIds: Set<Long>): PixivNotification =
    if (id in openedIds) {
        copy(isRead = true, viewMore = viewMore?.copy(unreadExists = false))
    } else {
        this
    }

/**
 * 通知列表容器：外层 [LazyColumn] 保持全窗格宽以承接滚动手势和右缘 [VerticalScrollbar]，
 * 内部条目统一居中收束至 [NotificationListMaxWidth]，并按双栏右栏路由解析主通知高亮项。
 */
@Composable
internal fun NotificationList(
    listState: LazyListState,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
    notificationId: Long? = null,
    content: LazyListScope.(activeSubNotificationId: Long?) -> Unit,
) {
    val paneInfo = currentPaneLayoutInfo()
    val edgePadding = IllustGridSpacing.edgePadding(paneInfo)
    val activeSubNotificationId = resolveActiveSubNotificationId(
        notificationId = notificationId,
        activeDetailRoot = paneInfo.activeDetailRoot,
    )
    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(
                start = edgePadding,
                top = 8.dp,
                end = edgePadding,
                bottom = bottomContentPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            content(activeSubNotificationId)
        }
        VerticalScrollbar(
            state = listState,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
}

@Composable
internal fun NotificationRow(
    notification: PixivNotification,
    index: Int,
    count: Int,
    onViewMore: (Long, String?) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
) {
    val text = remember(notification.content.text) {
        notificationTextToAnnotatedString(notification.content.text)
    }
    val containerColor = when {
        selected -> MaterialTheme.colorScheme.secondaryContainer
        notification.isRead -> MaterialTheme.colorScheme.groupContainer
        else -> MaterialTheme.colorScheme.groupInset
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val secondaryTextColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .testTag("$NOTIFICATION_ROW_TAG_PREFIX${notification.id}")
            .semantics { this.selected = selected },
        shape = ListItemDefaults.segmentedShapes(index, count).shape,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val avatar = notification.content.leftImage?.takeIf(String::isNotBlank)
                if (avatar != null) {
                    LoadingImage(
                        model = avatar,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape),
                        contentScale = ContentScale.Crop,
                    )
                } else {
                    Surface(
                        shape = CircleShape,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                        contentColor = if (selected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Notifications,
                            contentDescription = null,
                            modifier = Modifier
                                .padding(12.dp)
                                .size(24.dp),
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = text.ifBlank { AnnotatedString(stringResource(RStrings.community_notification)) },
                        style = if (selected || !notification.isRead) {
                            MaterialTheme.typography.bodyMediumEmphasized
                        } else {
                            MaterialTheme.typography.bodyMedium
                        },
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (notification.createdDatetime.isNotBlank()) {
                        Text(
                            text = runCatching { convertUtcStringToLocalDateTime(notification.createdDatetime) }
                                .getOrDefault(notification.createdDatetime),
                            style = MaterialTheme.typography.labelSmall.tabularNumbers,
                            color = secondaryTextColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (!notification.isRead) {
                    UnreadNotificationIndicator()
                }
                notification.content.rightImage?.takeIf(String::isNotBlank)?.let { image ->
                    LoadingImage(
                        model = image,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(MaterialTheme.shapes.small),
                        contentScale = ContentScale.Crop,
                    )
                }
            }
            notification.viewMore?.let { more ->
                TextButton(
                    onClick = { onViewMore(notification.id, more.title.takeIf(String::isNotBlank)) },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.padding(start = 68.dp, bottom = 8.dp),
                    colors = if (selected) {
                        ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    } else {
                        ButtonDefaults.textButtonColors()
                    },
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(
                        text = more.title.ifBlank { stringResource(RStrings.view_more) },
                        modifier = Modifier.weight(1f, fill = false),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (more.unreadExists) {
                        UnreadNotificationIndicator(modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }
}

@Composable
internal fun NotificationScaffold(
    title: String,
    modifier: Modifier = Modifier,
    snackbarHost: @Composable () -> Unit = {},
    onBack: () -> Unit = {},
    onRefresh: () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(title) },
                modifier = Modifier.testTag(NOTIFICATION_TOP_BAR_TAG),
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(RStrings.back))
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.Refresh, stringResource(RStrings.community_refresh))
                    }
                },
            )
        },
        snackbarHost = snackbarHost,
    ) { padding -> content(padding) }
}
