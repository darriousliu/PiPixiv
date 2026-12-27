package com.mrl.pixiv.setting.download

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mrl.pixiv.common.compose.rememberThrottleClick
import com.mrl.pixiv.common.compose.theme.groupInset
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.ui.MetaPill
import com.mrl.pixiv.common.compose.ui.PillFilterChip
import com.mrl.pixiv.common.datasource.local.entity.DownloadEntity
import com.mrl.pixiv.common.datasource.local.entity.DownloadStatus
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.setting.components.settingSegmentColors
import com.mrl.pixiv.strings.artwork_download_page
import com.mrl.pixiv.strings.cancel
import com.mrl.pixiv.strings.confirm
import com.mrl.pixiv.strings.delete
import com.mrl.pixiv.strings.download_group_collapse
import com.mrl.pixiv.strings.download_group_completed_progress
import com.mrl.pixiv.strings.download_group_delete
import com.mrl.pixiv.strings.download_group_delete_confirm_message
import com.mrl.pixiv.strings.download_group_delete_confirm_title
import com.mrl.pixiv.strings.download_group_expand
import com.mrl.pixiv.strings.download_group_failed_count
import com.mrl.pixiv.strings.download_group_filter_all
import com.mrl.pixiv.strings.download_group_filter_failed
import com.mrl.pixiv.strings.download_group_retry_failed
import com.mrl.pixiv.strings.download_group_total_pages
import com.mrl.pixiv.strings.download_group_view_work
import com.mrl.pixiv.strings.more
import com.mrl.pixiv.strings.retry
import com.mrl.pixiv.strings.status_completed
import com.mrl.pixiv.strings.status_failed
import org.jetbrains.compose.resources.stringResource

/** 窄卡片宽度阈值：低于此宽度时将右侧双动作按钮改为纵排，避免挤压标题与状态胶囊。 */
private val CompactGroupHeaderThreshold = 340.dp

/**
 * 多页作品下载分组的汇总头卡片：
 * - 点击整行或展开箭头切换展开/收起；
 * - 点击左侧封面跳转到作品详情页；
 * - 窄屏下右侧双按钮自动纵排，防止 320dp 与大字体下文字被挤压截断。
 */
@Composable
internal fun DownloadWorkGroupHeader(
    group: DownloadWorkGroup,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onOpenWork: () -> Unit,
    onRetryFailed: () -> Unit,
    onRequestDeleteGroup: () -> Unit,
    modifier: Modifier = Modifier,
    segmentCount: Int = 1,
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
    )
    val openWorkAction = rememberThrottleClick(onClick = onOpenWork)
    val viewWorkLabel = stringResource(RStrings.download_group_view_work)

    SegmentedListItem(
        onClick = onToggleExpand,
        modifier = modifier.fillMaxWidth(),
        shapes = ListItemDefaults.segmentedShapes(0, segmentCount),
        colors = settingSegmentColors(),
        contentPadding = PaddingValues(0.dp),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val stackActionsVertically = maxWidth < CompactGroupHeaderThreshold
            Box(modifier = Modifier.fillMaxWidth()) {
                // 前景行决定整张卡片的自然高度，避免 IntrinsicSize 限制 FlowRow 在窄屏大字下换行。
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 88.dp)
                        .padding(start = 80.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = group.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = group.userName,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        DownloadWorkGroupSummary(group = group)
                    }

                    DownloadWorkGroupActions(
                        group = group,
                        expanded = expanded,
                        chevronRotation = chevronRotation,
                        stackVertically = stackActionsVertically,
                        onToggleExpand = onToggleExpand,
                        onOpenWork = openWorkAction,
                        onRetryFailed = onRetryFailed,
                        onRequestDeleteGroup = onRequestDeleteGroup,
                    )
                }

                // 左侧封面贴合卡片实测高度，点击仅跳转到作品详情页。
                Box(
                    modifier = Modifier
                        .matchParentSize(),
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(80.dp)
                            .fillMaxHeight()
                            .clickable(
                                role = Role.Button,
                                onClickLabel = viewWorkLabel,
                                onClick = openWorkAction,
                            )
                            .semantics { contentDescription = viewWorkLabel },
                    ) {
                        AsyncImage(
                            model = group.coverThumbnailUrl,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            placeholder = ColorPainter(MaterialTheme.colorScheme.groupInset),
                            error = ColorPainter(MaterialTheme.colorScheme.groupInset),
                            contentScale = ContentScale.Crop,
                        )
                        MetaPill(
                            text = group.items.size.toString(),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(6.dp),
                            leadingIcon = Icons.Rounded.FileCopy,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadWorkGroupSummary(
    group: DownloadWorkGroup,
    modifier: Modifier = Modifier,
) {
    val totalCount = group.items.size
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        when (group.status) {
            DownloadGroupStatus.RUNNING -> {
                LinearWavyProgressIndicator(
                    progress = { group.aggregateProgress },
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    MetaPill(
                        text = stringResource(
                            RStrings.download_group_completed_progress,
                            group.completedCount,
                            totalCount,
                        ),
                        containerColor = MaterialTheme.colorScheme.groupInset,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        tabular = true,
                    )
                    if (group.failedCount > 0) {
                        MetaPill(
                            text = stringResource(RStrings.download_group_failed_count, group.failedCount),
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            tabular = true,
                        )
                    }
                }
            }

            DownloadGroupStatus.COMPLETED -> {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = stringResource(RStrings.status_completed),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    MetaPill(
                        text = stringResource(RStrings.download_group_total_pages, totalCount),
                        containerColor = MaterialTheme.colorScheme.groupInset,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        tabular = true,
                    )
                }
            }

            DownloadGroupStatus.PARTIAL_FAILED -> {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Error,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.error,
                    )
                    MetaPill(
                        text = stringResource(
                            RStrings.download_group_completed_progress,
                            group.completedCount,
                            totalCount,
                        ),
                        containerColor = MaterialTheme.colorScheme.groupInset,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        tabular = true,
                    )
                    MetaPill(
                        text = stringResource(RStrings.download_group_failed_count, group.failedCount),
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        tabular = true,
                    )
                }
            }

            DownloadGroupStatus.FAILED -> {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Error,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.error,
                        )
                        Text(
                            text = stringResource(RStrings.status_failed),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    MetaPill(
                        text = stringResource(RStrings.download_group_total_pages, totalCount),
                        containerColor = MaterialTheme.colorScheme.groupInset,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        tabular = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun DownloadWorkGroupActions(
    group: DownloadWorkGroup,
    expanded: Boolean,
    chevronRotation: Float,
    stackVertically: Boolean,
    onToggleExpand: () -> Unit,
    onOpenWork: () -> Unit,
    onRetryFailed: () -> Unit,
    onRequestDeleteGroup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val expandButton: @Composable () -> Unit = {
        IconButton(
            onClick = onToggleExpand,
            shapes = IconButtonDefaults.shapes(),
        ) {
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = stringResource(
                    if (expanded) RStrings.download_group_collapse else RStrings.download_group_expand,
                ),
                modifier = Modifier.rotate(chevronRotation),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    val moreButton: @Composable () -> Unit = {
        Box {
            IconButton(
                onClick = { menuExpanded = true },
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = stringResource(RStrings.more),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenuPopup(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                val primaryActionsCount = if (group.failedCount > 0) 2 else 1
                DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 2)) {
                    var idx = 0
                    if (group.failedCount > 0) {
                        DropdownMenuItem(
                            text = { Text(stringResource(RStrings.download_group_retry_failed)) },
                            leadingIcon = {
                                Icon(imageVector = Icons.Rounded.Refresh, contentDescription = null)
                            },
                            onClick = {
                                menuExpanded = false
                                onRetryFailed()
                            },
                            shape = MenuDefaults.itemShape(idx++, primaryActionsCount).shape,
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(RStrings.download_group_view_work)) },
                        leadingIcon = {
                            Icon(imageVector = Icons.Rounded.Visibility, contentDescription = null)
                        },
                        onClick = {
                            menuExpanded = false
                            onOpenWork()
                        },
                        shape = MenuDefaults.itemShape(idx, primaryActionsCount).shape,
                    )
                }
                DropdownMenuGroup(shapes = MenuDefaults.groupShape(1, 2)) {
                    DropdownMenuItem(
                        text = { Text(stringResource(RStrings.download_group_delete)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onRequestDeleteGroup()
                        },
                        shape = MenuDefaults.itemShape(0, 1).shape,
                    )
                }
            }
        }
    }

    if (stackVertically) {
        Column(
            modifier = modifier.padding(end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            expandButton()
            moreButton()
        }
    } else {
        Row(
            modifier = modifier.padding(end = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            expandButton()
            moreButton()
        }
    }
}

/** 展开多页作品后用于切换「全部页 / 仅看失败页」的子筛选条。 */
@Composable
internal fun DownloadGroupPageFilterRow(
    failedCount: Int,
    failedOnly: Boolean,
    onFailedOnlyChange: (Boolean) -> Unit,
    segmentIndex: Int,
    segmentCount: Int,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = ListItemDefaults.segmentedShapes(segmentIndex, segmentCount).shape,
        color = MaterialTheme.colorScheme.groupInset,
    ) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            PillFilterChip(
                selected = !failedOnly,
                onClick = { onFailedOnlyChange(false) },
                label = stringResource(RStrings.download_group_filter_all),
            )
            PillFilterChip(
                selected = failedOnly,
                onClick = { onFailedOnlyChange(true) },
                label = stringResource(RStrings.download_group_filter_failed, failedCount),
            )
        }
    }
}

/** 展开多页作品后的单个虚拟化子页条目。 */
@Composable
internal fun DownloadGroupPageRow(
    item: DownloadEntity,
    segmentIndex: Int,
    segmentCount: Int,
    onRetry: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val subColors = ListItemDefaults.segmentedColors(
        containerColor = MaterialTheme.colorScheme.groupInset,
        disabledContainerColor = MaterialTheme.colorScheme.groupInset,
    )
    SegmentedListItem(
        modifier = modifier.fillMaxWidth(),
        shapes = ListItemDefaults.segmentedShapes(segmentIndex, segmentCount),
        colors = subColors,
        contentPadding = PaddingValues(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AsyncImage(
                model = item.thumbnailUrl,
                contentDescription = null,
                modifier = Modifier
                    .size(40.dp)
                    .clip(MaterialTheme.shapes.small),
                placeholder = ColorPainter(MaterialTheme.colorScheme.surfaceContainerHighest),
                error = ColorPainter(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentScale = ContentScale.Crop,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(RStrings.artwork_download_page, item.index + 1),
                    style = MaterialTheme.typography.titleSmall.tabularNumbers,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                DownloadItemStatus(item = item)
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (item.status == DownloadStatus.FAILED.value) {
                    IconButton(
                        onClick = onRetry,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(RStrings.retry),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(
                    onClick = onDelete,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = stringResource(RStrings.delete),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** 多页作品整组删除确认弹窗。 */
@Composable
internal fun DeleteDownloadGroupDialog(
    group: DownloadWorkGroup,
    onConfirm: () -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        title = { Text(stringResource(RStrings.download_group_delete_confirm_title)) },
        text = {
            Text(stringResource(RStrings.download_group_delete_confirm_message, group.items.size))
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) {
                Text(stringResource(RStrings.confirm))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismissRequest,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) {
                Text(stringResource(RStrings.cancel))
            }
        },
    )
}
