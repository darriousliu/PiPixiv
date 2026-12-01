package com.mrl.pixiv.comment.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.delete
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material3.BottomAppBarDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.mrl.pixiv.comment.MAX_COMMENT_LENGTH
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.ui.PillFilterChip
import com.mrl.pixiv.common.compose.ui.image.LoadingImage
import com.mrl.pixiv.common.data.comment.Comment
import com.mrl.pixiv.common.data.comment.Emoji
import com.mrl.pixiv.common.data.comment.Stamp
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.conditionally
import com.mrl.pixiv.common.util.isImeVisible
import com.mrl.pixiv.common.util.throttleClick
import com.mrl.pixiv.strings.add_comment
import com.mrl.pixiv.strings.cancel
import com.mrl.pixiv.strings.comment_emoji
import com.mrl.pixiv.strings.comment_stamp
import com.mrl.pixiv.strings.reply
import com.mrl.pixiv.strings.send
import kotlin.math.roundToInt
import kotlinx.collections.immutable.ImmutableList
import org.jetbrains.compose.resources.stringResource

private val EMOJI_REGEX = Regex("\\([a-zA-Z0-9_]+\\)")
private const val REPLACEMENT_STRING = "\u3000"

@Composable
fun CommentInputPlaceholder(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = BottomAppBarDefaults.containerColor,
        tonalElevation = BottomAppBarDefaults.ContainerElevation,
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
                    .heightIn(min = 40.dp)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = stringResource(RStrings.add_comment),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.Rounded.EmojiEmotions,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Send,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun CommentInput(
    state: TextFieldState,
    isSending: Boolean,
    emojis: ImmutableList<Emoji>,
    stamps: ImmutableList<Stamp>,
    onInsertEmoji: (Emoji) -> Unit,
    onSendStamp: (Stamp) -> Unit,
    onSendText: () -> Unit,
    modifier: Modifier = Modifier,
    replyTarget: Comment? = null,
    onClearReplyTarget: () -> Unit = {},
    focusRequester: FocusRequester? = null,
) {
    var showEmojiPicker by rememberSaveable { mutableStateOf(false) }
    val keyboardController = LocalSoftwareKeyboardController.current
    val imeVisibility = WindowInsets.isImeVisible

    LaunchedEffect(imeVisibility) {
        if (imeVisibility) {
            showEmojiPicker = false
        }
    }

    CommentInputContent(
        state = state,
        isSending = isSending,
        emojis = emojis,
        stamps = stamps,
        showEmojiPicker = showEmojiPicker,
        onToggleEmojiPicker = {
            showEmojiPicker = !showEmojiPicker
            if (showEmojiPicker) {
                keyboardController?.hide()
            } else {
                keyboardController?.show()
            }
        },
        onInsertEmoji = onInsertEmoji,
        onSendStamp = {
            onSendStamp(it)
            showEmojiPicker = false
            keyboardController?.hide()
        },
        onSendText = {
            onSendText()
            showEmojiPicker = false
            keyboardController?.hide()
        },
        modifier = modifier,
        replyTarget = replyTarget,
        onClearReplyTarget = onClearReplyTarget,
        focusRequester = focusRequester,
    )
}

@Composable
private fun CommentInputContent(
    state: TextFieldState,
    isSending: Boolean,
    emojis: ImmutableList<Emoji>,
    stamps: ImmutableList<Stamp>,
    showEmojiPicker: Boolean,
    onToggleEmojiPicker: () -> Unit,
    onInsertEmoji: (Emoji) -> Unit,
    onSendStamp: (Stamp) -> Unit,
    onSendText: () -> Unit,
    modifier: Modifier = Modifier,
    replyTarget: Comment? = null,
    onClearReplyTarget: () -> Unit = {},
    focusRequester: FocusRequester? = null,
) {
    val outputTransformation = remember(emojis) {
        OutputTransformation {
            val text = asCharSequence().toString()
            val matches = ArrayList<Pair<Int, Int>>()

            EMOJI_REGEX.findAll(text).forEach { matchResult ->
                val slugFull = matchResult.value
                val slug = slugFull.removeSurrounding("(", ")")
                if (emojis.any { it.slug == slug }) {
                    matches.add(matchResult.range.first to matchResult.range.last + 1)
                }
            }

            for (i in matches.indices.reversed()) {
                val (start, end) = matches[i]
                replace(start, end, "\u200B$REPLACEMENT_STRING")
            }
        }
    }
    val maxLengthTransformation = InputTransformation.maxLengthReject(MAX_COMMENT_LENGTH)

    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    val scrollState = rememberScrollState()
    val colors = TextFieldDefaults.colors()

    Surface(
        color = BottomAppBarDefaults.containerColor,
        tonalElevation = BottomAppBarDefaults.ContainerElevation,
    ) {
        Column(modifier = modifier.windowInsetsPadding(BottomAppBarDefaults.windowInsets)) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                if (replyTarget != null) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, top = 8.dp, end = 12.dp),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(RStrings.reply) + ": " + replyTarget.user.name,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            IconButton(
                                onClick = onClearReplyTarget,
                                shapes = IconButtonDefaults.shapes(),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(RStrings.cancel),
                                )
                            }
                        }
                    }
                }
                CompositionLocalProvider(LocalTextSelectionColors provides colors.textSelectionColors) {
                    val interactionSource = remember { MutableInteractionSource() }
                    val textStyle = LocalTextStyle.current
                    val textColor = textStyle.color.takeOrElse {
                        val focused = interactionSource.collectIsFocusedAsState().value
                        colors.textColor(enabled = true, isError = false, focused = focused)
                    }
                    val mergedTextStyle = textStyle.merge(TextStyle(color = textColor))
                    BasicTextField(
                        state = state,
                        modifier = Modifier
                            .fillMaxWidth()
                            .conditionally(focusRequester != null) {
                                focusRequester(focusRequester!!)
                            }
                            .onKeyEvent { event ->
                                if (event.key == Key.Backspace) {
                                    val selection = state.selection
                                    if (selection.collapsed && selection.start > 0) {
                                        val text = state.text.toString()
                                        val cursor = selection.start
                                        if (text[cursor - 1] == ')') {
                                            val start = text.lastIndexOf('(', cursor - 1)
                                            if (start != -1) {
                                                val potentialSlug = text.substring(start, cursor)
                                                if (EMOJI_REGEX.matches(potentialSlug)) {
                                                    val slugName =
                                                        potentialSlug.removeSurrounding("(", ")")
                                                    if (emojis.any { it.slug == slugName }) {
                                                        state.edit {
                                                            delete(start, cursor)
                                                        }
                                                        return@onKeyEvent true
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                false
                            },
                        enabled = !isSending,
                        lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 4),
                        inputTransformation = maxLengthTransformation,
                        textStyle = mergedTextStyle,
                        onTextLayout = { textLayoutResult = it() },
                        cursorBrush = SolidColor(colors.cursorColor(false)),
                        outputTransformation = outputTransformation,
                        decorator = { innerTextField ->
                            val layout = textLayoutResult
                            val text = state.text
                            // 从原始文本解析需要绘制的表情。
                            val matchedEmojis = remember(text, emojis) {
                                val list = mutableListOf<Emoji>()
                                EMOJI_REGEX.findAll(text).forEach { matchResult ->
                                    val slug = matchResult.value.removeSurrounding("(", ")")
                                    emojis.find { it.slug == slug }?.let { list.add(it) }
                                }
                                list
                            }

                            Box(modifier = Modifier.padding(8.dp).clipToBounds()) {
                                if (text.isEmpty()) {
                                    Text(
                                        text = stringResource(
                                            if (replyTarget != null) RStrings.reply else RStrings.add_comment
                                        ),
                                        style = mergedTextStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                innerTextField()

                                if (layout != null) {
                                    val visualText = layout.layoutInput.text
                                    var searchIndex = 0
                                    var emojiIndex = 0

                                    while (emojiIndex < matchedEmojis.size && searchIndex < visualText.length) {
                                        val index = visualText.indexOf(REPLACEMENT_STRING, searchIndex)
                                        if (index == -1) break

                                        val emoji = matchedEmojis[emojiIndex]
                                        if (index < visualText.length) {
                                            val bounds = layout.getBoundingBox(index)
                                            LoadingImage(
                                                model = emoji.imageUrlMedium,
                                                contentDescription = emoji.slug,
                                                modifier = Modifier
                                                    .layout { measurable, _ ->
                                                        val width =
                                                            bounds.width.roundToInt().coerceAtLeast(0)
                                                        val height =
                                                            bounds.height.roundToInt().coerceAtLeast(0)

                                                        val placeable = measurable.measure(
                                                            Constraints.fixed(width, height)
                                                        )
                                                        layout(placeable.width, placeable.height) {
                                                            placeable.place(
                                                                bounds.left.roundToInt(),
                                                                bounds.top.roundToInt() - scrollState.value
                                                            )
                                                        }
                                                    },
                                            )
                                        }

                                        searchIndex = index + REPLACEMENT_STRING.length
                                        emojiIndex++
                                    }
                                }
                            }
                        },
                        scrollState = scrollState,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val emojiIcon: @Composable () -> Unit = {
                    Icon(
                        imageVector = Icons.Rounded.EmojiEmotions,
                        contentDescription = stringResource(RStrings.comment_emoji),
                    )
                }
                if (showEmojiPicker) {
                    FilledTonalIconButton(
                        onClick = onToggleEmojiPicker,
                        shapes = IconButtonDefaults.shapes(),
                        content = emojiIcon,
                    )
                } else {
                    IconButton(
                        onClick = onToggleEmojiPicker,
                        shapes = IconButtonDefaults.shapes(),
                        content = emojiIcon,
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "${state.text.length}/$MAX_COMMENT_LENGTH",
                    style = MaterialTheme.typography.bodyMedium.tabularNumbers,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (isSending) {
                    LoadingIndicator(
                        modifier = Modifier
                            .padding(12.dp)
                            .size(24.dp)
                    )
                } else {
                    IconButton(onClick = onSendText, shapes = IconButtonDefaults.shapes()) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = stringResource(RStrings.send),
                        )
                    }
                }
            }
            if (showEmojiPicker) {
                EmojiPalette(
                    emojis = emojis,
                    stamps = stamps,
                    onInsertEmoji = onInsertEmoji,
                    onSendStamp = onSendStamp,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .height(200.dp),
                )
            }
        }
    }
}


@Composable
private fun EmojiPalette(
    emojis: ImmutableList<Emoji>,
    stamps: ImmutableList<Stamp>,
    onInsertEmoji: (Emoji) -> Unit,
    onSendStamp: (Stamp) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pagerState = rememberPagerState { 2 }
    Column(
        modifier = modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                RStrings.comment_emoji,
                RStrings.comment_stamp,
            ).forEachIndexed { index, resId ->
                PillFilterChip(
                    selected = pagerState.currentPage == index,
                    onClick = throttleClick { pagerState.requestScrollToPage(index) },
                    label = stringResource(resId),
                )
            }
        }
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.Top,
            beyondViewportPageCount = 1,
        ) { index ->
            LazyVerticalGrid(
                columns = GridCells.Adaptive(if (index == 0) 48.dp else 80.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (index == 0) {
                    items(
                        items = emojis,
                        key = { it.id }
                    ) { emoji ->
                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(MaterialTheme.shapes.small)
                                .clickable { onInsertEmoji(emoji) },
                            contentAlignment = Alignment.Center,
                        ) {
                            AsyncImage(
                                model = emoji.imageUrlMedium,
                                contentDescription = emoji.slug,
                                modifier = Modifier.size(40.dp).clip(MaterialTheme.shapes.small),
                            )
                        }
                    }
                } else {
                    items(
                        items = stamps,
                        key = { it.stampId }
                    ) {
                        AsyncImage(
                            model = it.stampUrl,
                            contentDescription = null,
                            modifier = Modifier
                                .aspectRatio(1f)
                                .fillMaxSize()
                                .clip(MaterialTheme.shapes.small)
                                .throttleClick(indication = ripple()) {
                                    onSendStamp(it)
                                }
                        )
                    }
                }
            }
        }
    }

}
