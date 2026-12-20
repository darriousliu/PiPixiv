package com.mrl.pixiv.profile.detail.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.IllustGridDefaults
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
    IllustWidgetLayout(
        title = title,
        endText = endText,
        itemCount = illusts.size,
        onAllClick = onAllClick,
        modifier = modifier,
    ) { index, visibleCount ->
        val illust = illusts[index]
        val isBookmarked = illust.isBookmark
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
                navToPictureScreen(illusts.take(visibleCount), index, cover)
            },
            sharedElementSlot = "$sharedElementGroup:$index",
            shape = MaterialTheme.shapes.medium,
        )
    }
}

@Composable
internal fun IllustWidgetLayout(
    title: String,
    endText: String,
    itemCount: Int,
    onAllClick: () -> Unit,
    modifier: Modifier = Modifier,
    itemContent: @Composable (index: Int, visibleCount: Int) -> Unit,
) {
    Column(modifier = modifier) {
        SectionHeader(
            text = title,
            action = {
                TextButton(
                    onClick = throttleClick(onClick = onAllClick),
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(
                        text = endText,
                        style = LocalTextStyle.current.tabularNumbers,
                    )
                }
            },
        )
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        ) {
            val columns = with(IllustGridDefaults.userWorkCells()) {
                with(LocalDensity.current) {
                    calculateCrossAxisCellSizes(constraints.maxWidth, IllustGridSpacing.Thumbnail.roundToPx()).size
                }
            }
            val visibleCount = minOf(itemCount, columns * 2)
            Column(verticalArrangement = Arrangement.spacedBy(IllustGridSpacing.Thumbnail)) {
                for (rowStart in 0 until visibleCount step columns) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(IllustGridSpacing.Thumbnail),
                    ) {
                        repeat(columns) { column ->
                            val index = rowStart + column
                            if (index < visibleCount) {
                                ElevatedCard(
                                    modifier = Modifier.weight(1f),
                                    shape = MaterialTheme.shapes.medium,
                                    colors = workCardColors(),
                                ) {
                                    itemContent(index, visibleCount)
                                }
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}
