package com.mrl.pixiv.manga

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.layout.LocalPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneRole
import com.mrl.pixiv.common.data.User
import com.mrl.pixiv.common.data.manga.MangaWatchlistEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * 验证漫画追更自适应网格在窄窗格（< 600dp）保持单列、宽窗格（>= 600dp）展开为多列，并保留屏蔽态等真实字段。
 */
@OptIn(ExperimentalTestApi::class)
class MangaListAdaptiveGridTest {
    private val sampleEntries = listOf(
        MangaWatchlistEntry(
            id = 1L,
            title = "星海远征记录",
            user = User(id = 11L, name = "画师一号"),
            publishedContentCount = 12,
            lastPublishedContentDatetime = "2026-12-16T08:30:00+09:00",
            latestContentId = 1001L,
        ),
        MangaWatchlistEntry(
            id = 2L,
            title = "日常咖啡馆物语",
            user = User(id = 12L, name = "画师二号"),
            publishedContentCount = 28,
            lastPublishedContentDatetime = "2026-12-15T19:00:00+09:00",
            latestContentId = 1002L,
        ),
        MangaWatchlistEntry(
            id = 3L,
            title = "风起青萍之末",
            user = User(id = 13L, name = "画师三号"),
            publishedContentCount = 7,
            lastPublishedContentDatetime = "2026-12-14T12:00:00+09:00",
            latestContentId = 1003L,
        ),
        MangaWatchlistEntry(
            maskText = "该系列已被屏蔽",
        ),
    )

    @Test
    fun narrowPaneUsesSingleColumnAndWidePaneExpandsIntoMultiColumnGrid() =
        runDesktopComposeUiTest(width = 1200, height = 800, testTimeout = 30.seconds) {
            var paneWidth by mutableStateOf(390.dp)
            val gridState = LazyGridState()

            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalPaneLayoutInfo provides PaneLayoutInfo(
                        size = DpSize(paneWidth, 800.dp),
                        role = PaneRole.Single,
                        isSplit = false,
                    ),
                ) {
                    MaterialExpressiveTheme {
                        MangaListGrid(
                            bottomContentPadding = 24.dp,
                            modifier = Modifier
                                .width(paneWidth)
                                .fillMaxSize(),
                            state = gridState,
                        ) {
                            items(sampleEntries.size) { index ->
                                MangaWatchlistCard(
                                    entry = sampleEntries[index],
                                    onSeriesClick = {},
                                    onLatestClick = {},
                                    modifier = Modifier.testTag("manga-card-$index"),
                                )
                            }
                        }
                    }
                }
            }

            // 1. 390dp 窄屏保持单列，且屏蔽态与作者信息可见。
            waitForIdle()
            runOnIdle {
                assertTrue(gridState.layoutInfo.visibleItemsInfo.all { it.column == 0 })
            }
            val narrowFirst = onNodeWithTag("manga-card-0").getUnclippedBoundsInRoot()
            val narrowSecond = onNodeWithTag("manga-card-1").getUnclippedBoundsInRoot()
            assertTrue(narrowSecond.top >= narrowFirst.bottom, "390dp 窄屏应纵向单列排列")
            onNodeWithText("画师一号").assertIsDisplayed()

            // 2. 560dp（< 600dp，模拟双栏窄左栏）仍保持单列。
            runOnIdle { paneWidth = 560.dp }
            waitForIdle()
            runOnIdle {
                assertTrue(gridState.layoutInfo.visibleItemsInfo.all { it.column == 0 })
            }

            // 3. 720dp 宽窗格展开为 2 列，且卡片并排顶部对齐。
            runOnIdle { paneWidth = 720.dp }
            waitForIdle()
            runOnIdle {
                val columns = gridState.layoutInfo.visibleItemsInfo.map { it.column }.toSet()
                assertEquals(setOf(0, 1), columns, "720dp 窗格应展开为 2 列")
            }
            val mediumFirst = onNodeWithTag("manga-card-0").getUnclippedBoundsInRoot()
            val mediumSecond = onNodeWithTag("manga-card-1").getUnclippedBoundsInRoot()
            assertEquals(mediumFirst.top, mediumSecond.top, "720dp 双列同行卡片应顶部对齐")
            assertTrue(mediumSecond.left > mediumFirst.right, "第二张卡片应在第一张右侧")
            onNodeWithText("该系列已被屏蔽").assertIsDisplayed()

            // 4. 1200dp 桌面宽窗格展开为 3 列，单卡宽度不超过 460dp。
            runOnIdle { paneWidth = 1200.dp }
            waitForIdle()
            runOnIdle {
                val columns = gridState.layoutInfo.visibleItemsInfo.map { it.column }.toSet()
                assertEquals(setOf(0, 1, 2), columns, "1200dp 窗格应展开为 3 列")
            }
            val wideFirst = onNodeWithTag("manga-card-0").getUnclippedBoundsInRoot()
            assertTrue(wideFirst.right - wideFirst.left <= 460.dp, "单卡宽度应受 460dp 上限约束")
        }
}
