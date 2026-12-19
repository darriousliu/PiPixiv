package com.mrl.pixiv.common.compose.ui.manga

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.theme.sheetMenu
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.ui.ListTrailingValue
import com.mrl.pixiv.common.compose.ui.MetaPill
import com.mrl.pixiv.common.data.manga.MangaReadingDirection
import com.mrl.pixiv.common.data.manga.MangaTranslationMode
import com.mrl.pixiv.common.data.manga.MangaTranslationSettings
import com.mrl.pixiv.common.data.setting.PreviewImageQuality
import com.mrl.pixiv.common.repository.manga.MangaBatchEstimate
import com.mrl.pixiv.common.repository.manga.MangaBatchTaskState
import com.mrl.pixiv.common.repository.manga.MangaTranslationErrorKind
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.ai_translation_config_required
import com.mrl.pixiv.strings.ai_translation_error_content_filtered
import com.mrl.pixiv.strings.ai_translation_error_output_truncated
import com.mrl.pixiv.strings.ai_translation_failed
import com.mrl.pixiv.strings.browsing_setting
import com.mrl.pixiv.strings.cancel
import com.mrl.pixiv.strings.manga_batch_confirm_body_online
import com.mrl.pixiv.strings.manga_batch_confirm_start
import com.mrl.pixiv.strings.manga_batch_confirm_title
import com.mrl.pixiv.strings.manga_batch_progress_label
import com.mrl.pixiv.strings.manga_batch_stop
import com.mrl.pixiv.strings.manga_detail_preview_quality_entry_desc
import com.mrl.pixiv.strings.manga_detail_use_original_desc_off
import com.mrl.pixiv.strings.manga_detail_use_original_desc_on
import com.mrl.pixiv.strings.manga_detail_use_original_title
import com.mrl.pixiv.strings.manga_direction_ltr
import com.mrl.pixiv.strings.manga_direction_rtl
import com.mrl.pixiv.strings.manga_error_local_ocr_unavailable
import com.mrl.pixiv.strings.manga_error_vision_unsupported
import com.mrl.pixiv.strings.manga_export_in_progress
import com.mrl.pixiv.strings.manga_export_translated_png
import com.mrl.pixiv.strings.manga_go_to_ai_settings
import com.mrl.pixiv.strings.manga_long_strip_confirm_list
import com.mrl.pixiv.strings.manga_long_strip_prompt_body
import com.mrl.pixiv.strings.manga_long_strip_prompt_title
import com.mrl.pixiv.strings.manga_mode_badge_recommended
import com.mrl.pixiv.strings.manga_mode_badge_token_high
import com.mrl.pixiv.strings.manga_mode_badge_token_low
import com.mrl.pixiv.strings.manga_mode_ocr_online
import com.mrl.pixiv.strings.manga_mode_ocr_send
import com.mrl.pixiv.strings.manga_mode_section_title
import com.mrl.pixiv.strings.manga_mode_vlm
import com.mrl.pixiv.strings.manga_mode_vlm_send
import com.mrl.pixiv.strings.manga_overlay_unavailable_hint
import com.mrl.pixiv.strings.manga_peek_hint
import com.mrl.pixiv.strings.manga_prefetch_count_decrease
import com.mrl.pixiv.strings.manga_prefetch_count_increase
import com.mrl.pixiv.strings.manga_prefetch_count_label
import com.mrl.pixiv.strings.manga_prefetch_desc
import com.mrl.pixiv.strings.manga_prefetch_estimate
import com.mrl.pixiv.strings.manga_prefetch_title
import com.mrl.pixiv.strings.manga_reading_direction
import com.mrl.pixiv.strings.manga_retranslate
import com.mrl.pixiv.strings.manga_select_mode_hint
import com.mrl.pixiv.strings.manga_som_anchors_desc_off
import com.mrl.pixiv.strings.manga_som_anchors_desc_on
import com.mrl.pixiv.strings.manga_som_anchors_title
import com.mrl.pixiv.strings.manga_translate_all_pages
import com.mrl.pixiv.strings.manga_translate_page
import com.mrl.pixiv.strings.manga_translating
import com.mrl.pixiv.strings.manga_translation_settings_title
import com.mrl.pixiv.strings.manga_view_list
import com.mrl.pixiv.strings.manga_view_mode_section_title
import com.mrl.pixiv.strings.manga_view_original
import com.mrl.pixiv.strings.manga_view_overlay
import com.mrl.pixiv.strings.preview_image_quality
import com.mrl.pixiv.strings.preview_image_quality_high
import com.mrl.pixiv.strings.preview_image_quality_medium
import com.mrl.pixiv.strings.preview_image_quality_original
import com.mrl.pixiv.strings.setting
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/** 漫画翻译页面的显示视图模式。 */
enum class MangaViewMode {
    OVERLAY,
    LIST,
    ORIGINAL,
}

/** 以枚举名称字符串保存视图模式，避免 Android 回退到体积较大的 Java Serializable 序列化。 */
val MangaViewModeSaver: Saver<MangaViewMode, String> = Saver(
    save = { it.name },
    restore = { name -> MangaViewMode.entries.firstOrNull { it.name == name } },
)

/** 以枚举名称字符串保存漫画阅读方向，避免 Android 回退到体积较大的 Java Serializable 序列化。 */
val MangaReadingDirectionSaver: Saver<MangaReadingDirection, String> = Saver(
    save = { it.name },
    restore = { name -> MangaReadingDirection.entries.firstOrNull { it.name == name } },
)

/** 底部弹层内分段行的统一配色：相对 surfaceContainerLow 升两档至 sheetMenu，禁用态保留轮廓仅弱化前景。 */
@Composable
internal fun mangaSheetSegmentColors(): ListItemColors =
    ListItemDefaults.segmentedColors(
        containerColor = MaterialTheme.colorScheme.sheetMenu,
        disabledContainerColor = MaterialTheme.colorScheme.sheetMenu,
    )

/** 底部弹层内的分组小标题，遵循 labelLarge + primary + heading 语义规范。 */
@Composable
internal fun MangaSheetSectionTitle(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier
            .padding(horizontal = 4.dp)
            .semantics { heading() },
    )
}

/** 相连单选按钮组的选项描述。 */
internal data class MangaConnectedOption<T>(
    val value: T,
    val label: String,
    val enabled: Boolean = true,
)

/** 适用于 2–4 个短选项的相连单选按钮组，统一 40dp 最小高度与等宽布局。 */
@Composable
internal fun <T> MangaConnectedChoiceRow(
    options: List<MangaConnectedOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        ) {
            options.forEachIndexed { index, option ->
                FilledTonalToggleButton(
                    checked = selected == option.value,
                    onCheckedChange = { checked ->
                        if (checked && option.enabled) onSelect(option.value)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp),
                    enabled = option.enabled,
                    shapes = when (index) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = option.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/**
 * 漫画翻译选项面板内容：采用「固定标题 + 可滚动设置区 + 固定主操作栏」布局。
 * 涵盖批量进度、显示方式、翻译模式、阅读方向、翻页预译、导出译图与翻译主操作。
 */
@Composable
fun MangaTranslationOptionsContent(
    viewMode: MangaViewMode,
    overlayAvailable: Boolean,
    readingDirection: MangaReadingDirection,
    settings: MangaTranslationSettings,
    estimatedPrefetchRequests: Int,
    serviceLabel: String,
    hasTranslation: Boolean,
    canTranslatePage: Boolean,
    onSelectViewMode: (MangaViewMode) -> Unit,
    onSelectReadingDirection: (MangaReadingDirection) -> Unit,
    onTogglePrefetch: (Boolean) -> Unit,
    onChangePrefetchCount: (Int) -> Unit,
    onTranslatePage: () -> Unit,
    modifier: Modifier = Modifier,
    showPrefetchControls: Boolean = true,
    onOpenAiSettings: (() -> Unit)? = null,
    isLocalOcrAvailable: Boolean = false,
    onSelectPreferredMode: ((MangaTranslationMode) -> Unit)? = null,
    onToggleSomAnchors: ((Boolean) -> Unit)? = null,
    batchTask: MangaBatchTaskState? = null,
    canTranslateAllPages: Boolean = false,
    onRequestTranslateAllPages: (() -> Unit)? = null,
    onCancelBatchTranslation: (() -> Unit)? = null,
    canExportTranslatedPng: Boolean = false,
    isExportingPng: Boolean = false,
    onExportTranslatedPng: (() -> Unit)? = null,
    previewImageQuality: PreviewImageQuality? = null,
    onToggleDetailUseOriginalImage: ((Boolean) -> Unit)? = null,
    onOpenBrowsingSettings: (() -> Unit)? = null,
) {
    val selectedMode = settings.availableMode(isLocalOcrAvailable)
    val itemColors = mangaSheetSegmentColors()
    val scrollState = rememberScrollState()

    val showBatchRunning = batchTask != null && batchTask.isRunning && onCancelBatchTranslation != null
    val showTranslateAll = canTranslateAllPages && selectedMode != null &&
        onRequestTranslateAllPages != null &&
        batchTask?.isRunning != true
    val showPageAction = canTranslatePage && selectedMode != null
    val showExportPng = canExportTranslatedPng && onExportTranslatedPng != null
    // 未选定可用模式时，由底部主按钮引导前往 AI 翻译设置；已有可用模式时收纳到操作分段行。
    val promoteSettingsToPrimary = selectedMode == null && onOpenAiSettings != null
    val showSettingsRow = onOpenAiSettings != null && !promoteSettingsToPrimary
    val hasFooterActions = promoteSettingsToPrimary || showPageAction || showTranslateAll

    Column(
        modifier = modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .padding(bottom = 16.dp),
    ) {
        Text(
            text = stringResource(RStrings.manga_translation_settings_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .semantics { heading() },
        )

        Spacer(modifier = Modifier.height(16.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp)
                .padding(bottom = if (hasFooterActions) 12.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 整部批量翻译实时进度卡置于顶部，打开即见状态与停止入口。
            if (showBatchRunning) {
                MangaBatchProgressCard(
                    batch = batchTask,
                    onStop = onCancelBatchTranslation,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // 已翻译页面的显示方式切换（叠加层 / 译文列表 / 原图）
            if (hasTranslation) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MangaSheetSectionTitle(title = stringResource(RStrings.manga_view_mode_section_title))
                    MangaConnectedChoiceRow(
                        options = listOf(
                            MangaConnectedOption(
                                value = MangaViewMode.OVERLAY,
                                label = stringResource(RStrings.manga_view_overlay),
                                enabled = overlayAvailable,
                            ),
                            MangaConnectedOption(
                                value = MangaViewMode.LIST,
                                label = stringResource(RStrings.manga_view_list),
                            ),
                            MangaConnectedOption(
                                value = MangaViewMode.ORIGINAL,
                                label = stringResource(RStrings.manga_view_original),
                            ),
                        ),
                        selected = viewMode,
                        onSelect = onSelectViewMode,
                    )
                    Text(
                        text = stringResource(
                            if (overlayAvailable) {
                                RStrings.manga_peek_hint
                            } else {
                                RStrings.manga_overlay_unavailable_hint
                            },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }

            // 翻译模式选择：本地 OCR 文字模式优先，不可用时不擅自上传图片。
            if (onSelectPreferredMode != null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MangaSheetSectionTitle(title = stringResource(RStrings.manga_mode_section_title))
                    val showSomRow = onToggleSomAnchors != null && isLocalOcrAvailable &&
                        selectedMode == MangaTranslationMode.VLM
                    val modeCount = if (showSomRow) 3 else 2
                    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                        MangaModeChoiceItem(
                            index = 0,
                            count = modeCount,
                            title = stringResource(RStrings.manga_mode_ocr_online),
                            subtitle = if (isLocalOcrAvailable) {
                                mangaInputDescription(MangaTranslationMode.OCR_ONLINE_TEXT, serviceLabel)
                            } else {
                                stringResource(RStrings.manga_error_local_ocr_unavailable)
                            },
                            selected = selectedMode == MangaTranslationMode.OCR_ONLINE_TEXT,
                            enabled = isLocalOcrAvailable,
                            colors = itemColors,
                            onClick = { onSelectPreferredMode(MangaTranslationMode.OCR_ONLINE_TEXT) },
                            badges = {
                                MangaModeBadges(
                                    mode = MangaTranslationMode.OCR_ONLINE_TEXT,
                                    neutralContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                )
                            },
                        )
                        MangaModeChoiceItem(
                            index = 1,
                            count = modeCount,
                            title = stringResource(RStrings.manga_mode_vlm),
                            subtitle = mangaInputDescription(MangaTranslationMode.VLM, serviceLabel),
                            selected = selectedMode == MangaTranslationMode.VLM,
                            enabled = true,
                            colors = itemColors,
                            onClick = { onSelectPreferredMode(MangaTranslationMode.VLM) },
                            badges = {
                                MangaModeBadges(
                                    mode = MangaTranslationMode.VLM,
                                    neutralContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                )
                            },
                        )
                        if (showSomRow) {
                            MangaSheetSwitchItem(
                                index = 2,
                                count = modeCount,
                                title = stringResource(RStrings.manga_som_anchors_title),
                                subtitle = stringResource(
                                    if (settings.useLocalSomAnchors) {
                                        RStrings.manga_som_anchors_desc_on
                                    } else {
                                        RStrings.manga_som_anchors_desc_off
                                    },
                                ),
                                checked = settings.useLocalSomAnchors,
                                colors = itemColors,
                                onCheckedChange = onToggleSomAnchors,
                            )
                        }
                    }
                    if (selectedMode == null) {
                        Text(
                            text = stringResource(RStrings.manga_select_mode_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
            }

            // 阅读方向（2 项短选项，使用 40dp 相连按钮组；无可用模式且未翻译时隐藏以聚焦模式引导）
            if (selectedMode != null || hasTranslation) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MangaSheetSectionTitle(title = stringResource(RStrings.manga_reading_direction))
                    MangaConnectedChoiceRow(
                        options = listOf(
                            MangaConnectedOption(
                                value = MangaReadingDirection.RTL,
                                label = stringResource(RStrings.manga_direction_rtl),
                            ),
                            MangaConnectedOption(
                                value = MangaReadingDirection.LTR,
                                label = stringResource(RStrings.manga_direction_ltr),
                            ),
                        ),
                        selected = readingDirection,
                        onSelect = onSelectReadingDirection,
                    )
                }
            }

            // 详情页翻译画质开关（仅详情页传入回调时展示，原图预览页固定使用原图不展示）
            if (onToggleDetailUseOriginalImage != null && selectedMode != null) {
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    val showQualityEntry = !settings.detailUseOriginalImage &&
                        previewImageQuality != null &&
                        onOpenBrowsingSettings != null
                    val segmentCount = if (showQualityEntry) 2 else 1
                    MangaSheetSwitchItem(
                        index = 0,
                        count = segmentCount,
                        title = stringResource(RStrings.manga_detail_use_original_title),
                        subtitle = mangaDetailUseOriginalDescription(settings.detailUseOriginalImage),
                        checked = settings.detailUseOriginalImage,
                        colors = itemColors,
                        onCheckedChange = onToggleDetailUseOriginalImage,
                    )
                    if (showQualityEntry) {
                        SegmentedListItem(
                            onClick = onOpenBrowsingSettings,
                            shapes = ListItemDefaults.segmentedShapes(1, segmentCount),
                            colors = itemColors,
                            verticalAlignment = Alignment.CenterVertically,
                            content = { Text(text = stringResource(RStrings.preview_image_quality)) },
                            supportingContent = {
                                Text(text = stringResource(RStrings.manga_detail_preview_quality_entry_desc))
                            },
                            trailingContent = {
                                ListTrailingValue(text = previewImageQualityLabel(previewImageQuality))
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // 翻页预译开关与预译页数滑块微调（仅多页看图且有可用模式时展示）
            if (showPrefetchControls && selectedMode != null) {
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    val segmentCount = if (settings.prefetchEnabled) 2 else 1
                    MangaSheetSwitchItem(
                        index = 0,
                        count = segmentCount,
                        title = stringResource(RStrings.manga_prefetch_title),
                        subtitle = stringResource(RStrings.manga_prefetch_desc),
                        checked = settings.prefetchEnabled,
                        colors = itemColors,
                        onCheckedChange = onTogglePrefetch,
                    )
                    if (settings.prefetchEnabled) {
                        MangaPrefetchCountCard(
                            count = settings.safePrefetchPageCount,
                            estimatedRequests = estimatedPrefetchRequests,
                            onChangeCount = onChangePrefetchCount,
                            shape = ListItemDefaults.segmentedShapes(1, segmentCount).shape,
                        )
                    }
                }
            }

            // 次要操作分组（导出译图 / 前往 AI 翻译设置）
            if (showExportPng || showSettingsRow) {
                val actionCount = (if (showExportPng) 1 else 0) + (if (showSettingsRow) 1 else 0)
                var actionIndex = 0
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    if (showExportPng) {
                        SegmentedListItem(
                            onClick = onExportTranslatedPng,
                            enabled = !isExportingPng,
                            shapes = ListItemDefaults.segmentedShapes(actionIndex++, actionCount),
                            colors = itemColors,
                            verticalAlignment = Alignment.CenterVertically,
                            leadingContent = {
                                if (isExportingPng) {
                                    LoadingIndicator(modifier = Modifier.size(24.dp))
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Download,
                                        contentDescription = null,
                                    )
                                }
                            },
                            content = {
                                Text(
                                    text = stringResource(
                                        if (isExportingPng) {
                                            RStrings.manga_export_in_progress
                                        } else {
                                            RStrings.manga_export_translated_png
                                        },
                                    ),
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (showSettingsRow) {
                        SegmentedListItem(
                            onClick = onOpenAiSettings,
                            shapes = ListItemDefaults.segmentedShapes(actionIndex, actionCount),
                            colors = itemColors,
                            verticalAlignment = Alignment.CenterVertically,
                            leadingContent = {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = null,
                                )
                            },
                            content = {
                                Text(text = stringResource(RStrings.manga_go_to_ai_settings))
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        // 底部固定主操作栏：内容可滚动时分隔线紧贴滚动视口底边，避免出现悬空裁切线。
        if (hasFooterActions) {
            val isScrollable = scrollState.canScrollForward || scrollState.canScrollBackward
            if (isScrollable) {
                HorizontalDivider()
                Spacer(modifier = Modifier.height(12.dp))
            } else {
                Spacer(modifier = Modifier.height(4.dp))
            }
            MangaOptionsFooterActions(
                promoteSettingsToPrimary = promoteSettingsToPrimary,
                hasTranslation = hasTranslation,
                showPageAction = showPageAction,
                showTranslateAll = showTranslateAll,
                onTranslatePage = onTranslatePage,
                onRequestTranslateAllPages = onRequestTranslateAllPages,
                onOpenAiSettings = onOpenAiSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            )
        }
    }
}

/** 在标题所在 FlowRow 中紧随标题展示漫画翻译模式的独立只读标签（推荐与 Token 消耗程度）。 */
@Composable
fun FlowRowScope.MangaModeBadges(
    mode: MangaTranslationMode,
    neutralContainerColor: Color,
) {
    when (mode) {
        MangaTranslationMode.OCR_ONLINE_TEXT -> {
            MetaPill(
                text = stringResource(RStrings.manga_mode_badge_recommended),
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            MetaPill(
                text = stringResource(RStrings.manga_mode_badge_token_low),
                containerColor = neutralContainerColor,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        MangaTranslationMode.VLM -> {
            MetaPill(
                text = stringResource(RStrings.manga_mode_badge_token_high),
                containerColor = neutralContainerColor,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MangaModeChoiceItem(
    index: Int,
    count: Int,
    title: String,
    subtitle: String,
    selected: Boolean,
    enabled: Boolean,
    colors: ListItemColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badges: (@Composable FlowRowScope.() -> Unit)? = null,
) {
    SegmentedListItem(
        onClick = onClick,
        enabled = enabled,
        shapes = ListItemDefaults.segmentedShapes(index, count),
        colors = colors,
        verticalAlignment = Alignment.CenterVertically,
        content = {
            if (badges != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(text = title)
                    badges()
                }
            } else {
                Text(text = title)
            }
        },
        supportingContent = { Text(text = subtitle) },
        trailingContent = if (selected) {
            {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        } else {
            null
        },
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                role = Role.RadioButton
                this.selected = selected
            },
    )
}

@Composable
private fun MangaSheetSwitchItem(
    index: Int,
    count: Int,
    title: String,
    subtitle: String,
    checked: Boolean,
    colors: ListItemColors,
    onCheckedChange: (Boolean) -> Unit,
) {
    MangaSheetSwitchItem(
        index = index,
        count = count,
        title = title,
        subtitle = AnnotatedString(subtitle),
        checked = checked,
        colors = colors,
        onCheckedChange = onCheckedChange,
    )
}

@Composable
private fun MangaSheetSwitchItem(
    index: Int,
    count: Int,
    title: String,
    subtitle: AnnotatedString,
    checked: Boolean,
    colors: ListItemColors,
    onCheckedChange: (Boolean) -> Unit,
) {
    SegmentedListItem(
        onClick = { onCheckedChange(!checked) },
        shapes = ListItemDefaults.segmentedShapes(index, count),
        colors = colors,
        verticalAlignment = Alignment.CenterVertically,
        content = { Text(text = title) },
        supportingContent = { Text(text = subtitle) },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = null,
            )
        },
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                role = Role.Switch
                toggleableState = ToggleableState(checked)
            },
    )
}

private const val DETAIL_QUALITY_PATH_SENTINEL = "\uE000"

/** 返回预览图片质量枚举对应的本地化文案。 */
@Composable
fun previewImageQualityLabel(quality: PreviewImageQuality): String = when (quality) {
    PreviewImageQuality.MEDIUM -> stringResource(RStrings.preview_image_quality_medium)
    PreviewImageQuality.HIGH -> stringResource(RStrings.preview_image_quality_high)
    PreviewImageQuality.ORIGINAL -> stringResource(RStrings.preview_image_quality_original)
}

/** 生成「详情页使用原图翻译」开关的两态说明文本，关闭态将「设置 > 浏览 > 预览图片质量」路径加粗。 */
@Composable
fun mangaDetailUseOriginalDescription(useOriginalImage: Boolean): AnnotatedString {
    if (useOriginalImage) {
        return AnnotatedString(stringResource(RStrings.manga_detail_use_original_desc_on))
    }
    val path = "${stringResource(RStrings.setting)} > " +
        "${stringResource(RStrings.browsing_setting)} > " +
        stringResource(RStrings.preview_image_quality)
    val template = stringResource(RStrings.manga_detail_use_original_desc_off, DETAIL_QUALITY_PATH_SENTINEL)
    return buildBoldPlaceholderAnnotatedString(
        templateWithSentinel = template,
        sentinel = DETAIL_QUALITY_PATH_SENTINEL,
        boldText = path,
    )
}

/** 将模板中的占位哨兵替换为加粗文本，适配多语言占位符任意语序。 */
internal fun buildBoldPlaceholderAnnotatedString(
    templateWithSentinel: String,
    sentinel: String,
    boldText: String,
): AnnotatedString = buildAnnotatedString {
    val index = templateWithSentinel.indexOf(sentinel)
    if (index < 0) {
        append(templateWithSentinel)
    } else {
        append(templateWithSentinel.substring(0, index))
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
            append(boldText)
        }
        append(templateWithSentinel.substring(index + sentinel.length))
    }
}

/** 预译页数调节卡：不可点击的纯平分段容器，内含对称步进按钮与离散滑块，避免点击嵌套。 */
@Composable
private fun MangaPrefetchCountCard(
    count: Int,
    estimatedRequests: Int,
    onChangeCount: (Int) -> Unit,
    shape: androidx.compose.ui.graphics.Shape,
    modifier: Modifier = Modifier,
) {
    val minPages = MangaTranslationSettings.MIN_PREFETCH_PAGES
    val maxPages = MangaTranslationSettings.MAX_PREFETCH_PAGES
    val sliderState = remember(minPages, maxPages) {
        SliderState(
            value = count.toFloat(),
            steps = (maxPages - minPages - 1).coerceAtLeast(0),
            trackRange = minPages.toFloat()..maxPages.toFloat(),
        )
    }
    sliderState.value = count.toFloat()

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = MaterialTheme.colorScheme.sheetMenu,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(RStrings.manga_prefetch_count_label, count),
                style = MaterialTheme.typography.bodyLarge.tabularNumbers,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(RStrings.manga_prefetch_estimate, estimatedRequests),
                style = MaterialTheme.typography.bodySmall.tabularNumbers,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val decreaseDescription = stringResource(RStrings.manga_prefetch_count_decrease)
                val increaseDescription = stringResource(RStrings.manga_prefetch_count_increase)
                OutlinedIconButton(
                    onClick = { onChangeCount((count - 1).coerceAtLeast(minPages)) },
                    enabled = count > minPages,
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.semantics { contentDescription = decreaseDescription },
                ) {
                    Text(
                        text = "−",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Slider(
                    state = sliderState,
                    modifier = Modifier.weight(1f),
                    onValueChange = { value ->
                        val next = value.roundToInt().coerceIn(minPages, maxPages)
                        if (next != count) onChangeCount(next)
                    },
                )
                OutlinedIconButton(
                    onClick = { onChangeCount((count + 1).coerceAtMost(maxPages)) },
                    enabled = count < maxPages,
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier.semantics { contentDescription = increaseDescription },
                ) {
                    Text(
                        text = "+",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

private data class MangaFooterActionSpec(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
)

@Composable
private fun MangaOptionsFooterActions(
    promoteSettingsToPrimary: Boolean,
    hasTranslation: Boolean,
    showPageAction: Boolean,
    showTranslateAll: Boolean,
    onTranslatePage: () -> Unit,
    onRequestTranslateAllPages: (() -> Unit)?,
    onOpenAiSettings: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    if (promoteSettingsToPrimary && onOpenAiSettings != null) {
        MangaFooterPrimaryButton(
            action = MangaFooterActionSpec(
                label = stringResource(RStrings.manga_go_to_ai_settings),
                icon = Icons.Rounded.Settings,
                onClick = onOpenAiSettings,
            ),
            modifier = modifier,
        )
        return
    }

    val pageSpec = if (showPageAction) {
        MangaFooterActionSpec(
            label = stringResource(
                if (hasTranslation) RStrings.manga_retranslate else RStrings.manga_translate_page,
            ),
            icon = if (hasTranslation) Icons.Rounded.Refresh else Icons.Rounded.Translate,
            onClick = onTranslatePage,
        )
    } else {
        null
    }
    val allPagesSpec = if (showTranslateAll && onRequestTranslateAllPages != null) {
        MangaFooterActionSpec(
            label = stringResource(RStrings.manga_translate_all_pages),
            icon = Icons.Rounded.Translate,
            onClick = onRequestTranslateAllPages,
        )
    } else {
        null
    }

    // 一屏仅保留一个 primary 主按钮：未译时主推「翻译本页」，已译时主推「翻译整部漫画」。
    val primaryAction: MangaFooterActionSpec
    val secondaryAction: MangaFooterActionSpec?
    when {
        pageSpec != null && allPagesSpec != null -> {
            if (hasTranslation) {
                primaryAction = allPagesSpec
                secondaryAction = pageSpec
            } else {
                primaryAction = pageSpec
                secondaryAction = allPagesSpec
            }
        }

        pageSpec != null -> {
            primaryAction = pageSpec
            secondaryAction = null
        }

        allPagesSpec != null -> {
            primaryAction = allPagesSpec
            secondaryAction = null
        }

        else -> return
    }

    if (secondaryAction == null) {
        MangaFooterPrimaryButton(
            action = primaryAction,
            modifier = modifier,
        )
        return
    }

    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(modifier = modifier) {
        val stackButtons = maxWidth < 330.dp || fontScale > 1.2f
        if (stackButtons) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MangaFooterPrimaryButton(
                    action = primaryAction,
                    modifier = Modifier.fillMaxWidth(),
                )
                MangaFooterSecondaryButton(
                    action = secondaryAction,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MangaFooterSecondaryButton(
                    action = secondaryAction,
                    modifier = Modifier.weight(1f),
                )
                MangaFooterPrimaryButton(
                    action = primaryAction,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun MangaFooterPrimaryButton(
    action: MangaFooterActionSpec,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = action.onClick,
        modifier = modifier,
        shapes = ButtonDefaults.shapes(),
    ) {
        Icon(
            imageVector = action.icon,
            contentDescription = null,
            modifier = Modifier.size(ButtonDefaults.IconSize),
        )
        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
        Text(
            text = action.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun MangaFooterSecondaryButton(
    action: MangaFooterActionSpec,
    modifier: Modifier = Modifier,
) {
    FilledTonalButton(
        onClick = action.onClick,
        modifier = modifier,
        shapes = ButtonDefaults.shapes(),
    ) {
        Icon(
            imageVector = action.icon,
            contentDescription = null,
            modifier = Modifier.size(ButtonDefaults.IconSize),
        )
        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
        Text(
            text = action.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun mangaInputDescription(mode: MangaTranslationMode, serviceLabel: String): String {
    // 仅对较长域名在分段点后允许断行，避免把常见短域名（如 api.openai.com）硬拆成两行。
    val displayHost = if (serviceLabel.length > 24) {
        serviceLabel.replace(".", ".\u200B")
    } else {
        serviceLabel
    }
    return stringResource(
        when (mode) {
            MangaTranslationMode.OCR_ONLINE_TEXT -> RStrings.manga_mode_ocr_send
            MangaTranslationMode.VLM -> RStrings.manga_mode_vlm_send
        },
        displayHost,
    )
}

/** 启动「翻译整部漫画」前的页数与费用预估确认弹窗。 */
@Composable
fun MangaBatchConfirmDialog(
    estimate: MangaBatchEstimate,
    serviceLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val body = stringResource(
        RStrings.manga_batch_confirm_body_online,
        estimate.totalPages,
        estimate.cachedPages,
        estimate.uncachedPageIndices.size,
        estimate.estimatedApiRequests,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        title = { Text(text = stringResource(RStrings.manga_batch_confirm_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(text = mangaInputDescription(estimate.mode, serviceLabel))
                Text(text = body)
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(text = stringResource(RStrings.manga_batch_confirm_start))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) {
                Text(text = stringResource(RStrings.cancel))
            }
        },
    )
}

/** 选项面板内展示的整部漫画批量翻译实时进度卡片。 */
@Composable
fun MangaBatchProgressCard(
    batch: MangaBatchTaskState,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val total = batch.totalPages.coerceAtLeast(1)
    val fraction = (batch.completedPages.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.sheetMenu,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LoadingIndicator(modifier = Modifier.size(20.dp))
                Text(
                    text = stringResource(
                        RStrings.manga_batch_progress_label,
                        batch.completedPages.coerceIn(0, total),
                        total,
                    ),
                    style = MaterialTheme.typography.titleSmall.tabularNumbers,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                    onClick = onStop,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(text = stringResource(RStrings.manga_batch_stop))
                }
            }
            LinearWavyProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** 全屏看图页底部悬浮的紧凑批量翻译进度胶囊。 */
@Composable
fun MangaBatchProgressBanner(
    batch: MangaBatchTaskState,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val total = batch.totalPages.coerceAtLeast(1)
    val fraction = (batch.completedPages.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    Surface(
        modifier = modifier.widthIn(max = 420.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 2.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LoadingIndicator(modifier = Modifier.size(16.dp))
                Text(
                    text = stringResource(
                        RStrings.manga_batch_progress_label,
                        batch.completedPages.coerceIn(0, total),
                        total,
                    ),
                    style = MaterialTheme.typography.labelLarge.tabularNumbers,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onStop,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(RStrings.manga_batch_stop),
                    )
                }
            }
            LinearWavyProgressIndicator(
                progress = { fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 12.dp),
            )
        }
    }
}

/** 检测到超长条漫（高宽比 > 3.0）时的费用保护确认弹窗。 */
@Composable
fun MangaLongStripDialog(
    onConfirmListOnly: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        title = { Text(text = stringResource(RStrings.manga_long_strip_prompt_title)) },
        text = { Text(text = stringResource(RStrings.manga_long_strip_prompt_body)) },
        confirmButton = {
            Button(
                onClick = onConfirmListOnly,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(text = stringResource(RStrings.manga_long_strip_confirm_list))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) {
                Text(text = stringResource(RStrings.cancel))
            }
        },
    )
}

/** 浮于图片角落的紧凑型翻译状态徽标（用于详情页单页翻译进度或列表模式快捷入口）。 */
@Composable
fun MangaPageStatusPill(
    isTranslating: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        enabled = !isTranslating,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 2.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (isTranslating) {
                LoadingIndicator(modifier = Modifier.size(16.dp))
            } else {
                Icon(
                    imageVector = Icons.Rounded.Translate,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = if (isTranslating) stringResource(RStrings.manga_translating) else label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
            )
        }
    }
}

/** 将漫画翻译失败分类映射为用户可读的本地化错误文案。 */
@Composable
fun mangaTranslationErrorText(
    kind: MangaTranslationErrorKind,
    detail: String?,
): String = when (kind) {
    MangaTranslationErrorKind.CONFIG_REQUIRED ->
        stringResource(RStrings.ai_translation_config_required)

    MangaTranslationErrorKind.VISION_UNSUPPORTED ->
        stringResource(RStrings.manga_error_vision_unsupported)

    MangaTranslationErrorKind.LOCAL_OCR_UNAVAILABLE ->
        stringResource(RStrings.manga_error_local_ocr_unavailable)

    MangaTranslationErrorKind.CONTENT_FILTERED ->
        stringResource(RStrings.ai_translation_error_content_filtered)

    MangaTranslationErrorKind.OUTPUT_TRUNCATED ->
        stringResource(RStrings.ai_translation_error_output_truncated)

    MangaTranslationErrorKind.GENERAL ->
        stringResource(RStrings.ai_translation_failed, detail.orEmpty())
}

/** 将漫画翻译失败分类映射为用户可读的本地化错误文案（供事件流协程使用）。 */
suspend fun resolveMangaTranslationErrorText(
    kind: MangaTranslationErrorKind,
    detail: String?,
): String = when (kind) {
    MangaTranslationErrorKind.CONFIG_REQUIRED ->
        getString(RStrings.ai_translation_config_required)

    MangaTranslationErrorKind.VISION_UNSUPPORTED ->
        getString(RStrings.manga_error_vision_unsupported)

    MangaTranslationErrorKind.LOCAL_OCR_UNAVAILABLE ->
        getString(RStrings.manga_error_local_ocr_unavailable)

    MangaTranslationErrorKind.CONTENT_FILTERED ->
        getString(RStrings.ai_translation_error_content_filtered)

    MangaTranslationErrorKind.OUTPUT_TRUNCATED ->
        getString(RStrings.ai_translation_error_output_truncated)

    MangaTranslationErrorKind.GENERAL ->
        getString(RStrings.ai_translation_failed, detail.orEmpty())
}
