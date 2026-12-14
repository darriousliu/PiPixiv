package com.mrl.pixiv.common.compose.ui.illust

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.ImageUrls
import com.mrl.pixiv.common.data.MetaSinglePage
import com.mrl.pixiv.common.data.Type
import com.mrl.pixiv.common.data.User
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.liked
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalSharedTransitionApi::class)
class IllustFrameBlockStateTest {
    @Test
    fun togglingBlockStateInSquareGridHidesAndRestoresBookmarkWithoutLayoutCrash() =
        runDesktopComposeUiTest(width = 400, height = 600) {
            val gridState = LazyGridState()
            var blockedIds by mutableStateOf(setOf(1L, 3L))
            val illusts = List(18) { index ->
                Illust(
                    id = index.toLong(),
                    title = "Illust $index",
                    type = Type.Illust,
                    imageUrls = ImageUrls(),
                    user = User(id = index.toLong(), name = "Author $index"),
                    width = 100,
                    height = 100,
                    metaSinglePage = MetaSinglePage(),
                    totalView = 0,
                    totalBookmarks = 0,
                    isBookmarked = false,
                )
            }

            setContent {
                MaterialExpressiveTheme {
                    SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
                        LazyVerticalGrid(
                            modifier = Modifier.fillMaxSize(),
                            state = gridState,
                            columns = GridCells.Fixed(3),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            items(count = illusts.size, key = { index -> "${index}_${illusts[index].id}" }) { index ->
                                val illust = illusts[index]
                                IllustFrame(
                                    illust = illust,
                                    square = true,
                                    isBlocked = illust.id in blockedIds,
                                    isBookmarked = false,
                                    isPrivate = false,
                                    onOpen = {},
                                    onBookmarkClick = {},
                                    onBookmarkLongClick = {},
                                    showLabel = false,
                                    shouldShowTip = false,
                                )
                            }
                        }
                    }
                }
            }

            val bookmarkDescription = runBlocking { getString(RStrings.liked) }
            waitForIdle()
            val initialBookmarkCount =
                onAllNodes(hasContentDescription(bookmarkDescription)).fetchSemanticsNodes().size
            assertTrue(initialBookmarkCount > 0)

            // 全部屏蔽后应隐藏所有收藏按钮，且在惯性滚动时保持封面布局节点稳定不崩溃。
            runOnIdle { blockedIds = illusts.mapTo(mutableSetOf()) { it.id } }
            waitForIdle()
            assertEquals(
                0,
                onAllNodes(hasContentDescription(bookmarkDescription)).fetchSemanticsNodes().size,
            )

            runOnIdle { runBlocking { gridState.scrollBy(260f) } }
            waitForIdle()

            // 解除屏蔽并反向滚动后应恢复可见收藏按钮。
            runOnIdle { blockedIds = emptySet() }
            waitForIdle()
            runOnIdle { runBlocking { gridState.scrollBy(-260f) } }
            waitForIdle()
            assertTrue(
                onAllNodes(hasContentDescription(bookmarkDescription)).fetchSemanticsNodes().size >
                    initialBookmarkCount,
            )
        }
}
