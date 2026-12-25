package com.mrl.pixiv.setting.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.theme.groupContainer
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.ui.ListTrailingValue
import kotlin.math.roundToInt

/** 设置行在分段列表中的位置，由 [SettingGroup] 提供。 */
internal data class SettingSegment(val index: Int, val count: Int)

internal val LocalSettingSegment = staticCompositionLocalOf<SettingSegment?> { null }

internal class SettingGroupScope {
    internal val rows = mutableListOf<@Composable () -> Unit>()

    fun item(content: @Composable () -> Unit) {
        rows += content
    }
}

/** 带可选标题的分段设置列表，首尾外侧使用大圆角。 */
@Composable
internal fun SettingGroup(
    modifier: Modifier = Modifier,
    title: String? = null,
    content: SettingGroupScope.() -> Unit,
) {
    val rows = SettingGroupScope().apply(content).rows
    Column(modifier.fillMaxWidth()) {
        if (title != null) SettingSectionTitle(title)
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            rows.forEachIndexed { index, row ->
                CompositionLocalProvider(LocalSettingSegment provides SettingSegment(index, rows.size)) {
                    row()
                }
            }
        }
    }
}

/**
 * 用相连按钮展示 2–4 个互斥的短选项。
 *
 * 使用 [FilledTonalToggleButton] 的默认配色；按钮视觉高度 40dp，触控范围仍由命中测试扩展到 48dp。
 * 选项超过 4 个或文案较长时改用 [SettingChoiceRow] 的分组菜单。
 */
@Composable
internal fun <T> SettingConnectedChoices(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Row(
            modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        ) {
            options.forEachIndexed { index, choice ->
                FilledTonalToggleButton(
                    checked = selected == choice,
                    onCheckedChange = { onSelect(choice) },
                    modifier = Modifier.weight(1f).height(ConnectedChoiceHeight),
                    enabled = enabled,
                    shapes = when (index) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp),
                ) {
                    Text(label(choice), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private val ConnectedChoiceHeight = 40.dp

/**
 * 分段卡片里的一项：上半是图标与标题，下半是相连按钮组。
 *
 * 外层是不可点击的 [Surface]，避免与按钮组的点击嵌套；按钮组左右各留 16dp，与卡片左侧图标边缘对齐。
 */
@Composable
internal fun <T> SettingChoiceGroupRow(
    title: String,
    icon: ImageVector,
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    description: String? = null,
    titleBadges: (@Composable FlowRowScope.() -> Unit)? = null,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = settingSegmentShapes().shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(modifier = Modifier.padding(bottom = 16.dp)) {
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(0, 1),
                colors = settingSegmentColors(),
                leadingContent = { Icon(icon, contentDescription = null) },
                supportingContent = description?.let { { Text(it) } },
                content = {
                    if (titleBadges != null) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(text = title)
                            titleBadges()
                        }
                    } else {
                        Text(text = title)
                    }
                },
            )
            SettingConnectedChoices(
                options = options,
                selected = selected,
                onSelect = onSelect,
                label = label,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}

/**
 * 分段卡片里的整数滑块项：上半是图标、标题、说明与当前值，下半是带刻度的离散滑块及范围端点标签。
 *
 * 外层使用不可点击的 [Surface] 避免与滑块手势冲突；拖动过程中仅更新本地显示值，
 * 松手后再提交新值，防止滑动途中反复落盘或波动并发队列。
 */
@Composable
internal fun SettingSliderRow(
    title: String,
    icon: ImageVector,
    value: Int,
    valueRange: IntRange,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    valueLabel: (Int) -> String = Int::toString,
    enabled: Boolean = true,
) {
    val minValue = valueRange.first
    val maxValue = valueRange.last.coerceAtLeast(minValue)
    val normalizedValue = value.coerceIn(minValue, maxValue)
    var draggingValue by remember(minValue, maxValue) { mutableStateOf<Int?>(null) }
    val displayedValue = draggingValue ?: normalizedValue
    val steps = (maxValue - minValue - 1).coerceAtLeast(0)
    val sliderState = remember(minValue, maxValue) {
        SliderState(
            value = displayedValue.toFloat(),
            steps = steps,
            trackRange = minValue.toFloat()..maxValue.toFloat(),
        )
    }
    sliderState.value = displayedValue.toFloat()

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = settingSegmentShapes().shape,
        color = MaterialTheme.colorScheme.groupContainer,
    ) {
        Column(modifier = Modifier.padding(bottom = 12.dp)) {
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(0, 1),
                colors = settingSegmentColors(),
                leadingContent = { Icon(icon, contentDescription = null) },
                supportingContent = supportingText?.let { text -> { Text(text = text) } },
                trailingContent = { ListTrailingValue(text = valueLabel(displayedValue)) },
                verticalAlignment = Alignment.CenterVertically,
                content = { Text(text = title) },
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = minValue.toString(),
                    modifier = Modifier.clearAndSetSemantics {},
                    style = MaterialTheme.typography.labelMedium.tabularNumbers,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Slider(
                    state = sliderState,
                    onValueChange = { raw ->
                        draggingValue = raw.roundToInt().coerceIn(minValue, maxValue)
                    },
                    onValueChangeFinished = {
                        val target = draggingValue
                        draggingValue = null
                        if (target != null && target != normalizedValue) {
                            onValueChange(target)
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .semantics { contentDescription = title },
                    enabled = enabled,
                )
                Text(
                    text = maxValue.toString(),
                    modifier = Modifier.clearAndSetSemantics {},
                    style = MaterialTheme.typography.labelMedium.tabularNumbers,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 分段设置卡片的配色：容器统一为 surfaceContainer，双栏选中态使用 secondaryContainer / onSecondaryContainer，禁用态保持卡片轮廓仅弱化前景。 */
@Composable
internal fun settingSegmentColors(): ListItemColors =
    ListItemDefaults.segmentedColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
        selectedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        selectedLeadingContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        selectedSupportingContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        selectedTrailingContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    )

/** 分段设置危险操作行的配色：容器保持 surfaceContainer，主文案与前置图标使用 error 警示色。 */
@Composable
internal fun settingDangerSegmentColors(): ListItemColors =
    ListItemDefaults.segmentedColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.error,
        leadingContentColor = MaterialTheme.colorScheme.error,
        supportingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

/** 取当前分段行的形状，组外按单行处理。 */
@Composable
internal fun settingSegmentShapes(): ListItemShapes {
    val segment = LocalSettingSegment.current ?: SettingSegment(0, 1)
    return ListItemDefaults.segmentedShapes(segment.index, segment.count)
}
