package com.mrl.pixiv.manga

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import com.mrl.pixiv.common.compose.LocalKeyEventFlow
import com.mrl.pixiv.common.compose.layout.LocalPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneRole
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.ImageUrls
import com.mrl.pixiv.common.data.MetaSinglePage
import com.mrl.pixiv.common.data.Type
import com.mrl.pixiv.common.data.User
import com.mrl.pixiv.common.data.manga.MangaSeriesDetail
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * 验证漫画系列页在 < 840dp 维持上下纵向流，在 >= 840dp 切换为左 320dp 粘性系列信息栏 + 右多列章节网格双区布局。
 */
@OptIn(ExperimentalTestApi::class)
class MangaSeriesAdaptiveLayoutTest {
    private val sampleUser = User(
        id = 1193008L,
        name = "望月けい",
        account = "mochizuki",
    )

    private val sampleDetail = MangaSeriesDetail(
        id = 7701L,
        title = "深空观测塔通信录",
        caption = "驻守在轨道电梯顶端的两位年轻技师，每周六深夜接收来自旧地表无人电台信号的连载故事。",
        seriesWorkCount = 24,
        user = sampleUser,
        watchlistAdded = true,
    )

    private val sampleChapters = (1..6).map { index ->
        Illust(
            id = 5000L + index,
            title = "第 ${25 - index} 话 高空观测站日志 $index",
            type = Type.Manga,
            imageUrls = ImageUrls(),
            user = sampleUser,
            pageCount = 24 + index,
            width = 900,
            height = 1200,
            metaSinglePage = MetaSinglePage(),
            totalView = 1200L,
            totalBookmarks = 320L,
            isBookmarked = index % 2 == 1,
        )
    }

    @Test
    fun switchesBetweenVerticalFlowBelow840dpAndTwoZoneLayoutAt840dpAndAbove() =
        runDesktopComposeUiTest(width = 1280, height = 800, testTimeout = 30.seconds) {
            var paneWidth by mutableStateOf(390.dp)
            val gridState = LazyGridState()

            setContent {
                val works = remember { flowOf(PagingData.from(sampleChapters)) }.collectAsLazyPagingItems()
                val keyEventFlow = remember { MutableSharedFlow<androidx.compose.ui.input.key.KeyEvent>() }
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true,
                    LocalKeyEventFlow provides keyEventFlow,
                    LocalPaneLayoutInfo provides PaneLayoutInfo(
                        size = DpSize(paneWidth, 800.dp),
                        role = PaneRole.Single,
                        isSplit = false,
                    ),
                ) {
                    MaterialExpressiveTheme {
                        MangaSeriesContent(
                            detail = sampleDetail,
                            updating = false,
                            mutationError = null,
                            works = works,
                            onBack = {},
                            onRefresh = {},
                            onAuthorClick = {},
                            onToggleWatchlist = {},
                            onChapterClick = { _, _ -> },
                            modifier = Modifier
                                .width(paneWidth)
                                .fillMaxSize(),
                            gridState = gridState,
                            chapterContent = { illust, index ->
                                MangaChapterCard(
                                    illust = illust,
                                    bookmarked = illust.isBookmarked,
                                    onClick = {},
                                    onBookmarkClick = {},
                                    onBookmarkLongClick = {},
                                    modifier = Modifier.testTag("manga-chapter-$index"),
                                )
                            },
                        )
                    }
                }
            }

            // 1. 390dp 窄屏：纵向流。
            waitForIdle()
            onNodeWithTag(MANGA_SERIES_NARROW_GRID_TAG).assertIsDisplayed()
            assertEquals(0, onAllNodesWithTag(MANGA_SERIES_WIDE_SIDEBAR_TAG).fetchSemanticsNodes().size)
            onNodeWithText(sampleDetail.title).assertIsDisplayed()

            // 2. 720dp 平板竖屏（< 840dp）：仍保持纵向流。
            runOnIdle { paneWidth = 720.dp }
            waitForIdle()
            onNodeWithTag(MANGA_SERIES_NARROW_GRID_TAG).assertIsDisplayed()
            assertEquals(0, onAllNodesWithTag(MANGA_SERIES_WIDE_SIDEBAR_TAG).fetchSemanticsNodes().size)

            // 3. 1024dp 宽屏（>= 840dp）：启用左 320dp 粘性信息栏 + 右侧多列章节网格双区布局，顶栏不重复显示大标题。
            runOnIdle { paneWidth = 1024.dp }
            waitForIdle()
            assertEquals(0, onAllNodesWithTag(MANGA_SERIES_NARROW_GRID_TAG).fetchSemanticsNodes().size)
            val sidebarBounds = onNodeWithTag(MANGA_SERIES_WIDE_SIDEBAR_TAG).getUnclippedBoundsInRoot()
            val chaptersBounds = onNodeWithTag(MANGA_SERIES_WIDE_CHAPTERS_TAG).getUnclippedBoundsInRoot()
            assertEquals(MangaSeriesWideSidebarWidth, sidebarBounds.right - sidebarBounds.left, "左侧系列信息栏应固定为 320dp")
            assertEquals(sidebarBounds.top, chaptersBounds.top, "左右双区应顶部对齐")
            assertTrue(chaptersBounds.left > sidebarBounds.right, "右侧章节网格应位于信息栏右侧")
            assertEquals(
                1024.dp - 24.dp - MangaSeriesWideSidebarWidth - MangaSeriesWidePaneSpacing,
                chaptersBounds.right - chaptersBounds.left,
                "右侧章节区应占满扣除左栏与间距后的全部剩余宽度",
            )
            // 宽屏左栏标题常驻，页面中只保留这一处标题，顶栏不重复显示。
            assertEquals(1, onAllNodesWithText(sampleDetail.title).fetchSemanticsNodes().size)
            val firstChapter = onNodeWithTag("manga-chapter-0").getUnclippedBoundsInRoot()
            val secondChapter = onNodeWithTag("manga-chapter-1").getUnclippedBoundsInRoot()
            val thirdChapter = onNodeWithTag("manga-chapter-2").getUnclippedBoundsInRoot()
            assertEquals(firstChapter.top, secondChapter.top, "宽屏右侧章节网格应多列并排显示")
            assertEquals(firstChapter.top, thirdChapter.top, "1024×800 横屏宽窗格扣除左栏后应保持至少 3 列自适应网格而非退回 2 列")
            assertTrue(secondChapter.left > firstChapter.right, "第二话卡片应位于第一话右侧")
            assertTrue(thirdChapter.left > secondChapter.right, "第三话卡片应位于第二话右侧")
            assertFalse(
                shouldShowMangaSeriesTopBarTitle(
                    hasDetail = true,
                    headerTitleVisible = false,
                    isWideLayout = true,
                ),
            )
        }
}
