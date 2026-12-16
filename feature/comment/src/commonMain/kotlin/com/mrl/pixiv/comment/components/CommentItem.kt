package com.mrl.pixiv.comment.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.ui.image.LoadingImage
import com.mrl.pixiv.common.compose.ui.image.UserAvatar
import com.mrl.pixiv.common.data.comment.Comment
import com.mrl.pixiv.common.data.comment.Emoji
import com.mrl.pixiv.common.repository.CommentRepository
import com.mrl.pixiv.common.repository.isSelf
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.throttleClick
import com.mrl.pixiv.strings.block_comment
import com.mrl.pixiv.strings.cancel
import com.mrl.pixiv.strings.confirm
import com.mrl.pixiv.strings.confirm_to_delete_comment
import com.mrl.pixiv.strings.delete
import com.mrl.pixiv.strings.more
import com.mrl.pixiv.strings.reply
import com.mrl.pixiv.strings.report_comment
import com.mrl.pixiv.strings.unblock_comment
import com.mrl.pixiv.strings.view_replies
import org.jetbrains.compose.resources.stringResource

private val CommentAvatarSize = 40.dp
private val CommentAvatarTouchSize = 48.dp
private val CommentAvatarSpacing = 4.dp

/** 正文列和分隔线按头像按钮的热区对齐。 */
internal val CommentContentInset = CommentAvatarTouchSize + CommentAvatarSpacing

@Composable
internal fun CommentDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = CommentContentInset),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@Composable
fun CommentItem(
    comment: Comment,
    onReplyComment: () -> Unit,
    onBlockComment: () -> Unit,
    onReportComment: () -> Unit,
    onNavToUserProfile: () -> Unit,
    onDeleteComment: () -> Unit,
    modifier: Modifier = Modifier,
    isBlockScreen: Boolean = false,
    onViewReplies: (() -> Unit)? = null,
    onRemoveBlock: () -> Unit = {},
    menuContainerColor: Color = MenuDefaults.groupStandardContainerColor,
    highlighted: Boolean = false,
) {
    val emojis by CommentRepository.emojiCacheFlow.collectAsStateWithLifecycle()
    CommentItemContent(
        comment = comment,
        isOwnComment = comment.user.isSelf,
        emojis = emojis?.emojiDefinitions.orEmpty(),
        onReplyComment = onReplyComment,
        onBlockComment = onBlockComment,
        onReportComment = onReportComment,
        onNavToUserProfile = onNavToUserProfile,
        onDeleteComment = onDeleteComment,
        modifier = modifier,
        isBlockScreen = isBlockScreen,
        onViewReplies = onViewReplies,
        onRemoveBlock = onRemoveBlock,
        menuContainerColor = menuContainerColor,
        highlighted = highlighted,
    )
}

@Composable
internal fun CommentItemContent(
    comment: Comment,
    isOwnComment: Boolean,
    emojis: List<Emoji>,
    onReplyComment: () -> Unit,
    onBlockComment: () -> Unit,
    onReportComment: () -> Unit,
    onNavToUserProfile: () -> Unit,
    onDeleteComment: () -> Unit,
    modifier: Modifier = Modifier,
    isBlockScreen: Boolean = false,
    onViewReplies: (() -> Unit)? = null,
    onRemoveBlock: () -> Unit = {},
    menuContainerColor: Color = MenuDefaults.groupStandardContainerColor,
    highlighted: Boolean = false,
) {
    var showMenu by rememberSaveable { mutableStateOf(false) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    val dateColor = if (highlighted) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    val rowContent: @Composable (Modifier) -> Unit = { rowModifier ->
        Row(
            modifier = rowModifier,
            horizontalArrangement = Arrangement.spacedBy(CommentAvatarSpacing),
        ) {
            IconButton(
                onClick = throttleClick(onClick = onNavToUserProfile),
                modifier = Modifier.size(CommentAvatarTouchSize),
                shapes = IconButtonDefaults.shapes(),
            ) {
                UserAvatar(
                    url = comment.user.profileImageUrls.medium,
                    modifier = Modifier.size(CommentAvatarSize),
                    contentDescription = comment.user.name,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = comment.user.name,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = comment.dateString,
                            style = MaterialTheme.typography.bodySmall.tabularNumbers,
                            color = dateColor,
                        )
                    }
                    if (!isOwnComment) {
                        Box {
                            IconButton(
                                onClick = throttleClick { showMenu = true },
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreHoriz,
                                    contentDescription = stringResource(RStrings.more),
                                )
                            }
                            DropdownMenuPopup(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                                DropdownMenuGroup(
                                    shapes = MenuDefaults.groupShape(0, 1),
                                    containerColor = menuContainerColor,
                                ) {
                                    if (isBlockScreen) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(RStrings.unblock_comment)) },
                                            shape = MenuDefaults.itemShape(0, 1).shape,
                                            onClick = {
                                                onRemoveBlock()
                                                showMenu = false
                                            },
                                        )
                                    } else {
                                        val itemCount = if (comment.stamp == null) 2 else 1
                                        DropdownMenuItem(
                                            text = { Text(stringResource(RStrings.block_comment)) },
                                            shape = MenuDefaults.itemShape(0, itemCount).shape,
                                            onClick = {
                                                onBlockComment()
                                                showMenu = false
                                            },
                                        )
                                        // 根据官方APP逻辑，纯stamp评论无法举报
                                        if (comment.stamp == null) {
                                            DropdownMenuItem(
                                                text = { Text(stringResource(RStrings.report_comment)) },
                                                shape = MenuDefaults.itemShape(1, itemCount).shape,
                                                onClick = {
                                                    onReportComment()
                                                    showMenu = false
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (comment.stamp != null) {
                    LoadingImage(
                        model = comment.stamp!!.stampUrl,
                        contentDescription = null,
                        modifier = Modifier
                            .size(100.dp)
                            .clip(MaterialTheme.shapes.small),
                    )
                } else {
                    val emojiMap = remember(emojis) { emojis.associateBy { it.slug } }
                    val annotatedString = remember(comment.comment, emojiMap) {
                        parseComment(comment.comment, emojiMap)
                    }
                    val inlineContent = remember(emojiMap) {
                        emojiMap.mapValues { [_, emoji] ->
                            InlineTextContent(
                                Placeholder(
                                    width = 1.em,
                                    height = 1.em,
                                    placeholderVerticalAlign = PlaceholderVerticalAlign.Center
                                )
                            ) {
                                LoadingImage(
                                    model = emoji.imageUrlMedium,
                                    contentDescription = emoji.slug,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                    Text(
                        text = annotatedString,
                        style = MaterialTheme.typography.bodyMedium,
                        inlineContent = inlineContent
                    )
                }
                if (isOwnComment || !isBlockScreen) {
                    // 文字按钮自带水平内边距，向起点偏移让按钮文字与正文对齐
                    val buttonStartPadding = ButtonDefaults.TextButtonContentPadding
                        .calculateStartPadding(LocalLayoutDirection.current)
                    FlowRow(
                        modifier = Modifier.offset(x = -buttonStartPadding),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (isOwnComment) {
                            TextButton(
                                onClick = throttleClick { showDeleteConfirm = true },
                                shapes = ButtonDefaults.shapes(),
                                contentPadding = ButtonDefaults.TextButtonContentPadding,
                            ) {
                                Text(stringResource(RStrings.delete))
                            }
                        }
                        if (!isBlockScreen) {
                            TextButton(
                                onClick = throttleClick(onClick = onReplyComment),
                                shapes = ButtonDefaults.shapes(),
                                contentPadding = ButtonDefaults.TextButtonContentPadding,
                            ) {
                                Text(stringResource(RStrings.reply))
                            }
                            if (comment.hasReplies && onViewReplies != null) {
                                TextButton(
                                    onClick = throttleClick(onClick = onViewReplies),
                                    shapes = ButtonDefaults.shapes(),
                                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                                ) {
                                    Text(stringResource(RStrings.view_replies))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (highlighted) {
        Surface(
            modifier = modifier.semantics { selected = true },
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ) {
            rowContent(Modifier.padding(horizontal = 8.dp, vertical = 6.dp))
        }
    } else {
        rowContent(modifier.semantics { selected = false })
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteComment()
                        showDeleteConfirm = false
                    },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(text = stringResource(RStrings.confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteConfirm = false },
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(text = stringResource(RStrings.cancel))
                }
            },
            title = {
                Text(text = stringResource(RStrings.confirm_to_delete_comment))
            }
        )
    }
}

private fun parseComment(comment: String, emojiMap: Map<String, Emoji>): AnnotatedString {
    return buildAnnotatedString {
        var lastIndex = 0
        val regex = "\\(([^)]+)\\)".toRegex()
        regex.findAll(comment).forEach { matchResult ->
            val [slug] = matchResult.destructured
            if (emojiMap.containsKey(slug)) {
                append(comment.substring(lastIndex, matchResult.range.first))
                appendInlineContent(slug, "($slug)")
                lastIndex = matchResult.range.last + 1
            }
        }
        if (lastIndex < comment.length) {
            append(comment.substring(lastIndex))
        }
    }
}
