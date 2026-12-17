@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.mrl.pixiv.setting.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlexAlignItems
import androidx.compose.foundation.layout.FlexBox
import androidx.compose.foundation.layout.FlexWrap
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoDelete
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.HistoryToggleOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.WatchLater
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.data.setting.AiProvider
import com.mrl.pixiv.common.repository.AiModelUsageStat
import com.mrl.pixiv.common.repository.AiTranslationDataSnapshot
import com.mrl.pixiv.common.repository.AiUsageOverview
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.adaptiveFileSize1
import com.mrl.pixiv.common.util.formatLocalDate
import com.mrl.pixiv.common.viewmodel.asState
import com.mrl.pixiv.setting.components.SettingGroup
import com.mrl.pixiv.setting.components.SettingPageColumn
import com.mrl.pixiv.setting.components.SettingRow
import com.mrl.pixiv.setting.components.SettingSectionTitle
import com.mrl.pixiv.setting.components.settingDangerSegmentColors
import com.mrl.pixiv.setting.components.settingSegmentColors
import com.mrl.pixiv.setting.components.settingSegmentShapes
import com.mrl.pixiv.strings.ai_data_cached_tokens_label
import com.mrl.pixiv.strings.ai_data_cached_translations_detail
import com.mrl.pixiv.strings.ai_data_cached_translations_detail_multilang
import com.mrl.pixiv.strings.ai_data_cached_translations_label
import com.mrl.pixiv.strings.ai_data_cached_translations_value
import com.mrl.pixiv.strings.ai_data_clear_drafts
import com.mrl.pixiv.strings.ai_data_clear_drafts_confirm_message
import com.mrl.pixiv.strings.ai_data_clear_drafts_confirm_message_active
import com.mrl.pixiv.strings.ai_data_clear_drafts_confirm_title
import com.mrl.pixiv.strings.ai_data_clear_drafts_desc
import com.mrl.pixiv.strings.ai_data_clear_story_bibles
import com.mrl.pixiv.strings.ai_data_clear_story_bibles_confirm_message
import com.mrl.pixiv.strings.ai_data_clear_story_bibles_confirm_title
import com.mrl.pixiv.strings.ai_data_clear_story_bibles_desc
import com.mrl.pixiv.strings.ai_data_completed_novels_label
import com.mrl.pixiv.strings.ai_data_completed_novels_value
import com.mrl.pixiv.strings.ai_data_delete_all_translations
import com.mrl.pixiv.strings.ai_data_delete_all_translations_confirm_button
import com.mrl.pixiv.strings.ai_data_delete_all_translations_confirm_message
import com.mrl.pixiv.strings.ai_data_delete_all_translations_confirm_message_active
import com.mrl.pixiv.strings.ai_data_delete_all_translations_confirm_message_active_with_manga
import com.mrl.pixiv.strings.ai_data_delete_all_translations_confirm_message_with_manga
import com.mrl.pixiv.strings.ai_data_delete_all_translations_confirm_title
import com.mrl.pixiv.strings.ai_data_delete_all_translations_desc
import com.mrl.pixiv.strings.ai_data_drafts_detail
import com.mrl.pixiv.strings.ai_data_drafts_empty
import com.mrl.pixiv.strings.ai_data_drafts_label
import com.mrl.pixiv.strings.ai_data_drafts_value
import com.mrl.pixiv.strings.ai_data_input_tokens_label
import com.mrl.pixiv.strings.ai_data_local_section
import com.mrl.pixiv.strings.ai_data_management_section
import com.mrl.pixiv.strings.ai_data_manga_translations_detail
import com.mrl.pixiv.strings.ai_data_manga_translations_empty
import com.mrl.pixiv.strings.ai_data_manga_translations_label
import com.mrl.pixiv.strings.ai_data_manga_translations_value
import com.mrl.pixiv.strings.ai_data_model_breakdown_section
import com.mrl.pixiv.strings.ai_data_model_row_subtitle
import com.mrl.pixiv.strings.ai_data_model_row_subtitle_with_failures
import com.mrl.pixiv.strings.ai_data_model_tokens_not_returned
import com.mrl.pixiv.strings.ai_data_model_tokens_subline
import com.mrl.pixiv.strings.ai_data_output_tokens_label
import com.mrl.pixiv.strings.ai_data_processed_chars_label
import com.mrl.pixiv.strings.ai_data_processed_chars_value
import com.mrl.pixiv.strings.ai_data_read_later_detail
import com.mrl.pixiv.strings.ai_data_read_later_idle
import com.mrl.pixiv.strings.ai_data_read_later_label
import com.mrl.pixiv.strings.ai_data_read_later_value
import com.mrl.pixiv.strings.ai_data_reasoning_tokens_label
import com.mrl.pixiv.strings.ai_data_requests_label
import com.mrl.pixiv.strings.ai_data_requests_value
import com.mrl.pixiv.strings.ai_data_reset_stats
import com.mrl.pixiv.strings.ai_data_reset_stats_confirm_button
import com.mrl.pixiv.strings.ai_data_reset_stats_confirm_message
import com.mrl.pixiv.strings.ai_data_reset_stats_confirm_title
import com.mrl.pixiv.strings.ai_data_reset_stats_desc
import com.mrl.pixiv.strings.ai_data_stats_not_recorded
import com.mrl.pixiv.strings.ai_data_stats_since
import com.mrl.pixiv.strings.ai_data_story_bibles_detail
import com.mrl.pixiv.strings.ai_data_story_bibles_empty
import com.mrl.pixiv.strings.ai_data_story_bibles_label
import com.mrl.pixiv.strings.ai_data_story_bibles_value
import com.mrl.pixiv.strings.ai_data_tokens_unreported
import com.mrl.pixiv.strings.ai_data_total_tokens_label
import com.mrl.pixiv.strings.ai_data_usage_footnote
import com.mrl.pixiv.strings.ai_data_usage_section
import com.mrl.pixiv.strings.ai_provider_claude
import com.mrl.pixiv.strings.ai_provider_gemini
import com.mrl.pixiv.strings.ai_provider_openai
import com.mrl.pixiv.strings.ai_translation_data_storage_entry_empty
import com.mrl.pixiv.strings.ai_translation_data_title
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.cancel
import com.mrl.pixiv.strings.clear
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import kotlin.math.roundToLong

internal const val AI_DATA_METRIC_CARD_TAG_PREFIX = "ai_data_metric_card_"
internal val AiTranslationDataMaxWidth = 820.dp
private val LocalMetricCardGap = 8.dp
private val LocalMetricTwoColumnMinWidth = 260.dp
private val LocalMetricThreeColumnMinWidth = 660.dp

@Composable
fun AiTranslationDataScreen(
    modifier: Modifier = Modifier,
    navigationManager: NavigationManager = currentNavigationManager(),
    viewModel: AiTranslationDataViewModel = koinViewModel(),
) {
    val state = viewModel.asState()

    AiTranslationDataContent(
        state = state,
        onBack = navigationManager::popBackStack,
        onExecuteAction = { action -> viewModel.dispatch(AiTranslationDataIntent.Execute(action)) },
        modifier = modifier,
    )
}

@Composable
internal fun AiTranslationDataContent(
    state: AiTranslationDataUiState,
    onBack: () -> Unit,
    onExecuteAction: (AiTranslationDataAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pendingAction by rememberSaveable { mutableStateOf<AiTranslationDataAction?>(null) }
    val snapshot = state.snapshot
    val usage = snapshot.usage

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    BoxWithConstraints {
                        val titleStyle = if (maxWidth < 160.dp * LocalDensity.current.fontScale) {
                            MaterialTheme.typography.titleMedium
                        } else {
                            LocalTextStyle.current
                        }
                        Text(
                            text = stringResource(RStrings.ai_translation_data_title),
                            style = titleStyle.copy(
                                hyphens = Hyphens.Auto,
                                lineBreak = LineBreak.Heading,
                            ),
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(RStrings.back),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )
        },
    ) { paddingValues ->
        SettingPageColumn(
            innerPadding = paddingValues,
            maxWidth = AiTranslationDataMaxWidth,
        ) {
            LocalTranslationStorageSection(snapshot = snapshot)

            AiUsageSummarySection(usage = usage)

            if (usage.modelBreakdowns.isNotEmpty()) {
                SettingGroup(title = stringResource(RStrings.ai_data_model_breakdown_section)) {
                    usage.modelBreakdowns.forEach { stat ->
                        item {
                            AiModelUsageRow(stat = stat)
                        }
                    }
                }
            }

            Text(
                text = stringResource(RStrings.ai_data_usage_footnote),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            SettingGroup(title = stringResource(RStrings.ai_data_management_section)) {
                item {
                    SettingRow(
                        title = stringResource(RStrings.ai_data_clear_drafts),
                        icon = Icons.Rounded.AutoDelete,
                        onClick = { pendingAction = AiTranslationDataAction.CLEAR_DRAFTS },
                        supportingContent = { Text(stringResource(RStrings.ai_data_clear_drafts_desc)) },
                        trailingContent = actionTrailing(
                            isRunning = state.runningAction == AiTranslationDataAction.CLEAR_DRAFTS,
                        ),
                        enabled = !state.isBusy && snapshot.drafts.chunkCount > 0,
                    )
                }
                item {
                    SettingRow(
                        title = stringResource(RStrings.ai_data_clear_story_bibles),
                        icon = Icons.AutoMirrored.Rounded.MenuBook,
                        onClick = { pendingAction = AiTranslationDataAction.CLEAR_STORY_BIBLES },
                        supportingContent = { Text(stringResource(RStrings.ai_data_clear_story_bibles_desc)) },
                        trailingContent = actionTrailing(
                            isRunning = state.runningAction == AiTranslationDataAction.CLEAR_STORY_BIBLES,
                        ),
                        enabled = !state.isBusy && snapshot.storyBibles.scopeCount > 0,
                    )
                }
                item {
                    SettingRow(
                        title = stringResource(RStrings.ai_data_reset_stats),
                        icon = Icons.Rounded.Refresh,
                        onClick = { pendingAction = AiTranslationDataAction.RESET_STATS },
                        supportingContent = { Text(stringResource(RStrings.ai_data_reset_stats_desc)) },
                        trailingContent = actionTrailing(
                            isRunning = state.runningAction == AiTranslationDataAction.RESET_STATS,
                        ),
                        enabled = !state.isBusy && usage.hasAnyStats,
                    )
                }
                item {
                    SettingRow(
                        title = stringResource(RStrings.ai_data_delete_all_translations),
                        icon = Icons.Rounded.Delete,
                        onClick = { pendingAction = AiTranslationDataAction.DELETE_ALL_TRANSLATIONS },
                        supportingContent = { Text(stringResource(RStrings.ai_data_delete_all_translations_desc)) },
                        trailingContent = actionTrailing(
                            isRunning = state.runningAction == AiTranslationDataAction.DELETE_ALL_TRANSLATIONS,
                        ),
                        enabled = !state.isBusy && snapshot.hasDeletableTranslations,
                        colors = settingDangerSegmentColors(),
                    )
                }
            }
        }
    }

    pendingAction?.let { action ->
        AiTranslationDataConfirmDialog(
            action = action,
            snapshot = snapshot,
            onConfirm = {
                pendingAction = null
                onExecuteAction(action)
            },
            onDismiss = { pendingAction = null },
        )
    }
}

private data class LocalDataMetricSpec(
    val icon: ImageVector,
    val label: String,
    val value: String,
    val detail: String,
)

/** 按容器可用主轴宽度与字号倍率决定本地翻译指标卡列数：窄窗格 2 列，宽窗格 3 列，极大字号极窄屏回退 1 列。 */
private fun Density.localDataMetricColumns(maxWidthPx: Int): Int {
    if (maxWidthPx == Constraints.Infinity || maxWidthPx <= 0) return 2
    val effectiveWidth = maxWidthPx.toDp() / fontScale.coerceAtLeast(1f)
    return when {
        effectiveWidth >= LocalMetricThreeColumnMinWidth -> 3
        effectiveWidth >= LocalMetricTwoColumnMinWidth -> 2
        else -> 1
    }
}

/** 计算每张指标卡的基础列宽，像素向下取整以防单行溢出提前换行。 */
private fun Density.localDataMetricBasis(maxWidthPx: Int, columns: Int): Dp {
    if (maxWidthPx == Constraints.Infinity || maxWidthPx <= 0) return 160.dp
    val gapPx = LocalMetricCardGap.roundToPx()
    return ((maxWidthPx - gapPx * (columns - 1)).coerceAtLeast(0) / columns).toDp()
}

@Composable
private fun LocalTranslationStorageSection(
    snapshot: AiTranslationDataSnapshot,
) {
    val translations = snapshot.translations
    val translationDetail = when {
        translations.translationCount == 0 ->
            stringResource(RStrings.ai_translation_data_storage_entry_empty)

        translations.languageCount > 1 -> stringResource(
            RStrings.ai_data_cached_translations_detail_multilang,
            translations.approxBytes.adaptiveFileSize1(),
            translations.languageCount,
            formatCompactCount(translations.totalChars),
        )

        else -> stringResource(
            RStrings.ai_data_cached_translations_detail,
            translations.approxBytes.adaptiveFileSize1(),
            formatCompactCount(translations.totalChars),
        )
    }
    val manga = snapshot.mangaTranslations
    val mangaDetail = if (manga.pageCount > 0) {
        stringResource(
            RStrings.ai_data_manga_translations_detail,
            manga.distinctIllustCount,
            manga.approxBytes.adaptiveFileSize1(),
        )
    } else {
        stringResource(RStrings.ai_data_manga_translations_empty)
    }
    val drafts = snapshot.drafts
    val draftDetail = if (drafts.chunkCount > 0) {
        stringResource(
            RStrings.ai_data_drafts_detail,
            drafts.chunkCount,
            drafts.approxBytes.adaptiveFileSize1(),
        )
    } else {
        stringResource(RStrings.ai_data_drafts_empty)
    }
    val bibles = snapshot.storyBibles
    val bibleDetail = if (bibles.scopeCount > 0) {
        stringResource(
            RStrings.ai_data_story_bibles_detail,
            bibles.termCount,
            bibles.approxBytes.adaptiveFileSize1(),
        )
    } else {
        stringResource(RStrings.ai_data_story_bibles_empty)
    }
    val readLater = snapshot.readLater
    val readLaterDetail = if (readLater.totalCount > 0) {
        stringResource(
            RStrings.ai_data_read_later_detail,
            readLater.pendingCount + readLater.runningCount,
            readLater.readyCount,
            readLater.failedCount,
        )
    } else {
        stringResource(RStrings.ai_data_read_later_idle)
    }
    val metrics = listOf(
        LocalDataMetricSpec(
            icon = Icons.Rounded.Translate,
            label = stringResource(RStrings.ai_data_cached_translations_label),
            value = stringResource(RStrings.ai_data_cached_translations_value, translations.translationCount),
            detail = translationDetail,
        ),
        LocalDataMetricSpec(
            icon = Icons.Rounded.Collections,
            label = stringResource(RStrings.ai_data_manga_translations_label),
            value = stringResource(RStrings.ai_data_manga_translations_value, manga.pageCount),
            detail = mangaDetail,
        ),
        LocalDataMetricSpec(
            icon = Icons.Rounded.HistoryToggleOff,
            label = stringResource(RStrings.ai_data_drafts_label),
            value = stringResource(RStrings.ai_data_drafts_value, drafts.draftNovelCount),
            detail = draftDetail,
        ),
        LocalDataMetricSpec(
            icon = Icons.AutoMirrored.Rounded.MenuBook,
            label = stringResource(RStrings.ai_data_story_bibles_label),
            value = stringResource(RStrings.ai_data_story_bibles_value, bibles.scopeCount),
            detail = bibleDetail,
        ),
        LocalDataMetricSpec(
            icon = Icons.Rounded.WatchLater,
            label = stringResource(RStrings.ai_data_read_later_label),
            value = stringResource(RStrings.ai_data_read_later_value, readLater.totalCount),
            detail = readLaterDetail,
        ),
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        SettingSectionTitle(stringResource(RStrings.ai_data_local_section))
        // 使用 FlexBox 依据容器宽度自动排布 1/2/3 列，并通过 grow(1f) 让末行自然均衡，避免单卡过度拉长或右侧留白空洞。
        FlexBox(
            modifier = Modifier.fillMaxWidth(),
            config = {
                wrap(FlexWrap.Wrap)
                gap(LocalMetricCardGap)
                alignItems(FlexAlignItems.Stretch)
                maxItemsInEachLine(localDataMetricColumns(constraints.maxWidth))
            },
        ) {
            metrics.forEachIndexed { index, metric ->
                LocalDataMetricCard(
                    icon = metric.icon,
                    label = metric.label,
                    value = metric.value,
                    detail = metric.detail,
                    modifier = Modifier
                        .flex {
                            val columns = localDataMetricColumns(flexBoxMainAxisMaxPx)
                            basis(localDataMetricBasis(flexBoxMainAxisMaxPx, columns))
                            grow(1f)
                        }
                        .testTag("$AI_DATA_METRIC_CARD_TAG_PREFIX$index"),
                )
            }
        }
    }
}

@Composable
private fun LocalDataMetricCard(
    icon: ImageVector,
    label: String,
    value: String,
    detail: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(
                        hyphens = Hyphens.Auto,
                        lineBreak = LineBreak.Heading,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.tabularNumbers,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall.tabularNumbers,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AiUsageSummarySection(
    usage: AiUsageOverview,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SettingSectionTitle(stringResource(RStrings.ai_data_usage_section))
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(RStrings.ai_data_total_tokens_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = usage.statsSinceMillis?.let { sinceMillis ->
                            stringResource(RStrings.ai_data_stats_since, formatLocalDate(sinceMillis))
                        } ?: stringResource(RStrings.ai_data_stats_not_recorded),
                        style = MaterialTheme.typography.labelMedium.tabularNumbers,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (usage.hasReportedTokens) {
                    Text(
                        text = formatExactCount(usage.totalTokens),
                        style = MaterialTheme.typography.headlineMedium.tabularNumbers,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        TokenSubMetric(
                            label = stringResource(RStrings.ai_data_input_tokens_label),
                            value = formatCompactCount(usage.inputTokens),
                            modifier = Modifier.weight(1f),
                        )
                        TokenSubMetric(
                            label = stringResource(RStrings.ai_data_output_tokens_label),
                            value = formatCompactCount(usage.outputTokens),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (usage.cachedInputTokens > 0L || usage.reasoningTokens > 0L) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (usage.cachedInputTokens > 0L) {
                                TokenSubMetric(
                                    label = stringResource(RStrings.ai_data_cached_tokens_label),
                                    value = formatCompactCount(usage.cachedInputTokens),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (usage.reasoningTokens > 0L) {
                                TokenSubMetric(
                                    label = stringResource(RStrings.ai_data_reasoning_tokens_label),
                                    value = formatCompactCount(usage.reasoningTokens),
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (usage.cachedInputTokens == 0L || usage.reasoningTokens == 0L) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    Text(
                        text = if (usage.totalRequests > 0L) "—" else "0",
                        style = MaterialTheme.typography.headlineMedium.tabularNumbers,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (usage.totalRequests > 0L) {
                        Text(
                            text = stringResource(RStrings.ai_data_tokens_unreported),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    UsageKeyValueRow(
                        label = stringResource(RStrings.ai_data_requests_label),
                        value = stringResource(
                            RStrings.ai_data_requests_value,
                            formatExactCount(usage.totalRequests),
                            formatExactCount(usage.successRequests),
                            formatExactCount(usage.failedRequests),
                        ),
                    )
                    UsageKeyValueRow(
                        label = stringResource(RStrings.ai_data_completed_novels_label),
                        value = stringResource(
                            RStrings.ai_data_completed_novels_value,
                            formatExactCount(usage.completedNovelsCount),
                        ),
                    )
                    UsageKeyValueRow(
                        label = stringResource(RStrings.ai_data_processed_chars_label),
                        value = stringResource(
                            RStrings.ai_data_processed_chars_value,
                            formatCompactCount(usage.sourceChars),
                            formatCompactCount(usage.outputChars),
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun TokenSubMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.tabularNumbers,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun UsageKeyValueRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 12.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.tabularNumbers,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
        )
    }
}

@Composable
private fun AiModelUsageRow(
    stat: AiModelUsageStat,
) {
    val providerLabel = stat.provider.toDisplayLabel()
    val subtitle = if (stat.failureCount > 0L) {
        stringResource(
            RStrings.ai_data_model_row_subtitle_with_failures,
            providerLabel,
            formatExactCount(stat.requestCount),
            formatExactCount(stat.failureCount),
        )
    } else {
        stringResource(
            RStrings.ai_data_model_row_subtitle,
            providerLabel,
            formatExactCount(stat.requestCount),
            formatCompactCount(stat.sourceChars + stat.outputChars),
        )
    }
    SegmentedListItem(
        shapes = settingSegmentShapes(),
        colors = settingSegmentColors(),
        verticalAlignment = Alignment.CenterVertically,
        supportingContent = { Text(subtitle) },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                if (stat.hasReportedTokens) {
                    Text(
                        text = formatCompactCount(stat.totalTokens),
                        style = MaterialTheme.typography.titleSmall.tabularNumbers,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(
                            RStrings.ai_data_model_tokens_subline,
                            formatCompactCount(stat.inputTokens),
                            formatCompactCount(stat.outputTokens),
                        ),
                        style = MaterialTheme.typography.labelSmall.tabularNumbers,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = stringResource(RStrings.ai_data_model_tokens_not_returned),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        content = {
            Text(
                text = stat.model,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
    )
}

@Composable
private fun AiTranslationDataConfirmDialog(
    action: AiTranslationDataAction,
    snapshot: AiTranslationDataSnapshot,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val isDestructive = action == AiTranslationDataAction.DELETE_ALL_TRANSLATIONS
    val title = when (action) {
        AiTranslationDataAction.CLEAR_DRAFTS -> stringResource(RStrings.ai_data_clear_drafts_confirm_title)
        AiTranslationDataAction.CLEAR_STORY_BIBLES -> stringResource(RStrings.ai_data_clear_story_bibles_confirm_title)
        AiTranslationDataAction.RESET_STATS -> stringResource(RStrings.ai_data_reset_stats_confirm_title)
        AiTranslationDataAction.DELETE_ALL_TRANSLATIONS ->
            stringResource(RStrings.ai_data_delete_all_translations_confirm_title)
    }
    val message = when (action) {
        AiTranslationDataAction.CLEAR_DRAFTS -> if (snapshot.hasActiveNovelTasks) {
            stringResource(
                RStrings.ai_data_clear_drafts_confirm_message_active,
                snapshot.drafts.chunkCount,
            )
        } else {
            stringResource(
                RStrings.ai_data_clear_drafts_confirm_message,
                snapshot.drafts.draftNovelCount,
                snapshot.drafts.chunkCount,
                snapshot.drafts.approxBytes.adaptiveFileSize1(),
            )
        }

        AiTranslationDataAction.CLEAR_STORY_BIBLES -> stringResource(
            RStrings.ai_data_clear_story_bibles_confirm_message,
            snapshot.storyBibles.scopeCount,
            snapshot.storyBibles.termCount,
        )

        AiTranslationDataAction.RESET_STATS -> stringResource(RStrings.ai_data_reset_stats_confirm_message)

        AiTranslationDataAction.DELETE_ALL_TRANSLATIONS -> when {
            snapshot.mangaTranslations.pageCount > 0 && snapshot.hasActiveTasks -> stringResource(
                RStrings.ai_data_delete_all_translations_confirm_message_active_with_manga,
                snapshot.translations.translationCount,
                snapshot.mangaTranslations.pageCount,
                snapshot.drafts.chunkCount,
                snapshot.totalTranslationBytes.adaptiveFileSize1(),
            )

            snapshot.mangaTranslations.pageCount > 0 -> stringResource(
                RStrings.ai_data_delete_all_translations_confirm_message_with_manga,
                snapshot.translations.translationCount,
                snapshot.mangaTranslations.pageCount,
                snapshot.drafts.chunkCount,
                snapshot.totalTranslationBytes.adaptiveFileSize1(),
            )

            snapshot.hasActiveTasks -> stringResource(
                RStrings.ai_data_delete_all_translations_confirm_message_active,
                snapshot.translations.translationCount,
                snapshot.drafts.chunkCount,
                snapshot.totalTranslationBytes.adaptiveFileSize1(),
            )

            else -> stringResource(
                RStrings.ai_data_delete_all_translations_confirm_message,
                snapshot.translations.translationCount,
                snapshot.drafts.chunkCount,
                snapshot.totalTranslationBytes.adaptiveFileSize1(),
            )
        }
    }
    val confirmLabel = when (action) {
        AiTranslationDataAction.CLEAR_DRAFTS,
        AiTranslationDataAction.CLEAR_STORY_BIBLES -> stringResource(RStrings.clear)
        AiTranslationDataAction.RESET_STATS -> stringResource(RStrings.ai_data_reset_stats_confirm_button)
        AiTranslationDataAction.DELETE_ALL_TRANSLATIONS ->
            stringResource(RStrings.ai_data_delete_all_translations_confirm_button)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            if (isDestructive) {
                Button(
                    onClick = onConfirm,
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(confirmLabel)
                }
            } else {
                TextButton(
                    onClick = onConfirm,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.TextButtonContentPadding,
                ) {
                    Text(confirmLabel)
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) {
                Text(stringResource(RStrings.cancel))
            }
        },
    )
}

private fun actionTrailing(isRunning: Boolean): (@Composable () -> Unit)? =
    if (isRunning) {
        { LoadingIndicator(modifier = Modifier.size(20.dp)) }
    } else {
        null
    }

@Composable
private fun AiProvider.toDisplayLabel(): String = when (this) {
    AiProvider.OPENAI -> stringResource(RStrings.ai_provider_openai)
    AiProvider.CLAUDE -> stringResource(RStrings.ai_provider_claude)
    AiProvider.GEMINI -> stringResource(RStrings.ai_provider_gemini)
}

/** 紧凑数字格式化（如 12.5K、1.25M），用于卡片与列表副标题以节省横向空间。 */
internal fun formatCompactCount(value: Long): String {
    val safe = value.coerceAtLeast(0L)
    return when {
        safe >= 1_000_000_000L -> formatScaled(safe, 1_000_000_000.0, "B")
        safe >= 1_000_000L -> formatScaled(safe, 1_000_000.0, "M")
        safe >= 10_000L -> formatScaled(safe, 1_000.0, "K")
        safe >= 1_000L -> formatExactCount(safe)
        else -> safe.toString()
    }
}

private fun formatScaled(value: Long, divisor: Double, suffix: String): String {
    val ratio = value / divisor
    if (ratio >= 99.95) {
        return "${ratio.roundToLong()}$suffix"
    }
    val scaledTenths = (ratio * 10.0).roundToLong()
    val whole = scaledTenths / 10L
    val tenth = scaledTenths % 10L
    return if (tenth == 0L) {
        "$whole$suffix"
    } else {
        "$whole.$tenth$suffix"
    }
}

/** 千分位数字格式化（如 142,850），用于主指标精确展示。 */
internal fun formatExactCount(value: Long): String {
    val raw = value.coerceAtLeast(0L).toString()
    if (raw.length <= 3) return raw
    return buildString {
        val firstGroup = raw.length % 3
        if (firstGroup > 0) {
            append(raw, 0, firstGroup)
        }
        var index = firstGroup
        while (index < raw.length) {
            if (isNotEmpty()) append(',')
            append(raw, index, index + 3)
            index += 3
        }
    }
}
