package com.mrl.pixiv.common.compose.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.TopAppBarState
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
class TopAppBarNestedScrollTest {
    @OptIn(InternalComposeUiApi::class)
    @Test
    fun trackpadPanExpandsTopBarByItsPixelDeltaAtTheTop() = runDesktopComposeUiTest {
        val bar = TopAppBarState(
            initialHeightOffsetLimit = -60f,
            initialHeightOffset = -30f,
            initialContentOffset = 0f,
        )
        setContent {
            val list = rememberScrollState()
            val behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(state = bar)
            Spacer(
                Modifier
                    .fillMaxSize()
                    .nestedScroll(behavior.nestedScrollConnection)
                    .desktopTopAppBarScroll(behavior, list)
                    .verticalScroll(list)
                    .height(1000.dp),
            )
        }
        runOnIdle {
            val position = Offset(100f, 100f)
            scene.sendPointerEvent(PointerEventType.PanStart, position)
            scene.sendPointerEvent(
                PointerEventType.PanMove,
                position,
                panGestureOffset = Offset(0f, -7.5f),
            )
            scene.sendPointerEvent(PointerEventType.PanEnd, position)
            assertEquals(-22.5f, bar.heightOffset)
        }
    }

    @Test
    fun wheelExpandsTopBarOnlyAfterTheListReachesItsStart() =
        runDesktopComposeUiTest(width = 400, height = 600, testTimeout = 30.seconds) {
            val startIndex = 5
            lateinit var list: LazyListState
            lateinit var behavior: TopAppBarScrollBehavior
            setContent {
                list = rememberLazyListState(initialFirstVisibleItemIndex = startIndex)
                behavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
                Scaffold(
                    modifier = Modifier.nestedScroll(behavior.nestedScrollConnection),
                    topBar = {
                        LargeFlexibleTopAppBar(title = { Text("顶栏") }, scrollBehavior = behavior)
                    },
                ) { padding ->
                    LazyColumn(
                        state = list,
                        modifier = Modifier
                            .padding(padding)
                            .fillMaxSize()
                            .desktopTopAppBarScroll(behavior, list)
                            .testTag("list"),
                    ) {
                        items(50) { Spacer(Modifier.height(60.dp)) }
                    }
                }
            }
            suspend fun scrollTowardTop() {
                onNodeWithTag("list").performMouseInput {
                    moveTo(center)
                    scroll(-1f)
                }
                mainClock.advanceTimeBy(500)
                awaitIdle()
            }

            runOnIdle { behavior.state.heightOffset = behavior.state.heightOffsetLimit }
            scrollTowardTop()
            val nativeStep = runOnIdle {
                assertEquals(behavior.state.heightOffsetLimit, behavior.state.heightOffset)
                val itemSize = list.layoutInfo.visibleItemsInfo.first().size
                (startIndex - list.firstVisibleItemIndex) * itemSize - list.firstVisibleItemScrollOffset
            }
            assertTrue(nativeStep > 1)
            runOnIdle { list.requestScrollToItem(0, 2) }
            awaitIdle()

            // 连续发送两次约 3 px 的滚动，第二次到达时 Foundation 仍在处理同一轮滚动。
            mainClock.autoAdvance = false
            val shortTick = -3f / nativeStep
            onNodeWithTag("list").performMouseInput { scroll(shortTick) }
            mainClock.advanceTimeByFrame()
            val heightAtEdge = runOnIdle {
                assertFalse(list.canScrollBackward)
                assertTrue(list.isScrollInProgress)
                val height = behavior.state.heightOffset
                // 列表使用了 2 px，顶栏只能使用剩余的位移，允许 1 px 的平台舍入差异。
                assertTrue(height - behavior.state.heightOffsetLimit in 0f..2f)
                height
            }
            onNodeWithTag("list").performMouseInput { scroll(shortTick) }
            runOnIdle { assertTrue(behavior.state.heightOffset > heightAtEdge) }

            mainClock.autoAdvance = true
            repeat(12) { scrollTowardTop() }
            runOnIdle { assertEquals(0f, behavior.state.heightOffset) }
        }
}
