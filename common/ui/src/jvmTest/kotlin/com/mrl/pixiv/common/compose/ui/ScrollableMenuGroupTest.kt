package com.mrl.pixiv.common.compose.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3ExpressiveApi::class)
class ScrollableMenuGroupTest {
    @Test
    fun fitBelowMenuLimitPrefersEnoughRoomBelowAndOtherwiseUsesTheLargerSide() {
        assertEquals(199, fitBelowMenuLimit(300, 200, minBelow = 200))
        assertEquals(299, fitBelowMenuLimit(300, 199, minBelow = 200))
        assertEquals(198, fitBelowMenuLimit(150, 199, minBelow = 200))
    }

    @Test
    fun longGroupCapsItsHeightAndCanScroll() = runDesktopComposeUiTest(
        width = 390,
        height = 640,
        testTimeout = 30.seconds,
    ) {
        val scrollState = ScrollState(0)
        setContent {
            MaterialExpressiveTheme {
                Column {
                    ScrollableDropdownMenuGroup(
                        shapes = MenuDefaults.groupShape(0, 1),
                        modifier = Modifier.testTag("group"),
                        scrollState = scrollState,
                    ) {
                        repeat(30) { Box(Modifier.size(120.dp, 48.dp)) }
                    }
                }
            }
        }

        val groupHeight = onNodeWithTag("group").getUnclippedBoundsInRoot().height
        assertTrue(groupHeight > 0.dp && groupHeight <= LongMenuGroupMaxHeight)
        runOnIdle { assertTrue(scrollState.maxValue in 1..<Int.MAX_VALUE) }
    }

    @Test
    fun heightConstrainedMenuKeepsTheActionFullyVisible() =
        runDesktopComposeUiTest(width = 390, height = 640, testTimeout = 30.seconds) {
            setContent {
                MaterialExpressiveTheme {
                    Column(Modifier.heightIn(max = 200.dp)) {
                        ScrollableDropdownMenuGroup(
                            shapes = MenuDefaults.groupShape(0, 1),
                            modifier = Modifier.testTag("group"),
                        ) {
                            repeat(30) { Box(Modifier.size(120.dp, 48.dp)) }
                        }
                        Box(Modifier.size(120.dp, 56.dp).testTag("action"))
                    }
                }
            }

            val action = onNodeWithTag("action").assertIsDisplayed().getUnclippedBoundsInRoot()
            assertEquals(56.dp, action.height)
            assertTrue(action.top >= 0.dp && action.bottom <= 200.dp)
            val groupHeight = onNodeWithTag("group").getUnclippedBoundsInRoot().height
            assertTrue(groupHeight > 0.dp && groupHeight <= 144.dp)
        }
}
