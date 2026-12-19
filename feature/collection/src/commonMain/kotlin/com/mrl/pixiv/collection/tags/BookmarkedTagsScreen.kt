package com.mrl.pixiv.collection.tags

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.compose.IllustGridSpacing
import com.mrl.pixiv.common.compose.layout.SingleColumnWidths
import com.mrl.pixiv.common.compose.layout.centeredColumnWidth
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastMedium
import com.mrl.pixiv.common.compose.layout.pageViewportPadding
import com.mrl.pixiv.common.compose.theme.groupContainer
import com.mrl.pixiv.common.compose.ui.ContentEmptyState
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.data.AppViewMode
import com.mrl.pixiv.common.data.Tag
import com.mrl.pixiv.common.data.search.toSearchType
import com.mrl.pixiv.common.repository.BookmarkedTagRepository
import com.mrl.pixiv.common.repository.SearchRepository
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.SettingRepository.collectAsStateWithLifecycle
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.bookmark_tags
import com.mrl.pixiv.strings.delete
import org.jetbrains.compose.resources.stringResource

@Composable
fun BookmarkedTagsScreen(
    modifier: Modifier = Modifier,
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val tags by BookmarkedTagRepository.bookmarkedTags.collectAsStateWithLifecycle()
    val appViewMode by SettingRepository.userPreferenceFlow.collectAsStateWithLifecycle { appViewMode }

    BookmarkedTagsContent(
        tags = tags,
        onBack = { navigationManager.popBackStack() },
        onTagClick = { tag ->
            when (appViewMode) {
                AppViewMode.ILLUST -> SearchRepository.addSearchHistory(tag.name)
                AppViewMode.NOVEL -> SearchRepository.addNovelSearchHistory(tag.name)
            }
            navigationManager.navigateToSearchResultScreen(
                searchWord = tag.name,
                searchType = appViewMode.toSearchType(),
            )
        },
        onRemoveTag = BookmarkedTagRepository::removeTag,
        modifier = modifier,
    )
}

internal const val BOOKMARKED_TAG_ITEM_TAG_PREFIX = "bookmarked_tag_item_"

@Composable
internal fun BookmarkedTagsContent(
    tags: List<Tag>,
    onBack: () -> Unit,
    onTagClick: (Tag) -> Unit,
    onRemoveTag: (Tag) -> Unit,
    modifier: Modifier = Modifier,
) {
    val paneInfo = currentPaneLayoutInfo()
    val isWide = paneInfo.sizeClass.isWidthAtLeastMedium
    val edgePadding = IllustGridSpacing.edgePadding(paneInfo)
    val listState = rememberLazyListState()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(RStrings.bookmark_tags)) },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(RStrings.back),
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        val bottomPadding = innerPadding.calculateBottomPadding()
        Box(
            modifier = Modifier
                .pageViewportPadding(innerPadding)
                .fillMaxSize(),
        ) {
            if (tags.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = bottomPadding),
                    contentAlignment = Alignment.Center,
                ) {
                    ContentEmptyState()
                }
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(
                    start = edgePadding,
                    top = 8.dp,
                    end = edgePadding,
                    bottom = bottomPadding + 16.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                itemsIndexed(items = tags, key = { _, tag -> tag.name }) { index, tag ->
                    val state = rememberSwipeToDismissBoxState { it / 3 }
                    val itemShapes = ListItemDefaults.segmentedShapes(index, tags.size)
                    // 宽屏将每条分段列表居中收束在 640dp 内，外层 LazyColumn 保持满宽以承接滚动条与手势。
                    Box(
                        modifier = Modifier
                            .animateItem()
                            .centeredColumnWidth(SingleColumnWidths.Form),
                    ) {
                        SwipeToDismissBox(
                            state = state,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(itemShapes.shape)
                                .testTag("$BOOKMARKED_TAG_ITEM_TAG_PREFIX$index"),
                            backgroundContent = {
                                BookmarkedTagDismissBackground(
                                    dismissDirection = state.dismissDirection,
                                    shape = itemShapes.shape,
                                )
                            },
                            onDismiss = {
                                onRemoveTag(tag)
                            },
                        ) {
                            SegmentedListItem(
                                onClick = { onTagClick(tag) },
                                shapes = itemShapes,
                                modifier = Modifier.fillMaxWidth(),
                                colors = ListItemDefaults.segmentedColors(
                                    containerColor = MaterialTheme.colorScheme.groupContainer,
                                ),
                                trailingContent = if (isWide) {
                                    {
                                        IconButton(
                                            onClick = { onRemoveTag(tag) },
                                            shapes = IconButtonDefaults.shapes(),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Delete,
                                                contentDescription = stringResource(RStrings.delete),
                                            )
                                        }
                                    }
                                } else {
                                    null
                                },
                                content = { Text(text = tag.name) },
                                supportingContent = if (tag.translatedName.isNotEmpty()) {
                                    { Text(text = tag.translatedName) }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                }
            }
            VerticalScrollbar(
                state = listState,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

@Composable
private fun BookmarkedTagDismissBackground(
    dismissDirection: SwipeToDismissBoxValue,
    shape: Shape,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = shape,
            )
    ) {
        Icon(
            imageVector = Icons.Rounded.Delete,
            contentDescription = null,
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .align(
                    when (dismissDirection) {
                        SwipeToDismissBoxValue.StartToEnd -> Alignment.CenterStart
                        SwipeToDismissBoxValue.EndToStart -> Alignment.CenterEnd
                        SwipeToDismissBoxValue.Settled -> Alignment.Center
                    }
                ),
            tint = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
}
