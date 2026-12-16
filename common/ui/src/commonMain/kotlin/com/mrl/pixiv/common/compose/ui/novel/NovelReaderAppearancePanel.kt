package com.mrl.pixiv.common.compose.ui.novel

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.theme.novelReaderThemeSwatchColors
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.data.setting.NovelReaderSettings
import com.mrl.pixiv.common.data.setting.NovelReaderTheme
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.font_size_value
import com.mrl.pixiv.strings.line_spacing_value
import com.mrl.pixiv.strings.novel_reader_bold_text
import com.mrl.pixiv.strings.novel_reader_bold_text_desc
import com.mrl.pixiv.strings.novel_reader_first_line_indent
import com.mrl.pixiv.strings.novel_reader_first_line_indent_desc
import com.mrl.pixiv.strings.novel_reader_font_size_decrease
import com.mrl.pixiv.strings.novel_reader_font_size_increase
import com.mrl.pixiv.strings.novel_reader_immersive_status_bar
import com.mrl.pixiv.strings.novel_reader_immersive_status_bar_desc
import com.mrl.pixiv.strings.novel_reader_justified_text
import com.mrl.pixiv.strings.novel_reader_justified_text_desc
import com.mrl.pixiv.strings.novel_reader_keep_screen_on
import com.mrl.pixiv.strings.novel_reader_keep_screen_on_desc
import com.mrl.pixiv.strings.novel_reader_line_spacing_decrease
import com.mrl.pixiv.strings.novel_reader_line_spacing_increase
import com.mrl.pixiv.strings.novel_reader_reset_defaults
import com.mrl.pixiv.strings.novel_reader_theme
import com.mrl.pixiv.strings.novel_reader_theme_oled_night
import com.mrl.pixiv.strings.novel_reader_theme_paper_white
import com.mrl.pixiv.strings.novel_reader_theme_sage
import com.mrl.pixiv.strings.novel_reader_theme_sepia
import com.mrl.pixiv.strings.novel_reader_theme_system
import com.mrl.pixiv.strings.novel_reader_typography
import com.mrl.pixiv.strings.split_pane_close
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/** 获取阅读器主题对应的本地化名称资源。 */
fun NovelReaderTheme.labelResource(): StringResource = when (this) {
    NovelReaderTheme.SYSTEM -> RStrings.novel_reader_theme_system
    NovelReaderTheme.PAPER_WHITE -> RStrings.novel_reader_theme_paper_white
    NovelReaderTheme.SEPIA -> RStrings.novel_reader_theme_sepia
    NovelReaderTheme.SAGE -> RStrings.novel_reader_theme_sage
    NovelReaderTheme.OLED_NIGHT -> RStrings.novel_reader_theme_oled_night
}

/**
 * 小说阅读外观与排版控制面板，供阅读页底部排版弹层与独立「小说阅读设置」页共同复用。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NovelReaderAppearanceControls(
    settings: NovelReaderSettings,
    onSettingsChange: (NovelReaderSettings) -> Unit,
    onResetDefaults: () -> Unit,
    modifier: Modifier = Modifier,
    itemContainerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    showHeader: Boolean = true,
    appColorScheme: ColorScheme = MaterialTheme.colorScheme,
    onClose: (() -> Unit)? = null,
) {
    val itemColors = ListItemDefaults.segmentedColors(containerColor = itemContainerColor)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (showHeader) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(RStrings.novel_reader_typography),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    TextButton(
                        onClick = onResetDefaults,
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = ButtonDefaults.TextButtonContentPadding,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.size(4.dp))
                        Text(text = stringResource(RStrings.novel_reader_reset_defaults))
                    }
                    if (onClose != null) {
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
            }
        }

        // 纸张主题选择
        Surface(
            color = itemContainerColor,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(RStrings.novel_reader_theme),
                    style = MaterialTheme.typography.titleMedium,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    NovelReaderTheme.entries.forEach { theme ->
                        val isSelected = settings.theme == theme
                        val (swatchBg, swatchFg) = remember(theme, appColorScheme) {
                            novelReaderThemeSwatchColors(theme, appColorScheme)
                        }
                        val label = stringResource(theme.labelResource())
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(MaterialTheme.shapes.medium)
                                .clickable(role = Role.RadioButton) {
                                    onSettingsChange(settings.withTheme(theme))
                                }
                                .semantics {
                                    selected = isSelected
                                    contentDescription = label
                                }
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = swatchBg,
                                contentColor = swatchFg,
                                border = BorderStroke(
                                    width = if (isSelected) 2.dp else 1.dp,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    },
                                ),
                                modifier = Modifier.size(40.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    } else {
                                        Text(
                                            text = "Aa",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                }
                            }
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // 字号（A- / 滑块 / A+）与行距（− / 滑块 / +）保持对称微调按钮布局
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            SegmentedListItem(
                supportingContent = {
                    ReaderSteppedSliderRow(
                        value = settings.fontSize,
                        minValue = NovelReaderSettings.MIN_FONT_SIZE,
                        maxValue = NovelReaderSettings.MAX_FONT_SIZE,
                        decreaseText = "A-",
                        increaseText = "A+",
                        decreaseContentDescription = stringResource(RStrings.novel_reader_font_size_decrease),
                        increaseContentDescription = stringResource(RStrings.novel_reader_font_size_increase),
                        onValueChange = { updated ->
                            onSettingsChange(settings.copy(fontSize = updated).normalized())
                        },
                    )
                },
                shapes = ListItemDefaults.segmentedShapes(0, 2),
                colors = itemColors,
            ) {
                Text(
                    text = stringResource(RStrings.font_size_value, settings.fontSize),
                    style = MaterialTheme.typography.titleMedium.tabularNumbers,
                )
            }

            SegmentedListItem(
                supportingContent = {
                    ReaderSteppedSliderRow(
                        value = settings.lineSpacingSp,
                        minValue = NovelReaderSettings.MIN_LINE_SPACING_SP,
                        maxValue = NovelReaderSettings.MAX_LINE_SPACING_SP,
                        decreaseText = "−",
                        increaseText = "+",
                        decreaseContentDescription = stringResource(RStrings.novel_reader_line_spacing_decrease),
                        increaseContentDescription = stringResource(RStrings.novel_reader_line_spacing_increase),
                        onValueChange = { updated ->
                            onSettingsChange(settings.copy(lineSpacingSp = updated).normalized())
                        },
                    )
                },
                shapes = ListItemDefaults.segmentedShapes(1, 2),
                colors = itemColors,
            ) {
                Text(
                    text = stringResource(
                        RStrings.line_spacing_value,
                        (if (settings.lineSpacingSp >= 0) "+" else "") + settings.lineSpacingSp.toString(),
                    ),
                    style = MaterialTheme.typography.titleMedium.tabularNumbers,
                )
            }
        }

        // 排版与沉浸开关组
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            ReaderSwitchSegmentItem(
                index = 0,
                count = 5,
                title = stringResource(RStrings.novel_reader_bold_text),
                subtitle = stringResource(RStrings.novel_reader_bold_text_desc),
                checked = settings.boldText,
                onCheckedChange = { onSettingsChange(settings.copy(boldText = it)) },
                colors = itemColors,
            )
            ReaderSwitchSegmentItem(
                index = 1,
                count = 5,
                title = stringResource(RStrings.novel_reader_first_line_indent),
                subtitle = stringResource(RStrings.novel_reader_first_line_indent_desc),
                checked = settings.firstLineIndent,
                onCheckedChange = { onSettingsChange(settings.copy(firstLineIndent = it)) },
                colors = itemColors,
            )
            ReaderSwitchSegmentItem(
                index = 2,
                count = 5,
                title = stringResource(RStrings.novel_reader_justified_text),
                subtitle = stringResource(RStrings.novel_reader_justified_text_desc),
                checked = settings.justifiedText,
                onCheckedChange = { onSettingsChange(settings.copy(justifiedText = it)) },
                colors = itemColors,
            )
            ReaderSwitchSegmentItem(
                index = 3,
                count = 5,
                title = stringResource(RStrings.novel_reader_keep_screen_on),
                subtitle = stringResource(RStrings.novel_reader_keep_screen_on_desc),
                checked = settings.keepScreenOn,
                onCheckedChange = { onSettingsChange(settings.copy(keepScreenOn = it)) },
                colors = itemColors,
            )
            ReaderSwitchSegmentItem(
                index = 4,
                count = 5,
                title = stringResource(RStrings.novel_reader_immersive_status_bar),
                subtitle = stringResource(RStrings.novel_reader_immersive_status_bar_desc),
                checked = settings.showImmersiveStatusBar,
                onCheckedChange = { onSettingsChange(settings.copy(showImmersiveStatusBar = it)) },
                colors = itemColors,
            )
        }
        Spacer(Modifier.height(4.dp))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReaderSwitchSegmentItem(
    index: Int,
    count: Int,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    colors: androidx.compose.material3.ListItemColors,
) {
    SegmentedListItem(
        onClick = { onCheckedChange(!checked) },
        shapes = ListItemDefaults.segmentedShapes(index, count),
        content = { Text(text = title) },
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                role = Role.Switch
                toggleableState = ToggleableState(checked)
            },
        supportingContent = { Text(text = subtitle) },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = null,
            )
        },
        verticalAlignment = Alignment.CenterVertically,
        colors = colors,
    )
}

@Composable
private fun ReaderSteppedSliderRow(
    value: Int,
    minValue: Int,
    maxValue: Int,
    decreaseText: String,
    increaseText: String,
    decreaseContentDescription: String,
    increaseContentDescription: String,
    onValueChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilledTonalIconButton(
            onClick = { onValueChange(value - 1) },
            enabled = value > minValue,
            shapes = IconButtonDefaults.shapes(),
            modifier = Modifier.semantics { contentDescription = decreaseContentDescription },
        ) {
            Text(
                text = decreaseText,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Box(modifier = Modifier.weight(1f)) {
            ReaderSteppedSlider(
                value = value.toFloat(),
                onValueChange = { onValueChange(it.roundToInt()) },
                valueRange = minValue.toFloat()..maxValue.toFloat(),
                steps = (maxValue - minValue - 1).coerceAtLeast(0),
            )
        }
        FilledTonalIconButton(
            onClick = { onValueChange(value + 1) },
            enabled = value < maxValue,
            shapes = IconButtonDefaults.shapes(),
            modifier = Modifier.semantics { contentDescription = increaseContentDescription },
        ) {
            Text(
                text = increaseText,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun ReaderSteppedSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
) {
    val sliderState = remember(steps, valueRange) {
        SliderState(value = value, steps = steps, trackRange = valueRange)
    }
    sliderState.value = value
    Slider(state = sliderState, onValueChange = onValueChange)
}
