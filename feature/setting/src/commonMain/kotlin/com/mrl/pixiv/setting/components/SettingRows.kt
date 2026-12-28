package com.mrl.pixiv.setting.components

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.ui.ListTrailingDropdownMenu

@Composable
internal fun SettingSectionTitle(title: String) {
    Text(
        text = title,
        modifier = Modifier
            .padding(start = 16.dp, top = 20.dp, bottom = 8.dp)
            .semantics { heading() },
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
internal fun SettingRow(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
    colors: ListItemColors = settingSegmentColors(),
    selected: Boolean = false,
) {
    val headline: @Composable () -> Unit = { Text(title) }
    val leading: @Composable () -> Unit = { Icon(icon, contentDescription = null) }
    val shapes = settingSegmentShapes()
    if (onClick == null) {
        SegmentedListItem(
            modifier = modifier,
            leadingContent = leading,
            trailingContent = trailingContent,
            supportingContent = supportingContent,
            verticalAlignment = Alignment.CenterVertically,
            shapes = shapes,
            colors = colors,
            content = headline,
        )
    } else if (selected) {
        // 仅在选中态切换为 selectable 重载，避免给开关行或普通操作行叠加多余的选中语义。
        SegmentedListItem(
            selected = true,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            leadingContent = leading,
            trailingContent = trailingContent,
            supportingContent = supportingContent,
            verticalAlignment = Alignment.CenterVertically,
            shapes = shapes,
            colors = colors,
            content = headline,
        )
    } else {
        SegmentedListItem(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            leadingContent = leading,
            trailingContent = trailingContent,
            supportingContent = supportingContent,
            verticalAlignment = Alignment.CenterVertically,
            shapes = shapes,
            colors = colors,
            content = headline,
        )
    }
}

@Composable
internal fun SettingSwitchRow(
    title: String,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    supportingContent: (@Composable () -> Unit)? = null,
    enabled: Boolean = true,
) {
    SettingRow(
        title = title,
        icon = icon,
        modifier = modifier.semantics {
            role = Role.Switch
            toggleableState = ToggleableState(checked)
        },
        onClick = { onCheckedChange(!checked) },
        supportingContent = supportingContent ?: supportingText?.let { text -> { Text(text) } },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
            )
        },
        enabled = enabled,
    )
}

@Composable
internal fun <T> SettingChoiceRow(
    title: String,
    icon: ImageVector,
    selected: T,
    options: List<T>,
    onSelectionChange: (T) -> Unit,
    optionLabel: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
) {
    SettingMenuChoiceRow(
        title = title,
        icon = icon,
        selected = selected,
        options = options,
        onSelectionChange = onSelectionChange,
        optionLabel = optionLabel,
        modifier = modifier,
        supportingText = supportingText,
    )
}

/** 分段行里的下拉选择：整行可点，右侧显示当前值，选项放进单组 Expressive 菜单。 */
@Composable
private fun <T> SettingMenuChoiceRow(
    title: String,
    icon: ImageVector,
    selected: T,
    options: List<T>,
    onSelectionChange: (T) -> Unit,
    optionLabel: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    SettingRow(
        title = title,
        icon = icon,
        modifier = modifier,
        onClick = { expanded = true },
        supportingContent = supportingText?.let { text -> { Text(text = text) } },
        trailingContent = {
            ListTrailingDropdownMenu(
                optionLabel(selected),
                expanded,
                onDismissRequest = { expanded = false },
            ) {
                DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                    options.forEachIndexed { index, option ->
                        SelectableDropdownMenuItem(
                            selected = option == selected,
                            onClick = {
                                onSelectionChange(option)
                                expanded = false
                            },
                            text = { Text(optionLabel(option)) },
                            shapes = MenuDefaults.itemShape(index, options.size),
                            trailingContent = menuCheckMark(option == selected),
                        )
                    }
                }
            }
        },
    )
}

/**
 * 纯文字单选、多选菜单项的选中标记：对勾放在行尾，未选中时不占位。
 *
 * 不放进 leadingIcon，避免选中项与未选中项的文字左缘错开。
 */
internal fun menuCheckMark(selected: Boolean): (@Composable () -> Unit)? =
    if (selected) {
        { Icon(Icons.Rounded.Check, contentDescription = null) }
    } else {
        null
    }
