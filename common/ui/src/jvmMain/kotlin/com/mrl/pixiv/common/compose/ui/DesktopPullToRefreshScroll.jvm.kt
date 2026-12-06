package com.mrl.pixiv.common.compose.ui

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollDispatcher
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

private const val WheelReleaseDelayMillis = 200L
private val refreshScrollConnection = object : NestedScrollConnection {}

@Composable
internal actual fun Modifier.desktopPullToRefreshScroll(
    scrollableState: ScrollableState?,
    refreshState: PullToRefreshState,
    isRefreshing: Boolean,
): Modifier {
    if (scrollableState == null) return this
    val dispatcher = remember { NestedScrollDispatcher() }
    val currentList by rememberUpdatedState(scrollableState)
    val refreshing by rememberUpdatedState(isRefreshing)
    return nestedScroll(refreshScrollConnection, dispatcher).pointerInput(dispatcher, refreshState) {
        coroutineScope {
            var wheelRelease: Job? = null
            suspend fun releasePull() {
                if (!refreshState.isAnimating && refreshState.distanceFraction > 0f) {
                    dispatcher.dispatchPreFling(Velocity.Zero)
                }
            }
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    when (event.type) {
                        PointerEventType.PanStart -> {
                            wheelRelease?.cancel()
                            continue
                        }
                        PointerEventType.PanEnd -> {
                            // 滚动子项通常会处理 PanEnd 并分发 fling。仅在空白内容等无人处理时补发。
                            awaitPointerEvent(PointerEventPass.Main)
                            if (event.changes.none { it.isConsumed }) this@coroutineScope.launch { releasePull() }
                            continue
                        }
                    }
                    val delta = verticalDesktopScrollDelta(event)
                    if (refreshing || delta == 0f) continue
                    if (event.type == PointerEventType.Scroll) {
                        // 滚轮没有松手事件。连续刻度共用一次释放，跨过列表边界的原生滚动也要收尾。
                        wheelRelease?.cancel()
                        wheelRelease = this@coroutineScope.launch {
                            delay(WheelReleaseDelayMillis.milliseconds)
                            wheelRelease = null
                            releasePull()
                        }
                    }
                    if (delta > 0f && currentList.canScrollBackward) continue
                    if (delta < 0f && (currentList.canScrollForward || refreshState.distanceFraction == 0f)) continue

                    // CMP-10236：已到边界的滚动子项会过滤新位移。空闲时仍让内层控件优先处理。
                    if (!currentList.isScrollInProgress) awaitPointerEvent(PointerEventPass.Main)
                    if (event.changes.any { it.isConsumed }) continue
                    val offset = Offset(0f, delta)
                    val source = NestedScrollSource.UserInput
                    val pre = dispatcher.dispatchPreScroll(offset, source)
                    val post = dispatcher.dispatchPostScroll(Offset.Zero, offset - pre, source)
                    if (pre.y != 0f || post.y != 0f) event.changes.forEach { it.consume() }
                }
            }
        }
    }
}
