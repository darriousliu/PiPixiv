package com.mrl.pixiv.common.compose.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.transparentIndicatorColors
import com.mrl.pixiv.common.coroutine.launchProcess
import com.mrl.pixiv.common.coroutine.withIOContext
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.Novel
import com.mrl.pixiv.common.data.Restrict
import com.mrl.pixiv.common.data.illust.BookmarkDetailTag
import com.mrl.pixiv.common.kts.HSpacer
import com.mrl.pixiv.common.repository.PixivRepository
import com.mrl.pixiv.common.repository.viewmodel.bookmark.BookmarkState
import com.mrl.pixiv.common.repository.viewmodel.bookmark.isBookmark
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.ToastUtil
import com.mrl.pixiv.common.util.throttleClick
import com.mrl.pixiv.strings.add_tags
import com.mrl.pixiv.strings.add_to_favorite
import com.mrl.pixiv.strings.bookmark_tags
import com.mrl.pixiv.strings.cancel_favorite
import com.mrl.pixiv.strings.edit_favorite
import com.mrl.pixiv.strings.max_bookmark_tags_reached
import com.mrl.pixiv.strings.select_all
import com.mrl.pixiv.strings.word_private
import com.mrl.pixiv.strings.word_public
import org.jetbrains.compose.resources.stringResource

private const val MAX_BOOKMARK_TAGS = 10

@Composable
fun IllustBottomBookmarkSheet(
    hideBottomSheet: () -> Unit,
    illust: Illust,
    bottomSheetState: SheetState,
    onBookmarkClick: (Restrict, List<String>?, Boolean) -> Unit,
) {
    var selectedRestrict by remember { mutableStateOf(Restrict.PUBLIC) }
    val illustBookmarkDetailTags = remember { mutableStateListOf<BookmarkDetailTag>() }
    var isLoadingTags by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        val generation = BookmarkState.accountGeneration
        launchProcess {
            try {
                val resp = withIOContext { PixivRepository.getIllustBookmarkDetail(illust.id) }
                val restrict = Restrict.fromValue(resp.bookmarkDetail.restrict)
                selectedRestrict = restrict
                BookmarkState.updateIllustBookmarkDetail(
                    illustId = illust.id,
                    isBookmarked = resp.bookmarkDetail.isBookmarked,
                    restrict = restrict,
                    generation = generation,
                )
                illustBookmarkDetailTags.clear()
                illustBookmarkDetailTags.addAll(resp.bookmarkDetail.tags)
            } finally {
                isLoadingTags = false
            }
        }
    }
    BottomBookmarkSheet(
        selectedRestrict = selectedRestrict,
        onRestrictChange = { selectedRestrict = it },
        tags = illustBookmarkDetailTags,
        isLoadingTags = isLoadingTags,
        hideBottomSheet = hideBottomSheet,
        bottomSheetState = bottomSheetState,
        onBookmarkClick = onBookmarkClick,
        isBookmarked = illust.isBookmark
    )
}

@Composable
fun NovelBottomBookmarkSheet(
    hideBottomSheet: () -> Unit,
    novel: Novel,
    bottomSheetState: SheetState,
    onBookmarkClick: (Restrict, List<String>?, Boolean) -> Unit,
) {
    var selectedRestrict by remember { mutableStateOf(Restrict.PUBLIC) }
    val novelBookmarkDetailTags = remember { mutableStateListOf<BookmarkDetailTag>() }
    var isLoadingTags by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        val generation = BookmarkState.accountGeneration
        launchProcess {
            try {
                val resp = withIOContext { PixivRepository.getNovelBookmarkDetail(novel.id) }
                val restrict = Restrict.fromValue(resp.bookmarkDetail.restrict)
                selectedRestrict = restrict
                BookmarkState.updateNovelBookmarkDetail(
                    novelId = novel.id,
                    isBookmarked = resp.bookmarkDetail.isBookmarked,
                    restrict = restrict,
                    generation = generation,
                )
                novelBookmarkDetailTags.clear()
                novelBookmarkDetailTags.addAll(resp.bookmarkDetail.tags)
            } finally {
                isLoadingTags = false
            }
        }
    }
    BottomBookmarkSheet(
        selectedRestrict = selectedRestrict,
        onRestrictChange = { selectedRestrict = it },
        tags = novelBookmarkDetailTags,
        isLoadingTags = isLoadingTags,
        hideBottomSheet = hideBottomSheet,
        bottomSheetState = bottomSheetState,
        onBookmarkClick = onBookmarkClick,
        isBookmarked = novel.isBookmark
    )
}

@Composable
private fun BottomBookmarkSheet(
    selectedRestrict: Restrict,
    onRestrictChange: (Restrict) -> Unit,
    tags: List<BookmarkDetailTag>,
    isLoadingTags: Boolean,
    hideBottomSheet: () -> Unit,
    bottomSheetState: SheetState,
    onBookmarkClick: (Restrict, List<String>?, Boolean) -> Unit,
    isBookmarked: Boolean,
) {
    ModalBottomSheet(
        onDismissRequest = hideBottomSheet,
        sheetState = bottomSheetState,
    ) {
        BottomBookmarkSheetContent(
            selectedRestrict = selectedRestrict,
            onRestrictChange = onRestrictChange,
            tags = tags,
            isLoadingTags = isLoadingTags,
            hideBottomSheet = hideBottomSheet,
            onBookmarkClick = onBookmarkClick,
            isBookmarked = isBookmarked,
        )
    }
}

/**
 * 收藏弹窗内容：标题、公开 / 私人选择、标签选择和操作按钮。
 *
 * @param isLoadingTags 收藏详情（含标签）还在加载时为 true，标签区显示加载指示器
 */
@Composable
internal fun ColumnScope.BottomBookmarkSheetContent(
    selectedRestrict: Restrict,
    onRestrictChange: (Restrict) -> Unit,
    tags: List<BookmarkDetailTag>,
    isLoadingTags: Boolean,
    hideBottomSheet: () -> Unit,
    onBookmarkClick: (Restrict, List<String>?, Boolean) -> Unit,
    isBookmarked: Boolean,
) {
    val allTags = remember(tags.size) {
        tags.map { it.name to it.isRegistered }.toMutableStateList()
    }
    val selectedTagsIndex = allTags.indices.filter { allTags[it].second }
    var inputTag by remember { mutableStateOf(TextFieldValue()) }

    Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())) {
        Text(
            text = if (isBookmarked) stringResource(RStrings.edit_favorite) else stringResource(
                RStrings.add_to_favorite
            ),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
        RestrictChips(
            selectedRestrict = selectedRestrict,
            onRestrictChange = onRestrictChange,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
        Row(
            modifier = Modifier
                .padding(bottom = 8.dp)
                .fillMaxWidth()
                .padding(8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(RStrings.bookmark_tags),
                style = MaterialTheme.typography.labelMedium,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${selectedTagsIndex.size} / $MAX_BOOKMARK_TAGS",
                    style = MaterialTheme.typography.labelMedium.tabularNumbers
                )
                val selectAllLabel = stringResource(RStrings.select_all)
                Checkbox(
                    checked = allTags.count { it.second }.let {
                        it != 0 && (it == MAX_BOOKMARK_TAGS || it == allTags.size)
                    },
                    modifier = Modifier.semantics { contentDescription = selectAllLabel },
                    onCheckedChange = { checked ->
                        if (checked) {
                            (0..<minOf(allTags.size, MAX_BOOKMARK_TAGS)).forEach { index ->
                                allTags[index] = allTags[index].first to true
                            }
                        } else {
                            allTags.indices.forEach { index ->
                                allTags[index] = allTags[index].first to false
                            }
                        }
                    }
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextField(
                value = inputTag,
                onValueChange = { inputTag = it },
                modifier = Modifier.weight(1f),
                enabled = selectedTagsIndex.size < MAX_BOOKMARK_TAGS,
                placeholder = { Text(text = stringResource(RStrings.add_tags)) },
                shape = TextFieldDefaults.roundedShape,
                colors = transparentIndicatorColors
            )
            IconButton(
                onClick = throttleClick {
                    handleInputTag(inputTag, allTags)
                    inputTag = inputTag.copy(text = "")
                },
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(RStrings.add_tags),
                )
            }
        }
        if (isLoadingTags) {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                LoadingIndicator()
            }
        } else {
            // chip 默认按 48dp 最小触控尺寸占位，行距会被撑到 52dp；这里取消占位、按 chip 实际高度排布，
            // 触控区域仍由 Compose 的触控扩展兜底。
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    allTags.forEachIndexed { index, item ->
                        PillFilterChip(
                            selected = item.second,
                            onClick = throttleClick {
                                if (item.second) {
                                    allTags[index] = item.first to false
                                } else if (selectedTagsIndex.size < MAX_BOOKMARK_TAGS) {
                                    allTags[index] = item.first to true
                                } else {
                                    ToastUtil.safeShortToast(
                                        RStrings.max_bookmark_tags_reached,
                                        MAX_BOOKMARK_TAGS
                                    )
                                }
                            },
                            label = item.first,
                        )
                    }
                }
            }
        }
    }
    FlowRow(
        modifier = Modifier.align(Alignment.End).padding(start = 8.dp, top = 8.dp, end = 8.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
    ) {
        Button(
            onClick = throttleClick {
                onBookmarkClick(
                    selectedRestrict,
                    selectedTagsIndex.map { allTags[it].first },
                    isBookmarked
                )
                hideBottomSheet()
            },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier,
        ) {
            BookmarkIcon(
                isBookmarked = isBookmarked,
                isPrivate = selectedRestrict == Restrict.PRIVATE,
                iconSize = 24.dp,
                tint = LocalContentColor.current,
            )
            8f.HSpacer
            Text(
                text = stringResource(if (isBookmarked) RStrings.edit_favorite else RStrings.add_to_favorite),
                style = MaterialTheme.typography.labelLarge,
            )
        }
        if (isBookmarked) {
            OutlinedButton(
                onClick = throttleClick {
                    onBookmarkClick(Restrict.PUBLIC, null, false)
                    hideBottomSheet()
                },
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(
                    text = stringResource(RStrings.cancel_favorite),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

/** 公开 / 私人：与关注列表、收藏筛选一致的胶囊单选。 */
@Composable
private fun RestrictChips(
    selectedRestrict: Restrict,
    onRestrictChange: (Restrict) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(Restrict.PUBLIC, Restrict.PRIVATE).forEach { restrict ->
            PillFilterChip(
                selected = selectedRestrict == restrict,
                onClick = { onRestrictChange(restrict) },
                label = stringResource(
                    if (restrict == Restrict.PUBLIC) RStrings.word_public else RStrings.word_private
                ),
            )
        }
    }
}

private fun handleInputTag(
    inputTag: TextFieldValue,
    allTags: SnapshotStateList<Pair<String, Boolean>>,
) {
    val tagText = inputTag.text.trim()
    if (tagText.isNotEmpty()) {
        // 检查是否已存在于illustBookmarkDetailTags中
        val existingTagIndex = allTags.indexOfFirst { it.first == tagText }
        if (existingTagIndex != -1) {
            // 如果存在，移动到首位
            val existingTag = allTags[existingTagIndex]
            allTags.remove(existingTag)
            allTags.add(0, existingTag)
        } else {
            // 如果不存在，添加到首位
            allTags.add(0, tagText to true)
        }
    }
}
