package com.mrl.pixiv.comment

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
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
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.compose.IllustGridSpacing
import com.mrl.pixiv.common.compose.layout.SingleColumnWidths
import com.mrl.pixiv.common.compose.layout.centeredColumnWidth
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.pageViewportPadding
import com.mrl.pixiv.common.compose.theme.groupContainer
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.ui.ContentEmptyState
import com.mrl.pixiv.common.compose.ui.ContentLoadingState
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.compose.ui.image.LoadingImage
import com.mrl.pixiv.common.compose.ui.image.UserAvatar
import com.mrl.pixiv.common.compose.ui.showUndoSnackbar
import com.mrl.pixiv.common.data.comment.Comment
import com.mrl.pixiv.common.data.comment.Emoji
import com.mrl.pixiv.common.repository.BlockingRepositoryV2
import com.mrl.pixiv.common.repository.CommentRepository
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.block_comments
import com.mrl.pixiv.strings.block_removed
import com.mrl.pixiv.strings.no_blocked_items
import com.mrl.pixiv.strings.undo
import com.mrl.pixiv.strings.unblock_comment
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

internal const val BLOCK_COMMENTS_TOP_BAR_TAG = "block_comments_top_bar"
internal const val BLOCK_COMMENTS_ITEM_TAG_PREFIX = "block_comments_item_"

@Composable
fun BlockCommentsScreen(modifier: Modifier = Modifier) {
    val navigation = currentNavigationManager()
    val blockedComments by BlockingRepositoryV2.blockCommentsFlow
        .collectAsStateWithLifecycle(initialValue = null)
    val emojis by CommentRepository.emojiCacheFlow.collectAsStateWithLifecycle()

    BlockCommentsPage(
        blockedComments = blockedComments,
        emojis = emojis?.emojiDefinitions.orEmpty(),
        onNavToUserProfile = navigation::navigateToProfileDetailScreen,
        onRemoveBlock = BlockingRepositoryV2::removeBlockComment,
        onRestore = BlockingRepositoryV2::blockComment,
        onBack = navigation::popBackStack,
        modifier = modifier,
    )
}

@Composable
internal fun BlockCommentsPage(
    blockedComments: List<Comment>?,
    emojis: List<Emoji>,
    onNavToUserProfile: (Long) -> Unit,
    onRemoveBlock: (Long) -> Unit,
    onRestore: (Comment) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()
    val removedMessage = stringResource(RStrings.block_removed)
    val undoLabel = stringResource(RStrings.undo)
    val listState = rememberLazyListState()

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(RStrings.block_comments)) },
                modifier = Modifier.testTag(BLOCK_COMMENTS_TOP_BAR_TAG),
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(RStrings.back))
                    }
                },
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
            if (blockedComments == null) {
                ContentLoadingState(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = bottomPadding),
                )
            } else {
                BlockCommentsList(
                    comments = blockedComments,
                    emojis = emojis,
                    listState = listState,
                    onNavToUserProfile = onNavToUserProfile,
                    onRemoveBlock = { comment ->
                        snackbarScope.coroutineContext.cancelChildren()
                        onRemoveBlock(comment.id)
                        snackbarScope.launch {
                            snackbarHostState.showUndoSnackbar(removedMessage, undoLabel) {
                                onRestore(comment)
                            }
                        }
                    },
                    bottomPadding = bottomPadding,
                    modifier = Modifier.fillMaxSize(),
                )
                VerticalScrollbar(
                    state = listState,
                    modifier = Modifier.align(Alignment.CenterEnd),
                )
                if (blockedComments.isEmpty()) {
                    ContentEmptyState(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = bottomPadding),
                        message = stringResource(RStrings.no_blocked_items),
                    )
                }
            }
        }
    }
}

@Composable
private fun BlockCommentsList(
    comments: List<Comment>,
    emojis: List<Emoji>,
    listState: LazyListState,
    onNavToUserProfile: (Long) -> Unit,
    onRemoveBlock: (Comment) -> Unit,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val horizontalPadding = IllustGridSpacing.edgePadding(currentPaneLayoutInfo())
    val inlineEmojis = remember(emojis) {
        emojis.associate { emoji ->
            emoji.slug to InlineTextContent(
                Placeholder(1.em, 1.em, PlaceholderVerticalAlign.Center),
            ) {
                LoadingImage(
                    model = emoji.imageUrlMedium,
                    contentDescription = emoji.slug,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
    LazyColumn(
        modifier = modifier,
        state = listState,
        contentPadding = PaddingValues(
            start = horizontalPadding,
            top = 8.dp,
            end = horizontalPadding,
            bottom = bottomPadding + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        itemsIndexed(comments, key = { _, item -> item.id }) { index, comment ->
            // 宽屏将每条评论分段项居中收束在 640dp 内，外层 LazyColumn 保持满宽以承接滚动手势与右缘滚动条。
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
                        .testTag("$BLOCK_COMMENTS_ITEM_TAG_PREFIX${comment.id}"),
                    shapes = ListItemDefaults.segmentedShapes(index, comments.size),
                    // 与设置页的分段卡片使用相同容器色。
                    colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.groupContainer),
                    verticalAlignment = Alignment.Top,
                    leadingContent = {
                        UserAvatar(
                            url = comment.user.profileImageUrls.medium,
                            modifier = Modifier.size(40.dp),
                            onClick = { onNavToUserProfile(comment.user.id) },
                            contentDescription = comment.user.name,
                        )
                    },
                    trailingContent = {
                        IconButton(
                            onClick = { onRemoveBlock(comment) },
                            shapes = IconButtonDefaults.shapes(),
                        ) {
                            Icon(Icons.Rounded.Delete, stringResource(RStrings.unblock_comment))
                        }
                    },
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(comment.user.name, style = MaterialTheme.typography.titleSmall)
                        Text(comment.dateString, style = MaterialTheme.typography.bodySmall.tabularNumbers)
                        BlockedCommentBody(comment, inlineEmojis)
                    }
                }
            }
        }
    }
}

private val emojiPattern = Regex("\\(([^)]+)\\)")

@Composable
private fun BlockedCommentBody(comment: Comment, inlineEmojis: Map<String, InlineTextContent>) {
    val stamp = comment.stamp
    if (stamp != null) {
        LoadingImage(
            model = stamp.stampUrl,
            contentDescription = null,
            modifier = Modifier
                .size(100.dp)
                .clip(MaterialTheme.shapes.small),
        )
    } else {
        val text = remember(comment.comment, inlineEmojis) {
            buildAnnotatedString {
                val body = comment.comment
                var start = 0
                for (match in emojiPattern.findAll(body)) {
                    val slug = match.groupValues[1]
                    if (slug !in inlineEmojis) continue
                    append(body, start, match.range.first)
                    appendInlineContent(slug, match.value)
                    start = match.range.last + 1
                }
                append(body, start, body.length)
            }
        }
        Text(text, style = MaterialTheme.typography.bodyMedium, inlineContent = inlineEmojis)
    }
}
