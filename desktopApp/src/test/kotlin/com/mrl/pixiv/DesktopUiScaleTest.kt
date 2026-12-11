@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.mrl.pixiv

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.data.setting.DESKTOP_UI_SCALE_DEFAULT
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class DesktopUiScaleTest {
    @Test
    fun scalesDensityAndWindowDpSizeWhilePreservingSubtreeStateAcrossToggle() = runTest {
        ScaleComposition(this, baseDensity = Density(2f, 1.25f), containerSize = IntSize(3000, 1800)).use { host ->
            assertEquals(Density(2f, 1.25f), host.observedDensity)
            assertEquals(IntSize(3000, 1800), host.observedContainerSize)
            assertEquals(DpSize(1500.dp, 900.dp), host.observedContainerDpSize)
            val initialToken = host.rememberedToken

            host.update(scale = 1.5f)
            assertEquals(Density(3f, 1.25f), host.observedDensity)
            assertEquals(IntSize(3000, 1800), host.observedContainerSize)
            assertEquals(DpSize(1000.dp, 600.dp), host.observedContainerDpSize)
            assertSame(initialToken, host.rememberedToken, "切换为非 100% 缩放时不应重建应用子树")

            // 窗口物理尺寸变化时，代理 WindowInfo 的 containerDpSize 应同步更新。
            host.update(containerSize = IntSize(2400, 1500))
            assertEquals(DpSize(800.dp, 500.dp), host.observedContainerDpSize)

            host.update(scale = 1.0f)
            assertEquals(Density(2f, 1.25f), host.observedDensity)
            assertEquals(DpSize(1200.dp, 750.dp), host.observedContainerDpSize)
            assertSame(initialToken, host.rememberedToken, "切回 100% 缩放时不应重建应用子树")
        }
    }

    @Test
    fun resolvesZoomAndResetShortcutsWithModifierGuards() {
        assertEquals(
            1.10f,
            resolveDesktopUiScaleShortcut(
                key = Key.Equals,
                type = KeyEventType.KeyDown,
                isPrimaryModifierPressed = true,
                isOtherModifierPressed = false,
                isShiftPressed = false,
                currentScale = 1.0f,
            ),
        )
        assertEquals(
            1.25f,
            resolveDesktopUiScaleShortcut(
                key = Key.Plus,
                type = KeyEventType.KeyDown,
                isPrimaryModifierPressed = true,
                isOtherModifierPressed = false,
                isShiftPressed = true,
                currentScale = 1.10f,
            ),
        )
        assertEquals(
            0.90f,
            resolveDesktopUiScaleShortcut(
                key = Key.Minus,
                type = KeyEventType.KeyDown,
                isPrimaryModifierPressed = true,
                isOtherModifierPressed = false,
                isShiftPressed = false,
                currentScale = 1.0f,
            ),
        )
        assertEquals(
            DESKTOP_UI_SCALE_DEFAULT,
            resolveDesktopUiScaleShortcut(
                key = Key.NumPad0,
                type = KeyEventType.KeyDown,
                isPrimaryModifierPressed = true,
                isOtherModifierPressed = false,
                isShiftPressed = false,
                currentScale = 1.5f,
            ),
        )
        // 缺少主修饰键、附加其他修饰键、按键抬起或 Shift+减号/0 均不应触发缩放。
        assertNull(
            resolveDesktopUiScaleShortcut(
                key = Key.Equals,
                type = KeyEventType.KeyDown,
                isPrimaryModifierPressed = false,
                isOtherModifierPressed = false,
                isShiftPressed = false,
                currentScale = 1.0f,
            ),
        )
        assertNull(
            resolveDesktopUiScaleShortcut(
                key = Key.Equals,
                type = KeyEventType.KeyDown,
                isPrimaryModifierPressed = true,
                isOtherModifierPressed = true,
                isShiftPressed = false,
                currentScale = 1.0f,
            ),
        )
        assertNull(
            resolveDesktopUiScaleShortcut(
                key = Key.Minus,
                type = KeyEventType.KeyDown,
                isPrimaryModifierPressed = true,
                isOtherModifierPressed = false,
                isShiftPressed = true,
                currentScale = 1.0f,
            ),
        )
        assertNull(
            resolveDesktopUiScaleShortcut(
                key = Key.Zero,
                type = KeyEventType.KeyUp,
                isPrimaryModifierPressed = true,
                isOtherModifierPressed = false,
                isShiftPressed = false,
                currentScale = 1.5f,
            ),
        )
    }

    private class FakeWindowInfo(
        initialContainerSize: IntSize,
        private val osDensity: Float,
    ) : WindowInfo {
        override var isWindowFocused: Boolean by mutableStateOf(true)
        override var containerSize: IntSize by mutableStateOf(initialContainerSize)
        override val containerDpSize: DpSize
            get() = DpSize(
                width = (containerSize.width / osDensity).dp,
                height = (containerSize.height / osDensity).dp,
            )
    }

    private class ScaleComposition(
        private val scope: TestScope,
        baseDensity: Density,
        containerSize: IntSize,
        initialScale: Float = 1.0f,
    ) : AutoCloseable {
        private val scaleState = mutableStateOf(initialScale)
        private val windowInfo = FakeWindowInfo(containerSize, baseDensity.density)
        private val frameClock = BroadcastFrameClock()
        private val recomposer = Recomposer(scope.coroutineContext + frameClock)
        private val composition = Composition(NoOpApplier(), recomposer)
        private val recompositionJob = scope.backgroundScope.launch(
            UnconfinedTestDispatcher(scope.testScheduler) + frameClock,
        ) { recomposer.runRecomposeAndApplyChanges() }
        private var frameTimeNanos = 0L

        var observedDensity: Density? = null
        var observedContainerSize: IntSize? = null
        var observedContainerDpSize: DpSize? = null
        var rememberedToken: Any? = null

        init {
            composition.setContent {
                CompositionLocalProvider(
                    LocalDensity provides baseDensity,
                    LocalWindowInfo provides windowInfo,
                ) {
                    ProvideDesktopUiScale(uiScale = scaleState.value) {
                        val density = LocalDensity.current
                        val info = LocalWindowInfo.current
                        val container = info.containerSize
                        val containerDp = info.containerDpSize
                        val token = remember { Any() }
                        SideEffect {
                            observedDensity = density
                            observedContainerSize = container
                            observedContainerDpSize = containerDp
                            rememberedToken = token
                        }
                    }
                }
            }
        }

        fun update(
            scale: Float = scaleState.value,
            containerSize: IntSize = windowInfo.containerSize,
        ) {
            scaleState.value = scale
            windowInfo.containerSize = containerSize
            Snapshot.sendApplyNotifications()
            scope.runCurrent()
            frameTimeNanos += 16_666_667L
            frameClock.sendFrame(frameTimeNanos)
            scope.runCurrent()
        }

        override fun close() {
            composition.dispose()
            recomposer.cancel()
            recompositionJob.cancel()
        }
    }

    private class NoOpApplier : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = Unit
        override fun insertBottomUp(index: Int, instance: Unit) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun onClear() = Unit
    }
}
