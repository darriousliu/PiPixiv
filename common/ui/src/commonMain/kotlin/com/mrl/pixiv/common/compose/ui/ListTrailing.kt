package com.mrl.pixiv.common.compose.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.DropdownMenuPopupPositionProvider
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorPosition
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.theme.tabularNumbers

/**
 * 行尾文字分为可编辑值、下拉值和只读元信息。
 * 开关、图标按钮、外链图标、徽标和勾选标记使用各自的组件。
 *
 * 可编辑值如「180 秒」或「2」，单行显示，最宽 160dp。
 */
@Composable
fun ListTrailingValue(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.padding(start = 8.dp).widthIn(max = 160.dp),
        style = MaterialTheme.typography.labelLarge.tabularNumbers,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** 下拉当前值与展开指示。未传入文字时仅显示三角。 */
@Composable
fun ListTrailingDropdown(
    text: String?,
    expanded: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
    )
    val contentColor = if (enabled) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outline
    }
    Row(
        modifier = modifier.padding(start = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (text != null) {
            Text(
                text = text,
                modifier = Modifier.weight(1f, fill = false).widthIn(max = 160.dp),
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.Rounded.ArrowDropDown,
            contentDescription = null,
            modifier = Modifier.size(20.dp).rotate(rotation),
            tint = contentColor,
        )
    }
}

/**
 * 行尾下拉值连同它的菜单，菜单与行尾触发点右对齐。
 * 菜单里有 [ScrollableDropdownMenuGroup] 时传入 `fitBelow = true`。下方空间够放一段列表时，
 * 菜单限高并往下弹，可滚动组让出高度。否则，菜单限高在空间较大的一侧。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ListTrailingDropdownMenu(
    text: String?,
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    fitBelow: Boolean = false,
    menuContent: @Composable ColumnScope.() -> Unit,
) {
    val base = MenuDefaults.rememberDropdownMenuPopupPositionProvider(MenuAnchorPosition.Below)
    val density = LocalDensity.current
    var room by remember { mutableStateOf<MenuRoom?>(null) }
    val positionProvider = if (fitBelow) {
        remember(base, density) {
            RoomReportingPositionProvider(base, with(density) { MenuVerticalMargin.roundToPx() }) {
                room = it
            }
        }
    } else {
        base
    }
    val menuModifier = if (fitBelow) {
        room?.let {
            with(density) {
                val limit = fitBelowMenuLimit(it.above, it.below, MinRoomBelow.roundToPx())
                Modifier.heightIn(max = limit.coerceAtLeast(0).toDp())
            }
        } ?: Modifier
    } else {
        Modifier
    }

    Box(modifier) {
        ListTrailingDropdown(text, expanded)
        // 零宽锚点贴在触发点右缘，菜单从锚点起排超出窗口时回退为右对齐。
        // 下弹接触发点下缘，上翻接触发点上缘，为当前值留出空间。
        Box(Modifier.matchParentSize().wrapContentWidth(Alignment.End).width(0.dp)) {
            DropdownMenuPopup(
                expanded = expanded,
                onDismissRequest = onDismissRequest,
                modifier = menuModifier,
                popupPositionProvider = positionProvider,
                content = menuContent,
            )
        }
    }
}

// 与 Material 3 菜单定位的上下留白一致。
private val MenuVerticalMargin = 48.dp

// 下方至少能放下约四项时才优先往下弹。
private val MinRoomBelow = 200.dp

private data class MenuRoom(val above: Int, val below: Int)

private class RoomReportingPositionProvider(
    private val base: DropdownMenuPopupPositionProvider,
    private val verticalMargin: Int,
    private val onRoom: (MenuRoom) -> Unit,
) : DropdownMenuPopupPositionProvider {
    override val transformOrigin: TransformOrigin get() = base.transformOrigin

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        onRoom(
            MenuRoom(
                above = anchorBounds.top - verticalMargin,
                below = windowSize.height - verticalMargin - anchorBounds.bottom,
            )
        )
        return base.calculatePosition(anchorBounds, windowSize, layoutDirection, popupContentSize)
    }
}

/** 下方空间足够时限高在下方，否则限高在空间较大的一侧，预留 1 像素用于取整。 */
internal fun fitBelowMenuLimit(above: Int, below: Int, minBelow: Int): Int =
    (if (below >= minBelow) below else maxOf(above, below)) - 1

/** 单行显示只读计数或文件大小等元信息。 */
@Composable
fun ListTrailingMeta(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.padding(start = 8.dp),
        style = MaterialTheme.typography.bodyMedium.tabularNumbers,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
    )
}
