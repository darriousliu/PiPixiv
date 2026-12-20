package com.mrl.pixiv.novel.series

import androidx.compose.foundation.layout.PaddingValues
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
import com.mrl.pixiv.common.data.AiType
import com.mrl.pixiv.common.data.ImageUrls
import com.mrl.pixiv.common.data.Novel
import com.mrl.pixiv.common.data.Series
import com.mrl.pixiv.common.data.User
import com.mrl.pixiv.common.data.XRestrict
import com.mrl.pixiv.common.data.novel.NovelSeriesDetail
import com.mrl.pixiv.common.repository.NovelSeriesReadingProgress
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.novel_series_current_chapter
import com.mrl.pixiv.strings.novel_series_last_read
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import org.jetbrains.compose.resources.stringResource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * 验证小说系列页在 < 840dp 及阅读器目录侧栏内维持纵向流，
 * 在 >= 840dp 切换为左 320dp 粘性信息栏（真实无封面头部 + 继续阅读卡）+ 右侧 NovelGrid 章节网格双区布局。
 */
@OptIn(ExperimentalTestApi::class)
class NovelSeriesAdaptiveLayoutTest {
    private val sampleAuthor = User(
        id = 4910231L,
        name = "白夜航星",
        account = "hakuya",
    )

    private val sampleDetail = NovelSeriesDetail(
        id = 9001L,
        title = "星海铁道：白夜纪行",
        caption = "横跨平流层换轨站与深海观测港的环星铁道纪行，收录本篇连载与幕间手记。",
        isOriginal = true,
        isConcluded = false,
        contentCount = 16,
        totalCharacterCount = 185000L,
        user = sampleAuthor,
        displayText = "",
        novelAiType = AiType.NotAiGeneratedWork,
        watchlistAdded = false,
    )

    private val sampleNovels = (1..4).map { index ->
        Novel(
            id = 8000L + index,
            title = "第 $index 章 停靠在平流层边缘的末班车",
            caption = "章节简介 $index",
            restrict = 0L,
            xRestrict = XRestrict.Normal,
            isOriginal = true,
            imageUrls = ImageUrls(),
            createDate = "2026-12-0${index}T20:00:00+09:00",
            tags = emptyList(),
            pageCount = 1L,
            textLength = 12000L + index * 1500L,
            user = sampleAuthor,
            series = Series(id = sampleDetail.id, title = sampleDetail.title),
            isBookmarked = false,
            totalBookmarks = 800L + index * 50L,
            totalView = 9500L,
            visible = true,
            isMuted = false,
            isMypixivOnly = false,
            isXRestricted = false,
            novelAiType = AiType.NotAiGeneratedWork,
        )
    }

    private val sampleState = NovelSeriesState(
        detail = sampleDetail,
        isUpdatingWatchlist = false,
        lastRead = NovelSeriesReadingProgress(
            novelId = sampleNovels[1].id,
            title = sampleNovels[1].title,
            fraction = 0.38f,
        ),
    )

    @Test
    fun switchesBetweenVerticalFlowBelow840dpAndTwoZoneLayoutAt840dpAndAbove() =
        runDesktopComposeUiTest(width = 1280, height = 800, testTimeout = 30.seconds) {
            var paneWidth by mutableStateOf(390.dp)
            var lastReadLabel = ""
            val gridState = LazyGridState()

            setContent {
                val novels = remember { flowOf(PagingData.from(sampleNovels)) }.collectAsLazyPagingItems()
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
                        lastReadLabel = stringResource(RStrings.novel_series_last_read)
                        NovelSeriesContent(
                            state = sampleState,
                            novels = novels,
                            onBack = {},
                            onChapterClick = {},
                            onAuthorClick = {},
                            onToggleWatchlist = {},
                            modifier = Modifier
                                .width(paneWidth)
                                .fillMaxSize(),
                            gridState = gridState,
                            onBookmarkClick = { _, _, _, _ -> },
                        )
                    }
                }
            }

            // 1. 390dp 窄屏：纵向流。
            waitForIdle()
            onNodeWithTag(NOVEL_SERIES_NARROW_LIST_TAG).assertIsDisplayed()
            assertEquals(0, onAllNodesWithTag(NOVEL_SERIES_WIDE_SIDEBAR_TAG).fetchSemanticsNodes().size)
            onNodeWithText(sampleDetail.title).assertIsDisplayed()

            // 2. 720dp 中等宽度（< 840dp）：仍保持纵向流。
            runOnIdle { paneWidth = 720.dp }
            waitForIdle()
            onNodeWithTag(NOVEL_SERIES_NARROW_LIST_TAG).assertIsDisplayed()
            assertEquals(0, onAllNodesWithTag(NOVEL_SERIES_WIDE_SIDEBAR_TAG).fetchSemanticsNodes().size)

            // 3. 1280dp 宽屏（>= 840dp）：切换左 320dp 粘性信息栏（含继续阅读卡）+ 右侧 NovelGrid 多列章节网格。
            runOnIdle { paneWidth = 1280.dp }
            waitForIdle()
            assertEquals(0, onAllNodesWithTag(NOVEL_SERIES_NARROW_LIST_TAG).fetchSemanticsNodes().size)
            val sidebarBounds = onNodeWithTag(NOVEL_SERIES_WIDE_SIDEBAR_TAG).getUnclippedBoundsInRoot()
            val chaptersBounds = onNodeWithTag(NOVEL_SERIES_WIDE_CHAPTERS_TAG).getUnclippedBoundsInRoot()
            assertEquals(NovelSeriesWideSidebarWidth, sidebarBounds.right - sidebarBounds.left, "左侧系列信息栏应固定为 320dp")
            assertEquals(sidebarBounds.top, chaptersBounds.top, "左右两区应顶部对齐")
            assertTrue(chaptersBounds.left > sidebarBounds.right, "右侧章节网格应位于信息栏右侧")
            assertEquals(
                1280.dp - 24.dp - NovelSeriesWideSidebarWidth - NovelSeriesWidePaneSpacing,
                chaptersBounds.right - chaptersBounds.left,
                "右侧章节区应占满扣除左栏与间距后的全部剩余宽度",
            )
            // 宽屏左栏标题常驻，页面内仅有一处标题，顶栏不重复显示；右侧保留上次阅读外部标记且多列排布。
            assertEquals(1, onAllNodesWithText(sampleDetail.title).fetchSemanticsNodes().size)
            onNodeWithText(lastReadLabel).assertIsDisplayed()
            runOnIdle {
                val columns = gridState.layoutInfo.visibleItemsInfo.map { it.column }.toSet()
                assertEquals(setOf(0, 1), columns, "1280dp 下右侧扣除 320dp 后约 888dp，NovelGrid 应展开为 2 列")
            }
            assertFalse(
                shouldShowSeriesTopBarTitle(
                    hasDetail = true,
                    headerTitleVisible = false,
                    isWideLayout = true,
                ),
            )
        }

    @Test
    fun embeddedTocSidebarUsesVerticalListAndShowsCurrentChapterMark() =
        runDesktopComposeUiTest(width = 360, height = 760, testTimeout = 30.seconds) {
            var currentChapterLabel = ""
            val gridState = LazyGridState()

            setContent {
                val novels = remember { flowOf(PagingData.from(sampleNovels)) }.collectAsLazyPagingItems()
                val keyEventFlow = remember { MutableSharedFlow<androidx.compose.ui.input.key.KeyEvent>() }
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true,
                    LocalKeyEventFlow provides keyEventFlow,
                    LocalPaneLayoutInfo provides PaneLayoutInfo(
                        size = DpSize(360.dp, 760.dp),
                        role = PaneRole.Detail,
                        isSplit = true,
                    ),
                ) {
                    MaterialExpressiveTheme {
                        currentChapterLabel = stringResource(RStrings.novel_series_current_chapter)
                        NovelSeriesList(
                            state = sampleState,
                            novels = novels,
                            gridState = gridState,
                            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp),
                            onChapterClick = {},
                            onAuthorClick = {},
                            onToggleWatchlist = {},
                            modifier = Modifier
                                .width(360.dp)
                                .fillMaxSize(),
                            currentNovelId = sampleNovels[0].id,
                            inlineContentState = true,
                            onBookmarkClick = { _, _, _, _ -> },
                        )
                    }
                }
            }

            waitForIdle()
            assertEquals(0, onAllNodesWithTag(NOVEL_SERIES_WIDE_SIDEBAR_TAG).fetchSemanticsNodes().size)
            onNodeWithText(sampleDetail.title).assertIsDisplayed()
            onNodeWithText(currentChapterLabel).assertIsDisplayed()
            runOnIdle {
                assertTrue(gridState.layoutInfo.visibleItemsInfo.all { it.column == 0 }, "360dp 目录侧栏应保持单列纵向流")
            }
        }
}
