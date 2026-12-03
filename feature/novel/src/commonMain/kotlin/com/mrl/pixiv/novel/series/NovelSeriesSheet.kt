package com.mrl.pixiv.novel.series

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * 阅读器里的章节目录。选中章节后先收起弹层，再由阅读器在本页加载这一章。
 *
 * ViewModel 挂在阅读器页面上，按系列区分；同一次阅读里再次打开时沿用已加载的列表。
 */
@Composable
fun NovelSeriesSheet(
    seriesId: Long,
    currentNovelId: Long,
    onDismissRequest: () -> Unit,
    onChapterClick: (Long) -> Unit,
    onAuthorClick: (Long) -> Unit,
    viewModel: NovelSeriesViewModel = koinViewModel(key = "novel_series_sheet_$seriesId") {
        parametersOf(seriesId)
    },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val novels = viewModel.novels.collectAsLazyPagingItems()
    val gridState = rememberLazyGridState()
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val scope = rememberCoroutineScope()
    val dismissThen: (() -> Unit) -> Unit = { action ->
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            onDismissRequest()
            action()
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        // 弹层装的是整页章节列表，沿用系列页的 surface 底色，卡片和标签保持页面上的层次。
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        NovelSeriesList(
            state = state,
            novels = novels,
            gridState = gridState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            onChapterClick = { novelId ->
                dismissThen {
                    if (novelId != currentNovelId) onChapterClick(novelId)
                }
            },
            onAuthorClick = { userId -> dismissThen { onAuthorClick(userId) } },
            onToggleWatchlist = viewModel::toggleWatchlist,
            modifier = Modifier.fillMaxWidth(),
            currentNovelId = currentNovelId,
            inlineContentState = true,
        )
    }
}
