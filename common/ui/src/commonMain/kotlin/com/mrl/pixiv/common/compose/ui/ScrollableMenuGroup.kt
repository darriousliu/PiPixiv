package com.mrl.pixiv.common.compose.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MenuGroupShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** 面板内动态长列表菜单的可滚动组最大高度。 */
val LongMenuGroupMaxHeight: Dp = 320.dp

/**
 * 组高最多 [maxHeight]，超出部分在圆角和阴影内滚动。
 * 菜单整体限高时，本组优先让出高度，为同一菜单中的其他组留出空间。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ColumnScope.ScrollableDropdownMenuGroup(
    shapes: MenuGroupShapes,
    modifier: Modifier = Modifier,
    containerColor: Color = MenuDefaults.groupStandardContainerColor,
    scrollState: ScrollState = rememberScrollState(),
    maxHeight: Dp = LongMenuGroupMaxHeight,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(Modifier.weight(1f, fill = false)) {
        DropdownMenuGroup(
            shapes = shapes,
            modifier = modifier.heightIn(max = maxHeight).verticalScroll(scrollState),
            containerColor = containerColor,
            content = content,
        )
    }
}

/** 菜单每次展开时，将这一项滚到组内可见区域的中部。 */
fun Modifier.revealInMenuGroup(scrollState: ScrollState): Modifier =
    this then RevealInMenuGroupElement(scrollState)

private data class RevealInMenuGroupElement(
    val scrollState: ScrollState,
) : ModifierNodeElement<RevealInMenuGroupNode>() {
    override fun create() = RevealInMenuGroupNode(scrollState)

    override fun update(node: RevealInMenuGroupNode) {
        node.scrollState = scrollState
    }
}

private class RevealInMenuGroupNode(
    var scrollState: ScrollState,
) : Modifier.Node(), LayoutAwareModifierNode {
    private var revealed = false

    override fun onPlaced(coordinates: LayoutCoordinates) {
        if (revealed) return
        revealed = true
        val center = coordinates.positionInParent().y + coordinates.size.height / 2f
        coroutineScope.launch {
            scrollState.scrollTo((center - scrollState.viewportSize / 2f).roundToInt().coerceAtLeast(0))
        }
    }
}

/**
 * 触发加载前调用返回的函数，记录当前内容底部。等 [itemCount] 增加且新内容测量完成后，
 * 将第一条新项滚到可见区域上部三分之一处。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun rememberRevealAppendedItems(scrollState: ScrollState, itemCount: Int): () -> Unit {
    var revealFrom by remember { mutableStateOf<Int?>(null) }
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()

    LaunchedEffect(itemCount) {
        val from = revealFrom ?: return@LaunchedEffect
        revealFrom = null
        snapshotFlow { scrollState.maxValue.toLong() + scrollState.viewportSize }
            .first { it > from && it < Int.MAX_VALUE }
        val target = (from - scrollState.viewportSize / 3).coerceIn(0, scrollState.maxValue)
        scrollState.animateScrollTo(target, spec)
    }

    return {
        val maxValue = scrollState.maxValue
        if (maxValue != Int.MAX_VALUE) {
            revealFrom = maxValue + scrollState.viewportSize
        }
    }
}
