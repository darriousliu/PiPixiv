package com.mrl.pixiv.profile.detail.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.IllustGridSpacing
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.theme.workCardColors
import com.mrl.pixiv.common.compose.ui.SectionHeader
import com.mrl.pixiv.common.compose.ui.illust.SquareIllustItem
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.repository.viewmodel.bookmark.BookmarkState
import com.mrl.pixiv.common.repository.viewmodel.bookmark.isBookmark
import com.mrl.pixiv.common.router.NavigateToHorizontalPictureScreen
import com.mrl.pixiv.common.util.throttleClick

private const val SPAN_COUNT = 3
private const val MAX_SHOW_ILLUST_COUNT = 6

@Composable
fun IllustWidget(
    title: String,
    endText: String,
    navToPictureScreen: NavigateToHorizontalPictureScreen,
    illusts: List<Illust>,
    sharedElementGroup: String,
    modifier: Modifier = Modifier,
    onAllClick: () -> Unit = {},
) {
    val takenIllusts = illusts.take(MAX_SHOW_ILLUST_COUNT)
    IllustWidgetLayout(
        title = title,
        endText = endText,
        itemCount = takenIllusts.size,
        onAllClick = onAllClick,
        modifier = modifier,
    ) { index, itemModifier ->
        val illust = takenIllusts[index]
        val isBookmarked = illust.isBookmark
        ElevatedCard(
            modifier = itemModifier,
            shape = MaterialTheme.shapes.medium,
            colors = workCardColors(),
        ) {
            SquareIllustItem(
                illust = illust,
                isBookmarked = isBookmarked,
                onBookmarkClick = { restrict, tags, isEdit ->
                    if (isEdit || !isBookmarked) {
                        BookmarkState.bookmarkIllust(illust.id, restrict, tags)
                    } else {
                        BookmarkState.deleteBookmarkIllust(illust.id)
                    }
                },
                navToPictureScreen = { cover ->
                    navToPictureScreen(takenIllusts, index, cover)
                },
                sharedElementSlot = "$sharedElementGroup:$index",
                modifier = Modifier,
                shape = MaterialTheme.shapes.medium,
            )
        }
    }
}

@Composable
internal fun IllustWidgetLayout(
    title: String,
    endText: String,
    itemCount: Int,
    onAllClick: () -> Unit,
    modifier: Modifier = Modifier,
    itemContent: @Composable (index: Int, modifier: Modifier) -> Unit,
) {
    Column(modifier = modifier) {
        SectionHeader(
            text = title,
            action = {
                TextButton(onClick = throttleClick(onClick = onAllClick)) {
                    Text(
                        text = endText,
                        style = LocalTextStyle.current.tabularNumbers,
                    )
                }
            },
        )
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(IllustGridSpacing.Thumbnail),
        ) {
            val count = itemCount.coerceAtMost(MAX_SHOW_ILLUST_COUNT)
            val rowCount = (count + SPAN_COUNT - 1) / SPAN_COUNT
            repeat(rowCount) { rowIndex ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(IllustGridSpacing.Thumbnail),
                ) {
                    repeat(SPAN_COUNT) { columnIndex ->
                        val index = rowIndex * SPAN_COUNT + columnIndex
                        if (index < count) {
                            itemContent(index, Modifier.weight(1f))
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}
