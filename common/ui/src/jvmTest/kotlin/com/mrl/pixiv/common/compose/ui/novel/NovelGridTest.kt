package com.mrl.pixiv.common.compose.ui.novel

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class NovelGridTest {
    @Test
    fun resizingTheListKeepsItsAnchorAndBottomInset() =
        runDesktopComposeUiTest(width = 1500, height = 600) {
            var width by mutableStateOf(1040.dp)
            val state = LazyGridState()
            setContent {
                NovelGrid(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp),
                    modifier = Modifier.width(width).testTag("novels"),
                    state = state,
                ) {
                    items(60, key = { it }) {
                        Box(Modifier.fillMaxWidth().height(96.dp).testTag("novel-$it"))
                    }
                }
            }

            val grid = onNodeWithTag("novels").getUnclippedBoundsInRoot()
            val first = onNodeWithTag("novel-0").getUnclippedBoundsInRoot()
            val second = onNodeWithTag("novel-1").getUnclippedBoundsInRoot()
            assertEquals(440.dp, first.right - first.left)
            assertEquals(first.left - grid.left, grid.right - second.right)
            onNode(hasScrollToIndexAction()).performScrollToIndex(24)
            runOnIdle {
                width = 400.dp
            }
            waitForIdle()
            runOnIdle {
                val visible = state.layoutInfo.visibleItemsInfo
                assertTrue(visible.all { it.column == 0 && it.size.width == 368 })
                assertTrue(visible.any { it.key == 24 })
                width = 1440.dp
            }
            waitForIdle()
            onNode(hasScrollToIndexAction()).performScrollToIndex(59)
            runOnIdle {
                val layout = state.layoutInfo
                assertEquals(setOf(0, 1, 2), layout.visibleItemsInfo.map { it.column }.toSet())
                assertEquals(88, layout.afterContentPadding)
                val last = layout.visibleItemsInfo.last()
                assertEquals(59, last.key)
                assertEquals(layout.viewportEndOffset - 88, last.offset.y + last.size.height)
            }
        }
}
