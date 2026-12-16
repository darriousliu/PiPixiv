package com.mrl.pixiv.novel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import com.mrl.pixiv.common.compose.theme.groupContainer
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.ui.ContentEmptyState
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.novel.series.NovelSeriesList
import com.mrl.pixiv.novel.series.NovelSeriesViewModel
import com.mrl.pixiv.strings.novel_table_of_contents
import com.mrl.pixiv.strings.novel_toc_chapters_empty
import com.mrl.pixiv.strings.novel_toc_jump_marker
import com.mrl.pixiv.strings.novel_toc_tab_chapters
import com.mrl.pixiv.strings.novel_toc_tab_series
import com.mrl.pixiv.strings.split_pane_close
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/** 正文中的 [chapter:] 章节锚点。 */
internal data class NovelChapterAnchor(
    val paragraphIndex: Int,
    val title: String,
    val order: Int,
)

/** 从当前展示的正文片段中提取全部 [chapter:] 章节锚点（翻译态自动得到译文章节名）。 */
internal fun extractNovelChapters(spans: List<NovelSpanData>): List<NovelChapterAnchor> {
    var order = 0
    return buildList {
        spans.forEachIndexed { index, span ->
            if (span is NovelSpanData.Chapter) {
                val title = span.value.trim()
                if (title.isNotEmpty()) {
                    order += 1
                    add(
                        NovelChapterAnchor(
                            paragraphIndex = index,
                            title = title,
                            order = order,
                        )
                    )
                }
            }
        }
    }
}

/** 根据当前可见段落索引计算所在文内章节下标（未进入任何章节前返回 null）。 */
internal fun activeNovelChapterIndex(
    chapters: List<NovelChapterAnchor>,
    currentParagraphIndex: Int,
): Int? {
    if (chapters.isEmpty() || currentParagraphIndex < 0) return null
    var active: Int? = null
    for (i in chapters.indices) {
        if (chapters[i].paragraphIndex <= currentParagraphIndex) {
            active = i
        } else {
            break
        }
    }
    return active
}

/**
 * 阅读器目录弹层（G-12）：支持单篇文内 [chapter:] 章节与系列全话双视图，并附带 Pixiv 云端书签快捷跳转。
 */
@Composable
internal fun NovelTocSheet(
    chapters: List<NovelChapterAnchor>,
    activeChapterIndex: Int?,
    seriesId: Long?,
    currentNovelId: Long,
    markerPage: Int?,
    onDismissRequest: () -> Unit,
    onInNovelChapterClick: (NovelChapterAnchor) -> Unit,
    onSeriesChapterClick: (Long) -> Unit,
    onAuthorClick: (Long) -> Unit,
    onJumpToMarkerPage: (Int) -> Unit,
    modifier: Modifier = Modifier,
    initialShowSeriesTab: Boolean = false,
    seriesContent: (@Composable (Modifier) -> Unit)? = null,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val scope = rememberCoroutineScope()
    val dismissThen: (() -> Unit) -> Unit = { action ->
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            onDismissRequest()
            action()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        // 弹层承载整页目录列表，沿用页面 surface 底色保持层级一致。
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        NovelTocContent(
            chapters = chapters,
            activeChapterIndex = activeChapterIndex,
            seriesId = seriesId,
            currentNovelId = currentNovelId,
            markerPage = markerPage,
            onInNovelChapterClick = { anchor ->
                dismissThen { onInNovelChapterClick(anchor) }
            },
            onSeriesChapterClick = { novelId ->
                dismissThen {
                    if (novelId != currentNovelId) onSeriesChapterClick(novelId)
                }
            },
            onAuthorClick = { userId ->
                dismissThen { onAuthorClick(userId) }
            },
            onJumpToMarkerPage = { page ->
                dismissThen { onJumpToMarkerPage(page) }
            },
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.85f),
            initialShowSeriesTab = initialShowSeriesTab,
            seriesContent = seriesContent,
        )
    }
}

/** 阅读器目录主体内容，供窄屏底部弹层与宽屏右侧停靠侧栏共同复用。 */
@Composable
internal fun NovelTocContent(
    chapters: List<NovelChapterAnchor>,
    activeChapterIndex: Int?,
    seriesId: Long?,
    currentNovelId: Long,
    markerPage: Int?,
    onInNovelChapterClick: (NovelChapterAnchor) -> Unit,
    onSeriesChapterClick: (Long) -> Unit,
    onAuthorClick: (Long) -> Unit,
    onJumpToMarkerPage: (Int) -> Unit,
    modifier: Modifier = Modifier,
    initialShowSeriesTab: Boolean = false,
    onClose: (() -> Unit)? = null,
    seriesContent: (@Composable (Modifier) -> Unit)? = null,
) {
    val hasChapters = chapters.isNotEmpty()
    val hasSeries = seriesId != null && seriesId > 0L
    var selectedTab by rememberSaveable(currentNovelId, hasChapters, hasSeries, initialShowSeriesTab) {
        mutableIntStateOf(if (initialShowSeriesTab && hasSeries) 1 else if (hasChapters) 0 else 1)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(RStrings.novel_table_of_contents),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (onClose != null) {
                IconButton(
                    onClick = onClose,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(RStrings.split_pane_close),
                    )
                }
            } else if (markerPage != null && markerPage > 0) {
                NovelTocMarkerChip(
                    markerPage = markerPage,
                    onClick = { onJumpToMarkerPage(markerPage) },
                )
            }
        }

        if (onClose != null && markerPage != null && markerPage > 0) {
            NovelTocMarkerChip(
                markerPage = markerPage,
                onClick = { onJumpToMarkerPage(markerPage) },
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp),
            )
        }

        if (hasChapters && hasSeries) {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(stringResource(RStrings.novel_toc_tab_chapters)) },
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text(stringResource(RStrings.novel_toc_tab_series)) },
                )
            }
        }

        val showChaptersTab = when {
            hasChapters && hasSeries -> selectedTab == 0
            hasChapters -> true
            else -> false
        }

        if (showChaptersTab) {
            NovelInTextChapterList(
                chapters = chapters,
                activeChapterIndex = activeChapterIndex,
                onChapterClick = onInNovelChapterClick,
                modifier = Modifier.weight(1f),
            )
        } else if (hasSeries) {
            if (seriesContent != null) {
                seriesContent(Modifier.weight(1f))
            } else {
                NovelSeriesTabContent(
                    seriesId = seriesId,
                    currentNovelId = currentNovelId,
                    onChapterClick = { novelId ->
                        if (novelId != currentNovelId) onSeriesChapterClick(novelId)
                    },
                    onAuthorClick = onAuthorClick,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            ContentEmptyState(
                message = stringResource(RStrings.novel_toc_chapters_empty),
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
        }
    }
}

@Composable
private fun NovelTocMarkerChip(
    markerPage: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AssistChip(
        onClick = onClick,
        modifier = modifier,
        label = {
            Text(
                text = stringResource(RStrings.novel_toc_jump_marker, markerPage),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Bookmark,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NovelInTextChapterList(
    chapters: List<NovelChapterAnchor>,
    activeChapterIndex: Int?,
    onChapterClick: (NovelChapterAnchor) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(activeChapterIndex, chapters.size) {
        val target = activeChapterIndex ?: return@LaunchedEffect
        if (target in chapters.indices) {
            listState.scrollToItem((target - 1).coerceAtLeast(0))
        }
    }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        itemsIndexed(
            items = chapters,
            key = { _, item -> item.paragraphIndex },
        ) { index, chapter ->
            val isActive = index == activeChapterIndex
            val containerColor = if (isActive) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.groupContainer
            }
            val contentColor = if (isActive) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            }
            SegmentedListItem(
                onClick = { onChapterClick(chapter) },
                shapes = ListItemDefaults.segmentedShapes(index, chapters.size),
                colors = ListItemDefaults.segmentedColors(
                    containerColor = containerColor,
                    contentColor = contentColor,
                ),
                leadingContent = {
                    Text(
                        text = chapter.order.toString().padStart(2, '0'),
                        style = MaterialTheme.typography.labelLarge.tabularNumbers,
                        color = if (isActive) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                },
                content = {
                    Text(
                        text = chapter.title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun NovelSeriesTabContent(
    seriesId: Long,
    currentNovelId: Long,
    onChapterClick: (Long) -> Unit,
    onAuthorClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: NovelSeriesViewModel = koinViewModel(key = "novel_series_sheet_$seriesId") {
        parametersOf(seriesId)
    },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val novels = viewModel.novels.collectAsLazyPagingItems()
    val gridState = rememberLazyGridState()
    NovelSeriesList(
        state = state,
        novels = novels,
        gridState = gridState,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
        onChapterClick = onChapterClick,
        onAuthorClick = onAuthorClick,
        onToggleWatchlist = viewModel::toggleWatchlist,
        modifier = modifier.fillMaxWidth(),
        currentNovelId = currentNovelId,
        inlineContentState = true,
    )
}
