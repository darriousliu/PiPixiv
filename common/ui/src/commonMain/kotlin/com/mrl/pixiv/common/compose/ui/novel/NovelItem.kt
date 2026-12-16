package com.mrl.pixiv.common.compose.ui.novel

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.theme.workCardInset
import com.mrl.pixiv.common.compose.ui.BookmarkIcon
import com.mrl.pixiv.common.compose.ui.MetaPill
import com.mrl.pixiv.common.compose.ui.NovelBottomBookmarkSheet
import com.mrl.pixiv.common.data.AiType
import com.mrl.pixiv.common.data.Novel
import com.mrl.pixiv.common.data.Restrict
import com.mrl.pixiv.common.data.Tag
import com.mrl.pixiv.common.repository.BlockingRepositoryV2
import com.mrl.pixiv.common.repository.requireUserPreferenceValue
import com.mrl.pixiv.common.repository.viewmodel.bookmark.BookmarkState
import com.mrl.pixiv.common.repository.viewmodel.bookmark.isBookmark
import com.mrl.pixiv.common.repository.viewmodel.bookmark.isPrivateBookmark
import com.mrl.pixiv.common.util.LocaleHelper
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.allowRgb565
import com.mrl.pixiv.common.util.convertUtcStringToLocalDate
import com.mrl.pixiv.common.util.throttleClick
import com.mrl.pixiv.strings.add_to_favorite
import com.mrl.pixiv.strings.cancel_favorite
import com.mrl.pixiv.strings.edit_favorite
import com.mrl.pixiv.strings.novel_marker
import com.mrl.pixiv.strings.novel_table_of_contents
import com.mrl.pixiv.strings.view_more
import com.mrl.pixiv.strings.word_count
import org.jetbrains.compose.resources.stringResource

/** 带收藏及可选稍后读、阅读书签、查看更多的小说列表项。 */
@Composable
fun NovelItem(
    novel: Novel,
    onNovelClick: (Long) -> Unit,
    onSeriesClick: (Long) -> Unit,
    onBookmarkClick: (Boolean, Restrict, List<String>?) -> Unit,
    modifier: Modifier = Modifier,
    markerPageLabel: String? = null,
    onMarkerClick: (() -> Unit)? = null,
    showAuthor: Boolean = true,
    showDetails: Boolean = true,
    showViewMore: Boolean = true,
    showSeriesTitle: Boolean = true,
    readLaterAction: (@Composable () -> Unit)? = {
        if (LocalInspectionMode.current) {
            NovelReadLaterButtonContent(isAdded = false, onClick = {})
        } else {
            NovelReadLaterButton(novel = novel)
        }
    },
) {
    val isBlocked = if (LocalInspectionMode.current) false else BlockingRepositoryV2.collectNovelBlockAsState(novel.id)
    val isBookmarked = novel.isBookmark
    var showMetadata by rememberSaveable(novel.id, isBlocked) { mutableStateOf(false) }
    var showBookmarkSheet by rememberSaveable(novel.id) { mutableStateOf(false) }
    val seriesId = validNovelSeriesId(novel.series.id)
    val publicationDate = remember(showDetails, novel.createDate) {
        if (showDetails && novel.createDate.isNotBlank()) {
            convertUtcStringToLocalDate(novel.createDate)
        } else null
    }
    NovelCard(
        title = novel.title,
        coverUrl = novel.imageUrls.medium,
        onClick = { onNovelClick(novel.id) },
        modifier = modifier,
        author = novel.user.name.takeIf { showAuthor },
        wordCount = novel.textLength,
        publicationDate = publicationDate,
        seriesTitle = novel.series.title,
        showSeriesTitle = showSeriesTitle,
        onSeriesClick = seriesId?.let { { onSeriesClick(it) } },
        isAiGenerated = novel.novelAiType == AiType.AiGeneratedWorks,
        tags = novel.tags,
        onViewMoreClick = if (showViewMore && !isBlocked) ({ showMetadata = true }) else null,
        trailingActions = {
            readLaterAction?.invoke()
            NovelBookmarkAction(
                isBookmarked = isBookmarked,
                isPrivate = novel.isPrivateBookmark,
                count = adjustedNovelBookmarkCount(novel.totalBookmarks, novel.isBookmarked, isBookmarked),
                onClick = {
                    val restrict = if (requireUserPreferenceValue.defaultPrivateBookmark) {
                        Restrict.PRIVATE
                    } else {
                        Restrict.PUBLIC
                    }
                    onBookmarkClick(isBookmarked, restrict, null)
                },
                onLongClick = { showBookmarkSheet = true },
            )
            if (markerPageLabel != null && onMarkerClick != null) {
                NovelMarkerAction(markerPageLabel, onMarkerClick)
            }
        },
    )
    if (showMetadata && !isBlocked) {
        NovelMetadataBottomSheet(novel, { showMetadata = false }, onSeriesClick)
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

/** 作品和稍后读队列共用的小说卡片。扩展信息排在封面右侧的标签下方，底部操作栏占满卡宽。 */
@Composable
fun NovelCard(
    title: String,
    coverUrl: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    author: String? = null,
    wordCount: Long? = null,
    publicationDate: String? = null,
    seriesTitle: String? = null,
    showSeriesTitle: Boolean = true,
    onSeriesClick: (() -> Unit)? = null,
    isAiGenerated: Boolean = false,
    tags: List<Tag> = emptyList(),
    onViewMoreClick: (() -> Unit)? = null,
    trailingActions: (@Composable () -> Unit)? = null,
    metadata: (@Composable () -> Unit)? = null,
) {
    ElevatedCard(
        onClick = throttleClick(onClick = onClick),
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            NovelCardHeader(
                title = title,
                coverUrl = coverUrl,
                author = author,
                wordCount = wordCount,
                publicationDate = publicationDate,
                seriesTitle = seriesTitle?.takeIf { showSeriesTitle && it.isNotBlank() && it != title },
                onSeriesClick = onSeriesClick,
                isAiGenerated = isAiGenerated,
                tags = tags,
                metadata = metadata,
            )
            if (onViewMoreClick != null || trailingActions != null) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    // 首行的弹性间隔将操作推到末端；换行时从「查看更多」的起始边排起。
                    horizontalArrangement = if (onViewMoreClick != null) Arrangement.Start else Arrangement.End,
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onViewMoreClick != null) {
                        TextButton(
                            onClick = onViewMoreClick,
                            shapes = ButtonDefaults.shapes(),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                        ) {
                            Text(
                                text = stringResource(RStrings.view_more),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                    }
                    trailingActions?.invoke()
                }
            }
        }
    }
}

@Composable
private fun NovelCardHeader(
    title: String,
    coverUrl: String,
    author: String?,
    wordCount: Long?,
    publicationDate: String?,
    seriesTitle: String?,
    onSeriesClick: (() -> Unit)?,
    isAiGenerated: Boolean,
    tags: List<Tag>,
    metadata: (@Composable () -> Unit)?,
) {
    val context = LocalPlatformContext.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier.width(84.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.workCardInset),
        ) {
            AsyncImage(
                model = remember(context, coverUrl) {
                    ImageRequest.Builder(context).data(coverUrl).allowRgb565(true).build()
                },
                contentDescription = null,
                contentScale = ContentScale.Fit,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp, max = 132.dp),
            )
            if (isAiGenerated) {
                MetaPill("AI", modifier = Modifier.align(Alignment.TopStart).padding(4.dp))
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (seriesTitle != null) NovelCardSeriesTitle(seriesTitle, onSeriesClick)
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            NovelCardStats(author, wordCount, publicationDate)
            if (tags.isNotEmpty()) NovelCardTags(tags)
            metadata?.invoke()
        }
    }
}

@Composable
private fun NovelCardSeriesTitle(title: String, onClick: (() -> Unit)?) {
    val platformConfiguration = LocalViewConfiguration.current
    // 系列是嵌在整卡内的文字链接。系统的默认触区外扩会截走紧邻标题的点击。
    val textLinkConfiguration = remember(platformConfiguration) {
        object : ViewConfiguration by platformConfiguration {
            override val minimumTouchTargetSize = DpSize.Zero
        }
    }
    CompositionLocalProvider(LocalViewConfiguration provides textLinkConfiguration) {
        Text(
            text = title,
            modifier = if (onClick == null) Modifier else Modifier
                .clip(MaterialTheme.shapes.extraSmall)
                .clickable(
                    onClickLabel = stringResource(RStrings.novel_table_of_contents),
                    onClick = throttleClick(onClick = onClick),
                ),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun NovelCardStats(author: String?, wordCount: Long?, publicationDate: String?) {
    val name = author?.takeIf { it.isNotBlank() }
    val count = wordCount?.toString()
    val date = publicationDate?.takeIf { it.isNotBlank() }
    if (name == null && count == null && date == null) return
    val textStyle = MaterialTheme.typography.bodySmall.tabularNumbers
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val iconSize = 14.dp
    val iconGap = 2.dp
    val fieldGap = 6.dp
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val available = constraints.maxWidth
        val authorMaxWidth = remember(available, name, count, date, textStyle, measurer, density) {
            if (name == null) return@remember 0.dp
            with(density) {
                fun textWidth(text: String) = measurer.measure(text, style = textStyle, maxLines = 1).size.width
                // 与 Row、FlowRow 一样按像素分别取整，防止一像素误差把日期推到下一行。
                val iconWidth = iconSize.roundToPx() + iconGap.roundToPx()
                val gap = fieldGap.roundToPx()
                val minAuthorWidth = iconWidth + minOf(textWidth(name), textStyle.fontSize.roundToPx() + textWidth("…"))
                val countWidth = count?.let { gap + iconWidth + textWidth(it) } ?: 0
                val dateWidth = date?.let { gap + textWidth(it) } ?: 0
                when {
                    available - countWidth - dateWidth >= minAuthorWidth -> available - countWidth - dateWidth
                    available - countWidth >= minAuthorWidth -> available - countWidth
                    else -> available
                }.toDp()
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(fieldGap),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            if (name != null) {
                Row(
                    modifier = Modifier.widthIn(max = authorMaxWidth),
                    horizontalArrangement = Arrangement.spacedBy(iconGap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Person, contentDescription = null, modifier = Modifier.size(iconSize), tint = color)
                    Text(name, style = textStyle, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (count != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(iconGap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.TextFields,
                        contentDescription = stringResource(RStrings.word_count),
                        modifier = Modifier.size(iconSize),
                        tint = color,
                    )
                    Text(count, style = textStyle, color = color)
                }
            }
            if (date != null) Text(date, style = textStyle, color = color)
        }
    }
}

@Composable
private fun formattedNovelCount(count: Long): String {
    val languageTag = LocalLocale.current.toLanguageTag()
    return remember(count, languageTag) { LocaleHelper.formatCount(count, languageTag) }
}

/** 收藏图标与计数共用点击及长按目标。 */
@Composable
fun NovelBookmarkAction(
    isBookmarked: Boolean,
    isPrivate: Boolean,
    count: Long,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(if (isBookmarked) RStrings.cancel_favorite else RStrings.add_to_favorite)
    val tint by animateColorAsState(
        targetValue = if (isBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
    )
    Row(
        modifier = modifier
            .clip(MaterialTheme.shapes.extraLarge)
            .combinedClickable(
                role = Role.Button,
                onClick = onClick,
                onClickLabel = label,
                onLongClick = onLongClick,
                onLongClickLabel = stringResource(RStrings.edit_favorite),
            )
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BookmarkIcon(isBookmarked, isPrivate, iconSize = 24.dp, tint = tint, contentDescription = label)
        Text(
            text = formattedNovelCount(count),
            style = MaterialTheme.typography.labelMedium.tabularNumbers,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun NovelMarkerAction(pageLabel: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier.heightIn(min = 48.dp),
        contentPadding = PaddingValues(horizontal = 8.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Bookmark,
            contentDescription = stringResource(RStrings.novel_marker),
            modifier = Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = pageLabel,
            style = MaterialTheme.typography.labelMedium.tabularNumbers,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
