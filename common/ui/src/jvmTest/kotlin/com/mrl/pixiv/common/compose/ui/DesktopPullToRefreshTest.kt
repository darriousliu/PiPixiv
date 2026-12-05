package com.mrl.pixiv.common.compose.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DesktopPullToRefreshTest {
    @Test
    fun wheelRefreshesOncePerCompletedPullAtTheStartOfTheList() =
        runDesktopComposeUiTest(width = 400, height = 600) {
            val list = LazyListState(firstVisibleItemIndex = 30)
            val pull = PullToRefreshState()
            var requests = 0
            setContent { RefreshList(list, pull, isRefreshing = false) { requests++ } }
            mainClock.autoAdvance = false

            fun wheel(ticks: Float) {
                onNodeWithTag("list").performMouseInput {
                    moveTo(center)
                    scroll(ticks)
                }
                mainClock.advanceTimeByFrame()
            }

            wheel(-28f)
            mainClock.advanceTimeBy(1500)
            runOnIdle {
                assertTrue(list.firstVisibleItemIndex in 1..<30)
                assertEquals(0, requests)
                list.requestScrollToItem(0)
            }
            mainClock.advanceTimeByFrame()
            wheel(-2f)
            val pulled = runOnIdle { pull.distanceFraction }
            assertTrue(pulled > 0f && pulled < 1f)
            wheel(1f)
            mainClock.advanceTimeBy(100)
            runOnIdle { assertTrue(pull.distanceFraction < pulled) }
            mainClock.advanceTimeBy(1500)
            runOnIdle {
                assertEquals(0f, pull.distanceFraction)
                assertEquals(0, requests)
            }
            repeat(8) { wheel(-4f) }
            runOnIdle {
                assertTrue(pull.distanceFraction >= 1f)
                assertEquals(0, requests)
            }
            mainClock.advanceTimeBy(1500)
            runOnIdle {
                assertEquals(1, requests)
                list.requestScrollToItem(0, 2)
            }
            // 这次只有一个滚轮事件，由列表先滚完 2 px，再把剩余位移交给刷新容器。
            mainClock.advanceTimeByFrame()
            wheel(-28f)
            mainClock.advanceTimeBy(120)
            runOnIdle {
                assertTrue(pull.distanceFraction >= 1f)
                assertEquals(1, requests)
            }
            mainClock.advanceTimeBy(1500)
            runOnIdle { assertEquals(2, requests) }
        }

    @OptIn(InternalComposeUiApi::class)
    @Test
    fun trackpadRefreshesOnPanEndAndIgnoresPullsDuringRefresh() = runDesktopComposeUiTest {
        val list = LazyListState()
        val pull = PullToRefreshState()
        var refreshing by mutableStateOf(false)
        var requests = 0
        setContent {
            RefreshList(list, pull, isRefreshing = refreshing) {
                requests++
                refreshing = true
            }
        }
        mainClock.autoAdvance = false
        fun pan(type: PointerEventType, deltaY: Float = 0f) = runOnIdle {
            scene.sendPointerEvent(type, Offset(100f, 100f), panGestureOffset = Offset(0f, deltaY))
        }

        pan(PointerEventType.PanStart)
        pan(PointerEventType.PanMove, -320f)
        mainClock.advanceTimeBy(1500)
        runOnIdle {
            assertTrue(pull.distanceFraction >= 1f)
            assertEquals(0, requests)
        }
        pan(PointerEventType.PanEnd)
        mainClock.advanceTimeBy(1500)
        runOnIdle { assertEquals(1, requests) }
        pan(PointerEventType.PanStart)
        pan(PointerEventType.PanMove, -320f)
        pan(PointerEventType.PanEnd)
        mainClock.advanceTimeBy(1500)
        runOnIdle { assertEquals(1, requests) }
    }

    @OptIn(InternalComposeUiApi::class)
    @Test
    fun externalRefreshDuringPullHidesTheIndicatorWithoutRequestingAgain() = runDesktopComposeUiTest {
        val list = LazyListState()
        val pull = PullToRefreshState()
        var refreshing by mutableStateOf(false)
        var requests = 0
        setContent {
            RefreshList(list, pull, isRefreshing = refreshing, showRefreshIndicator = false) { requests++ }
        }
        mainClock.autoAdvance = false
        for (releaseWithPanEnd in listOf(false, true)) {
            onNodeWithTag("list").performMouseInput {
                moveTo(center)
                scroll(-32f)
            }
            mainClock.advanceTimeByFrame()
            runOnIdle {
                assertTrue(pull.distanceFraction >= 1f)
                refreshing = true
            }
            mainClock.advanceTimeByFrame()
            // 既可由滚轮停止释放，也可由切换到触控板后列表收到的 PanEnd 释放。
            if (releaseWithPanEnd) {
                runOnIdle {
                    val position = Offset(100f, 100f)
                    scene.sendPointerEvent(PointerEventType.PanStart, position)
                    scene.sendPointerEvent(PointerEventType.PanEnd, position)
                }
            }
            mainClock.advanceTimeBy(1500)
            runOnIdle {
                assertEquals(0, requests)
                assertEquals(0f, pull.distanceFraction)
                refreshing = false
            }
            mainClock.advanceTimeByFrame()
        }
    }

    @Composable
    private fun RefreshList(
        list: LazyListState,
        pull: PullToRefreshState,
        isRefreshing: Boolean,
        showRefreshIndicator: Boolean = true,
        onRefresh: () -> Unit,
    ) {
        ContentPullToRefreshBox(
            isRefreshing = isRefreshing,
            hasContent = true,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
            state = pull,
            showRefreshIndicator = showRefreshIndicator,
            scrollableState = list,
        ) {
            LazyColumn(Modifier.fillMaxSize().testTag("list"), state = list) {
                items(60) { Spacer(Modifier.height(60.dp)) }
            }
        }
    }
}
