package com.mrl.pixiv.profile.statistics

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.layout.LocalPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneRole
import com.mrl.pixiv.common.data.Tag
import com.mrl.pixiv.common.repository.BrowsingStatisticsBundle
import com.mrl.pixiv.common.repository.BrowsingStatisticsSnapshot
import com.mrl.pixiv.common.repository.CreatorStatItem
import com.mrl.pixiv.common.repository.StatisticsOverview
import com.mrl.pixiv.common.repository.StatisticsTimeRange
import com.mrl.pixiv.common.repository.StatisticsTrendPoint
import com.mrl.pixiv.common.repository.StatisticsTrendSummary
import com.mrl.pixiv.common.repository.TagStatItem
import com.mrl.pixiv.common.repository.TrendBucketKind
import com.mrl.pixiv.common.router.Destination
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

/**
 * 验证浏览统计页的两项自适应行为：
 * 1. 依据当前窗格宽度（而非外层窗口宽度）决定时间区间切换器置于顶栏还是正文顶部；
 * 2. 在 Statistics | ProfileDetail 双栏态下依据 activeDetailRoot 高亮常看画师对应行，退出分栏自动清除。
 */
@OptIn(ExperimentalTestApi::class)
class StatisticsAdaptiveLayoutTest {
    private val creatorA = CreatorStatItem(
        userId = 2751784L,
        name = "藤原",
        avatarUrl = "",
        totalCount = 26,
        illustCount = 21,
        mangaCount = 5,
    )

    private val creatorB = CreatorStatItem(
        userId = 1193008L,
        name = "望月けい",
        avatarUrl = "",
        totalCount = 19,
        illustCount = 16,
        novelCount = 3,
    )

    private val sampleSnapshot = BrowsingStatisticsSnapshot(
        range = StatisticsTimeRange.CURRENT_MONTH,
        overview = StatisticsOverview(
            totalWorks = 312,
            illustCount = 204,
            mangaCount = 62,
            ugoiraCount = 12,
            novelCount = 34,
            illustPercent = 65,
            mangaPercent = 20,
            ugoiraPercent = 4,
            novelPercent = 11,
            streakDays = 7,
            activeDays = 15,
            totalPages = 946L,
            uniqueCreators = 142,
        ),
        trend = StatisticsTrendSummary(
            bucketKind = TrendBucketKind.DAY,
            points = listOf(
                StatisticsTrendPoint(TrendBucketKind.DAY, 2026, 12, 14, count = 38, showAxisLabel = true),
                StatisticsTrendPoint(TrendBucketKind.DAY, 2026, 12, 15, count = 54, showAxisLabel = true),
                StatisticsTrendPoint(TrendBucketKind.DAY, 2026, 12, 16, count = 42, isToday = true, showAxisLabel = true),
            ),
            averageCount = 44.6,
            peakCount = 54,
            peakIndex = 1,
            defaultSelectedIndex = 2,
        ),
        topCreators = listOf(creatorA, creatorB),
        topTagsAll = listOf(
            TagStatItem(
                tag = Tag(name = "風景", translatedName = "风景"),
                totalCount = 49,
                illustCount = 45,
                mangaCount = 4,
            ),
        ),
    )

    private val sampleState = StatisticsUiState(
        isLoading = false,
        bundle = BrowsingStatisticsBundle(
            totalAllTimeWorks = 312,
            currentMonth = sampleSnapshot,
        ),
        selectedRange = StatisticsTimeRange.CURRENT_MONTH,
    )

    @Test
    fun respondsToSplitLeftPaneWidthAndHighlightsActiveDetailCreator() =
        runDesktopComposeUiTest(width = 1200, height = 1100, testTimeout = 30.seconds) {
            var paneWidth by mutableStateOf(1024.dp)
            var isSplit by mutableStateOf(false)
            var activeDetailPayloads by mutableStateOf<List<Any>>(emptyList())

            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true,
                    LocalPaneLayoutInfo provides PaneLayoutInfo(
                        size = DpSize(paneWidth, 1100.dp),
                        role = if (isSplit) PaneRole.Source else PaneRole.Single,
                        isSplit = isSplit,
                        activeDetailPayloads = activeDetailPayloads,
                    ),
                ) {
                    MaterialExpressiveTheme {
                        StatisticsContent(
                            state = sampleState,
                            onBack = {},
                            onSelectRange = {},
                            onSelectTagFilter = {},
                            onCreatorClick = {},
                            onTagClick = {},
                            onOpenHistorySettings = {},
                            modifier = Modifier
                                .width(paneWidth)
                                .fillMaxSize(),
                        )
                    }
                }
            }

            // 1. 1024dp 全宽单栏：时间区间切换器在顶栏右侧，画师行无选中高亮。
            waitForIdle()
            onNodeWithTag(STATISTICS_TOP_BAR_RANGE_TAG).assertIsDisplayed()
            assertEquals(0, onAllNodesWithTag(STATISTICS_INLINE_RANGE_TAG).fetchSemanticsNodes().size)
            onNodeWithTag("$STATISTICS_CREATOR_ROW_TAG_PREFIX${creatorA.userId}").assertIsNotSelected()
            onNodeWithTag("$STATISTICS_CREATOR_ROW_TAG_PREFIX${creatorB.userId}").assertIsNotSelected()

            // 2. 分栏收窄左栏至 460dp（外层窗口仍为 1200dp）且右栏打开 creatorA 主页：
            //    时间切换器移至正文顶部，且常看画师高亮 creatorA。
            runOnIdle {
                paneWidth = 460.dp
                isSplit = true
                activeDetailPayloads = listOf(Destination.ProfileDetail(creatorA.userId))
            }
            waitForIdle()
            assertEquals(0, onAllNodesWithTag(STATISTICS_TOP_BAR_RANGE_TAG).fetchSemanticsNodes().size)
            onNodeWithTag(STATISTICS_INLINE_RANGE_TAG).assertIsDisplayed()
            onNodeWithTag("$STATISTICS_CREATOR_ROW_TAG_PREFIX${creatorA.userId}").assertIsSelected()
            onNodeWithTag("$STATISTICS_CREATOR_ROW_TAG_PREFIX${creatorB.userId}").assertIsNotSelected()

            // 3. 右栏切换至 creatorB 并继续下钻子页：根路由仍匹配 creatorB，高亮切换至 creatorB。
            runOnIdle {
                activeDetailPayloads = listOf(
                    Destination.ProfileDetail(creatorB.userId),
                    Destination.Following(creatorB.userId),
                )
            }
            waitForIdle()
            onNodeWithTag("$STATISTICS_CREATOR_ROW_TAG_PREFIX${creatorA.userId}").assertIsNotSelected()
            onNodeWithTag("$STATISTICS_CREATOR_ROW_TAG_PREFIX${creatorB.userId}").assertIsSelected()

            // 4. 关闭双栏后取消全部高亮。
            runOnIdle {
                isSplit = false
                activeDetailPayloads = emptyList()
            }
            waitForIdle()
            onNodeWithTag("$STATISTICS_CREATOR_ROW_TAG_PREFIX${creatorA.userId}").assertIsNotSelected()
            onNodeWithTag("$STATISTICS_CREATOR_ROW_TAG_PREFIX${creatorB.userId}").assertIsNotSelected()
        }
}
