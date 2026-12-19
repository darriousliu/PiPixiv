package com.mrl.pixiv.profile.statistics

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.theme.groupContainer
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.theme.workCard
import com.mrl.pixiv.common.compose.ui.ListTrailingMeta
import com.mrl.pixiv.common.compose.ui.MetaPill
import com.mrl.pixiv.common.compose.ui.image.UserAvatar
import com.mrl.pixiv.common.data.Tag
import com.mrl.pixiv.common.repository.BlockingRepositoryV2
import com.mrl.pixiv.common.repository.BookmarkedTagRepository
import com.mrl.pixiv.common.repository.CreatorStatItem
import com.mrl.pixiv.common.repository.StatisticsOverview
import com.mrl.pixiv.common.repository.StatisticsTagFilter
import com.mrl.pixiv.common.repository.TagStatItem
import com.mrl.pixiv.common.util.RPlurals
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.ToastUtil
import com.mrl.pixiv.common.util.copyToClipboard
import com.mrl.pixiv.common.util.throttleClick
import com.mrl.pixiv.strings.all
import com.mrl.pixiv.strings.block_tags
import com.mrl.pixiv.strings.bookmark_add_success
import com.mrl.pixiv.strings.collection
import com.mrl.pixiv.strings.copy_to_clipboard
import com.mrl.pixiv.strings.illust
import com.mrl.pixiv.strings.manga
import com.mrl.pixiv.strings.novel
import com.mrl.pixiv.strings.statistics_active_days
import com.mrl.pixiv.strings.statistics_current_streak
import com.mrl.pixiv.strings.statistics_empty_tags_filter
import com.mrl.pixiv.strings.statistics_kind_ugoira
import com.mrl.pixiv.strings.statistics_longest_streak
import com.mrl.pixiv.strings.statistics_pill_illust
import com.mrl.pixiv.strings.statistics_pill_manga
import com.mrl.pixiv.strings.statistics_pill_novel
import com.mrl.pixiv.strings.statistics_pill_ugoira
import com.mrl.pixiv.strings.statistics_section_top_creators
import com.mrl.pixiv.strings.statistics_section_top_tags
import com.mrl.pixiv.strings.statistics_tag_filter_illust_manga
import com.mrl.pixiv.strings.statistics_total_pages
import com.mrl.pixiv.strings.statistics_total_viewed_works
import com.mrl.pixiv.strings.statistics_unique_creators
import com.mrl.pixiv.strings.statistics_works_count
import com.mrl.pixiv.strings.statistics_works_unit
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

private val DefaultChoiceButtonHeight = 40.dp
private val CompactChoiceButtonHeight = 36.dp
private val RankingLeadingSize = 40.dp

/** M3 Expressive 相连单选按钮组。 */
@Composable
internal fun <T> StatisticsConnectedChoices(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    buttonHeight: Dp = DefaultChoiceButtonHeight,
) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        ) {
            options.forEachIndexed { index, choice ->
                FilledTonalToggleButton(
                    checked = selected == choice,
                    onCheckedChange = { onSelect(choice) },
                    modifier = Modifier
                        .weight(1f)
                        .height(buttonHeight),
                    shapes = when (index) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    contentPadding = PaddingValues(horizontal = 6.dp),
                ) {
                    Text(
                        text = label(choice),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** 统计分组标题，保持纯净单标题样式，不附加旁侧描述文字。 */
@Composable
internal fun StatisticsSectionTitle(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        modifier = modifier
            .padding(start = 16.dp, top = 4.dp)
            .semantics { heading() },
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
    )
}

/** 浏览作品总览英雄卡片，汇总作品总量、连续活跃与四种作品形态占比。 */
@Composable
internal fun StatisticsOverviewCard(
    overview: StatisticsOverview,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = colors.workCard,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(RStrings.statistics_total_viewed_works),
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSurfaceVariant,
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    text = formatGroupedNumber(overview.totalWorks),
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontWeight = FontWeight.Bold,
                    ).tabularNumbers,
                    color = colors.onSurface,
                )
                Text(
                    text = pluralStringResource(
                        RPlurals.statistics_works_unit,
                        overview.totalWorks,
                    ),
                    modifier = Modifier.padding(bottom = 3.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurfaceVariant,
                )
            }

            OverviewMetaPills(overview = overview)

            OverviewProportionBar(overview = overview)

            OverviewLegendGrid(overview = overview)
        }
    }
}

@Composable
private fun OverviewMetaPills(
    overview: StatisticsOverview,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val neutralContainer = colors.surfaceContainer
    val neutralContent = colors.onSurfaceVariant

    IntrinsicWrapRow(
        modifier = modifier.fillMaxWidth(),
        horizontalSpacing = 6.dp,
        verticalSpacing = 6.dp,
    ) {
        if (overview.streakDays > 0) {
            val streakLabel = if (overview.isLongestStreak) {
                pluralStringResource(
                    RPlurals.statistics_longest_streak,
                    overview.streakDays,
                    overview.streakDays,
                )
            } else {
                pluralStringResource(
                    RPlurals.statistics_current_streak,
                    overview.streakDays,
                    overview.streakDays,
                )
            }
            MetaPill(
                text = streakLabel,
                containerColor = colors.tertiaryContainer,
                contentColor = colors.onTertiaryContainer,
                tabular = true,
            )
        }

        MetaPill(
            text = pluralStringResource(
                RPlurals.statistics_active_days,
                overview.activeDays,
                overview.activeDays,
            ),
            containerColor = neutralContainer,
            contentColor = neutralContent,
            tabular = true,
        )

        val safePageQuantity = overview.totalPages.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        MetaPill(
            text = pluralStringResource(
                RPlurals.statistics_total_pages,
                safePageQuantity,
                formatGroupedNumber(overview.totalPages),
            ),
            containerColor = neutralContainer,
            contentColor = neutralContent,
            tabular = true,
        )

        MetaPill(
            text = pluralStringResource(
                RPlurals.statistics_unique_creators,
                overview.uniqueCreators,
                formatGroupedNumber(overview.uniqueCreators),
            ),
            containerColor = neutralContainer,
            contentColor = neutralContent,
            tabular = true,
        )
    }
}

@Composable
private fun OverviewProportionBar(
    overview: StatisticsOverview,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val segments = listOf(
        overview.illustCount to colors.primary,
        overview.mangaCount to colors.secondary,
        overview.ugoiraCount to colors.tertiary,
        overview.novelCount to colors.outline,
    ).filter { it.first > 0 }

    if (segments.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(10.dp)
                .background(colors.surfaceContainer, CircleShape),
        )
    } else {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(CircleShape),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            segments.forEach { (count, color) ->
                Box(
                    modifier = Modifier
                        .weight(count.toFloat())
                        .fillMaxHeight()
                        .background(color, CircleShape),
                )
            }
        }
    }
}

@Composable
private fun OverviewLegendGrid(
    overview: StatisticsOverview,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OverviewLegendCell(
                label = stringResource(RStrings.illust),
                count = overview.illustCount,
                percent = overview.illustPercent,
                dotColor = colors.primary,
                modifier = Modifier.weight(1f),
            )
            OverviewLegendCell(
                label = stringResource(RStrings.manga),
                count = overview.mangaCount,
                percent = overview.mangaPercent,
                dotColor = colors.secondary,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OverviewLegendCell(
                label = stringResource(RStrings.statistics_kind_ugoira),
                count = overview.ugoiraCount,
                percent = overview.ugoiraPercent,
                dotColor = colors.tertiary,
                modifier = Modifier.weight(1f),
            )
            OverviewLegendCell(
                label = stringResource(RStrings.novel),
                count = overview.novelCount,
                percent = overview.novelPercent,
                dotColor = colors.outline,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun OverviewLegendCell(
    label: String,
    count: Int,
    percent: Int,
    dotColor: Color,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val valueText = "${formatGroupedNumber(count)} ($percent%)"
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = colors.surfaceContainer,
    ) {
        Layout(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            content = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(dotColor, CircleShape),
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = valueText,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                    ).tabularNumbers,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            measurePolicy = OverviewLegendCellMeasurePolicy,
        )
    }
}

private object OverviewLegendCellMeasurePolicy : MeasurePolicy {
    override fun MeasureScope.measure(
        measurables: List<Measurable>,
        constraints: Constraints,
    ): MeasureResult {
        val maxW = if (constraints.hasBoundedWidth) constraints.maxWidth else Constraints.Infinity
        val hGap = 6.dp.roundToPx()
        val vGap = 2.dp.roundToPx()
        val valueIndent = 14.dp.roundToPx()

        val labelIntrinsic = measurables[0].maxIntrinsicWidth(Constraints.Infinity)
        val valueIntrinsic = measurables[1].maxIntrinsicWidth(Constraints.Infinity)
        val fitsSingleRow = maxW == Constraints.Infinity ||
            (labelIntrinsic + hGap + valueIntrinsic <= maxW)

        return if (fitsSingleRow) {
            val valuePlaceable = measurables[1].measure(
                constraints.copy(minWidth = 0, minHeight = 0)
            )
            val labelMaxW = if (maxW == Constraints.Infinity) {
                Constraints.Infinity
            } else {
                (maxW - valuePlaceable.width - hGap).coerceAtLeast(0)
            }
            val labelPlaceable = measurables[0].measure(
                constraints.copy(minWidth = 0, maxWidth = labelMaxW, minHeight = 0)
            )
            val width = if (constraints.hasBoundedWidth) {
                maxW
            } else {
                labelPlaceable.width + hGap + valuePlaceable.width
            }
            val height = maxOf(labelPlaceable.height, valuePlaceable.height)
            layout(width, height) {
                labelPlaceable.placeRelative(0, (height - labelPlaceable.height) / 2)
                valuePlaceable.placeRelative(
                    width - valuePlaceable.width,
                    (height - valuePlaceable.height) / 2,
                )
            }
        } else {
            val labelPlaceable = measurables[0].measure(
                constraints.copy(minWidth = 0, maxWidth = maxW, minHeight = 0)
            )
            val valueMaxW = (maxW - valueIndent).coerceAtLeast(0)
            val valuePlaceable = measurables[1].measure(
                constraints.copy(minWidth = 0, maxWidth = valueMaxW, minHeight = 0)
            )
            val height = labelPlaceable.height + vGap + valuePlaceable.height
            layout(maxW, height) {
                labelPlaceable.placeRelative(0, 0)
                valuePlaceable.placeRelative(valueIndent, labelPlaceable.height + vGap)
            }
        }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(
        measurables: List<IntrinsicMeasurable>,
        height: Int,
    ): Int = 0

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(
        measurables: List<IntrinsicMeasurable>,
        height: Int,
    ): Int = measurables[0].maxIntrinsicWidth(height) +
        6.dp.roundToPx() +
        measurables[1].maxIntrinsicWidth(height)

    override fun IntrinsicMeasureScope.minIntrinsicHeight(
        measurables: List<IntrinsicMeasurable>,
        width: Int,
    ): Int = computeHeight(measurables, width)

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(
        measurables: List<IntrinsicMeasurable>,
        width: Int,
    ): Int = computeHeight(measurables, width)

    private fun IntrinsicMeasureScope.computeHeight(
        measurables: List<IntrinsicMeasurable>,
        width: Int,
    ): Int {
        val maxW = if (width == Constraints.Infinity || width <= 0) Int.MAX_VALUE else width
        val hGap = 6.dp.roundToPx()
        val vGap = 2.dp.roundToPx()
        val labelW = measurables[0].maxIntrinsicWidth(Constraints.Infinity)
        val valueW = measurables[1].maxIntrinsicWidth(Constraints.Infinity)
        return if (labelW + hGap + valueW <= maxW) {
            maxOf(
                measurables[0].minIntrinsicHeight(labelW),
                measurables[1].minIntrinsicHeight(valueW),
            )
        } else {
            measurables[0].minIntrinsicHeight(maxW) + vGap + measurables[1].minIntrinsicHeight(maxW)
        }
    }
}

/** 常看画师分段列表区块（无进度条，点击直达画师主页；双栏模式同步高亮右侧打开的画师）。 */
@Composable
internal fun StatisticsTopCreatorsSection(
    creators: List<CreatorStatItem>,
    onCreatorClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
    selectedCreatorId: Long? = null,
) {
    if (creators.isEmpty()) return

    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StatisticsSectionTitle(
            title = stringResource(RStrings.statistics_section_top_creators),
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            creators.forEachIndexed { index, creator ->
                val isSelected = selectedCreatorId != null && creator.userId == selectedCreatorId
                SegmentedListItem(
                    selected = isSelected,
                    onClick = { onCreatorClick(creator.userId) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("$STATISTICS_CREATOR_ROW_TAG_PREFIX${creator.userId}"),
                    shapes = ListItemDefaults.segmentedShapes(
                        index = index,
                        count = creators.size,
                    ),
                    colors = ListItemDefaults.segmentedColors(
                        containerColor = colors.groupContainer,
                        selectedContainerColor = colors.secondaryContainer,
                        selectedContentColor = colors.onSecondaryContainer,
                        selectedLeadingContentColor = colors.onSecondaryContainer,
                        selectedSupportingContentColor = colors.onSecondaryContainer,
                        selectedTrailingContentColor = colors.onSecondaryContainer,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    leadingContent = {
                        CreatorAvatarWithRank(
                            avatarUrl = creator.avatarUrl,
                            creatorName = creator.name,
                            rank = index + 1,
                            borderColor = if (isSelected) colors.secondaryContainer else colors.groupContainer,
                        )
                    },
                    supportingContent = {
                        WorkKindPillsRow(
                            illustCount = creator.illustCount,
                            mangaCount = creator.mangaCount,
                            ugoiraCount = creator.ugoiraCount,
                            novelCount = creator.novelCount,
                            pillContainerColor = if (isSelected) {
                                colors.surfaceContainerLow
                            } else {
                                colors.surfaceContainerHigh
                            },
                        )
                    },
                    trailingContent = {
                        ListTrailingMeta(
                            text = pluralStringResource(
                                RPlurals.statistics_works_count,
                                creator.totalCount,
                                formatGroupedNumber(creator.totalCount),
                            ),
                            color = if (isSelected) colors.onSecondaryContainer else colors.onSurfaceVariant,
                        )
                    },
                ) {
                    Text(
                        text = creator.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun CreatorAvatarWithRank(
    avatarUrl: String,
    creatorName: String,
    rank: Int,
    modifier: Modifier = Modifier,
    borderColor: Color = MaterialTheme.colorScheme.groupContainer,
) {
    val colors = MaterialTheme.colorScheme
    val isTopOne = rank == 1
    val badgeBg = if (isTopOne) colors.tertiary else colors.primary
    val badgeFg = if (isTopOne) colors.onTertiary else colors.onPrimary

    Box(
        modifier = modifier.size(RankingLeadingSize),
    ) {
        UserAvatar(
            url = avatarUrl,
            modifier = Modifier.size(RankingLeadingSize),
            contentDescription = creatorName,
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .defaultMinSize(minWidth = 17.dp, minHeight = 17.dp)
                .border(
                    width = 1.5.dp,
                    color = borderColor,
                    shape = CircleShape,
                )
                .background(badgeBg, CircleShape)
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = rank.toString(),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                ).tabularNumbers,
                color = badgeFg,
                maxLines = 1,
            )
        }
    }
}

/** 常看标签分段列表区块（采用与常看画师一致的无进度条分段列表布局）。 */
@Composable
internal fun StatisticsTopTagsSection(
    selectedFilter: StatisticsTagFilter,
    tags: List<TagStatItem>,
    onSelectFilter: (StatisticsTagFilter) -> Unit,
    onTagClick: (TagStatItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    var actionDialogTag by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedDialogTag = tags.firstOrNull { it.tag.name == actionDialogTag }?.tag

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StatisticsSectionTitle(
            title = stringResource(RStrings.statistics_section_top_tags),
        )

        StatisticsConnectedChoices(
            options = StatisticsTagFilter.entries,
            selected = selectedFilter,
            onSelect = onSelectFilter,
            label = { filter ->
                when (filter) {
                    StatisticsTagFilter.ALL -> stringResource(RStrings.all)
                    StatisticsTagFilter.ILLUST_AND_MANGA ->
                        stringResource(RStrings.statistics_tag_filter_illust_manga)

                    StatisticsTagFilter.NOVEL -> stringResource(RStrings.novel)
                }
            },
            buttonHeight = CompactChoiceButtonHeight,
        )

        if (tags.isEmpty()) {
            SegmentedListItem(
                modifier = Modifier.fillMaxWidth(),
                shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
                colors = ListItemDefaults.segmentedColors(
                    containerColor = colors.groupContainer,
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(RStrings.statistics_empty_tags_filter),
                    color = colors.onSurfaceVariant,
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                tags.forEachIndexed { index, item ->
                    SegmentedListItem(
                        onClick = { onTagClick(item) },
                        modifier = Modifier.fillMaxWidth(),
                        onLongClick = { actionDialogTag = item.tag.name },
                        shapes = ListItemDefaults.segmentedShapes(
                            index = index,
                            count = tags.size,
                        ),
                        colors = ListItemDefaults.segmentedColors(
                            containerColor = colors.groupContainer,
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                        leadingContent = {
                            TagRankCircle(rank = index + 1)
                        },
                        supportingContent = {
                            WorkKindPillsRow(
                                illustCount = item.illustCount,
                                mangaCount = item.mangaCount,
                                ugoiraCount = item.ugoiraCount,
                                novelCount = item.novelCount,
                            )
                        },
                        trailingContent = {
                            ListTrailingMeta(
                                text = pluralStringResource(
                                    RPlurals.statistics_works_count,
                                    item.totalCount,
                                    formatGroupedNumber(item.totalCount),
                                ),
                            )
                        },
                    ) {
                        TagHeadlineRow(tag = item.tag)
                    }
                }
            }
        }
    }

    if (selectedDialogTag != null) {
        StatisticsTagActionDialog(
            tag = selectedDialogTag,
            onDismiss = { actionDialogTag = null },
        )
    }
}

@Composable
private fun TagRankCircle(
    rank: Int,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val (bg, fg) = when (rank) {
        1 -> colors.tertiaryContainer to colors.onTertiaryContainer
        2, 3 -> colors.primaryContainer to colors.onPrimaryContainer
        else -> colors.surfaceContainerHigh to colors.onSurfaceVariant
    }
    Box(
        modifier = modifier
            .size(RankingLeadingSize)
            .background(bg, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = rank.toString(),
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.Bold,
            ).tabularNumbers,
            color = fg,
            maxLines = 1,
        )
    }
}

/** 标签主标题行：空间不足时为 `#原名` 与 `译名` 各保留最多一半空间，避免长原名把译名完全挤出。 */
@Composable
private fun TagHeadlineRow(
    tag: Tag,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val showTranslation = tag.translatedName.isNotBlank() && tag.translatedName != tag.name
    Layout(
        modifier = modifier,
        content = {
            Text(
                text = "#${tag.name}",
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = FontWeight.SemiBold,
                ),
                color = colors.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (showTranslation) {
                Text(
                    text = tag.translatedName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        measurePolicy = TagHeadlineMeasurePolicy,
    )
}

private object TagHeadlineMeasurePolicy : MeasurePolicy {
    override fun MeasureScope.measure(
        measurables: List<Measurable>,
        constraints: Constraints,
    ): MeasureResult {
        val translation = measurables.getOrNull(1)
        val gap = if (translation == null) {
            0
        } else {
            6.dp.roundToPx().coerceAtMost(constraints.maxWidth)
        }
        val available = if (constraints.hasBoundedWidth) {
            (constraints.maxWidth - gap).coerceAtLeast(0)
        } else {
            Constraints.Infinity
        }
        val reserved = if (translation != null && constraints.hasBoundedWidth) {
            minOf(translation.maxIntrinsicWidth(constraints.maxHeight), available / 2)
        } else {
            0
        }
        val rawPlaceable = measurables.first().measure(
            constraints.copy(minWidth = 0, maxWidth = (available - reserved).coerceAtLeast(0))
        )
        val remaining = if (constraints.hasBoundedWidth) {
            (available - rawPlaceable.width).coerceAtLeast(0)
        } else {
            Constraints.Infinity
        }
        val transPlaceable = translation?.measure(
            constraints.copy(minWidth = 0, maxWidth = remaining)
        )
        val height = maxOf(rawPlaceable.height, transPlaceable?.height ?: 0)
        val width = (rawPlaceable.width + gap + (transPlaceable?.width ?: 0))
            .coerceAtLeast(constraints.minWidth)
        return layout(width, height) {
            rawPlaceable.placeRelative(0, (height - rawPlaceable.height) / 2)
            transPlaceable?.placeRelative(
                rawPlaceable.width + gap,
                (height - transPlaceable.height) / 2,
            )
        }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(
        measurables: List<IntrinsicMeasurable>,
        height: Int,
    ): Int = 0

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(
        measurables: List<IntrinsicMeasurable>,
        height: Int,
    ): Int {
        val rawW = measurables.first().maxIntrinsicWidth(height)
        val trans = measurables.getOrNull(1) ?: return rawW
        return rawW + 6.dp.roundToPx() + trans.maxIntrinsicWidth(height)
    }

    override fun IntrinsicMeasureScope.minIntrinsicHeight(
        measurables: List<IntrinsicMeasurable>,
        width: Int,
    ): Int = measurables.maxOfOrNull { it.minIntrinsicHeight(width) } ?: 0

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(
        measurables: List<IntrinsicMeasurable>,
        width: Int,
    ): Int = measurables.maxOfOrNull { it.maxIntrinsicHeight(width) } ?: 0
}

@Composable
private fun WorkKindPillsRow(
    illustCount: Int,
    mangaCount: Int,
    ugoiraCount: Int,
    novelCount: Int,
    modifier: Modifier = Modifier,
    pillContainerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
) {
    IntrinsicWrapRow(
        modifier = modifier.padding(top = 4.dp),
        horizontalSpacing = 6.dp,
        verticalSpacing = 4.dp,
    ) {
        if (illustCount > 0) {
            MetaPill(
                text = stringResource(
                    RStrings.statistics_pill_illust,
                    formatGroupedNumber(illustCount),
                ),
                containerColor = pillContainerColor,
                tabular = true,
            )
        }
        if (mangaCount > 0) {
            MetaPill(
                text = stringResource(
                    RStrings.statistics_pill_manga,
                    formatGroupedNumber(mangaCount),
                ),
                containerColor = pillContainerColor,
                tabular = true,
            )
        }
        if (ugoiraCount > 0) {
            MetaPill(
                text = stringResource(
                    RStrings.statistics_pill_ugoira,
                    formatGroupedNumber(ugoiraCount),
                ),
                containerColor = pillContainerColor,
                tabular = true,
            )
        }
        if (novelCount > 0) {
            MetaPill(
                text = stringResource(
                    RStrings.statistics_pill_novel,
                    formatGroupedNumber(novelCount),
                ),
                containerColor = pillContainerColor,
                tabular = true,
            )
        }
    }
}

@Composable
private fun StatisticsTagActionDialog(
    tag: Tag,
    onDismiss: () -> Unit,
) {
    val coroutineScope = rememberCoroutineScope()
    val indication = LocalIndication.current
    val itemModifier = Modifier.padding(vertical = 8.dp)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        title = {
            Text(text = tag.name)
        },
        text = {
            Column {
                Text(
                    text = stringResource(RStrings.block_tags),
                    modifier = Modifier
                        .fillMaxWidth()
                        .throttleClick(indication = indication) {
                            BlockingRepositoryV2.blockTag(tag.name)
                            onDismiss()
                        }
                        .then(itemModifier),
                )
                Text(
                    text = stringResource(RStrings.collection),
                    modifier = Modifier
                        .fillMaxWidth()
                        .throttleClick(indication = indication) {
                            BookmarkedTagRepository.addTag(tag)
                            ToastUtil.safeShortToast(RStrings.bookmark_add_success)
                            onDismiss()
                        }
                        .then(itemModifier),
                )
                Text(
                    text = stringResource(RStrings.copy_to_clipboard),
                    modifier = Modifier
                        .fillMaxWidth()
                        .throttleClick(indication = indication) {
                            coroutineScope.launch {
                                copyToClipboard(tag.name)
                                onDismiss()
                            }
                        }
                        .then(itemModifier),
                )
            }
        },
    )
}
