package com.mrl.pixiv.profile.detail.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.ui.SectionHeader
import com.mrl.pixiv.common.compose.ui.novel.NovelItem
import com.mrl.pixiv.common.compose.ui.novel.NovelPreviewGrid
import com.mrl.pixiv.common.data.Novel
import com.mrl.pixiv.common.repository.viewmodel.bookmark.BookmarkState
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.throttleClick
import com.mrl.pixiv.strings.view_all
import org.jetbrains.compose.resources.stringResource

private const val MAX_PROFILE_NOVEL_PREVIEW_COUNT = 3

internal fun <T> previewProfileNovels(novels: List<T>): List<T> =
    novels.take(MAX_PROFILE_NOVEL_PREVIEW_COUNT)

@Composable
internal fun ProfileNovelPreview(
    title: String,
    novels: List<Novel>,
    showAuthor: Boolean,
    onAllClick: () -> Unit,
    onNovelClick: (Long) -> Unit,
    onSeriesClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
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
                    Text(text = stringResource(RStrings.view_all))
                }
            },
        )
        val previewNovels = previewProfileNovels(novels)
        NovelPreviewGrid(
            itemCount = previewNovels.size,
            modifier = Modifier.padding(top = 8.dp),
        ) { index ->
            val novel = previewNovels[index]
            NovelItem(
                novel = novel,
                onNovelClick = onNovelClick,
                onSeriesClick = onSeriesClick,
                onBookmarkClick = { isBookmarked, restrict, tags ->
                    if (isBookmarked) {
                        BookmarkState.deleteBookmarkNovel(novel.id)
                    } else {
                        BookmarkState.bookmarkNovel(novel.id, restrict, tags)
                    }
                },
                showAuthor = showAuthor,
                showDetails = false,
                showViewMore = false,
                readLaterAction = null,
            )
        }
    }
}
