package com.mrl.pixiv.setting.block

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlexAlignItems
import androidx.compose.foundation.layout.FlexBox
import androidx.compose.foundation.layout.FlexDirection
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.unfilled.Cloud
import androidx.compose.material.icons.rounded.unfilled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.compose.layout.SingleColumnWidths
import com.mrl.pixiv.common.compose.layout.pageViewportPadding
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.ui.ContentEmptyState
import com.mrl.pixiv.common.compose.ui.ContentErrorState
import com.mrl.pixiv.common.compose.ui.ContentLoadingState
import com.mrl.pixiv.common.compose.ui.ContentPullToRefreshBox
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.compose.ui.image.UserAvatar
import com.mrl.pixiv.common.data.mute.MutedResp
import com.mrl.pixiv.common.data.mute.MutedTag
import com.mrl.pixiv.common.data.mute.MutedUser
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.setting.components.SettingSectionTitle
import com.mrl.pixiv.setting.components.SettingTextFieldDialog
import com.mrl.pixiv.setting.components.settingSegmentColors
import com.mrl.pixiv.strings.block_add_tag
import com.mrl.pixiv.strings.block_add_user
import com.mrl.pixiv.strings.block_tags
import com.mrl.pixiv.strings.block_user
import com.mrl.pixiv.strings.cancel
import com.mrl.pixiv.strings.cloud_mute_description
import com.mrl.pixiv.strings.cloud_mute_import
import com.mrl.pixiv.strings.cloud_mute_imported
import com.mrl.pixiv.strings.cloud_mute_input_hint
import com.mrl.pixiv.strings.cloud_mute_quota
import com.mrl.pixiv.strings.cloud_mute_refresh
import com.mrl.pixiv.strings.cloud_mute_remove
import com.mrl.pixiv.strings.cloud_mute_remove_description
import com.mrl.pixiv.strings.cloud_mute_saved_refresh_failed
import com.mrl.pixiv.strings.cloud_mute_tag
import com.mrl.pixiv.strings.cloud_mute_title
import com.mrl.pixiv.strings.cloud_mute_user_id
import com.mrl.pixiv.strings.confirm
import com.mrl.pixiv.strings.no_blocked_items
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

private val CloudMuteLeadingSize = 40.dp
private val CloudMuteMediumPaddingBreakpoint = 600.dp
private val CloudMuteColumnGap = 16.dp

/** 切换为「左屏蔽用户 + 右屏蔽标签」对称双列的最小可用窗格宽度。 */
internal val CloudMuteDualColumnBreakpoint = 720.dp

/** 双列态下外层居中容器的最大舒适宽度。 */
internal val CloudMuteWideMaxWidth = 960.dp

internal const val CLOUD_MUTE_TOP_BAR_TAG = "cloud_mute_top_bar"
internal const val CLOUD_MUTE_OVERVIEW_TAG = "cloud_mute_overview"
internal const val CLOUD_MUTE_USERS_SECTION_TAG = "cloud_mute_users_section"
internal const val CLOUD_MUTE_TAGS_SECTION_TAG = "cloud_mute_tags_section"

@Composable
fun CloudMuteScreen(
    modifier: Modifier = Modifier,
    viewModel: CloudMuteViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigation = currentNavigationManager()
    var addKind by rememberSaveable { mutableStateOf<CloudMuteInputKind?>(null) }
    var removeUserId by rememberSaveable { mutableStateOf<Long?>(null) }
    var removeTag by rememberSaveable { mutableStateOf<String?>(null) }

    CloudMutePage(
        state = state,
        onBack = navigation::popBackStack,
        onRefresh = viewModel::refresh,
        onAdd = { addKind = it },
        onImport = viewModel::importToLocal,
        onRemoveUser = { removeUserId = it },
        onRemoveTag = { removeTag = it },
        modifier = modifier,
    )

    addKind?.let { kind ->
        CloudMuteAddDialog(
            kind = kind,
            state = state,
            onConfirm = {
                viewModel.add(kind, it)
                addKind = null
            },
            onDismiss = { addKind = null },
        )
    }

    if (removeUserId != null || removeTag != null) {
        val dismiss = {
            removeUserId = null
            removeTag = null
        }
        AlertDialog(
            onDismissRequest = dismiss,
            title = { Text(stringResource(RStrings.cloud_mute_remove)) },
            text = {
                Text(
                    stringResource(
                        RStrings.cloud_mute_remove_description,
                        removeTag ?: removeUserId.toString(),
                    )
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !state.busy && state.data != null,
                    onClick = {
                        removeUserId?.let(viewModel::removeUser)
                        removeTag?.let(viewModel::removeTag)
                        dismiss()
                    },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) { Text(stringResource(RStrings.confirm)) }
            },
            dismissButton = {
                TextButton(
                    onClick = dismiss,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) { Text(stringResource(RStrings.cancel)) }
            },
        )
    }
}

@Composable
internal fun CloudMuteAddDialog(
    kind: CloudMuteInputKind,
    state: CloudMuteState,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val isUser = kind == CloudMuteInputKind.User
    val inputError = stringResource(RStrings.cloud_mute_input_hint)
    SettingTextFieldDialog(
        title = cloudMuteAddTitle(kind),
        initialValue = "",
        onConfirm = onConfirm,
        onDismissRequest = onDismiss,
        supportingText = stringResource(if (isUser) RStrings.cloud_mute_user_id else RStrings.cloud_mute_tag),
        keyboardType = if (isUser) KeyboardType.Number else KeyboardType.Text,
        validate = { value ->
            inputError.takeUnless { !state.busy && canAddCloudMute(state.data, kind, value) }
        },
    )
}

@Composable
internal fun CloudMutePage(
    state: CloudMuteState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onAdd: (CloudMuteInputKind) -> Unit,
    onImport: () -> Unit,
    onRemoveUser: (Long) -> Unit,
    onRemoveTag: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            BlockTopAppBar(
                title = stringResource(RStrings.cloud_mute_title),
                onBack = onBack,
                modifier = Modifier.testTag(CLOUD_MUTE_TOP_BAR_TAG),
            ) {
                IconButton(
                    onClick = onRefresh,
                    enabled = !state.busy,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(Icons.Rounded.Refresh, stringResource(RStrings.cloud_mute_refresh))
                }
            }
        },
    ) { padding ->
        CloudMuteContent(
            state = state,
            onRefresh = onRefresh,
            onAdd = onAdd,
            onImport = onImport,
            onRemoveUser = onRemoveUser,
            onRemoveTag = onRemoveTag,
            contentPadding = padding,
        )
    }
}

@Composable
private fun CloudMuteContent(
    state: CloudMuteState,
    onRefresh: () -> Unit,
    onAdd: (CloudMuteInputKind) -> Unit,
    onImport: () -> Unit,
    onRemoveUser: (Long) -> Unit,
    onRemoveTag: (String) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val bottomPadding = contentPadding.calculateBottomPadding()
    val contentModifier = modifier
        .fillMaxSize()
        .pageViewportPadding(contentPadding)
    val data = state.data
    if (data == null) {
        val statusModifier = contentModifier.padding(bottom = bottomPadding)
        if (state.failed) {
            ContentErrorState(
                onRetry = onRefresh,
                modifier = statusModifier,
                description = if (state.savedRefreshFailed) {
                    stringResource(RStrings.cloud_mute_saved_refresh_failed)
                } else {
                    null
                },
            )
        } else {
            ContentLoadingState(modifier = statusModifier)
        }
        return
    }

    val scrollState = rememberScrollState()
    val canAdd = !state.busy && data.mutedCount < data.muteLimitCount
    val mutedUsers = remember(data.mutedUsers) { data.mutedUsers.distinctBy { it.user.id } }
    val mutedTags = remember(data.mutedTags) { data.mutedTags.distinctBy { it.tag.name } }

    ContentPullToRefreshBox(
        scrollableState = scrollState,
        isRefreshing = state.refreshing,
        hasContent = true,
        onRefresh = onRefresh,
        modifier = contentModifier,
    ) {
        // 依据实际可用窗格宽度动态切换单列上下堆叠（< 720dp）与左右对称双列（>= 720dp），同步适配拖宽后的分栏右栏。
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isDualColumn = maxWidth >= CloudMuteDualColumnBreakpoint
            val contentMaxWidth = if (isDualColumn) CloudMuteWideMaxWidth else SingleColumnWidths.Form
            val horizontalPadding = if (maxWidth >= CloudMuteMediumPaddingBreakpoint) 24.dp else 16.dp
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(
                        start = horizontalPadding,
                        top = 8.dp,
                        end = horizontalPadding,
                        bottom = bottomPadding + 24.dp,
                    ),
                contentAlignment = Alignment.TopCenter,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = contentMaxWidth)
                        .fillMaxWidth(),
                ) {
                    CloudMuteOverviewHeader(
                        state = state,
                        data = data,
                        onRefresh = onRefresh,
                        onImport = onImport,
                        modifier = Modifier.testTag(CLOUD_MUTE_OVERVIEW_TAG),
                    )
                    FlexBox(
                        modifier = Modifier.fillMaxWidth(),
                        config = {
                            direction(if (isDualColumn) FlexDirection.Row else FlexDirection.Column)
                            alignItems(if (isDualColumn) FlexAlignItems.Start else FlexAlignItems.Stretch)
                            gap(if (isDualColumn) CloudMuteColumnGap else 0.dp)
                        },
                    ) {
                        val sectionModifier = if (isDualColumn) {
                            Modifier.flex {
                                basis(0.5f)
                                grow(1f)
                                shrink(1f)
                            }
                        } else {
                            Modifier.fillMaxWidth()
                        }
                        CloudMuteUsersSection(
                            mutedUsers = mutedUsers,
                            canAdd = canAdd,
                            busy = state.busy,
                            onAdd = onAdd,
                            onRemoveUser = onRemoveUser,
                            modifier = sectionModifier.testTag(CLOUD_MUTE_USERS_SECTION_TAG),
                        )
                        CloudMuteTagsSection(
                            mutedTags = mutedTags,
                            canAdd = canAdd,
                            busy = state.busy,
                            onAdd = onAdd,
                            onRemoveTag = onRemoveTag,
                            modifier = sectionModifier.testTag(CLOUD_MUTE_TAGS_SECTION_TAG),
                        )
                    }
                }
            }
            VerticalScrollbar(
                state = scrollState,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

/** 顶部说明文案、导入反馈、云端配额卡与「将云端屏蔽导入本地」通栏操作区。 */
@Composable
private fun CloudMuteOverviewHeader(
    state: CloudMuteState,
    data: MutedResp,
    onRefresh: () -> Unit,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        Text(
            text = stringResource(RStrings.cloud_mute_description),
            modifier = Modifier.padding(bottom = 12.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.failed) {
            ContentErrorState(onRetry = onRefresh, compact = true)
        }
        state.importedCount?.let { count ->
            Text(
                text = stringResource(RStrings.cloud_mute_imported, count),
                modifier = Modifier.padding(bottom = 8.dp),
                style = MaterialTheme.typography.bodyMedium.tabularNumbers,
            )
        }
        SegmentedListItem(
            shapes = ListItemDefaults.segmentedShapes(0, 1),
            colors = settingSegmentColors(),
            verticalAlignment = Alignment.CenterVertically,
            leadingContent = { Icon(Icons.Rounded.Cloud, contentDescription = null) },
            supportingContent = {
                val progress = if (data.muteLimitCount > 0) {
                    (data.mutedCount.toFloat() / data.muteLimitCount).coerceIn(0f, 1f)
                } else {
                    0f
                }
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                )
            },
        ) {
            Text(
                text = stringResource(RStrings.cloud_mute_quota, data.mutedCount, data.muteLimitCount),
                style = LocalTextStyle.current.tabularNumbers,
            )
        }
        FilledTonalButton(
            onClick = onImport,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            enabled = !state.busy,
        ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.size(8.dp))
            Text(stringResource(RStrings.cloud_mute_import))
        }
    }
}

/** 云端「屏蔽用户」分组：首行为添加入口，随后展示已屏蔽用户列表或紧凑空态。 */
@Composable
private fun CloudMuteUsersSection(
    mutedUsers: List<MutedUser>,
    canAdd: Boolean,
    busy: Boolean,
    onAdd: (CloudMuteInputKind) -> Unit,
    onRemoveUser: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        SettingSectionTitle(stringResource(RStrings.block_user))
        CloudMuteAddRow(
            kind = CloudMuteInputKind.User,
            segmentCount = mutedUsers.size + 1,
            enabled = canAdd,
            onAdd = onAdd,
        )
        mutedUsers.forEachIndexed { index, muted ->
            val user = muted.user
            key(user.id) {
                SegmentedListItem(
                    shapes = ListItemDefaults.segmentedShapes(index + 1, mutedUsers.size + 1),
                    colors = settingSegmentColors(),
                    verticalAlignment = Alignment.CenterVertically,
                    leadingContent = {
                        UserAvatar(
                            url = user.profileImageUrls.medium.ifBlank { "" },
                            modifier = Modifier.size(CloudMuteLeadingSize),
                        )
                    },
                    supportingContent = {
                        Text(
                            text = "ID: ${user.id}",
                            style = LocalTextStyle.current.tabularNumbers,
                        )
                    },
                    trailingContent = {
                        CloudMuteRemoveButton(enabled = !busy) { onRemoveUser(user.id) }
                    },
                ) {
                    Text(user.name.ifBlank { user.id.toString() })
                }
            }
        }
        if (mutedUsers.isEmpty()) {
            CloudMuteEmptySection()
        }
    }
}

/** 云端「屏蔽标签」分组：首行为添加入口，随后展示已屏蔽标签列表或紧凑空态。 */
@Composable
private fun CloudMuteTagsSection(
    mutedTags: List<MutedTag>,
    canAdd: Boolean,
    busy: Boolean,
    onAdd: (CloudMuteInputKind) -> Unit,
    onRemoveTag: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        SettingSectionTitle(stringResource(RStrings.block_tags))
        CloudMuteAddRow(
            kind = CloudMuteInputKind.Tag,
            segmentCount = mutedTags.size + 1,
            enabled = canAdd,
            onAdd = onAdd,
        )
        mutedTags.forEachIndexed { index, muted ->
            key(muted.tag.name) {
                SegmentedListItem(
                    shapes = ListItemDefaults.segmentedShapes(index + 1, mutedTags.size + 1),
                    colors = settingSegmentColors(),
                    verticalAlignment = Alignment.CenterVertically,
                    leadingContent = { Icon(Icons.Rounded.Tag, contentDescription = null) },
                    trailingContent = {
                        CloudMuteRemoveButton(enabled = !busy) { onRemoveTag(muted.tag.name) }
                    },
                ) {
                    Text(muted.tag.name)
                }
            }
        }
        if (mutedTags.isEmpty()) {
            CloudMuteEmptySection()
        }
    }
}

@Composable
private fun CloudMuteAddRow(
    kind: CloudMuteInputKind,
    segmentCount: Int,
    enabled: Boolean,
    onAdd: (CloudMuteInputKind) -> Unit,
) {
    SegmentedListItem(
        onClick = { onAdd(kind) },
        enabled = enabled,
        shapes = ListItemDefaults.segmentedShapes(0, segmentCount),
        colors = settingSegmentColors(),
        leadingContent = {
            if (kind == CloudMuteInputKind.User) {
                // 保持与 40dp 头像等宽以对齐文字左缘，同时保留 24dp 图标高度使双列首行高度一致。
                Box(modifier = Modifier.width(CloudMuteLeadingSize), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                }
            } else {
                Icon(Icons.Rounded.Add, contentDescription = null)
            }
        },
    ) {
        Text(cloudMuteAddTitle(kind))
    }
}

@Composable
private fun cloudMuteAddTitle(kind: CloudMuteInputKind): String =
    stringResource(
        when (kind) {
            CloudMuteInputKind.Tag -> RStrings.block_add_tag
            CloudMuteInputKind.User -> RStrings.block_add_user
        }
    )

@Composable
private fun CloudMuteRemoveButton(enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, shapes = IconButtonDefaults.shapes()) {
        Icon(Icons.Rounded.Delete, stringResource(RStrings.cloud_mute_remove))
    }
}

@Composable
private fun CloudMuteEmptySection() {
    ContentEmptyState(message = stringResource(RStrings.no_blocked_items), compact = true)
}
