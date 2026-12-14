package com.mrl.pixiv.common.compose.layout

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.IntSize

/**
 * 跟踪双栏或单栏场景中当前拥有焦点与键盘事件归属的窗格条目状态。
 */
@Stable
class PaneInputState {
    var activeEntryId: String? by mutableStateOf(null)
    var dividerFocused: Boolean by mutableStateOf(false)
}

val LocalPaneKeyEventsEnabled = compositionLocalOf { true }

/**
 * 双栏并排展示时两个条目均可处于 Resumed 状态，但键盘翻页/滚动仅归属于当前激活的窗格。
 */
@Composable
fun PaneInputScope(
    entryId: String,
    state: PaneInputState,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val keyEventsEnabled by remember(entryId, state) {
        derivedStateOf { state.activeEntryId == entryId && !state.dividerFocused }
    }
    CompositionLocalProvider(LocalPaneKeyEventsEnabled provides keyEventsEnabled) {
        Box(
            modifier = modifier.fillMaxSize().paneInput(entryId, state),
            propagateMinConstraints = true,
        ) {
            content()
        }
    }
}

/**
 * 轻量级自定义 [Modifier.Node] 指针与焦点归属跟踪修饰符：
 * 免除每个导航条目常驻 `pointerInput` 协程及每次指针事件的列表迭代器分配。
 */
fun Modifier.paneInput(
    entryId: String,
    state: PaneInputState,
): Modifier = this then PaneInputElement(entryId, state)

private data class PaneInputElement(
    val entryId: String,
    val state: PaneInputState,
) : ModifierNodeElement<PaneInputNode>() {
    override fun create(): PaneInputNode = PaneInputNode(entryId, state)

    override fun update(node: PaneInputNode) {
        node.entryId = entryId
        node.state = state
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "paneInput"
        properties["entryId"] = entryId
    }
}

private class PaneInputNode(
    var entryId: String,
    var state: PaneInputState,
) : Modifier.Node(), PointerInputModifierNode, FocusEventModifierNode {
    override val shouldAutoInvalidate: Boolean
        get() = false

    override fun onFocusEvent(focusState: FocusState) {
        if (focusState.hasFocus && state.activeEntryId != entryId) {
            state.activeEntryId = entryId
        }
    }

    override fun onPointerEvent(
        pointerEvent: PointerEvent,
        pass: PointerEventPass,
        bounds: IntSize,
    ) {
        if (pass != PointerEventPass.Initial) return
        val changes = pointerEvent.changes
        for (index in 0 until changes.size) {
            val change = changes[index]
            if (change.pressed && !change.previousPressed) {
                if (state.activeEntryId != entryId) {
                    state.activeEntryId = entryId
                }
                if (state.dividerFocused) {
                    state.dividerFocused = false
                }
                break
            }
        }
    }

    override fun onCancelPointerInput() = Unit
}
