package com.mrl.pixiv.common.compose.ui.novel

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.theme.workCardInset
import com.mrl.pixiv.common.compose.ui.CommentEntryGroup
import com.mrl.pixiv.common.compose.ui.InfoGroup
import com.mrl.pixiv.common.compose.ui.TagItem
import com.mrl.pixiv.common.compose.ui.image.UserAvatar
import com.mrl.pixiv.common.compose.ui.rememberPixivLinkHandler
import com.mrl.pixiv.common.data.Novel
import com.mrl.pixiv.common.data.search.SearchType
import com.mrl.pixiv.common.repository.viewmodel.bookmark.isBookmark
import com.mrl.pixiv.common.router.CommentType
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.convertUtcStringToLocalDateTime
import com.mrl.pixiv.common.util.throttleClick
import com.mrl.pixiv.strings.bookmarked
import com.mrl.pixiv.strings.cover
import com.mrl.pixiv.strings.novel_work_information
import com.mrl.pixiv.strings.split_pane_close
import com.mrl.pixiv.strings.view_count
import com.mrl.pixiv.strings.word_count
import org.jetbrains.compose.resources.stringResource

internal fun validNovelSeriesId(seriesId: Long?): Long? = seriesId?.takeIf { it > 0L }

internal fun adjustedNovelBookmarkCount(
    totalBookmarks: Long,
    initiallyBookmarked: Boolean,
    currentlyBookmarked: Boolean,
): Long = (totalBookmarks + when {
    currentlyBookmarked && !initiallyBookmarked -> 1L
    !currentlyBookmarked && initiallyBookmarked -> -1L
    else -> 0L
}).coerceAtLeast(0L)

/** 优先使用非空译文，否则回退原文。 */
internal fun resolveMetadataDisplayText(
    original: String,
    translated: String?,
): String = translated?.takeIf { it.isNotBlank() } ?: original

@Composable
fun NovelMetadataBottomSheet(
    novel: Novel,
    onDismissRequest: () -> Unit,
    onSeriesClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    navigationManager: NavigationManager = currentNavigationManager(),
    onBeforeCommentClick: () -> Unit = {},
    translatedTitle: String? = null,
    translatedCaption: String? = null,
) {
    val onLinkClick = rememberPixivLinkHandler(navigationManager, beforeNavigate = onDismissRequest)

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        NovelMetadataContent(
            novel = novel,
            onAuthorClick = { authorId ->
                onDismissRequest()
                navigationManager.navigateToProfileDetailScreen(authorId)
            },
            onSeriesClick = { seriesId ->
                onDismissRequest()
                onSeriesClick(seriesId)
            },
            onTagClick = { tag ->
                onDismissRequest()
                navigationManager.navigateToSearchResultScreen(
                    searchWord = tag,
                    searchType = SearchType.NOVEL,
                )
            },
            onCaptionLinkClick = onLinkClick,
            onCommentClick = {
                onBeforeCommentClick()
                onDismissRequest()
                navigationManager.navigateToCommentScreen(novel.id, CommentType.NOVEL)
            },
            modifier = Modifier.align(Alignment.CenterHorizontally),
            translatedTitle = translatedTitle,
            translatedCaption = translatedCaption,
        )
    }
}

/** 小说作品信息内容，供底部弹层与宽屏右侧停靠侧栏共同复用。 */
@Composable
fun NovelMetadataContent(
    novel: Novel,
    onAuthorClick: (Long) -> Unit,
    onSeriesClick: (Long) -> Unit,
    onTagClick: (String) -> Unit,
    onCaptionLinkClick: (String) -> Unit,
    onCommentClick: () -> Unit,
    modifier: Modifier = Modifier,
    translatedTitle: String? = null,
    translatedCaption: String? = null,
    onClose: (() -> Unit)? = null,
    fillMaxHeightFraction: Float? = 0.85f,
) {
    val currentBookmarkState = novel.isBookmark
    val totalBookmarks = adjustedNovelBookmarkCount(
        totalBookmarks = novel.totalBookmarks,
        initiallyBookmarked = novel.isBookmarked,
        currentlyBookmarked = currentBookmarkState,
    )
    val seriesId = validNovelSeriesId(novel.series.id)
    val displayedTitle = resolveMetadataDisplayText(novel.title, translatedTitle)
    val originalTitleSubtitle = novel.title.takeIf { displayedTitle != it }
    val displayedCaption = resolveMetadataDisplayText(novel.caption, translatedCaption)

    LazyColumn(
        modifier = modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .then(
                if (fillMaxHeightFraction != null) {
                    Modifier.fillMaxHeight(fillMaxHeightFraction)
                } else {
                    Modifier.fillMaxHeight()
                }
            ),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item(key = "metadata_heading") {
            if (onClose != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(RStrings.novel_work_information),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = onClose,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(RStrings.split_pane_close),
                        )
                    }
                }
            } else {
                Text(
                    text = stringResource(RStrings.novel_work_information),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 16.dp),
                )
            }
        }

        // 紧凑横排头部：小封面 + 标题（含原文副标题）+ 作者 + 系列，避免封面占满弹层首屏。
        item(key = "metadata_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                val coverUrl = novel.imageUrls.medium.ifBlank { novel.imageUrls.squareMedium }
                if (coverUrl.isNotBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalPlatformContext.current)
                            .data(coverUrl)
                            .build(),
                        contentDescription = stringResource(RStrings.cover),
                        modifier = Modifier
                            .width(84.dp)
                            .aspectRatio(0.72f)
                            .clip(MaterialTheme.shapes.medium)
                            .background(MaterialTheme.colorScheme.workCardInset),
                        contentScale = ContentScale.Crop,
                        placeholder = rememberVectorPainter(Icons.Rounded.Refresh),
                        error = rememberVectorPainter(Icons.Rounded.ErrorOutline),
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    novel.series.title?.takeIf { it.isNotBlank() }?.let { seriesTitle ->
                        SelectionContainer {
                            Text(
                                text = seriesTitle,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(MaterialTheme.shapes.extraSmall)
                                    .then(
                                        if (seriesId != null) {
                                            Modifier.throttleClick { onSeriesClick(seriesId) }
                                        } else {
                                            Modifier
                                        }
                                    ),
                            )
                        }
                    }

                    SelectionContainer {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = displayedTitle,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                            if (originalTitleSubtitle != null) {
                                Text(
                                    text = originalTitleSubtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.small)
                            .throttleClick { onAuthorClick(novel.user.id) }
                            .padding(vertical = 4.dp),
                    ) {
                        UserAvatar(
                            url = novel.user.profileImageUrls.medium,
                            modifier = Modifier.size(28.dp),
                            onClick = throttleClick { onAuthorClick(novel.user.id) },
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        SelectionContainer {
                            Text(
                                text = novel.user.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }

        item(key = "metadata_stats") {
            SelectionContainer {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(vertical = 8.dp),
                ) {
                    NovelMetadataStat(Icons.Rounded.Favorite, stringResource(RStrings.bookmarked), totalBookmarks)
                    NovelMetadataStat(Icons.Rounded.Visibility, stringResource(RStrings.view_count), novel.totalView)
                    NovelMetadataStat(Icons.Rounded.TextFields, stringResource(RStrings.word_count), novel.textLength)
                }
            }
        }

        item(key = "metadata_created_at") {
            SelectionContainer {
                Text(
                    text = convertUtcStringToLocalDateTime(novel.createDate),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }

        if (novel.tags.isNotEmpty()) {
            item(key = "metadata_tags") {
                BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                    val tagMaxWidth = maxWidth
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        novel.tags.forEach { tag ->
                            TagItem(
                                tag = tag,
                                onClick = { onTagClick(tag.name) },
                                modifier = Modifier.widthIn(max = tagMaxWidth),
                            )
                        }
                    }
                }
            }
        }

        if (displayedCaption.isNotEmpty()) {
            item(key = "metadata_caption") {
                val linkColor = MaterialTheme.colorScheme.primary
                val caption = remember(displayedCaption, linkColor, onCaptionLinkClick) {
                    novelCaptionToAnnotatedString(
                        html = displayedCaption,
                        linkColor = linkColor,
                        onLinkClick = onCaptionLinkClick,
                    )
                }
                InfoGroup(
                    modifier = Modifier.padding(top = 12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    SelectionContainer {
                        Text(
                            text = caption,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        }

        item(key = "metadata_comments") {
            CommentEntryGroup(
                count = novel.totalComments?.toLong(),
                onClick = onCommentClick,
                modifier = Modifier.padding(top = 12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            )
        }
    }
}

@Composable
private fun NovelMetadataStat(icon: ImageVector, label: String, count: Long) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.bodyMedium.tabularNumbers,
        )
    }
}
