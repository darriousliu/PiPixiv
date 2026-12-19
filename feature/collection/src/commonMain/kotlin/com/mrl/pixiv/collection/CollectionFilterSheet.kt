package com.mrl.pixiv.collection

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.compose.theme.sheetMenu
import com.mrl.pixiv.common.compose.ui.ListTrailingDropdownMenu
import com.mrl.pixiv.common.compose.ui.PillFilterChip
import com.mrl.pixiv.common.compose.ui.ScrollableDropdownMenuGroup
import com.mrl.pixiv.common.compose.ui.rememberRevealAppendedItems
import com.mrl.pixiv.common.compose.ui.revealInMenuGroup
import com.mrl.pixiv.common.data.Restrict
import com.mrl.pixiv.common.data.collection.CollectionSearchOrder
import com.mrl.pixiv.common.data.collection.CollectionSearchQuery
import com.mrl.pixiv.common.data.collection.CollectionTagOptions
import com.mrl.pixiv.common.data.collection.CollectionWorkType
import com.mrl.pixiv.common.repository.isSelf
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.viewmodel.asState
import com.mrl.pixiv.strings.all
import com.mrl.pixiv.strings.apply
import com.mrl.pixiv.strings.bookmark_tags
import com.mrl.pixiv.strings.discovery_advanced_filters
import com.mrl.pixiv.strings.discovery_bookmark_month
import com.mrl.pixiv.strings.discovery_bookmark_tag_list
import com.mrl.pixiv.strings.discovery_bookmarked_newest
import com.mrl.pixiv.strings.discovery_bookmarked_oldest
import com.mrl.pixiv.strings.discovery_clear_filters
import com.mrl.pixiv.strings.discovery_collection_filters
import com.mrl.pixiv.strings.discovery_collection_sync_failed
import com.mrl.pixiv.strings.discovery_collection_syncing
import com.mrl.pixiv.strings.discovery_load_more
import com.mrl.pixiv.strings.discovery_options_failed
import com.mrl.pixiv.strings.discovery_retry
import com.mrl.pixiv.strings.discovery_tag_suggestions
import com.mrl.pixiv.strings.discovery_work_tag
import com.mrl.pixiv.strings.word_private
import com.mrl.pixiv.strings.word_public
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** Edits a draft only. Results stay in the collection screen and use its existing scroll state. */
@Composable
fun CollectionFilterSheet(
    uid: Long,
    query: CollectionSearchQuery,
    collectionViewModel: CollectionViewModel,
    onDismiss: () -> Unit,
    onApply: (CollectionSearchQuery) -> Unit,
    viewModel: CollectionSearchViewModel = koinViewModel { parametersOf(uid) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val collectionState = collectionViewModel.asState()
    LaunchedEffect(query, uid) { viewModel.open(query) }
    DisposableEffect(viewModel) { onDispose { viewModel.close() } }
    val novel = state.draft.type == CollectionWorkType.NOVEL
    val restrict = state.draft.restrict
    LaunchedEffect(novel, restrict) {
        collectionViewModel.dispatch(
            if (novel) CollectionAction.LoadUserBookmarksTagsNovel(restrict)
            else CollectionAction.LoadUserBookmarksTagsIllust(restrict)
        )
    }
    val bookmarkTags = when {
        novel && restrict == Restrict.PUBLIC -> collectionState.userBookmarkTagsNovel
        novel -> collectionState.privateBookmarkTagsNovel
        restrict == Restrict.PUBLIC -> collectionState.userBookmarkTagsIllust
        else -> collectionState.privateBookmarkTagsIllust
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        CollectionFilterSheetContent(
            state = state,
            isOwner = uid.isSelf,
            bookmarkTags = bookmarkTags,
            tagPage = collectionState.tagPages[CollectionTagKey(novel, restrict)]
                ?: CollectionTagPage(),
            onLoadMoreTags = { collectionViewModel.loadMoreTags(novel, restrict) },
            onDraftChange = viewModel::updateDraft,
            onRetrySync = viewModel::checkSync,
            onRetryOptions = { viewModel.loadOptions() },
            onMoreSuggestions = viewModel::moreTags,
            onReset = viewModel::resetDraft,
            onApply = { viewModel.applyDraft()?.let { onApply(it); onDismiss() } },
        )
    }
}

@Composable
internal fun CollectionFilterSheetContent(
    state: CollectionSearchState,
    isOwner: Boolean,
    bookmarkTags: List<RestrictBookmarkTag>,
    tagPage: CollectionTagPage,
    onLoadMoreTags: () -> Unit,
    onDraftChange: (CollectionSearchQuery) -> Unit,
    onRetrySync: () -> Unit,
    onRetryOptions: () -> Unit,
    onMoreSuggestions: (Boolean) -> Unit,
    onReset: () -> Unit,
    onApply: () -> Unit,
) {
    val draft = state.draft
    val scrollState = rememberScrollState()
    Column(Modifier.fillMaxWidth()) {
        Text(
            stringResource(RStrings.discovery_collection_filters),
            Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp),
            style = MaterialTheme.typography.titleLarge
        )
        Column(
            Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 560.dp)
                .verticalScroll(scrollState).padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isOwner) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillFilterChip(
                    selected = draft.restrict == Restrict.PUBLIC,
                    onClick = { onDraftChange(draft.copy(restrict = Restrict.PUBLIC, period = null)) },
                    label = stringResource(RStrings.word_public),
                )
                PillFilterChip(
                    selected = draft.restrict == Restrict.PRIVATE,
                    onClick = { onDraftChange(draft.copy(restrict = Restrict.PRIVATE, period = null)) },
                    label = stringResource(RStrings.word_private),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(
                    draft.bookmarkTag,
                    { onDraftChange(draft.copy(bookmarkTag = it.take(100))) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("collection-bookmark-tag"),
                    singleLine = true,
                    shape = OutlinedTextFieldDefaults.roundedShape,
                    leadingIcon = { Icon(Icons.Rounded.Tag, null, modifier = Modifier.size(20.dp)) },
                    label = { Text(stringResource(RStrings.bookmark_tags)) },
                )
                if (isOwner && state.sync == CollectionSyncState.READY && draft.bookmarkTag.isNotBlank()) {
                    CollectionTagSuggestions(
                        state.bookmarkTags,
                        state.optionsLoading,
                        { onDraftChange(draft.copy(bookmarkTag = it)) },
                        { onMoreSuggestions(true) })
                }
            }
            CollectionBookmarkTagMenu(
                tags = bookmarkTags,
                selected = draft.bookmarkTag.takeIf { it.isNotBlank() },
                page = tagPage,
                onMore = onLoadMoreTags,
            ) {
                onDraftChange(draft.copy(bookmarkTag = it.orEmpty()))
            }
            if (isOwner) {
                when (state.sync) {
                    CollectionSyncState.CHECKING -> Box(
                        Modifier.fillMaxWidth().padding(top = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        LoadingIndicator(Modifier.size(32.dp))
                    }

                    CollectionSyncState.SYNCING, CollectionSyncState.FAILED -> {
                        CollectionFilterNotice(
                            message = stringResource(
                                if (state.sync == CollectionSyncState.SYNCING)
                                    RStrings.discovery_collection_syncing else RStrings.discovery_collection_sync_failed
                            ),
                            onRetry = onRetrySync,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }

                    else -> Unit
                }
                if (state.sync == CollectionSyncState.READY) {
                    Text(
                        stringResource(RStrings.discovery_advanced_filters),
                        modifier = Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.titleSmall
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedTextField(
                            draft.workTag,
                            { onDraftChange(draft.copy(workTag = it.take(100))) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = OutlinedTextFieldDefaults.roundedShape,
                            leadingIcon = { Icon(Icons.Rounded.Tag, null, modifier = Modifier.size(20.dp)) },
                            label = { Text(stringResource(RStrings.discovery_work_tag)) },
                        )
                        CollectionTagSuggestions(
                            state.workTags,
                            state.optionsLoading,
                            { onDraftChange(draft.copy(workTag = it)) },
                            { onMoreSuggestions(false) })
                    }
                    var monthsExpanded by remember { mutableStateOf(false) }
                    CollectionFilterChoice(
                        label = stringResource(RStrings.discovery_bookmark_month),
                        expanded = monthsExpanded,
                        value = draft.period ?: stringResource(RStrings.all),
                        onClick = { monthsExpanded = true },
                        onDismissRequest = { monthsExpanded = false },
                    ) {
                        val scrollState = rememberScrollState()
                        val options = listOf(null to stringResource(RStrings.all)) +
                            state.periods.map { it.name to "${it.name} (${it.count})" }
                        ScrollableDropdownMenuGroup(
                            shapes = MenuDefaults.groupShape(0, 1),
                            containerColor = MaterialTheme.colorScheme.sheetMenu,
                            scrollState = scrollState,
                        ) {
                            options.forEachIndexed { index, [period, label] ->
                                val isSelected = period == draft.period
                                SelectableDropdownMenuItem(
                                    selected = isSelected,
                                    onClick = {
                                        onDraftChange(draft.copy(period = period))
                                        monthsExpanded = false
                                    },
                                    text = { Text(label) },
                                    shapes = MenuDefaults.itemShape(index, options.size),
                                    modifier = if (isSelected) Modifier.revealInMenuGroup(scrollState) else Modifier,
                                    trailingContent = menuCheckMark(isSelected),
                                    colors = MenuDefaults.selectableItemColors(
                                        containerColor = MaterialTheme.colorScheme.sheetMenu,
                                    ),
                                )
                            }
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CollectionSearchOrder.entries.forEach { order ->
                            PillFilterChip(
                                selected = draft.order == order,
                                onClick = { onDraftChange(draft.copy(order = order)) },
                                label = stringResource(
                                    if (order == CollectionSearchOrder.NEWEST)
                                        RStrings.discovery_bookmarked_newest else RStrings.discovery_bookmarked_oldest
                                ),
                            )
                        }
                    }
                    if (state.optionsLoading) Box(
                        Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        LoadingIndicator(Modifier.size(32.dp))
                    }
                    if (state.optionsFailed) CollectionFilterNotice(
                        message = stringResource(RStrings.discovery_options_failed),
                        onRetry = onRetryOptions,
                    )
                }
            }
        }
        if (scrollState.maxValue > 0) HorizontalDivider()
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TextButton(
                onClick = onReset,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.testTag("collection-filter-reset"),
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) { Text(stringResource(RStrings.discovery_clear_filters)) }
            Button(
                onClick = onApply,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .weight(1f)
                    .testTag("collection-filter-apply"),
                enabled = canApplyCollectionDraft(state),
            ) { Text(stringResource(RStrings.apply)) }
        }
    }
}

@Composable
private fun CollectionBookmarkTagMenu(
    tags: List<RestrictBookmarkTag>,
    selected: String?,
    page: CollectionTagPage,
    onMore: () -> Unit,
    onSelect: (String?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    CollectionFilterChoice(
        label = stringResource(RStrings.discovery_bookmark_tag_list),
        expanded = expanded,
        onClick = { expanded = true },
        onDismissRequest = { expanded = false },
    ) {
        val scrollState = rememberScrollState()
        val revealAppended = rememberRevealAppendedItems(scrollState, tags.size)
        val showLoadMore = !page.failed && page.nextUrl != null && !page.loading
        val actionCount = (if (page.loading) 1 else 0) +
            (if (page.failed || showLoadMore) 1 else 0)
        val groupCount = (if (tags.isNotEmpty()) 1 else 0) +
            (if (actionCount > 0) 1 else 0)
        if (tags.isNotEmpty()) {
            ScrollableDropdownMenuGroup(
                shapes = MenuDefaults.groupShape(0, groupCount),
                containerColor = MaterialTheme.colorScheme.sheetMenu,
                scrollState = scrollState,
            ) {
                tags.forEachIndexed { index, tag ->
                    val isSelected = tag.name == selected
                    SelectableDropdownMenuItem(
                        selected = isSelected,
                        onClick = {
                            onSelect(tag.name)
                            expanded = false
                        },
                        text = { Text(tag.displayName + (tag.count?.let { " ($it)" } ?: "")) },
                        shapes = MenuDefaults.itemShape(index, tags.size),
                        modifier = if (isSelected) Modifier.revealInMenuGroup(scrollState) else Modifier,
                        trailingContent = menuCheckMark(isSelected),
                        colors = MenuDefaults.selectableItemColors(
                            containerColor = MaterialTheme.colorScheme.sheetMenu,
                        ),
                    )
                }
            }
        }
        if (actionCount > 0) {
            if (tags.isNotEmpty()) Spacer(Modifier.height(MenuDefaults.GroupSpacing))
            DropdownMenuGroup(
                shapes = MenuDefaults.groupShape(groupCount - 1, groupCount),
                containerColor = MaterialTheme.colorScheme.sheetMenu,
            ) {
                if (page.loading) {
                    DropdownMenuItem(
                        text = { LoadingIndicator(Modifier.size(24.dp)) },
                        enabled = false,
                        onClick = {},
                        shape = MenuDefaults.itemShape(0, actionCount).shape,
                    )
                }
                if (page.failed || showLoadMore) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                stringResource(
                                    if (page.failed) RStrings.discovery_retry else RStrings.discovery_load_more
                                )
                            )
                        },
                        onClick = {
                            revealAppended()
                            onMore()
                        },
                        shape = MenuDefaults.itemShape(actionCount - 1, actionCount).shape,
                    )
                }
            }
        }
    }
}

@Composable
private fun CollectionTagSuggestions(
    options: CollectionTagOptions,
    loading: Boolean,
    onSelect: (String) -> Unit,
    onMore: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(
            onClick = { expanded = true },
            shapes = ButtonDefaults.shapes(),
            enabled = !loading && options.tags.isNotEmpty(),
            contentPadding = ButtonDefaults.TextButtonContentPadding,
        ) {
            Text(stringResource(RStrings.discovery_tag_suggestions))
        }
        DropdownMenuPopup(expanded = expanded, onDismissRequest = { expanded = false }) {
            val tags = options.tags.filter { it.name.length <= 100 }
            val scrollState = rememberScrollState()
            val revealAppended = rememberRevealAppendedItems(scrollState, tags.size)
            val showLoadMore = options.nextUrl != null
            val groupCount = (if (tags.isNotEmpty()) 1 else 0) + (if (showLoadMore) 1 else 0)
            if (tags.isNotEmpty()) {
                ScrollableDropdownMenuGroup(
                    shapes = MenuDefaults.groupShape(0, groupCount),
                    containerColor = MaterialTheme.colorScheme.sheetMenu,
                    scrollState = scrollState,
                ) {
                    tags.forEachIndexed { index, tag ->
                        DropdownMenuItem(
                            text = { Text("${tag.name} (${tag.count})") },
                            onClick = {
                                onSelect(tag.name)
                                expanded = false
                            },
                            shape = MenuDefaults.itemShape(index, tags.size).shape,
                        )
                    }
                }
            }
            if (showLoadMore) {
                if (tags.isNotEmpty()) Spacer(Modifier.height(MenuDefaults.GroupSpacing))
                DropdownMenuGroup(
                    shapes = MenuDefaults.groupShape(groupCount - 1, groupCount),
                    containerColor = MaterialTheme.colorScheme.sheetMenu,
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(RStrings.discovery_load_more)) },
                        enabled = !loading,
                        onClick = {
                            revealAppended()
                            onMore()
                        },
                        shape = MenuDefaults.itemShape(0, 1).shape,
                    )
                }
            }
        }
    }
}

@Composable
private fun CollectionFilterChoice(
    label: String,
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    value: String? = null,
    onClick: () -> Unit,
    menuContent: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            ListTrailingDropdownMenu(value, expanded, onDismissRequest, fitBelow = true, menuContent = menuContent)
        }
    }
}

private fun menuCheckMark(selected: Boolean): (@Composable () -> Unit)? =
    if (selected) {
        { Icon(Icons.Rounded.Check, contentDescription = null) }
    } else {
        null
    }

@Composable
private fun CollectionFilterNotice(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)
        ) {
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(
                onClick = onRetry,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.align(Alignment.End),
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) {
                Text(stringResource(RStrings.discovery_retry))
            }
        }
    }
}
