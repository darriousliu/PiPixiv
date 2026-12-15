package com.mrl.pixiv.setting.block

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.compose.layout.SingleColumnWidths
import com.mrl.pixiv.common.compose.ui.ContentEmptyState
import com.mrl.pixiv.common.compose.ui.ContentErrorState
import com.mrl.pixiv.common.compose.ui.ContentLoadingState
import com.mrl.pixiv.common.compose.ui.ContentPullToRefreshBox
import com.mrl.pixiv.common.compose.ui.image.UserAvatar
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
            BlockTopAppBar(stringResource(RStrings.cloud_mute_title), onBack) {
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
    val layoutDirection = LocalLayoutDirection.current
    val bottomPadding = contentPadding.calculateBottomPadding()
    val contentModifier = modifier.fillMaxSize().padding(
        top = contentPadding.calculateTopPadding(),
        start = contentPadding.calculateStartPadding(layoutDirection),
        end = contentPadding.calculateEndPadding(layoutDirection),
    )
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
            ContentLoadingState(statusModifier)
        }
        return
    }

    val listState = rememberLazyListState()
    val canAdd = !state.busy && data.mutedCount < data.muteLimitCount
    ContentPullToRefreshBox(
        scrollableState = listState,
        isRefreshing = state.refreshing,
        hasContent = true,
        onRefresh = onRefresh,
        modifier = contentModifier,
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                state = listState,
                modifier = Modifier.widthIn(max = SingleColumnWidths.Form).fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    top = 8.dp,
                    end = 16.dp,
                    bottom = bottomPadding + 16.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                item(key = "description") {
                    Text(
                        stringResource(RStrings.cloud_mute_description),
                        modifier = Modifier.padding(bottom = 12.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.failed) {
                    item(key = "error") { ContentErrorState(onRetry = onRefresh, compact = true) }
                }
                state.importedCount?.let { count ->
                    item(key = "imported") {
                        Text(
                            stringResource(RStrings.cloud_mute_imported, count),
                            modifier = Modifier.padding(bottom = 8.dp),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                item(key = "quota") {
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
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            )
                        },
                    ) {
                        Text(stringResource(RStrings.cloud_mute_quota, data.mutedCount, data.muteLimitCount))
                    }
                }
                item(key = "import") {
                    FilledTonalButton(
                        onClick = onImport,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        enabled = !state.busy,
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(8.dp))
                        Text(stringResource(RStrings.cloud_mute_import))
                    }
                }

                val mutedUsers = data.mutedUsers.distinctBy { it.user.id }
                item(key = "users-title") { SettingSectionTitle(stringResource(RStrings.block_user)) }
                item(key = "add-user") {
                    CloudMuteAddRow(CloudMuteInputKind.User, mutedUsers.size + 1, canAdd, onAdd)
                }
                itemsIndexed(mutedUsers, key = { _, muted -> "user:${muted.user.id}" }) { index, muted ->
                    val user = muted.user
                    SegmentedListItem(
                        shapes = ListItemDefaults.segmentedShapes(index + 1, mutedUsers.size + 1),
                        colors = settingSegmentColors(),
                        verticalAlignment = Alignment.CenterVertically,
                        leadingContent = {
                            UserAvatar(
                                user.profileImageUrls.medium.ifBlank { "" },
                                Modifier.size(CloudMuteLeadingSize),
                            )
                        },
                        supportingContent = { Text("ID: ${user.id}") },
                        trailingContent = {
                            CloudMuteRemoveButton(!state.busy) { onRemoveUser(user.id) }
                        },
                    ) {
                        Text(user.name.ifBlank { user.id.toString() })
                    }
                }
                if (mutedUsers.isEmpty()) {
                    item(key = "users-empty") { CloudMuteEmptySection() }
                }

                val mutedTags = data.mutedTags.distinctBy { it.tag.name }
                item(key = "tags-title") { SettingSectionTitle(stringResource(RStrings.block_tags)) }
                item(key = "add-tag") {
                    CloudMuteAddRow(CloudMuteInputKind.Tag, mutedTags.size + 1, canAdd, onAdd)
                }
                itemsIndexed(mutedTags, key = { _, muted -> "tag:${muted.tag.name}" }) { index, muted ->
                    SegmentedListItem(
                        shapes = ListItemDefaults.segmentedShapes(index + 1, mutedTags.size + 1),
                        colors = settingSegmentColors(),
                        verticalAlignment = Alignment.CenterVertically,
                        leadingContent = { Icon(Icons.Rounded.Tag, contentDescription = null) },
                        trailingContent = {
                            CloudMuteRemoveButton(!state.busy) { onRemoveTag(muted.tag.name) }
                        },
                    ) {
                        Text(muted.tag.name)
                    }
                }
                if (mutedTags.isEmpty()) {
                    item(key = "tags-empty") { CloudMuteEmptySection() }
                }
            }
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
                Box(Modifier.size(CloudMuteLeadingSize), contentAlignment = Alignment.Center) {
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
