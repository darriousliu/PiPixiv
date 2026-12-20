package com.mrl.pixiv.setting.block

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.compose.IllustGridSpacing
import com.mrl.pixiv.common.compose.layout.SingleColumnWidths
import com.mrl.pixiv.common.compose.layout.centeredColumnWidth
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.pageViewportPadding
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.ui.ContentEmptyState
import com.mrl.pixiv.common.compose.ui.ContentLoadingState
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.compose.ui.showUndoSnackbar
import com.mrl.pixiv.common.datasource.local.entity.BlockTagEntity
import com.mrl.pixiv.common.repository.BlockingRepositoryV2
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.setting.components.settingSegmentColors
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.block_add_tag
import com.mrl.pixiv.strings.block_illust
import com.mrl.pixiv.strings.block_novel
import com.mrl.pixiv.strings.block_removed
import com.mrl.pixiv.strings.block_tag_as_regex
import com.mrl.pixiv.strings.block_tags
import com.mrl.pixiv.strings.block_user
import com.mrl.pixiv.strings.cancel
import com.mrl.pixiv.strings.confirm
import com.mrl.pixiv.strings.no_blocked_items
import com.mrl.pixiv.strings.undo
import com.mrl.pixiv.strings.unblock_item
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

internal const val BLOCK_LIST_TOP_BAR_TAG = "block_list_top_bar"
internal const val BLOCK_LIST_ITEM_TAG_PREFIX = "block_list_item_"

@Composable
fun BlockIllustScreen(modifier: Modifier = Modifier) {
    val blockedIllusts by BlockingRepositoryV2.blockIllustItemsFlow
        .collectAsStateWithLifecycle(initialValue = null)
    BlockListPage(
        title = stringResource(RStrings.block_illust),
        items = blockedIllusts,
        key = { it.illustId },
        onRemove = { BlockingRepositoryV2.removeBlockIllust(it.illustId) },
        onRestore = { BlockingRepositoryV2.blockIllust(it.illustId, it.title) },
        onBack = currentNavigationManager()::popBackStack,
        modifier = modifier,
    ) {
        Text(
            text = it.title.ifBlank { it.illustId.toString() },
            style = if (it.title.isBlank()) LocalTextStyle.current.tabularNumbers else LocalTextStyle.current,
        )
    }
}

@Composable
fun BlockNovelScreen(modifier: Modifier = Modifier) {
    val blockedNovels by BlockingRepositoryV2.blockNovelItemsFlow
        .collectAsStateWithLifecycle(initialValue = null)
    BlockListPage(
        title = stringResource(RStrings.block_novel),
        items = blockedNovels,
        key = { it.novelId },
        onRemove = { BlockingRepositoryV2.removeBlockNovel(it.novelId) },
        onRestore = { BlockingRepositoryV2.blockNovel(it.novelId, it.title) },
        onBack = currentNavigationManager()::popBackStack,
        modifier = modifier,
    ) {
        Text(
            text = it.title.ifBlank { it.novelId.toString() },
            style = if (it.title.isBlank()) LocalTextStyle.current.tabularNumbers else LocalTextStyle.current,
        )
    }
}

@Composable
fun BlockUserScreen(modifier: Modifier = Modifier) {
    val blockedUsers by BlockingRepositoryV2.blockUserItemsFlow
        .collectAsStateWithLifecycle(initialValue = null)
    BlockListPage(
        title = stringResource(RStrings.block_user),
        items = blockedUsers,
        key = { it.userId },
        onRemove = { BlockingRepositoryV2.removeBlockUser(it.userId) },
        onRestore = { BlockingRepositoryV2.blockUser(it.userId, it.name) },
        onBack = currentNavigationManager()::popBackStack,
        modifier = modifier,
    ) {
        Text(
            text = it.name.ifBlank { it.userId.toString() },
            style = if (it.name.isBlank()) LocalTextStyle.current.tabularNumbers else LocalTextStyle.current,
        )
    }
}

@Composable
fun BlockTagScreen(modifier: Modifier = Modifier) {
    val blockedTags by BlockingRepositoryV2.blockTagItemsFlow
        .collectAsStateWithLifecycle(initialValue = null)
    val tags = remember(blockedTags) { blockedTags?.sortedBy { it.tag.lowercase() } }
    BlockTagPage(
        tags = tags,
        onRemove = BlockingRepositoryV2::removeBlockTag,
        onAdd = BlockingRepositoryV2::blockTag,
        onBack = currentNavigationManager()::popBackStack,
        modifier = modifier,
    )
}

@Composable
internal fun BlockTagPage(
    tags: List<BlockTagEntity>?,
    onRemove: (String) -> Unit,
    onAdd: (String, Boolean) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showAddDialog by rememberSaveable { mutableStateOf(false) }

    BlockListPage(
        title = stringResource(RStrings.block_tags),
        items = tags,
        key = { it.tag },
        onRemove = { onRemove(it.tag) },
        onRestore = { onAdd(it.tag, it.isRegex) },
        onBack = onBack,
        modifier = modifier,
        actions = {
            IconButton(onClick = { showAddDialog = true }, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Add, contentDescription = stringResource(RStrings.block_add_tag))
            }
        },
        supportingText = {
            if (it.isRegex) stringResource(RStrings.block_tag_as_regex) else null
        },
        emptyAction = {
            FilledTonalButton(
                onClick = { showAddDialog = true },
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(RStrings.block_add_tag))
            }
        },
    ) {
        Text(it.tag)
    }

    if (showAddDialog) {
        AddBlockTagDialog(
            onAdd = { tag, isRegex ->
                onAdd(tag, isRegex)
                showAddDialog = false
            },
            onDismiss = { showAddDialog = false },
        )
    }
}

@Composable
internal fun AddBlockTagDialog(
    onAdd: (String, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var inputTag by rememberSaveable { mutableStateOf("") }
    var isRegex by rememberSaveable { mutableStateOf(false) }
    val normalizedTag = inputTag.trim()
    val regexValid =
        !isRegex || normalizedTag.isBlank() || runCatching { Regex(normalizedTag) }.isSuccess

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.padding(horizontal = 16.dp),
        title = { Text(stringResource(RStrings.block_add_tag)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = inputTag,
                    onValueChange = { inputTag = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    isError = !regexValid,
                    shape = OutlinedTextFieldDefaults.roundedShape,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = isRegex, onCheckedChange = { isRegex = it })
                    Text(stringResource(RStrings.block_tag_as_regex))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onAdd(normalizedTag, isRegex) },
                shapes = ButtonDefaults.shapes(),
                enabled = normalizedTag.isNotEmpty() && regexValid,
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) {
                Text(stringResource(RStrings.confirm))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) { Text(stringResource(RStrings.cancel)) }
        },
    )
}

@Composable
internal fun BlockTopAppBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = {
            Text(
                text = title,
                style = LocalTextStyle.current.copy(
                    hyphens = Hyphens.Auto,
                    lineBreak = LineBreak.Heading,
                ),
            )
        },
        modifier = modifier,
        navigationIcon = {
            IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(RStrings.back))
            }
        },
        actions = actions,
    )
}

@Composable
internal fun <T> BlockListPage(
    title: String,
    items: List<T>?,
    key: (T) -> Any,
    onRemove: (T) -> Unit,
    onRestore: (T) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
    supportingText: (@Composable (T) -> String?)? = null,
    emptyAction: (@Composable () -> Unit)? = null,
    itemContent: @Composable (T) -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()
    val removedMessage = stringResource(RStrings.block_removed)
    val undoLabel = stringResource(RStrings.undo)
    val listState = rememberLazyListState()
    val horizontalPadding = IllustGridSpacing.edgePadding(currentPaneLayoutInfo())

    Scaffold(
        modifier = modifier,
        topBar = {
            BlockTopAppBar(
                title = title,
                onBack = onBack,
                modifier = Modifier.testTag(BLOCK_LIST_TOP_BAR_TAG),
                actions = actions,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        val bottomPadding = innerPadding.calculateBottomPadding()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pageViewportPadding(innerPadding),
        ) {
            if (items == null) {
                ContentLoadingState(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = bottomPadding),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(
                        start = horizontalPadding,
                        top = 8.dp,
                        end = horizontalPadding,
                        bottom = bottomPadding + 24.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    itemsIndexed(items = items, key = { _, item -> key(item) }) { index, item ->
                        val subtitle = supportingText?.invoke(item)
                        // 宽屏将每条分段列表居中收束在 640dp 内，外层 LazyColumn 保持满宽以承接滚动手势与右缘滚动条。
                        Box(
                            modifier = Modifier
                                .animateItem(
                                    fadeInSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                                    placementSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                                    fadeOutSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                                )
                                .centeredColumnWidth(SingleColumnWidths.Form),
                        ) {
                            SegmentedListItem(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("$BLOCK_LIST_ITEM_TAG_PREFIX$index"),
                                shapes = ListItemDefaults.segmentedShapes(index, items.size),
                                colors = settingSegmentColors(),
                                verticalAlignment = Alignment.CenterVertically,
                                supportingContent = subtitle?.let { { Text(it) } },
                                trailingContent = {
                                    IconButton(
                                        onClick = {
                                            snackbarScope.coroutineContext.cancelChildren()
                                            onRemove(item)
                                            snackbarScope.launch {
                                                snackbarHostState.showUndoSnackbar(removedMessage, undoLabel) {
                                                    onRestore(item)
                                                }
                                            }
                                        },
                                        shapes = IconButtonDefaults.shapes(),
                                    ) {
                                        Icon(Icons.Rounded.Delete, stringResource(RStrings.unblock_item))
                                    }
                                },
                            ) {
                                itemContent(item)
                            }
                        }
                    }
                }
                VerticalScrollbar(
                    state = listState,
                    modifier = Modifier.align(Alignment.CenterEnd),
                )
                if (items.isEmpty()) {
                    ContentEmptyState(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = bottomPadding),
                        message = stringResource(RStrings.no_blocked_items),
                        action = emptyAction,
                    )
                }
            }
        }
    }
}
