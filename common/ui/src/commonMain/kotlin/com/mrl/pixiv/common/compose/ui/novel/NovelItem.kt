package com.mrl.pixiv.common.compose.ui.novel

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.theme.workCardColors
import com.mrl.pixiv.common.compose.theme.workCardInset
import com.mrl.pixiv.common.compose.ui.BookmarkIcon
import com.mrl.pixiv.common.compose.ui.MetaPill
import com.mrl.pixiv.common.compose.ui.NovelBottomBookmarkSheet
import com.mrl.pixiv.common.data.AiType
import com.mrl.pixiv.common.data.Novel
import com.mrl.pixiv.common.data.Restrict
import com.mrl.pixiv.common.repository.BlockingRepositoryV2
import com.mrl.pixiv.common.repository.requireUserPreferenceValue
import com.mrl.pixiv.common.repository.viewmodel.bookmark.BookmarkState
import com.mrl.pixiv.common.repository.viewmodel.bookmark.isBookmark
import com.mrl.pixiv.common.repository.viewmodel.bookmark.isPrivateBookmark
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.allowRgb565
import com.mrl.pixiv.common.util.convertUtcStringToLocalDateTime
import com.mrl.pixiv.common.util.throttleClick
import com.mrl.pixiv.strings.liked
import com.mrl.pixiv.strings.novel_table_of_contents
import com.mrl.pixiv.strings.view_more
import com.mrl.pixiv.strings.word_count
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration.Companion.seconds

/** 带稍后读、收藏及可选阅读书签的小说列表项。 */
@Composable
fun NovelItem(
    novel: Novel,
    onNovelClick: (Long) -> Unit,
    onSeriesClick: (Long) -> Unit,
    onBookmarkClick: (Boolean, Restrict, List<String>?) -> Unit,
    modifier: Modifier = Modifier,
    markerPageLabel: String? = null,
    onMarkerClick: (() -> Unit)? = null,
    compactTitle: Boolean = false,
    compactMarkerLayout: Boolean = false,
    readLaterAction: @Composable () -> Unit = { NovelReadLaterButton(novel = novel) },
) {
    val isBlocked = BlockingRepositoryV2.collectNovelBlockAsState(novel.id)
    var showMetadata by rememberSaveable(novel.id, isBlocked) { mutableStateOf(false) }
    NovelItem(
        novel = novel,
        onNovelClick = onNovelClick,
        onSeriesClick = onSeriesClick,
        modifier = modifier,
        compactTitle = compactTitle,
        compactMarkerLayout = compactMarkerLayout,
        onViewMoreClick = if (isBlocked) null else ({ showMetadata = true }),
        trailingActions = {
            NovelItemActions(novel, onBookmarkClick, markerPageLabel, onMarkerClick, readLaterAction)
        },
    )
    if (showMetadata && !isBlocked) {
        NovelMetadataBottomSheet(
            novel = novel,
            onDismissRequest = { showMetadata = false },
            onSeriesClick = onSeriesClick,
        )
    }
}

/** 主页预览可隐藏作者和详细信息；没有末尾操作时，收藏数随字数一起展示。 */
@Composable
fun NovelItem(
    novel: Novel,
    onNovelClick: (Long) -> Unit,
    onSeriesClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    showAuthor: Boolean = true,
    showDetails: Boolean = true,
    compactTitle: Boolean = false,
    compactMarkerLayout: Boolean = false,
    onViewMoreClick: (() -> Unit)? = null,
    trailingActions: (@Composable () -> Unit)? = null,
) {
    val seriesId = validNovelSeriesId(novel.series.id)
    NovelCard(
        title = novel.title,
        coverUrl = novel.imageUrls.medium,
        onClick = { onNovelClick(novel.id) },
        modifier = modifier,
        author = novel.user.name.takeIf { showAuthor },
        seriesTitle = novel.series.title,
        onSeriesClick = seriesId?.let { { onSeriesClick(it) } },
        compactTitle = compactTitle,
        coverWidth = if (compactMarkerLayout) 56.dp else 72.dp,
        onViewMoreClick = onViewMoreClick,
        trailingActions = trailingActions,
        metadata = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                NovelStatistic(Icons.Rounded.TextFields, stringResource(RStrings.word_count), novel.textLength)
                if (trailingActions == null) {
                    NovelStatistic(Icons.Rounded.Favorite, stringResource(RStrings.liked), novel.totalBookmarks)
                }
                if (novel.novelAiType == AiType.AiGeneratedWorks) {
                    MetaPill("AI", containerColor = MaterialTheme.colorScheme.workCardInset)
                }
            }
            if (showDetails && novel.createDate.isNotBlank()) {
                Text(
                    text = remember(novel.createDate) { convertUtcStringToLocalDateTime(novel.createDate) },
                    style = MaterialTheme.typography.labelSmall.tabularNumbers,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (novel.tags.isNotEmpty()) {
                val tags = if (showDetails) novel.tags.take(3) else novel.tags
                Text(
                    text = tags.joinToString(" ") { tag ->
                        if (showDetails && tag.translatedName.isNotEmpty()) {
                            "#${tag.name} ${tag.translatedName}"
                        } else {
                            "#${tag.name}"
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (showDetails) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
    )
}

/** 作品列表与本地稍后读队列共用的小说卡片。扩展信息放在作者下方，操作放在右侧。 */
@Composable
fun NovelCard(
    title: String,
    coverUrl: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    author: String? = null,
    seriesTitle: String? = null,
    onSeriesClick: (() -> Unit)? = null,
    compactTitle: Boolean = false,
    coverWidth: Dp = 72.dp,
    onViewMoreClick: (() -> Unit)? = null,
    trailingActions: (@Composable () -> Unit)? = null,
    metadata: @Composable () -> Unit = {},
) {
    val context = LocalPlatformContext.current
    ElevatedCard(
        onClick = throttleClick(onClick = onClick),
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = workCardColors(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AsyncImage(
                model = remember(context, coverUrl) {
                    ImageRequest.Builder(context)
                        .data(coverUrl)
                        .allowRgb565(true)
                        .crossfade(1.seconds.inWholeMilliseconds.toInt())
                        .build()
                },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(coverWidth)
                    .aspectRatio(3f / 4f)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.workCardInset),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = title,
                    style = if (compactTitle) {
                        MaterialTheme.typography.titleSmall
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!seriesTitle.isNullOrBlank() && onSeriesClick != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                onClickLabel = stringResource(RStrings.novel_table_of_contents),
                                onClick = throttleClick(onClick = onSeriesClick),
                            )
                            .heightIn(min = 48.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Text(
                            text = seriesTitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (!author.isNullOrBlank()) {
                    Text(
                        text = author,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                metadata()
            }
            if (trailingActions != null) {
                Column(
                    modifier = Modifier.align(Alignment.CenterVertically).widthIn(max = 80.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    trailingActions()
                }
            }
        }
        if (onViewMoreClick != null) {
            TextButton(
                onClick = onViewMoreClick,
                modifier = Modifier.align(Alignment.End).padding(end = 8.dp),
            ) {
                Text(stringResource(RStrings.view_more))
            }
        }
    }
}

@Composable
private fun NovelStatistic(icon: ImageVector, label: String, count: Long) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelMedium.tabularNumbers,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun NovelItemActions(
    novel: Novel,
    onBookmarkClick: (Boolean, Restrict, List<String>?) -> Unit,
    markerPageLabel: String?,
    onMarkerClick: (() -> Unit)?,
    readLaterAction: @Composable () -> Unit,
) {
    val isBookmarked = novel.isBookmark
    var showBookmarkSheet by rememberSaveable(novel.id) { mutableStateOf(false) }

    readLaterAction()
    IconButton(
        onClick = {
            val restrict = if (requireUserPreferenceValue.defaultPrivateBookmark) {
                Restrict.PRIVATE
            } else {
                Restrict.PUBLIC
            }
            onBookmarkClick(isBookmarked, restrict, null)
        },
        onLongClick = { showBookmarkSheet = true },
    ) {
        BookmarkIcon(isBookmarked = isBookmarked, isPrivate = novel.isPrivateBookmark, iconSize = 24.dp)
    }
    Text(
        text = novel.totalBookmarks.toString(),
        style = MaterialTheme.typography.labelSmall.tabularNumbers,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (markerPageLabel != null && onMarkerClick != null) {
        IconButton(onClick = onMarkerClick) {
            Icon(imageVector = Icons.Rounded.Bookmark, contentDescription = markerPageLabel)
        }
        Text(
            text = markerPageLabel,
            style = MaterialTheme.typography.labelSmall.tabularNumbers,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (showBookmarkSheet) {
        NovelBottomBookmarkSheet(
            hideBottomSheet = { showBookmarkSheet = false },
            novel = novel,
            bottomSheetState = rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            ),
            onBookmarkClick = { restrict, tags, isEdit ->
                if (isEdit || !isBookmarked) {
                    BookmarkState.bookmarkNovel(novel.id, restrict, tags)
                } else {
                    BookmarkState.deleteBookmarkNovel(novel.id)
                }
            },
        )
    }
}
