package com.mrl.pixiv.common.compose.listener

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import com.mrl.pixiv.common.compose.LocalKeyEventFlow
import com.mrl.pixiv.common.compose.ui.BackToTopButton
import com.mrl.pixiv.common.compose.ui.illust.IllustBatchSelectionController
import com.mrl.pixiv.common.compose.ui.illust.IllustBatchSelectionHost
import com.mrl.pixiv.common.compose.ui.illust.RegisterIllustBatchItems
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.ImageUrls
import com.mrl.pixiv.common.data.MetaSinglePage
import com.mrl.pixiv.common.data.Type
import com.mrl.pixiv.common.data.User
import com.mrl.pixiv.common.util.Platform
import com.mrl.pixiv.common.util.platform
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(InternalComposeUiApi::class, ExperimentalTestApi::class)
class ShortcutModifiersTest {
    @Test
    fun primaryAndNoCommandModifierGuardsRespectPlatformAndExtraModifiers() {
        assertTrue(Platform.Desktop.MacOS.usesMetaAsPrimaryModifier())
        assertTrue(Platform.Apple.IPadOS.usesMetaAsPrimaryModifier())
        assertFalse(Platform.Desktop.Windows.usesMetaAsPrimaryModifier())
        assertFalse(Platform.Desktop.Linux.usesMetaAsPrimaryModifier())

        val barePlus = KeyEvent(key = Key.Equals, type = KeyEventType.KeyDown, isShiftPressed = true)
        assertFalse(barePlus.hasNoCommandModifiers())
        assertTrue(barePlus.hasNoCommandModifiers(allowShift = true))

        val cmdA = KeyEvent(key = Key.A, type = KeyEventType.KeyDown, isMetaPressed = true)
        val ctrlA = KeyEvent(key = Key.A, type = KeyEventType.KeyDown, isCtrlPressed = true)
        val cmdAltA = KeyEvent(key = Key.A, type = KeyEventType.KeyDown, isMetaPressed = true, isAltPressed = true)
        val ctrlShiftA = KeyEvent(key = Key.A, type = KeyEventType.KeyDown, isCtrlPressed = true, isShiftPressed = true)

        assertTrue(cmdA.isPrimaryModifierOnly(useMetaPrimary = true))
        assertFalse(cmdA.isPrimaryModifierOnly(useMetaPrimary = false))
        assertTrue(ctrlA.isPrimaryModifierOnly(useMetaPrimary = false))
        assertFalse(ctrlA.isPrimaryModifierOnly(useMetaPrimary = true))
        assertFalse(cmdAltA.isPrimaryModifierOnly(useMetaPrimary = true))
        assertFalse(ctrlShiftA.isPrimaryModifierOnly(useMetaPrimary = false))
        assertTrue(ctrlShiftA.isPrimaryModifierOnly(useMetaPrimary = false, allowShift = true))

        assertTrue(PointerKeyboardModifiers(isMetaPressed = true).isPrimaryModifierOnly(useMetaPrimary = true))
        assertFalse(PointerKeyboardModifiers(isCtrlPressed = true).isPrimaryModifierOnly(useMetaPrimary = true))
        assertTrue(PointerKeyboardModifiers(isCtrlPressed = true).isPrimaryModifierOnly(useMetaPrimary = false))
        assertFalse(
            PointerKeyboardModifiers(isCtrlPressed = true, isAltPressed = true)
                .isPrimaryModifierOnly(useMetaPrimary = false),
        )
        assertTrue(PointerKeyboardModifiers().hasNoCommandModifiers())
        assertFalse(PointerKeyboardModifiers(isShiftPressed = true).hasNoCommandModifiers())
        assertTrue(PointerKeyboardModifiers(isShiftPressed = true).hasNoCommandModifiers(allowShift = true))
        assertFalse(PointerKeyboardModifiers(isCtrlPressed = true).hasNoCommandModifiers())
    }

    @Test
    fun keyboardScrollerIgnoresModifiedKeys() =
        runDesktopComposeUiTest(width = 320, height = 320) {
            var scrolledBy = 0f
            val keyEvents = MutableSharedFlow<KeyEvent>(extraBufferCapacity = 8)
            setContent {
                val scrollable = remember {
                    ScrollableState { delta ->
                        scrolledBy += delta
                        delta
                    }
                }
                val controller = remember(scrollable) {
                    keyboardScrollerController(scrollable) { 100f }
                }
                CompositionLocalProvider(LocalKeyEventFlow provides keyEvents) {
                    KeyEventListener(controller)
                }
            }
            waitForIdle()

            // 带命令修饰键的组合不应触发列表滚动。
            keyEvents.tryEmit(KeyEvent(key = Key.DirectionDown, type = KeyEventType.KeyDown, isMetaPressed = true))
            keyEvents.tryEmit(KeyEvent(key = Key.PageDown, type = KeyEventType.KeyDown, isCtrlPressed = true))
            keyEvents.tryEmit(KeyEvent(key = Key.Spacebar, type = KeyEventType.KeyDown, isAltPressed = true))
            keyEvents.tryEmit(KeyEvent(key = Key.DirectionUp, type = KeyEventType.KeyDown, isShiftPressed = true))
            waitForIdle()
            assertEquals(0f, scrolledBy)

            // 无修饰键按下应正常滚动。
            keyEvents.tryEmit(KeyEvent(key = Key.DirectionDown, type = KeyEventType.KeyDown))
            waitForIdle()
            assertTrue(scrolledBy > 0f)
        }

    @Test
    fun keyEventListenerWithoutProviderDoesNotCrashAndBackToTopGuardsModifiers() =
        runDesktopComposeUiTest(width = 320, height = 320) {
            var refreshCount = 0
            var backToTopCount = 0
            val keyEvents = MutableSharedFlow<KeyEvent>(extraBufferCapacity = 8)

            // 未提供 LocalKeyEventFlow 时挂载 KeyEventListener 应安全无操作。
            setContent {
                MaterialExpressiveTheme {
                    KeyEventListener { }
                    CompositionLocalProvider(LocalKeyEventFlow provides keyEvents) {
                        BackToTopButton(
                            visibility = true,
                            onBackToTop = { backToTopCount++ },
                            onRefresh = { refreshCount++ },
                        )
                    }
                }
            }
            waitForIdle()

            // 带修饰键的 R 组合键不应误触发回顶或刷新。
            keyEvents.tryEmit(KeyEvent(key = Key.R, type = KeyEventType.KeyUp, isMetaPressed = true))
            keyEvents.tryEmit(KeyEvent(key = Key.R, type = KeyEventType.KeyUp, isCtrlPressed = true))
            keyEvents.tryEmit(KeyEvent(key = Key.R, type = KeyEventType.KeyUp, isAltPressed = true))
            waitForIdle()
            assertEquals(0, backToTopCount)
            assertEquals(0, refreshCount)

            // 仅无修饰键的 R 松开触发回顶。
            keyEvents.tryEmit(KeyEvent(key = Key.R, type = KeyEventType.KeyUp))
            waitForIdle()
            assertEquals(1, backToTopCount)
        }

    @Test
    fun batchSelectionSelectAllEnforcesPlatformPrimaryModifier() =
        runDesktopComposeUiTest(width = 480, height = 480) {
            val keyEvents = MutableSharedFlow<KeyEvent>(extraBufferCapacity = 8)
            val controller = IllustBatchSelectionController(isBlocked = { false })
            val items = listOf(
                Illust(
                    id = 1L,
                    title = "One",
                    type = Type.Illust,
                    imageUrls = ImageUrls(),
                    user = User(id = 1L, name = "Author"),
                    width = 100,
                    height = 100,
                    pageCount = 1,
                    metaSinglePage = MetaSinglePage(),
                    totalView = 1,
                    totalBookmarks = 1,
                    isBookmarked = false,
                ),
            )

            setContent {
                CompositionLocalProvider(
                    LocalKeyEventFlow provides keyEvents,
                    LocalInspectionMode provides false,
                ) {
                    MaterialExpressiveTheme {
                        IllustBatchSelectionHost(
                            scopeKey = "shortcut-test",
                            controller = controller,
                            onEnqueueBatch = { _, _ -> true },
                        ) { hostController, _, _, _ ->
                            RegisterIllustBatchItems(hostController, token = "grid", active = true) { items }
                        }
                    }
                }
            }

            runOnIdle { controller.enter() }
            waitForIdle()

            val useMeta = platform.usesMetaAsPrimaryModifier()
            // 另一平台主修饰键或附加 Alt/Shift 均不得触发全选。
            keyEvents.tryEmit(
                KeyEvent(
                    key = Key.A,
                    type = KeyEventType.KeyDown,
                    isCtrlPressed = useMeta,
                    isMetaPressed = !useMeta,
                ),
            )
            keyEvents.tryEmit(
                KeyEvent(
                    key = Key.A,
                    type = KeyEventType.KeyDown,
                    isCtrlPressed = !useMeta,
                    isMetaPressed = useMeta,
                    isAltPressed = true,
                ),
            )
            waitForIdle()
            assertEquals(0, controller.summary.selectedWorkCount)

            // 仅当前平台主修饰键 + A 触发全选。
            keyEvents.tryEmit(
                KeyEvent(
                    key = Key.A,
                    type = KeyEventType.KeyDown,
                    isCtrlPressed = !useMeta,
                    isMetaPressed = useMeta,
                ),
            )
            waitForIdle()
            assertEquals(1, controller.summary.selectedWorkCount)
        }
}
