package com.mrl.pixiv.common.compose.ui.manga

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.theme.sheetMenu
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.ui.ContentEmptyState
import com.mrl.pixiv.common.data.manga.MangaPageBlocksPayload
import com.mrl.pixiv.common.data.manga.MangaReadingDirection
import com.mrl.pixiv.common.data.manga.MangaTranslatedBlock
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.manga_direction_ltr
import com.mrl.pixiv.strings.manga_direction_rtl
import com.mrl.pixiv.strings.manga_fallback_coords_anomaly
import com.mrl.pixiv.strings.manga_fallback_long_strip
import com.mrl.pixiv.strings.manga_fallback_probe_unreliable
import com.mrl.pixiv.strings.manga_list_panel_title
import com.mrl.pixiv.strings.manga_no_text_detected
import com.mrl.pixiv.strings.manga_original_text_label
import com.mrl.pixiv.strings.split_pane_close
import org.jetbrains.compose.resources.stringResource

/**
 * 阅读顺序译文列表面板内容（可复用在手机底部表单或平板/桌面侧边栏中）。
 */
@Composable
fun MangaTranslationListContent(
    payload: MangaPageBlocksPayload,
    orderedBlocks: List<MangaTranslatedBlock>,
    readingDirection: MangaReadingDirection,
    onToggleReadingDirection: () -> Unit,
    modifier: Modifier = Modifier,
    highlightedBlockId: Int? = null,
    onBlockClick: ((MangaTranslatedBlock) -> Unit)? = null,
    onClose: (() -> Unit)? = null,
) {
    val fallbackBannerText = mangaFallbackReasonText(payload.fallbackReason, payload.isLongStrip)
    val baseColors = mangaSheetSegmentColors()
    val selectedColors = ListItemDefaults.segmentedColors(
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        supportingContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    )

    Column(
        modifier = modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(RStrings.manga_list_panel_title, orderedBlocks.size),
                style = MaterialTheme.typography.titleLarge.tabularNumbers,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            if (onClose != null) {
                Spacer(modifier = Modifier.width(4.dp))
                IconButton(
                    onClick = onClose,
                    shapes = IconButtonDefaults.shapes(),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(RStrings.split_pane_close),
                    )
                }
            }
        }

        if (orderedBlocks.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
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
                onSelect = { target ->
                    if (target != readingDirection) onToggleReadingDirection()
                },
            )
        }

        if (fallbackBannerText != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.sheetMenu,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = fallbackBannerText,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (orderedBlocks.isEmpty()) {
            ContentEmptyState(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 28.dp),
                message = stringResource(RStrings.manga_no_text_detected),
                icon = Icons.Rounded.Translate,
                compact = true,
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                itemsIndexed(
                    items = orderedBlocks,
                    key = { index, block -> "${block.id}_$index" },
                    contentType = { _, block -> block.sourceText.isNotBlank() },
                ) { index, block ->
                    val isSelected = highlightedBlockId == block.id
                    val shapes = ListItemDefaults.segmentedShapes(index, orderedBlocks.size)
                    val itemColors = if (isSelected) selectedColors else baseColors
                    val leading: @Composable () -> Unit = {
                        Surface(
                            modifier = Modifier.size(28.dp),
                            shape = CircleShape,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                            contentColor = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = block.id.toString(),
                                    style = MaterialTheme.typography.labelMedium.tabularNumbers,
                                )
                            }
                        }
                    }
                    val supporting: (@Composable () -> Unit)? = if (block.sourceText.isNotBlank()) {
                        {
                            Text(
                                text = stringResource(RStrings.manga_original_text_label, block.sourceText),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    } else {
                        null
                    }
                    val headline: @Composable () -> Unit = {
                        Text(
                            text = block.translatedText,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }

                    // 只读场景省略 onClick，避免详情页列表中出现无响应的水波纹。
                    if (onBlockClick != null) {
                        SegmentedListItem(
                            onClick = { onBlockClick(block) },
                            modifier = Modifier.fillMaxWidth(),
                            shapes = shapes,
                            colors = itemColors,
                            leadingContent = leading,
                            supportingContent = supporting,
                            content = headline,
                        )
                    } else {
                        SegmentedListItem(
                            modifier = Modifier.fillMaxWidth(),
                            shapes = shapes,
                            colors = itemColors,
                            leadingContent = leading,
                            supportingContent = supporting,
                            content = headline,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun mangaFallbackReasonText(
    fallbackReason: String?,
    isLongStrip: Boolean,
): String? = when {
    isLongStrip || fallbackReason == "long_strip" ->
        stringResource(RStrings.manga_fallback_long_strip)

    fallbackReason == "probe_unreliable" ->
        stringResource(RStrings.manga_fallback_probe_unreliable)

    !fallbackReason.isNullOrBlank() ->
        stringResource(RStrings.manga_fallback_coords_anomaly)

    else -> null
}
