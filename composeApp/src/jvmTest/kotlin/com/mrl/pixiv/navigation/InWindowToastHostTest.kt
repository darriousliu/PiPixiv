package com.mrl.pixiv.navigation

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.dokar.sonner.Toast
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(
    ExperimentalCoroutinesApi::class,
    ExperimentalTestApi::class,
    ExperimentalSharedTransitionApi::class,
)
class InWindowToastHostTest {
    @Test
    fun controllerAutoDismissesTrimsOverflowAndProtectsReshownToast() = runTest {
        val controller = InWindowToastController(
            coroutineScope = this,
            maxVisibleToasts = 2,
        )

        controller.show(Toast(id = "t1", message = "first", duration = 1_000.milliseconds))
        controller.show(Toast(id = "t2", message = "second", duration = 1_000.milliseconds))
        controller.show(Toast(id = "t3", message = "third", duration = 1_000.milliseconds))

        // 超出最大展示数时，最早的一条进入退出态，其余两条保持展示。
        assertTrue(controller.toasts.first { it.toast.id == "t1" }.dismissing)
        assertFalse(controller.toasts.first { it.toast.id == "t2" }.dismissing)
        assertFalse(controller.toasts.first { it.toast.id == "t3" }.dismissing)

        controller.markDismissed("t1")
        assertEquals(listOf("t2", "t3"), controller.toasts.map { it.toast.id })

        // 正在退出的同 id Toast 被重新展示后，旧退出回调不应误删它。
        controller.dismiss("t2")
        assertTrue(controller.toasts.first { it.toast.id == "t2" }.dismissing)
        controller.show(Toast(id = "t2", message = "second-updated", duration = 1_000.milliseconds))
        assertFalse(controller.toasts.first { it.toast.id == "t2" }.dismissing)
        controller.markDismissed("t2")
        assertEquals(listOf("t2", "t3"), controller.toasts.map { it.toast.id })
        assertEquals("second-updated", controller.toasts.first { it.toast.id == "t2" }.toast.message)

        // 到期后自动进入退出态，并由退出完成回调清理。
        advanceTimeBy(1_000.milliseconds)
        runCurrent()
        assertTrue(controller.toasts.all { it.dismissing })
        controller.markDismissed("t2")
        controller.markDismissed("t3")
        assertTrue(controller.toasts.isEmpty())
    }

    @Test
    fun toastDismissalOutsideSharedTransitionLayoutPassesTouchThroughAndKeepsScrollStable() {
        runDesktopComposeUiTest(width = 400, height = 700, testTimeout = 30.seconds) {
            val listState = LazyListState()
            var clickedCount by mutableIntStateOf(0)
            lateinit var controller: InWindowToastController

            setContent {
                controller = rememberInWindowToastController()
                Box(modifier = Modifier.fillMaxSize()) {
                    SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("underlay_list"),
                        ) {
                            items(30) { index ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(90.dp)
                                        .testTag("item_$index")
                                        .clickable { clickedCount++ },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("Item $index")
                                }
                            }
                        }
                    }
                    InWindowToastHost(
                        controller = controller,
                        modifier = Modifier.align(Alignment.TopCenter),
                    )
                }
            }

            waitForIdle()
            mainClock.autoAdvance = false
            runOnIdle {
                controller.show(
                    Toast(
                        id = "download_queued",
                        message = "已添加到下载队列",
                        duration = 200.milliseconds,
                    )
                )
            }
            mainClock.advanceTimeBy(100L)

            // 验证浮层正常展示，且卡片外下层列表点击可直接透传。
            onNodeWithText("已添加到下载队列").assertIsDisplayed()
            onNodeWithTag("item_4").performClick()
            mainClock.advanceTimeByFrame()
            assertEquals(1, clickedCount)

            // 在 Toast 到期退出的同一阶段持续滚动下层 LazyColumn，验证无布局异常并正常卸载。
            repeat(6) {
                runOnIdle {
                    runBlocking {
                        listState.scrollBy(120f)
                    }
                }
                mainClock.advanceTimeBy(100L)
            }
            mainClock.autoAdvance = true
            waitForIdle()

            onNodeWithTag("InWindowToastHost").assertDoesNotExist()
            assertTrue(controller.toasts.isEmpty())
            assertTrue(listState.firstVisibleItemIndex > 0)
        }
    }
}
