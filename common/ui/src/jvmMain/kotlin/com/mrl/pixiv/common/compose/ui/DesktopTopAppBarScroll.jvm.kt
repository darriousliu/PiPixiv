package com.mrl.pixiv.common.compose.ui

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

actual fun Modifier.desktopTopAppBarScroll(
    scrollBehavior: TopAppBarScrollBehavior,
    scrollableState: ScrollableState,
): Modifier = pointerInput(scrollBehavior, scrollableState) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (scrollableState.canScrollBackward || scrollBehavior.state.heightOffset >= 0f) continue
            val delta = verticalDesktopScrollDelta(event)
            if (delta <= 0f) continue

            // CMP-10236：滚动中的列表会在 Initial 阶段消耗到顶后的事件。空闲时让内层控件优先处理。
            if (!scrollableState.isScrollInProgress) awaitPointerEvent(PointerEventPass.Main)
            if (event.changes.any { it.isConsumed }) continue
            val consumed = scrollBehavior.nestedScrollConnection.onPostScroll(
                consumed = Offset.Zero,
                available = Offset(0f, delta),
                source = NestedScrollSource.UserInput,
            )
            if (consumed.y > 0f) event.changes.forEach { it.consume() }
        }
    }
}
