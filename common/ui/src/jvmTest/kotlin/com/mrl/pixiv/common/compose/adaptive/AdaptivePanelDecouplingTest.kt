package com.mrl.pixiv.common.compose.adaptive

import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.metadata
import com.mrl.pixiv.common.adaptive.AdaptiveBackStackEngine
import com.mrl.pixiv.common.adaptive.AdaptiveNavEntryRecord
import com.mrl.pixiv.common.adaptive.PaneSpec
import com.mrl.pixiv.common.compose.layout.PaneInputScope
import com.mrl.pixiv.common.compose.layout.PaneRole
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * 验证通用自适应面板引擎在完全脱离业务路由（`Destination` / `NavigationRecord`）前提下的主从拓扑、
 * 首帧确定性窗格宽度，以及双栏详情页连续深入后点击返回的首帧视觉响应。
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class AdaptivePanelDecouplingTest {
    private enum class SampleRoute(val spec: PaneSpec, val argb: Int) {
        Root(PaneSpec.Source, 0xFF286BC5.toInt()),
        FirstDetail(PaneSpec.Detail, 0xFF40AA71.toInt()),
        SecondDetail(PaneSpec.Detail, 0xFFCC3452.toInt()),
    }

    private data class SampleVisit(
        override val entryId: String,
        override val destination: SampleRoute,
        override val ownerEntryId: String? = null,
    ) : AdaptiveNavEntryRecord<SampleRoute>

    @Test
    fun splitDetailPopRespondsImmediatelyOnFirstFramesWithDeterministicPaneWidths() {
        // common:core 引入原生 Tao Main 调度器，桌面无窗口 Compose 测试需绑定至 Swing EDT 处理生命周期。
        Dispatchers.setMain(Dispatchers.Swing)
        try {
            runDesktopComposeUiTest(width = 1280, height = 800, testTimeout = 30.seconds) {
            mainClock.autoAdvance = false
            val engine = AdaptiveBackStackEngine<SampleRoute, SampleVisit>(
                specOf = SampleRoute::spec,
                createRecord = ::SampleVisit,
            )
            val stackState = mutableStateOf(listOf(engine.newRootRecord(SampleRoute.Root)))
            val recordedWidths = mutableMapOf<String, MutableSet<Dp>>()
            val recordedRoles = mutableMapOf<String, PaneRole>()

            setContent {
                MaterialTheme {
                    SharedTransitionLayout(Modifier.fillMaxSize()) {
                        AdaptivePanelHost(
                            backStack = stackState.value,
                            onBack = {
                                stackState.value = engine.pop(stackState.value, scopedEntryId = null)
                            },
                            sharedTransitionScope = this,
                            entryMetadataOf = { visit ->
                                AdaptiveEntryMetadata(
                                    entryId = visit.entryId,
                                    ownerEntryId = visit.ownerEntryId,
                                    paneSpec = visit.destination.spec,
                                )
                            },
                            enableQuickBack = false,
                        ) { visit, inputState ->
                            val entryMeta = AdaptiveEntryMetadata(
                                entryId = visit.entryId,
                                ownerEntryId = visit.ownerEntryId,
                                paneSpec = visit.destination.spec,
                            )
                            NavEntry(
                                key = visit,
                                contentKey = visit.entryId,
                                metadata = metadata { put(AdaptiveEntryMetadataKey, entryMeta) },
                            ) {
                                val pane = currentPaneLayoutInfo()
                                recordedWidths.getOrPut(visit.entryId) { linkedSetOf() }.add(pane.size.width)
                                recordedRoles[visit.entryId] = pane.role
                                PaneInputScope(visit.entryId, inputState) {
                                    Box(Modifier.fillMaxSize().background(Color(visit.destination.argb)))
                                }
                            }
                        }
                    }
                }
            }

            mainClock.advanceTimeBy(500)
            waitForIdle()
            val rootId = stackState.value.single().entryId

            // 连续推入两级右侧详情：Root -> FirstDetail -> SecondDetail
            runOnIdle {
                stackState.value = engine.push(stackState.value, rootId) { SampleRoute.FirstDetail }
            }
            mainClock.advanceTimeBy(500)
            waitForIdle()
            val firstDetailId = stackState.value.last().entryId

            runOnIdle {
                stackState.value = engine.push(stackState.value, firstDetailId) { SampleRoute.SecondDetail }
            }
            mainClock.advanceTimeBy(500)
            waitForIdle()
            val secondDetailId = stackState.value.last().entryId

            // 首帧即算出确定性分栏宽度，两个右侧详情条目不应先按全屏 1280dp 组合再翻转宽度
            assertEquals(1, recordedWidths[firstDetailId]?.size)
            assertEquals(1, recordedWidths[secondDetailId]?.size)
            assertEquals(PaneRole.Source, recordedRoles[rootId])
            assertEquals(PaneRole.Detail, recordedRoles[secondDetailId])
            assertEquals(SampleRoute.SecondDetail.argb, captureToImage().toAwtImage().getRGB(960, 400))

            // 点击返回：从 SecondDetail 回退至 FirstDetail。
            // TestMonotonicFrameClock 下第 1 帧（16ms）触发重组、第 2 帧（32ms）挂载 Transition 起点（t=0）、
            // 第 3 帧（48ms）产生首个非零动画位移与透明度变化（与单栏原生 NavDisplay 一致，远低于旧版 ~448ms 冻结）。
            runOnIdle {
                stackState.value = engine.pop(stackState.value, secondDetailId)
            }
            var changedAtMs = -1L
            for (step in 1..20) {
                mainClock.advanceTimeBy(16)
                waitForIdle()
                val pixel = captureToImage().toAwtImage().getRGB(960, 400)
                if (changedAtMs < 0 && pixel != SampleRoute.SecondDetail.argb) {
                    changedAtMs = step * 16L
                }
            }
            assertTrue(changedAtMs in 1..48, "Expected immediate visual response within 48ms on pop, actual=${changedAtMs}ms")
            mainClock.advanceTimeBy(300)
            waitForIdle()
            assertNotEquals(SampleRoute.SecondDetail.argb, captureToImage().toAwtImage().getRGB(960, 400))
            assertEquals(SampleRoute.FirstDetail.argb, captureToImage().toAwtImage().getRGB(960, 400))
            }
        } finally {
            Dispatchers.resetMain()
        }
    }
}
