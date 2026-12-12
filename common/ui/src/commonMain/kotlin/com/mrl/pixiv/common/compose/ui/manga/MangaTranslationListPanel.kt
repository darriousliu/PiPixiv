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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.mrl.pixiv.common.compose.theme.tabularNumbers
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
    val listColors = ListItemDefaults.segmentedColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
        selectedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 560.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(RStrings.manga_list_panel_title, orderedBlocks.size),
                style = MaterialTheme.typography.titleMedium.tabularNumbers,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            if (onClose != null) {
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(RStrings.split_pane_close),
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        AssistChip(
            onClick = onToggleReadingDirection,
            label = {
                Text(
                    text = stringResource(
                        if (readingDirection == MangaReadingDirection.RTL) {
                            RStrings.manga_direction_rtl
                        } else {
                            RStrings.manga_direction_ltr
                        }
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            leadingIcon = {
                Icon(
                    imageVector = if (readingDirection == MangaReadingDirection.RTL) {
                        Icons.AutoMirrored.Rounded.ArrowBack
                    } else {
                        Icons.AutoMirrored.Rounded.ArrowForward
                    },
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            },
        )

        if (fallbackBannerText != null) {
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = fallbackBannerText,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        if (orderedBlocks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(RStrings.manga_no_text_detected),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                itemsIndexed(
                    items = orderedBlocks,
                    key = { index, block -> "${block.id}_$index" },
                ) { index, block ->
                    val isSelected = highlightedBlockId == block.id
                    SegmentedListItem(
                        selected = isSelected,
                        onClick = { onBlockClick?.invoke(block) },
                        shapes = ListItemDefaults.segmentedShapes(index, orderedBlocks.size),
                        colors = listColors,
                        leadingContent = {
                            Surface(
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
                                modifier = Modifier.size(28.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = block.id.toString(),
                                        style = MaterialTheme.typography.labelMedium.tabularNumbers,
                                    )
                                }
                            }
                        },
                        supportingContent = if (block.sourceText.isNotBlank()) {
                            {
                                Text(
                                    text = "${stringResource(RStrings.manga_original_text_label)}：${block.sourceText}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        } else {
                            null
                        },
                        content = {
                            Text(
                                text = block.translatedText,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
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
