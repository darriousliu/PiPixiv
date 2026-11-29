package com.mrl.pixiv.setting.block

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.compose.IllustGridSpacing
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.theme.groupContainer
import com.mrl.pixiv.common.compose.ui.ContentEmptyState
import com.mrl.pixiv.common.repository.BlockingRepositoryV2
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.add_tags
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.block_illust
import com.mrl.pixiv.strings.block_novel
import com.mrl.pixiv.strings.block_tag_as_regex
import com.mrl.pixiv.strings.block_tags
import com.mrl.pixiv.strings.block_user
import com.mrl.pixiv.strings.cancel
import com.mrl.pixiv.strings.confirm
import com.mrl.pixiv.strings.no_blocked_items
import com.mrl.pixiv.strings.unblock_item
import org.jetbrains.compose.resources.stringResource

@Composable
fun BlockIllustScreen(
    modifier: Modifier = Modifier,
    embedded: Boolean = false,
) {
    val blockedIllusts by BlockingRepositoryV2.blockIllustItemsFlow
        .collectAsStateWithLifecycle(emptyList())
    BlockTextScreen(
        title = stringResource(RStrings.block_illust),
        items = blockedIllusts,
        key = { it.illustId },
        onRemove = { item ->
            BlockingRepositoryV2.removeBlockIllust(item.illustId)
        },
        modifier = modifier,
        embedded = embedded,
        itemContent = {
            Text(
                text = it.title.ifBlank { it.illustId.toString() },
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
        }
    )
}

@Composable
fun BlockNovelScreen(
    modifier: Modifier = Modifier,
    embedded: Boolean = false,
) {
    val blockedNovels by BlockingRepositoryV2.blockNovelItemsFlow
        .collectAsStateWithLifecycle(emptyList())
    BlockTextScreen(
        title = stringResource(RStrings.block_novel),
        items = blockedNovels,
        key = { it.novelId },
        onRemove = { item ->
            BlockingRepositoryV2.removeBlockNovel(item.novelId)
        },
        modifier = modifier,
        embedded = embedded,
        itemContent = {
            Text(
                text = it.title.ifBlank { it.novelId.toString() },
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
        }
    )
}

@Composable
fun BlockUserScreen(
    modifier: Modifier = Modifier,
    embedded: Boolean = false,
) {
    val blockedUsers by BlockingRepositoryV2.blockUserItemsFlow
        .collectAsStateWithLifecycle(emptyList())
    BlockTextScreen(
        title = stringResource(RStrings.block_user),
        items = blockedUsers,
        key = { it.userId },
        onRemove = { item ->
            BlockingRepositoryV2.removeBlockUser(item.userId)
        },
        modifier = modifier,
        embedded = embedded,
        itemContent = {
            Text(
                text = it.name.ifBlank { it.userId.toString() },
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
        }
    )
}

@Composable
fun BlockTagScreen(
    modifier: Modifier = Modifier,
    embedded: Boolean = false,
) {
    val blockedTags by BlockingRepositoryV2.blockTagItemsFlow.collectAsStateWithLifecycle(emptyList())
    val tags = blockedTags.sortedBy { it.tag.lowercase() }
    var showAddDialog by remember { mutableStateOf(false) }
    var inputTag by remember { mutableStateOf("") }
    var isRegex by remember { mutableStateOf(false) }
    val normalizedTag = inputTag.trim()
    val regexValid =
        !isRegex || normalizedTag.isBlank() || runCatching { Regex(normalizedTag) }.isSuccess
    val canConfirm = normalizedTag.isNotEmpty() && regexValid

    BlockTextScreen(
        title = stringResource(RStrings.block_tags),
        items = tags,
        key = { it.tag },
        onRemove = { item -> BlockingRepositoryV2.removeBlockTag(item.tag) },
        modifier = modifier,
        embedded = embedded,
        hasActions = true,
        topBarActions = {
            IconButton(
                onClick = {
                    inputTag = ""
                    isRegex = false
                    showAddDialog = true
                },
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(RStrings.add_tags),
                )
            }
        },
        itemContent = {
            BlockTagLabel(it.tag, it.isRegex)
        }
    )

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(text = stringResource(RStrings.add_tags)) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = inputTag,
                        onValueChange = { inputTag = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        isError = normalizedTag.isNotBlank() && !regexValid,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = isRegex,
                            onCheckedChange = { checked -> isRegex = checked },
                        )
                        Text(text = stringResource(RStrings.block_tag_as_regex))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (!canConfirm) return@TextButton
                        BlockingRepositoryV2.blockTag(normalizedTag, isRegex = isRegex)
                        showAddDialog = false
                    },
                    enabled = canConfirm,
                ) {
                    Text(text = stringResource(RStrings.confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text(text = stringResource(RStrings.cancel))
                }
            }
        )
    }
}

@Composable
private fun RowScope.BlockTagLabel(tag: String, isRegex: Boolean) {
    Text(
        text = tag,
        modifier = Modifier.weight(1f),
        color = if (isRegex) MaterialTheme.colorScheme.tertiary else LocalContentColor.current,
        style = MaterialTheme.typography.bodyLarge,
    )
}

@Composable
private fun <T> BlockTextScreen(
    title: String,
    items: List<T>,
    key: (T) -> Any,
    onRemove: (T) -> Unit,
    modifier: Modifier = Modifier,
    topBarActions: @Composable RowScope.() -> Unit = {},
    embedded: Boolean = false,
    hasActions: Boolean = false,
    itemContent: @Composable RowScope.(T) -> Unit = {},
) {
    if (embedded) {
        Column(modifier.fillMaxSize()) {
            if (hasActions) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    topBarActions()
                }
            }
            BlockTextContent(items, key, onRemove, Modifier.weight(1f), itemContent)
        }
    } else {
        val navigationManager = currentNavigationManager()
        Scaffold(
            modifier = modifier,
            topBar = {
                TopAppBar(
                    title = { Text(title) },
                    navigationIcon = {
                        IconButton(
                            onClick = navigationManager::popBackStack,
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(RStrings.back),
                            )
                        }
                    },
                    actions = topBarActions,
                )
            },
        ) { innerPadding ->
            BlockTextContent(items, key, onRemove, Modifier.padding(innerPadding), itemContent)
        }
    }
}

@Composable
internal fun <T> BlockTextContent(
    items: List<T>,
    key: (T) -> Any,
    onRemove: (T) -> Unit,
    modifier: Modifier = Modifier,
    itemContent: @Composable RowScope.(T) -> Unit,
) {
    if (items.isEmpty()) {
        ContentEmptyState(
            modifier = modifier.fillMaxSize(),
            message = stringResource(RStrings.no_blocked_items),
        )
        return
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = IllustGridSpacing.edgePadding(currentPaneLayoutInfo())),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        itemsIndexed(items = items, key = { _, item -> key(item) }) { index, item ->
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(index, items.size),
                colors = ListItemDefaults.segmentedColors(
                    containerColor = MaterialTheme.colorScheme.groupContainer,
                ),
                modifier = Modifier.fillMaxWidth(),
                trailingContent = {
                    IconButton(
                        onClick = { onRemove(item) },
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Rounded.Delete, stringResource(RStrings.unblock_item))
                    }
                },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    itemContent(item)
                }
            }
        }
    }
}
