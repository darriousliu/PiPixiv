package com.mrl.pixiv.common.compose.ui.manga

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.data.manga.MangaReadingDirection
import com.mrl.pixiv.common.data.manga.MangaTranslationMode
import com.mrl.pixiv.common.data.manga.MangaTranslationSettings
import com.mrl.pixiv.common.repository.manga.MangaTranslationErrorKind
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.ai_translation_config_required
import com.mrl.pixiv.strings.ai_translation_error_content_filtered
import com.mrl.pixiv.strings.ai_translation_error_output_truncated
import com.mrl.pixiv.strings.ai_translation_failed
import com.mrl.pixiv.strings.cancel
import com.mrl.pixiv.strings.manga_direction_ltr
import com.mrl.pixiv.strings.manga_direction_rtl
import com.mrl.pixiv.strings.manga_error_local_ocr_unavailable
import com.mrl.pixiv.strings.manga_error_offline_unavailable
import com.mrl.pixiv.strings.manga_error_vision_unsupported
import com.mrl.pixiv.strings.manga_go_to_ai_settings
import com.mrl.pixiv.strings.manga_long_strip_confirm_list
import com.mrl.pixiv.strings.manga_long_strip_prompt_body
import com.mrl.pixiv.strings.manga_long_strip_prompt_title
import com.mrl.pixiv.strings.manga_mode_ocr_online
import com.mrl.pixiv.strings.manga_mode_offline
import com.mrl.pixiv.strings.manga_mode_section_title
import com.mrl.pixiv.strings.manga_mode_vlm
import com.mrl.pixiv.strings.manga_offline_fallback_desc
import com.mrl.pixiv.strings.manga_offline_fallback_title
import com.mrl.pixiv.strings.manga_peek_hint
import com.mrl.pixiv.strings.manga_prefetch_count_label
import com.mrl.pixiv.strings.manga_prefetch_desc
import com.mrl.pixiv.strings.manga_prefetch_estimate
import com.mrl.pixiv.strings.manga_prefetch_title
import com.mrl.pixiv.strings.manga_reading_direction
import com.mrl.pixiv.strings.manga_retranslate
import com.mrl.pixiv.strings.manga_som_anchors_desc
import com.mrl.pixiv.strings.manga_som_anchors_title
import com.mrl.pixiv.strings.manga_translating
import com.mrl.pixiv.strings.manga_translation_settings_title
import com.mrl.pixiv.strings.manga_view_list
import com.mrl.pixiv.strings.manga_view_original
import com.mrl.pixiv.strings.manga_view_overlay
import org.jetbrains.compose.resources.stringResource

/** 漫画翻译页面的显示视图模式。 */
enum class MangaViewMode {
    OVERLAY,
    LIST,
    ORIGINAL,
}

/**
 * 漫画翻译选项面板内容：模式切换、RTL/LTR 方向、翻页预译与费用预估、重译及设置入口。
 */
@Composable
fun MangaTranslationOptionsContent(
    viewMode: MangaViewMode,
    overlayAvailable: Boolean,
    readingDirection: MangaReadingDirection,
    settings: MangaTranslationSettings,
    estimatedPrefetchRequests: Int,
    canRetranslate: Boolean,
    onSelectViewMode: (MangaViewMode) -> Unit,
    onSelectReadingDirection: (MangaReadingDirection) -> Unit,
    onTogglePrefetch: (Boolean) -> Unit,
    onChangePrefetchCount: (Int) -> Unit,
    onRetranslate: () -> Unit,
    modifier: Modifier = Modifier,
    showPrefetchControls: Boolean = true,
    onOpenAiSettings: (() -> Unit)? = null,
    isLocalOcrAvailable: Boolean = false,
    isOfflineMangaAvailable: Boolean = false,
    onSelectPreferredMode: ((MangaTranslationMode) -> Unit)? = null,
    onToggleSomAnchors: ((Boolean) -> Unit)? = null,
    onToggleOfflineFallback: ((Boolean) -> Unit)? = null,
) {
    val itemColors = ListItemDefaults.segmentedColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
        selectedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 520.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(RStrings.manga_translation_settings_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )

        // 展示模式切换（叠加层 / 译文列表 / 原图）
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val modes = listOf(
                MangaViewMode.OVERLAY to stringResource(RStrings.manga_view_overlay),
                MangaViewMode.LIST to stringResource(RStrings.manga_view_list),
                MangaViewMode.ORIGINAL to stringResource(RStrings.manga_view_original),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            ) {
                modes.forEachIndexed { index, (mode, label) ->
                    val enabled = mode != MangaViewMode.OVERLAY || overlayAvailable
                    FilledTonalToggleButton(
                        checked = viewMode == mode,
                        onCheckedChange = { checked ->
                            if (checked && enabled) onSelectViewMode(mode)
                        },
                        enabled = enabled,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                        shapes = when (index) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            modes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = label,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            if (overlayAvailable) {
                Text(
                    text = stringResource(RStrings.manga_peek_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // 阅读方向（RTL / LTR）
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            Text(
                text = stringResource(RStrings.manga_reading_direction),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            SegmentedListItem(
                selected = readingDirection == MangaReadingDirection.RTL,
                onClick = { onSelectReadingDirection(MangaReadingDirection.RTL) },
                shapes = ListItemDefaults.segmentedShapes(0, 2),
                colors = itemColors,
                content = { Text(stringResource(RStrings.manga_direction_rtl)) },
                modifier = Modifier.fillMaxWidth(),
            )
            SegmentedListItem(
                selected = readingDirection == MangaReadingDirection.LTR,
                onClick = { onSelectReadingDirection(MangaReadingDirection.LTR) },
                shapes = ListItemDefaults.segmentedShapes(1, 2),
                colors = itemColors,
                content = { Text(stringResource(RStrings.manga_direction_ltr)) },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // 翻译管线模式（M1 在线 VLM / M2 本地 OCR + 在线文本 / M3 全离线）与 SoM 锚框增强
        if (onSelectPreferredMode != null) {
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                Text(
                    text = stringResource(RStrings.manga_mode_section_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                val showSomRow = onToggleSomAnchors != null &&
                    isLocalOcrAvailable &&
                    settings.preferredMode == MangaTranslationMode.VLM
                val showOfflineFallbackRow = onToggleOfflineFallback != null &&
                    isOfflineMangaAvailable &&
                    settings.preferredMode != MangaTranslationMode.OFFLINE
                val modeCount = 2 +
                    (if (isOfflineMangaAvailable) 1 else 0) +
                    (if (showSomRow) 1 else 0) +
                    (if (showOfflineFallbackRow) 1 else 0)
                var modeIdx = 0
                SegmentedListItem(
                    selected = settings.preferredMode == MangaTranslationMode.VLM,
                    onClick = { onSelectPreferredMode(MangaTranslationMode.VLM) },
                    shapes = ListItemDefaults.segmentedShapes(modeIdx++, modeCount),
                    colors = itemColors,
                    content = { Text(stringResource(RStrings.manga_mode_vlm)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                SegmentedListItem(
                    selected = settings.preferredMode == MangaTranslationMode.OCR_ONLINE_TEXT,
                    enabled = isLocalOcrAvailable,
                    onClick = { onSelectPreferredMode(MangaTranslationMode.OCR_ONLINE_TEXT) },
                    shapes = ListItemDefaults.segmentedShapes(modeIdx++, modeCount),
                    colors = itemColors,
                    content = { Text(stringResource(RStrings.manga_mode_ocr_online)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (isOfflineMangaAvailable) {
                    SegmentedListItem(
                        selected = settings.preferredMode == MangaTranslationMode.OFFLINE,
                        onClick = { onSelectPreferredMode(MangaTranslationMode.OFFLINE) },
                        shapes = ListItemDefaults.segmentedShapes(modeIdx++, modeCount),
                        colors = itemColors,
                        content = { Text(stringResource(RStrings.manga_mode_offline)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (showSomRow) {
                    SegmentedListItem(
                        checked = settings.useLocalSomAnchors,
                        onCheckedChange = onToggleSomAnchors,
                        shapes = ListItemDefaults.segmentedShapes(modeIdx++, modeCount),
                        colors = itemColors,
                        content = { Text(stringResource(RStrings.manga_som_anchors_title)) },
                        supportingContent = {
                            Text(
                                text = stringResource(RStrings.manga_som_anchors_desc),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        },
                        trailingContent = {
                            Switch(
                                checked = settings.useLocalSomAnchors,
                                onCheckedChange = null,
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (showOfflineFallbackRow) {
                    SegmentedListItem(
                        checked = settings.autoFallbackToOfflineOnRefusal,
                        onCheckedChange = onToggleOfflineFallback,
                        shapes = ListItemDefaults.segmentedShapes(modeIdx, modeCount),
                        colors = itemColors,
                        content = { Text(stringResource(RStrings.manga_offline_fallback_title)) },
                        supportingContent = {
                            Text(
                                text = stringResource(RStrings.manga_offline_fallback_desc),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        },
                        trailingContent = {
                            Switch(
                                checked = settings.autoFallbackToOfflineOnRefusal,
                                onCheckedChange = null,
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // 翻页预译开关与费用透明预估（仅多页看图场景展示）
        if (showPrefetchControls) {
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                val segmentCount = if (settings.prefetchEnabled) 2 else 1
                SegmentedListItem(
                    checked = settings.prefetchEnabled,
                    onCheckedChange = onTogglePrefetch,
                    shapes = ListItemDefaults.segmentedShapes(0, segmentCount),
                    colors = itemColors,
                    content = { Text(stringResource(RStrings.manga_prefetch_title)) },
                    supportingContent = {
                        Text(
                            text = stringResource(RStrings.manga_prefetch_desc),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                    trailingContent = {
                        Switch(
                            checked = settings.prefetchEnabled,
                            onCheckedChange = null,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (settings.prefetchEnabled) {
                    val count = settings.safePrefetchPageCount
                    val countChoices = (MangaTranslationSettings.MIN_PREFETCH_PAGES..MangaTranslationSettings.MAX_PREFETCH_PAGES).toList()
                    SegmentedListItem(
                        onClick = {},
                        shapes = ListItemDefaults.segmentedShapes(1, segmentCount),
                        colors = itemColors,
                        content = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = stringResource(RStrings.manga_prefetch_count_label, count),
                                    style = MaterialTheme.typography.bodyMedium.tabularNumbers,
                                )
                                Text(
                                    text = stringResource(RStrings.manga_prefetch_estimate, estimatedPrefetchRequests),
                                    style = MaterialTheme.typography.bodySmall.tabularNumbers,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                                ) {
                                    countChoices.forEachIndexed { idx, value ->
                                        FilledTonalToggleButton(
                                            checked = count == value,
                                            onCheckedChange = { checked ->
                                                if (checked) onChangePrefetchCount(value)
                                            },
                                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                                            shapes = when (idx) {
                                                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                                countChoices.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                            },
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Text(
                                                text = value.toString(),
                                                style = MaterialTheme.typography.labelLarge.tabularNumbers,
                                            )
                                        }
                                    }
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // 操作按钮区：窄屏或大字体时自动改为纵向全宽排布，避免文案截断。
        val fontScale = LocalDensity.current.fontScale
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
        ) {
            val stackButtons = maxWidth < 360.dp || fontScale > 1.15f
            if (stackButtons) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (canRetranslate) {
                        FilledTonalButton(
                            onClick = onRetranslate,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(RStrings.manga_retranslate), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (onOpenAiSettings != null) {
                        Button(
                            onClick = onOpenAiSettings,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(RStrings.manga_go_to_ai_settings), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (canRetranslate) {
                        FilledTonalButton(
                            onClick = onRetranslate,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(RStrings.manga_retranslate), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (onOpenAiSettings != null) {
                        Button(
                            onClick = onOpenAiSettings,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(RStrings.manga_go_to_ai_settings), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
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
        title = { Text(stringResource(RStrings.manga_long_strip_prompt_title)) },
        text = { Text(stringResource(RStrings.manga_long_strip_prompt_body)) },
        confirmButton = {
            Button(onClick = onConfirmListOnly) {
                Text(stringResource(RStrings.manga_long_strip_confirm_list))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(RStrings.cancel))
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
        enabled = !isTranslating,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.92f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 2.dp,
        modifier = modifier,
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

    MangaTranslationErrorKind.OFFLINE_UNAVAILABLE ->
        stringResource(RStrings.manga_error_offline_unavailable)

    MangaTranslationErrorKind.CONTENT_FILTERED ->
        stringResource(RStrings.ai_translation_error_content_filtered)

    MangaTranslationErrorKind.OUTPUT_TRUNCATED ->
        stringResource(RStrings.ai_translation_error_output_truncated)

    MangaTranslationErrorKind.GENERAL ->
        stringResource(RStrings.ai_translation_failed, detail.orEmpty())
}
