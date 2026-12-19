package com.mrl.pixiv.setting.appearance

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.data.setting.DESKTOP_UI_SCALE_DEFAULT
import com.mrl.pixiv.common.data.setting.DESKTOP_UI_SCALE_MAX
import com.mrl.pixiv.common.data.setting.DESKTOP_UI_SCALE_MIN
import com.mrl.pixiv.common.data.setting.DESKTOP_UI_SCALE_PRESETS
import com.mrl.pixiv.common.data.setting.DESKTOP_UI_SCALE_STEP
import com.mrl.pixiv.common.data.setting.formatDesktopUiScalePercent
import com.mrl.pixiv.common.data.setting.normalizeDesktopUiScale
import com.mrl.pixiv.common.data.setting.snapDesktopUiScaleToStep
import com.mrl.pixiv.common.util.Platform
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.platform
import com.mrl.pixiv.setting.components.SettingRow
import com.mrl.pixiv.strings.apply
import com.mrl.pixiv.strings.cancel
import com.mrl.pixiv.strings.desktop_ui_scale
import com.mrl.pixiv.strings.desktop_ui_scale_decrease
import com.mrl.pixiv.strings.desktop_ui_scale_desc
import com.mrl.pixiv.strings.desktop_ui_scale_increase
import com.mrl.pixiv.strings.desktop_ui_scale_reset
import com.mrl.pixiv.strings.desktop_ui_scale_shortcut_hint
import kotlin.math.abs
import org.jetbrains.compose.resources.stringResource

private const val PRESET_MATCH_EPSILON = 0.005f

internal fun desktopScaleShortcutModifierLabel(currentPlatform: Platform = platform): String =
    if (currentPlatform == Platform.Desktop.MacOS) "⌘" else "Ctrl"

/** 外观设置中的桌面端界面缩放入口行，点击打开缩放调整弹窗。 */
@Composable
internal fun DesktopUiScaleSettingRow(
    scale: Float,
    onScaleChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    shortcutModifierLabel: String = desktopScaleShortcutModifierLabel(),
) {
    val normalizedScale = normalizeDesktopUiScale(scale)
    var showDialog by rememberSaveable { mutableStateOf(false) }

    SettingRow(
        title = stringResource(RStrings.desktop_ui_scale),
        icon = Icons.Rounded.Tune,
        modifier = modifier,
        onClick = { showDialog = true },
        supportingContent = { Text(stringResource(RStrings.desktop_ui_scale_desc)) },
        trailingContent = {
            Text(
                text = formatDesktopUiScalePercent(normalizedScale),
                style = MaterialTheme.typography.titleMedium.tabularNumbers,
                color = MaterialTheme.colorScheme.primary,
            )
        },
    )

    if (showDialog) {
        DesktopUiScaleDialog(
            currentScale = normalizedScale,
            onConfirm = { nextScale ->
                showDialog = false
                onScaleChange(normalizeDesktopUiScale(nextScale))
            },
            onDismissRequest = { showDialog = false },
            shortcutModifierLabel = shortcutModifierLabel,
        )
    }
}

/**
 * 桌面端界面缩放编辑弹窗。
 *
 * 在弹窗内以草稿态调节滑块与常用档位，点击「应用」后再提交给窗口根密度，
 * 避免拖动过程中控件尺寸实时变化导致指针脱靶。
 */
@Composable
internal fun DesktopUiScaleDialog(
    currentScale: Float,
    onConfirm: (Float) -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    shortcutModifierLabel: String = desktopScaleShortcutModifierLabel(),
) {
    val initialScale = normalizeDesktopUiScale(currentScale)
    var draftScale by remember(initialScale) { mutableFloatStateOf(initialScale) }
    val decreaseDesc = stringResource(RStrings.desktop_ui_scale_decrease)
    val increaseDesc = stringResource(RStrings.desktop_ui_scale_increase)

    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        title = { Text(stringResource(RStrings.desktop_ui_scale)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = formatDesktopUiScalePercent(draftScale),
                        style = MaterialTheme.typography.headlineMedium.tabularNumbers,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    TextButton(
                        onClick = { draftScale = DESKTOP_UI_SCALE_DEFAULT },
                        shapes = ButtonDefaults.shapes(),
                        enabled = abs(draftScale - DESKTOP_UI_SCALE_DEFAULT) > PRESET_MATCH_EPSILON,
                        contentPadding = ButtonDefaults.TextButtonContentPadding,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(4.dp))
                        Text(stringResource(RStrings.desktop_ui_scale_reset))
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilledTonalIconButton(
                        onClick = {
                            draftScale = snapDesktopUiScaleToStep(draftScale - DESKTOP_UI_SCALE_STEP)
                        },
                        enabled = draftScale > DESKTOP_UI_SCALE_MIN + PRESET_MATCH_EPSILON,
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier.semantics { contentDescription = decreaseDesc },
                    ) {
                        Text(
                            text = "−",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        DesktopUiScaleSlider(
                            value = draftScale,
                            onValueChange = { draftScale = snapDesktopUiScaleToStep(it) },
                        )
                    }
                    FilledTonalIconButton(
                        onClick = {
                            draftScale = snapDesktopUiScaleToStep(draftScale + DESKTOP_UI_SCALE_STEP)
                        },
                        enabled = draftScale < DESKTOP_UI_SCALE_MAX - PRESET_MATCH_EPSILON,
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier.semantics { contentDescription = increaseDesc },
                    ) {
                        Text(
                            text = "+",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    DESKTOP_UI_SCALE_PRESETS.forEach { preset ->
                        val selected = abs(draftScale - preset) < PRESET_MATCH_EPSILON
                        FilterChip(
                            selected = selected,
                            onClick = { draftScale = preset },
                            label = {
                                Text(
                                    text = formatDesktopUiScalePercent(preset),
                                    style = MaterialTheme.typography.labelLarge.tabularNumbers,
                                )
                            },
                            shapes = FilterChipDefaults.shapes(
                                shape = CircleShape,
                                selectedShape = CircleShape,
                            ),
                            leadingIcon = if (selected) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            } else {
                                null
                            },
                        )
                    }
                }

                Text(
                    text = stringResource(RStrings.desktop_ui_scale_shortcut_hint, shortcutModifierLabel),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(draftScale) },
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) {
                Text(stringResource(RStrings.apply))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismissRequest,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.TextButtonContentPadding,
            ) {
                Text(stringResource(RStrings.cancel))
            }
        },
    )
}

@Composable
private fun DesktopUiScaleSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
) {
    // 拖动时仍按 5% 吸附，但不在轨道上绘制 24 个密集刻度点，保持视觉整洁。
    val sliderState = remember {
        SliderState(
            value = value,
            steps = 0,
            trackRange = DESKTOP_UI_SCALE_MIN..DESKTOP_UI_SCALE_MAX,
        )
    }
    sliderState.value = value
    Slider(
        state = sliderState,
        onValueChange = onValueChange,
    )
}
