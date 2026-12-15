package com.mrl.pixiv.novel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.ui.ContentEmptyState
import com.mrl.pixiv.common.compose.ui.InfoGroup
import com.mrl.pixiv.common.repository.NovelStoryBible
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.cancel
import com.mrl.pixiv.strings.confirm
import com.mrl.pixiv.strings.delete
import com.mrl.pixiv.strings.novel_story_bible_add_term
import com.mrl.pixiv.strings.novel_story_bible_category
import com.mrl.pixiv.strings.novel_story_bible_clear
import com.mrl.pixiv.strings.novel_story_bible_clear_confirm
import com.mrl.pixiv.strings.novel_story_bible_empty
import com.mrl.pixiv.strings.novel_story_bible_source_term
import com.mrl.pixiv.strings.novel_story_bible_summary_title
import com.mrl.pixiv.strings.novel_story_bible_target_term
import com.mrl.pixiv.strings.novel_story_bible_title
import com.mrl.pixiv.strings.save
import org.jetbrains.compose.resources.stringResource

/** 作品/系列术语表（Story Bible）查看与手动编辑弹层（G-23）。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NovelStoryBibleSheet(
    storyBible: NovelStoryBible?,
    onDismissRequest: () -> Unit,
    onUpsertTerm: (source: String, target: String, category: String) -> Unit,
    onDeleteTerm: (source: String) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var editingSource by remember { mutableStateOf("") }
    var editingTarget by remember { mutableStateOf("") }
    var editingCategory by remember { mutableStateOf("") }

    val terms = storyBible?.terms.orEmpty()
    val summaryTail = storyBible?.summaryTail.orEmpty()
    val hasContent = terms.isNotEmpty() || summaryTail.isNotBlank()

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.82f),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(RStrings.novel_story_bible_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (hasContent) {
                        TextButton(
                            onClick = { showClearConfirm = true },
                            shapes = ButtonDefaults.shapes(),
                            contentPadding = ButtonDefaults.TextButtonContentPadding,
                        ) {
                            Text(text = stringResource(RStrings.novel_story_bible_clear))
                        }
                    }
                    FilledTonalButton(
                        onClick = {
                            editingSource = ""
                            editingTarget = ""
                            editingCategory = ""
                            showAddDialog = true
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(4.dp))
                        Text(text = stringResource(RStrings.novel_story_bible_add_term))
                    }
                }
            }

            if (!hasContent) {
                ContentEmptyState(
                    message = stringResource(RStrings.novel_story_bible_empty),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
            } else {
                val colors = ListItemDefaults.segmentedColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    if (summaryTail.isNotBlank()) {
                        item(key = "story_bible_summary") {
                            InfoGroup(
                                modifier = Modifier.padding(bottom = 12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = stringResource(RStrings.novel_story_bible_summary_title),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = summaryTail,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                        }
                    }
                    itemsIndexed(
                        items = terms,
                        key = { _, term -> term.source },
                    ) { index, term ->
                        SegmentedListItem(
                            onClick = {
                                editingSource = term.source
                                editingTarget = term.target
                                editingCategory = term.category
                                showAddDialog = true
                            },
                            shapes = ListItemDefaults.segmentedShapes(index, terms.size),
                            colors = colors,
                            content = {
                                Text(
                                    text = "${term.source} → ${term.target}",
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            },
                            supportingContent = term.category.takeIf { it.isNotBlank() }?.let { category ->
                                { Text(text = category) }
                            },
                            trailingContent = {
                                IconButton(
                                    onClick = { onDeleteTerm(term.source) },
                                    shapes = IconButtonDefaults.shapes(),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = stringResource(RStrings.delete),
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text(text = stringResource(RStrings.novel_story_bible_add_term)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = editingSource,
                        onValueChange = { editingSource = it },
                        label = { Text(stringResource(RStrings.novel_story_bible_source_term)) },
                        singleLine = true,
                        shape = OutlinedTextFieldDefaults.roundedShape,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = editingTarget,
                        onValueChange = { editingTarget = it },
                        label = { Text(stringResource(RStrings.novel_story_bible_target_term)) },
                        singleLine = true,
                        shape = OutlinedTextFieldDefaults.roundedShape,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = editingCategory,
                        onValueChange = { editingCategory = it },
                        label = { Text(stringResource(RStrings.novel_story_bible_category)) },
                        singleLine = true,
                        shape = OutlinedTextFieldDefaults.roundedShape,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showAddDialog = false },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(text = stringResource(RStrings.cancel))
                }
            },
            confirmButton = {
                TextButton(
                    enabled = editingSource.isNotBlank() && editingTarget.isNotBlank(),
                    onClick = {
                        onUpsertTerm(editingSource, editingTarget, editingCategory)
                        showAddDialog = false
                    },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(text = stringResource(RStrings.save))
                }
            },
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text(text = stringResource(RStrings.novel_story_bible_clear)) },
            text = { Text(text = stringResource(RStrings.novel_story_bible_clear_confirm)) },
            dismissButton = {
                TextButton(
                    onClick = { showClearConfirm = false },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(text = stringResource(RStrings.cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        onClearAll()
                    },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(text = stringResource(RStrings.confirm))
                }
            },
        )
    }
}
