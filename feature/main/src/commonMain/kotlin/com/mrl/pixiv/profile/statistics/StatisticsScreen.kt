package com.mrl.pixiv.profile.statistics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlexAlignItems
import androidx.compose.foundation.layout.FlexBox
import androidx.compose.foundation.layout.FlexWrap
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.HistoryToggleOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.effectiveBottomBaseline
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastMedium
import com.mrl.pixiv.common.compose.layout.pageContentWindowInsets
import com.mrl.pixiv.common.compose.layout.pageViewportPadding
import com.mrl.pixiv.common.compose.ui.ContentEmptyState
import com.mrl.pixiv.common.compose.ui.ContentLoadingState
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.data.search.SearchType
import com.mrl.pixiv.common.repository.StatisticsTagFilter
import com.mrl.pixiv.common.repository.StatisticsTimeRange
import com.mrl.pixiv.common.repository.TagStatItem
import com.mrl.pixiv.common.router.Destination
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.viewmodel.asState
import com.mrl.pixiv.strings.all
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.enable_history_now
import com.mrl.pixiv.strings.history_disabled_empty_desc
import com.mrl.pixiv.strings.history_disabled_empty_title
import com.mrl.pixiv.strings.statistics_empty_all_desc
import com.mrl.pixiv.strings.statistics_empty_all_title
import com.mrl.pixiv.strings.statistics_empty_range_title
import com.mrl.pixiv.strings.statistics_range_7d
import com.mrl.pixiv.strings.statistics_range_month
import com.mrl.pixiv.strings.statistics_title
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.math.roundToInt

private val MaxDashboardWidth = 1360.dp
private val HeaderRangeControlWidth = 272.dp
private val ScrollbarEdgePadding = 4.dp
internal const val STATISTICS_TOP_BAR_RANGE_TAG = "statistics_top_bar_range"
internal const val STATISTICS_INLINE_RANGE_TAG = "statistics_inline_range"
internal const val STATISTICS_CREATOR_ROW_TAG_PREFIX = "statistics_creator_row_"

/** 个人浏览统计页路由入口。 */
@Composable
fun StatisticsScreen(
    modifier: Modifier = Modifier,
    viewModel: StatisticsViewModel = koinViewModel(),
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val state = viewModel.asState()
    StatisticsContent(
        state = state,
        onBack = navigationManager::popBackStack,
        onSelectRange = { range ->
            viewModel.dispatch(StatisticsIntent.SelectRange(range))
        },
        onSelectTagFilter = { filter ->
            viewModel.dispatch(StatisticsIntent.SelectTagFilter(filter))
        },
        onCreatorClick = navigationManager::navigateToProfileDetailScreen,
        onTagClick = { tagItem ->
            val visualCount = tagItem.illustCount + tagItem.mangaCount + tagItem.ugoiraCount
            val searchType = if (
                state.selectedTagFilter == StatisticsTagFilter.NOVEL ||
                (tagItem.novelCount > 0 && visualCount == 0)
            ) {
                SearchType.NOVEL
            } else {
                SearchType.ILLUST
            }
            navigationManager.navigateToSearchResultScreen(
                searchWord = tagItem.tag.name,
                searchType = searchType,
            )
        },
        onOpenHistorySettings = navigationManager::navigateToHistorySettingScreen,
        modifier = modifier,
    )
}

/**
 * 统计页纯状态视图组件，供正式页面与离线 UI 预览复用。
 *
 * 主体采用 `FlexBox` 流式自适应：窄屏或分栏窄态自动单列排列，中宽窗口渐进双列，
 * 桌面宽屏自动展开为「总览 + 平滑趋势」与「常看画师 + 常看标签」双行仪表盘。
 */
@Composable
internal fun StatisticsContent(
    state: StatisticsUiState,
    onBack: () -> Unit,
    onSelectRange: (StatisticsTimeRange) -> Unit,
    onSelectTagFilter: (StatisticsTagFilter) -> Unit,
    onCreatorClick: (Long) -> Unit,
    onTagClick: (TagStatItem) -> Unit,
    onOpenHistorySettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val paneInfo = currentPaneLayoutInfo()
    val isWidePane = paneInfo.sizeClass.isWidthAtLeastMedium
    val activeCreatorId = (paneInfo.activeDetailRoot as? Destination.ProfileDetail)?.userId
    val hasAnyHistory = !state.isLoading && state.bundle.totalAllTimeWorks > 0

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(text = stringResource(RStrings.statistics_title))
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(RStrings.back),
                        )
                    }
                },
                actions = {
                    if (isWidePane && hasAnyHistory) {
                        StatisticsRangeChoices(
                            selectedRange = state.selectedRange,
                            onSelectRange = onSelectRange,
                            modifier = Modifier
                                .padding(end = 12.dp)
                                .width(HeaderRangeControlWidth)
                                .testTag(STATISTICS_TOP_BAR_RANGE_TAG),
                        )
                    }
                },
            )
        },
        contentWindowInsets = pageContentWindowInsets(),
    ) { innerPadding ->
        val bottomBaseline = effectiveBottomBaseline()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pageViewportPadding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            when {
                state.isLoading -> {
                    ContentLoadingState(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = bottomBaseline),
                    )
                }

                state.bundle.totalAllTimeWorks == 0 -> {
                    StatisticsAllEmptyState(
                        isHistoryEnabled = state.isHistoryEnabled,
                        onOpenHistorySettings = onOpenHistorySettings,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = bottomBaseline),
                    )
                }

                else -> {
                    val listState = rememberLazyListState()
                    val horizontalPadding = if (isWidePane) 24.dp else 16.dp
                    val snapshot = state.activeSnapshot

                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .widthIn(max = MaxDashboardWidth)
                            .fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = horizontalPadding,
                            end = horizontalPadding,
                            top = 4.dp,
                            bottom = bottomBaseline + 24.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        if (!isWidePane) {
                            item(key = "range_choices") {
                                StatisticsRangeChoices(
                                    selectedRange = state.selectedRange,
                                    onSelectRange = onSelectRange,
                                    modifier = Modifier.testTag(STATISTICS_INLINE_RANGE_TAG),
                                )
                            }
                        }

                        if (snapshot.overview.totalWorks == 0) {
                            item(key = "range_empty") {
                                ContentEmptyState(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 32.dp),
                                    message = stringResource(RStrings.statistics_empty_range_title),
                                    icon = Icons.AutoMirrored.Rounded.TrendingUp,
                                )
                            }
                        } else {
                            item(key = "dashboard") {
                                StatisticsAdaptiveFlexDashboard(
                                    selectedRange = state.selectedRange,
                                    selectedTagFilter = state.selectedTagFilter,
                                    snapshot = snapshot,
                                    onSelectTagFilter = onSelectTagFilter,
                                    onCreatorClick = onCreatorClick,
                                    onTagClick = onTagClick,
                                    selectedCreatorId = activeCreatorId,
                                )
                            }
                        }
                    }

                    VerticalScrollbar(
                        state = listState,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(
                                top = 4.dp,
                                end = ScrollbarEdgePadding,
                                bottom = bottomBaseline + 8.dp,
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun StatisticsRangeChoices(
    selectedRange: StatisticsTimeRange,
    onSelectRange: (StatisticsTimeRange) -> Unit,
    modifier: Modifier = Modifier,
) {
    StatisticsConnectedChoices(
        options = StatisticsTimeRange.entries,
        selected = selectedRange,
        onSelect = onSelectRange,
        label = { range ->
            when (range) {
                StatisticsTimeRange.LAST_7_DAYS -> stringResource(RStrings.statistics_range_7d)
                StatisticsTimeRange.CURRENT_MONTH -> stringResource(RStrings.statistics_range_month)
                StatisticsTimeRange.ALL -> stringResource(RStrings.all)
            }
        },
        modifier = modifier,
    )
}

@Composable
private fun StatisticsAdaptiveFlexDashboard(
    selectedRange: StatisticsTimeRange,
    selectedTagFilter: StatisticsTagFilter,
    snapshot: com.mrl.pixiv.common.repository.BrowsingStatisticsSnapshot,
    onSelectTagFilter: (StatisticsTagFilter) -> Unit,
    onCreatorClick: (Long) -> Unit,
    onTagClick: (TagStatItem) -> Unit,
    modifier: Modifier = Modifier,
    selectedCreatorId: Long? = null,
) {
    FlexBox(
        modifier = modifier.fillMaxWidth(),
        config = {
            wrap(FlexWrap.Wrap)
            gap(row = 16.dp, column = 16.dp)
            alignItems(FlexAlignItems.Stretch)
        },
    ) {
        StatisticsOverviewCard(
            overview = snapshot.overview,
            modifier = Modifier.flex {
                basis(adaptiveFlexBasis(flexBoxMainAxisMaxPx, 290.dp, 0.34f))
                grow(1f)
            },
        )

        StatisticsTrendCard(
            range = selectedRange,
            trend = snapshot.trend,
            modifier = Modifier.flex {
                basis(adaptiveFlexBasis(flexBoxMainAxisMaxPx, 420.dp, 0.58f))
                grow(1.7f)
            },
        )

        if (snapshot.topCreators.isNotEmpty()) {
            StatisticsTopCreatorsSection(
                creators = snapshot.topCreators,
                onCreatorClick = onCreatorClick,
                modifier = Modifier.flex {
                    basis(adaptiveFlexBasis(flexBoxMainAxisMaxPx, 330.dp, 0.46f))
                    grow(1f)
                },
                selectedCreatorId = selectedCreatorId,
            )
        }

        StatisticsTopTagsSection(
            selectedFilter = selectedTagFilter,
            tags = snapshot.tagsFor(selectedTagFilter),
            onSelectFilter = onSelectTagFilter,
            onTagClick = onTagClick,
            modifier = Modifier.flex {
                basis(adaptiveFlexBasis(flexBoxMainAxisMaxPx, 330.dp, 0.46f))
                grow(1f)
            },
        )
    }
}

@Composable
private fun StatisticsAllEmptyState(
    isHistoryEnabled: Boolean,
    onOpenHistorySettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!isHistoryEnabled) {
        ContentEmptyState(
            modifier = modifier,
            message = stringResource(RStrings.history_disabled_empty_title),
            description = stringResource(RStrings.history_disabled_empty_desc),
            icon = Icons.Rounded.HistoryToggleOff,
            action = {
                FilledTonalButton(
                    onClick = onOpenHistorySettings,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(text = stringResource(RStrings.enable_history_now))
                }
            },
        )
    } else {
        ContentEmptyState(
            modifier = modifier,
            message = stringResource(RStrings.statistics_empty_all_title),
            description = stringResource(RStrings.statistics_empty_all_desc),
            icon = Icons.AutoMirrored.Rounded.TrendingUp,
        )
    }
}

private fun Density.adaptiveFlexBasis(
    mainAxisMaxPx: Int,
    minBasis: Dp,
    fraction: Float,
): Dp {
    if (mainAxisMaxPx == Constraints.Infinity || mainAxisMaxPx <= 0) return minBasis
    val maxWidthDp = mainAxisMaxPx.toDp()
    return maxOf(minBasis, (mainAxisMaxPx * fraction).roundToInt().toDp())
        .coerceAtMost(maxWidthDp)
}
