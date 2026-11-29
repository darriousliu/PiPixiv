package com.mrl.pixiv.comment

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.comment.components.CommentItemContent
import com.mrl.pixiv.common.compose.IllustGridSpacing
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.theme.groupContainer
import com.mrl.pixiv.common.compose.ui.ContentEmptyState
import com.mrl.pixiv.common.data.comment.Comment
import com.mrl.pixiv.common.data.comment.Emoji
import com.mrl.pixiv.common.repository.BlockingRepositoryV2
import com.mrl.pixiv.common.repository.CommentRepository
import com.mrl.pixiv.common.repository.requireUserInfoValue
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.block_comments
import com.mrl.pixiv.strings.no_blocked_items
import org.jetbrains.compose.resources.stringResource

@Composable
fun BlockCommentsScreen(
    modifier: Modifier = Modifier,
    embedded: Boolean = false,
) {
    val navigationManager = currentNavigationManager()
    val blockedComments by BlockingRepositoryV2.blockCommentsFlow
        .collectAsStateWithLifecycle(emptyList())
    val emojis by CommentRepository.emojiCacheFlow.collectAsStateWithLifecycle()
    val content: @Composable (Modifier) -> Unit = { contentModifier ->
        BlockCommentsContent(
            blockedComments = blockedComments,
            currentUserId = requireUserInfoValue.user.id,
            emojis = emojis?.emojiDefinitions.orEmpty(),
            onNavToUserProfile = navigationManager::navigateToProfileDetailScreen,
            onRemoveBlock = BlockingRepositoryV2::removeBlockComment,
            modifier = contentModifier,
        )
    }
    if (embedded) {
        content(modifier)
    } else {
        Scaffold(
            modifier = modifier,
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(RStrings.block_comments)) },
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
                )
            },
        ) { innerPadding ->
            content(Modifier.padding(innerPadding))
        }
    }
}

@Composable
internal fun BlockCommentsContent(
    blockedComments: List<Comment>,
    currentUserId: Long,
    emojis: List<Emoji>,
    onNavToUserProfile: (Long) -> Unit,
    onRemoveBlock: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (blockedComments.isEmpty()) {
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
        itemsIndexed(
            items = blockedComments,
            key = { _, item -> item.id },
            contentType = { _, _ -> "blocked-comment" },
        ) { index, comment ->
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(index, blockedComments.size),
                colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.groupContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                CommentItemContent(
                    comment = comment,
                    isOwnComment = comment.user.id == currentUserId,
                    emojis = emojis,
                    onReplyComment = {},
                    onBlockComment = {},
                    onReportComment = {},
                    onNavToUserProfile = { onNavToUserProfile(comment.user.id) },
                    onDeleteComment = {},
                    isBlockScreen = true,
                    onRemoveBlock = { onRemoveBlock(comment.id) },
                )
            }
        }
    }
}
