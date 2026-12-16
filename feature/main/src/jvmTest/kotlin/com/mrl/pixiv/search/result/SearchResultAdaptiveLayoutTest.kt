package com.mrl.pixiv.search.result

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.layout.LocalPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneRole
import com.mrl.pixiv.common.data.AiType
import com.mrl.pixiv.common.data.AppViewMode
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.ImageUrls
import com.mrl.pixiv.common.data.MetaSinglePage
import com.mrl.pixiv.common.data.Novel
import com.mrl.pixiv.common.data.Series
import com.mrl.pixiv.common.data.Type
import com.mrl.pixiv.common.data.User
import com.mrl.pixiv.common.data.XRestrict
import com.mrl.pixiv.common.data.user.UserPreview
import com.mrl.pixiv.common.repository.feed.PagedFeedState
import com.mrl.pixiv.common.router.Destination
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.illusts
import com.mrl.pixiv.strings.users
import org.jetbrains.compose.resources.stringResource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * 验证搜索结果页的三项自适应改造：
 * 1. Medium+ 切换左对齐滚动 Tab 栏；
 * 2. ID 搜索按插画（220dp）与小说/画师（440dp）区分最大宽度，并接入画师双栏高亮；
 * 3. 用户 Tab 在多断点自适应 1～3 列网格并高亮双栏打开的画师卡片。
 */
@OptIn(ExperimentalTestApi::class)
class SearchResultAdaptiveLayoutTest {
    private val sampleIllust = Illust(
        id = 118492031L,
        title = "星海夜行",
        type = Type.Illust,
        imageUrls = ImageUrls(),
        user = User(id = 1001L, name = "画师甲"),
        width = 800,
        height = 1200,
        metaSinglePage = MetaSinglePage(),
        totalView = 1000L,
        totalBookmarks = 250L,
        isBookmarked = false,
    )

    private val sampleNovel = Novel(
        id = 21940112L,
        title = "冬日车站的最后一班列车",
        caption = "短篇试阅简介",
        restrict = 0L,
        xRestrict = XRestrict.Normal,
        isOriginal = true,
        imageUrls = ImageUrls(),
        createDate = "2026-03-10T10:00:00+09:00",
        tags = emptyList(),
        pageCount = 1L,
        textLength = 4200L,
        user = User(id = 1002L, name = "作家乙"),
        series = Series(),
        isBookmarked = false,
        totalBookmarks = 88L,
        totalView = 640L,
        visible = true,
        isMuted = false,
        isMypixivOnly = false,
        isXRestricted = false,
        novelAiType = AiType.NotAiGeneratedWork,
    )

    private val sampleUsers = listOf(
        UserPreview(
            user = User(id = 2001L, name = "望月画师"),
            illusts = emptyList(),
            novels = emptyList(),
            isMuted = false,
        ),
        UserPreview(
            user = User(id = 2002L, name = "青空工房"),
            illusts = emptyList(),
            novels = emptyList(),
            isMuted = false,
        ),
        UserPreview(
            user = User(id = 2003L, name = "白夜绘馆"),
            illusts = emptyList(),
            novels = emptyList(),
            isMuted = false,
        ),
    )

    @Test
    fun tabsSwitchToScrollableOnMediumAndAbove() =
        runDesktopComposeUiTest(width = 1200, height = 400, testTimeout = 30.seconds) {
            var paneWidth by mutableStateOf(390.dp)
            var illustsLabel = ""
            var usersLabel = ""

            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalPaneLayoutInfo provides PaneLayoutInfo(
                        size = DpSize(paneWidth, 400.dp),
                        role = PaneRole.Single,
                        isSplit = false,
                    ),
                ) {
                    MaterialExpressiveTheme {
                        illustsLabel = stringResource(RStrings.illusts)
                        usersLabel = stringResource(RStrings.users)
                        SearchResultTabs(
                            selectedIndex = 0,
                            searchMode = AppViewMode.ILLUST,
                            onSelect = {},
                            modifier = Modifier.width(paneWidth),
                        )
                    }
                }
            }

            // 窄屏（390dp）：PrimaryTabRow 两个 Tab 均分全宽。
            waitForIdle()
            val narrowFirst = onNode(isSelectable() and hasText(illustsLabel)).getUnclippedBoundsInRoot()
            val narrowSecond = onNode(isSelectable() and hasText(usersLabel)).getUnclippedBoundsInRoot()
            assertEquals(0.dp, narrowFirst.left, "窄屏首 Tab 应贴左边缘")
            assertEquals(390.dp, narrowSecond.right, "窄屏末 Tab 应铺满右边缘")

            // 宽屏（1200dp）：切换为 MainPageScrollableTabRow，左对齐自然铺开、不再占满全宽。
            runOnIdle { paneWidth = 1200.dp }
            waitForIdle()
            val wideFirst = onNode(isSelectable() and hasText(illustsLabel)).getUnclippedBoundsInRoot()
            val wideSecond = onNode(isSelectable() and hasText(usersLabel)).getUnclippedBoundsInRoot()
            assertEquals(24.dp, wideFirst.left, "宽屏滚动 Tab 应从 24dp 边缘内距起排")
            assertTrue(
                wideSecond.right < 600.dp,
                "宽屏 Tab 应按内容自然铺开而非占满全宽，实际右缘=${wideSecond.right}",
            )
        }

    @Test
    fun idSearchUses220dpForIllustAnd440dpForNovelAndUserWithSplitSelection() =
        runDesktopComposeUiTest(width = 1200, height = 800, testTimeout = 30.seconds) {
            var items by mutableStateOf<List<Any>>(listOf(sampleIllust))
            var paneInfo by mutableStateOf(
                PaneLayoutInfo(
                    size = DpSize(1200.dp, 800.dp),
                    role = PaneRole.Source,
                    isSplit = true,
                    activeDetailPayloads = listOf(Destination.ProfileDetail(sampleUsers.first().user.id)),
                ),
            )
            val listState = LazyListState()

            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true,
                    LocalPaneLayoutInfo provides paneInfo,
                ) {
                    MaterialExpressiveTheme {
                        SearchIdResultList(
                            items = items,
                            listState = listState,
                            bottomContentPadding = 24.dp,
                            navToPictureScreen = { _, _, _ -> },
                            onNovelClick = {},
                            onSeriesClick = {},
                            navToUserProfile = {},
                        )
                    }
                }
            }

            // 1. 插画 ID 结果：最大宽度收束为 220dp。
            waitForIdle()
            val illustBounds = onNodeWithTag("$SEARCH_ID_ILLUST_TAG_PREFIX${sampleIllust.id}")
                .getUnclippedBoundsInRoot()
            assertEquals(SearchIdIllustMaxWidth, illustBounds.right - illustBounds.left, "插画 ID 卡片应限制为 220dp")

            // 2. 小说 ID 结果：维持 440dp 最大宽度。
            runOnIdle { items = listOf(sampleNovel) }
            waitForIdle()
            val novelBounds = onNodeWithTag("$SEARCH_ID_NOVEL_TAG_PREFIX${sampleNovel.id}")
                .getUnclippedBoundsInRoot()
            assertEquals(SearchIdCardMaxWidth, novelBounds.right - novelBounds.left, "小说 ID 卡片应维持 440dp")

            // 3. 用户 ID 结果：维持 440dp 且同步双栏选中高亮，退出分栏后取消高亮。
            runOnIdle { items = listOf(sampleUsers.first()) }
            waitForIdle()
            val userNode = onNodeWithTag("$SEARCH_ID_USER_TAG_PREFIX${sampleUsers.first().user.id}")
            val userBounds = userNode.getUnclippedBoundsInRoot()
            assertEquals(SearchIdCardMaxWidth, userBounds.right - userBounds.left, "用户 ID 卡片应维持 440dp")
            userNode.assertIsSelected()

            runOnIdle {
                paneInfo = PaneLayoutInfo(
                    size = DpSize(1200.dp, 800.dp),
                    role = PaneRole.Single,
                    isSplit = false,
                    activeDetailPayloads = emptyList(),
                )
            }
            waitForIdle()
            userNode.assertIsNotSelected()
        }

    @Test
    fun usersGridAdaptsColumnsAcrossBreakpointsAndHighlightsSplitSelection() =
        runDesktopComposeUiTest(width = 1200, height = 800, testTimeout = 30.seconds) {
            var paneWidth by mutableStateOf(390.dp)
            var isSplit by mutableStateOf(false)
            var activePayloads by mutableStateOf<List<Any>>(emptyList())
            val gridState = LazyGridState()

            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalPaneLayoutInfo provides PaneLayoutInfo(
                        size = DpSize(paneWidth, 800.dp),
                        role = if (isSplit) PaneRole.Source else PaneRole.Single,
                        isSplit = isSplit,
                        activeDetailPayloads = activePayloads,
                    ),
                ) {
                    MaterialExpressiveTheme {
                        SearchUsersResultGrid(
                            gridState = gridState,
                            searchMode = AppViewMode.ILLUST,
                            bottomContentPadding = 24.dp,
                            manualUserResults = PagedFeedState(items = sampleUsers),
                            userSearchResults = null,
                            navToPictureScreen = { _, _, _ -> },
                            navToUserProfile = {},
                            modifier = Modifier
                                .width(paneWidth)
                                .fillMaxSize(),
                        )
                    }
                }
            }

            // 1. 390dp 窄屏保持单列。
            waitForIdle()
            runOnIdle {
                assertTrue(gridState.layoutInfo.visibleItemsInfo.all { it.column == 0 }, "390dp 应为单列")
            }

            // 2. 720dp 中等宽度展开为 2 列。
            runOnIdle { paneWidth = 720.dp }
            waitForIdle()
            runOnIdle {
                assertEquals(
                    setOf(0, 1),
                    gridState.layoutInfo.visibleItemsInfo.map { it.column }.toSet(),
                    "720dp 应展开为 2 列",
                )
            }

            // 3. 1200dp 桌面宽屏展开为 3 列，且双栏高亮与右栏活跃画师一致。
            runOnIdle {
                paneWidth = 1200.dp
                isSplit = true
                activePayloads = listOf(Destination.ProfileDetail(2002L))
            }
            waitForIdle()
            runOnIdle {
                assertEquals(
                    setOf(0, 1, 2),
                    gridState.layoutInfo.visibleItemsInfo.map { it.column }.toSet(),
                    "1200dp 应展开为 3 列",
                )
            }
            onNode(isSelectable() and hasText("青空工房")).assertIsSelected()
            onNode(isSelectable() and hasText("望月画师")).assertIsNotSelected()

            // 4. 退出双栏后自动取消选中态。
            runOnIdle {
                isSplit = false
                activePayloads = emptyList()
            }
            waitForIdle()
            onNode(isSelectable() and hasText("青空工房")).assertIsNotSelected()
        }
}
