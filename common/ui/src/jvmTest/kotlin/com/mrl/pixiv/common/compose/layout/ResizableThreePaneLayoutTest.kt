package com.mrl.pixiv.common.compose.layout

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalTestApi::class)
class ResizableThreePaneLayoutTest {
    @Test
    fun draggingLeftAndRightDividersAreIndependentAndCommitOnlyOnStop() = runDesktopComposeUiTest(
        width = 1440,
        height = 720,
        testTimeout = 30.seconds,
    ) {
        val state = ThreePaneSplitState()
        val commits = mutableListOf<Pair<Float, Float>>()
        setThreePaneContent(
            state = state,
            onCommit = { left, right -> commits += left to right },
        )

        onNodeWithTag("three-pane-left").assertWidthIsEqualTo(376.dp)
        onNodeWithTag("three-pane-center").assertWidthIsEqualTo(640.dp)
        onNodeWithTag("three-pane-right").assertWidthIsEqualTo(376.dp)

        // 拖动左分隔条仅改变左栏与中栏，右栏保持不变，且仅在松手时提交一次。
        onNodeWithTag("split-divider-left").performMouseInput {
            moveTo(center)
            press()
            moveBy(Offset(-40f, 0f))
            moveBy(Offset(-36f, 0f))
            release()
            exit()
        }
        onNodeWithTag("three-pane-left").assertWidthIsEqualTo(300.dp)
        onNodeWithTag("three-pane-center").assertWidthIsEqualTo(716.dp)
        onNodeWithTag("three-pane-right").assertWidthIsEqualTo(376.dp)
        runOnIdle {
            assertEquals(1, commits.size)
            assertEquals(DefaultThreePaneRightFraction, commits.last().second)
        }

        // 拖动右分隔条仅改变中栏与右栏，左栏保持不变。
        val committedLeft = state.leftFraction
        onNodeWithTag("split-divider-right").performMouseInput {
            moveTo(center)
            press()
            moveBy(Offset(-40f, 0f))
            release()
            exit()
        }
        onNodeWithTag("three-pane-left").assertWidthIsEqualTo(300.dp)
        onNodeWithTag("three-pane-center").assertWidthIsEqualTo(676.dp)
        onNodeWithTag("three-pane-right").assertWidthIsEqualTo(416.dp)
        runOnIdle {
            assertEquals(2, commits.size)
            assertEquals(committedLeft, commits.last().first)
        }
    }

    @Test
    fun clampedEdgeDragInNarrowWindowDoesNotOverwriteWidePreference() = runDesktopComposeUiTest(
        width = 1440,
        height = 720,
        testTimeout = 30.seconds,
    ) {
        val wideLeftFraction = 300f / 1392f
        val state = ThreePaneSplitState(
            initialLeftFraction = wideLeftFraction,
            initialRightFraction = DefaultThreePaneRightFraction,
        )
        var containerWidth by mutableStateOf(1080.dp)
        val commits = mutableListOf<Pair<Float, Float>>()
        setThreePaneContent(
            state = state,
            containerWidth = { containerWidth },
            onCommit = { left, right -> commits += left to right },
        )

        // 1080dp 下左栏偏好 222dp 被夹紧至最小 280dp。
        onNodeWithTag("three-pane-left").assertWidthIsEqualTo(280.dp)

        // 继续向左拖动或按左方向键时手柄未实际移动，不触发提交，也不覆写 300/1392 偏好。
        onNodeWithTag("split-divider-left").performMouseInput {
            moveTo(center)
            press()
            moveBy(Offset(-60f, 0f))
            release()
            exit()
        }
        onNodeWithTag("split-divider-left").performMouseInput { click() }
        onNodeWithTag("split-divider-left").performKeyInput { pressKey(Key.DirectionLeft) }
        runOnIdle {
            assertTrue(commits.isEmpty(), "未产生实际位移不应触发持久化提交")
            assertEquals(wideLeftFraction, state.leftFraction, 0.0001f)
        }

        // 仅拖动右分隔条时，左栏仍保留原始 300/1392 偏好。
        onNodeWithTag("split-divider-right").performMouseInput {
            moveTo(center)
            press()
            moveBy(Offset(-16f, 0f))
            release()
            exit()
        }
        runOnIdle {
            assertEquals(1, commits.size)
            assertEquals(wideLeftFraction, commits.single().first, 0.0001f)
            containerWidth = 1440.dp
        }

        // 回到 1440dp 宽窗后，左栏仍恢复原 300dp 而非被误写大的 378dp。
        onNodeWithTag("three-pane-left").assertWidthIsEqualTo(300.dp)
    }

    @Test
    fun resetRemainsAvailableWhenOppositePaneConsumesAllSlack() = runDesktopComposeUiTest(
        width = 1080,
        height = 720,
        testTimeout = 30.seconds,
    ) {
        val maxedLeftFraction = 348f / 1032f
        val minRightFraction = 264f / 1032f
        val state = ThreePaneSplitState(
            initialLeftFraction = maxedLeftFraction,
            initialRightFraction = minRightFraction,
            defaultLeftFraction = DefaultThreePaneLeftFraction,
            defaultRightFraction = DefaultThreePaneRightFraction,
        )
        val commits = mutableListOf<Pair<Float, Float>>()
        setThreePaneContent(
            state = state,
            onCommit = { left, right -> commits += left to right },
        )

        // 1080dp 下左 348 / 中 420 / 右 264，右分隔条可拖范围为 0。
        onNodeWithTag("three-pane-left").assertWidthIsEqualTo(348.dp)
        onNodeWithTag("three-pane-center").assertWidthIsEqualTo(420.dp)
        onNodeWithTag("three-pane-right").assertWidthIsEqualTo(264.dp)

        // 仍允许双击或按 Enter 复位右侧偏好至内建 0.27f，左侧偏好保持不变，中栏仍守住 420dp。
        onNodeWithTag("split-divider-right").performTouchInput { doubleClick() }
        onNodeWithTag("three-pane-center").assertWidthIsEqualTo(420.dp)
        runOnIdle {
            assertEquals(1, commits.size)
            assertEquals(maxedLeftFraction, state.leftFraction, 0.0001f)
            assertEquals(DefaultThreePaneRightFraction, state.rightFraction, 0.0001f)
            assertEquals(maxedLeftFraction, commits.single().first, 0.0001f)
            assertEquals(DefaultThreePaneRightFraction, commits.single().second, 0.0001f)
        }

        // 左侧按 Enter 复位回内建默认 0.27f（而非初始化时传入的 maxedLeftFraction）。
        onNodeWithTag("split-divider-left").performMouseInput { click() }
        onNodeWithTag("split-divider-left").performKeyInput { pressKey(Key.Enter) }
        onNodeWithTag("three-pane-left").assertWidthIsEqualTo(280.dp)
        onNodeWithTag("three-pane-center").assertWidthIsEqualTo(473.dp)
        onNodeWithTag("three-pane-right").assertWidthIsEqualTo(279.dp)
        runOnIdle {
            assertEquals(2, commits.size)
            assertEquals(DefaultThreePaneLeftFraction, state.leftFraction, 0.0001f)
        }
    }

    private fun DesktopComposeUiTest.setThreePaneContent(
        state: ThreePaneSplitState,
        containerWidth: (() -> Dp)? = null,
        onCommit: (Float, Float) -> Unit = { _, _ -> },
    ) {
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        ResizableThreePaneLayout(
                            state = state,
                            minLeftWidth = 280.dp,
                            minCenterWidth = 420.dp,
                            minRightWidth = 264.dp,
                            modifier = containerWidth?.let { Modifier.width(it()) } ?: Modifier,
                            onCommit = onCommit,
                            left = { Text("Info") },
                            center = { Text("Image") },
                            right = { Text("Related") },
                        )
                    }
                }
            }
        }
    }
}
