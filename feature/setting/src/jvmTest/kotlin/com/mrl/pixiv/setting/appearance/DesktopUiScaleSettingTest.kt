package com.mrl.pixiv.setting.appearance

import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalTestApi::class)
class DesktopUiScaleSettingTest {
    @Test
    fun commitsScaleOnlyOnApplyAndSupportsReset() {
        val previousLocale = Locale.getDefault()
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        try {
            runDesktopComposeUiTest(width = 480, height = 720, testTimeout = 30.seconds) {
                val updates = mutableListOf<Float>()
                var scale by mutableFloatStateOf(1.0f)
                setContent {
                    MaterialExpressiveTheme {
                        DesktopUiScaleSettingRow(
                            scale = scale,
                            onScaleChange = {
                                scale = it
                                updates += it
                            },
                            shortcutModifierLabel = "Ctrl",
                        )
                    }
                }

                onNodeWithText("界面缩放").performClick()
                onNodeWithText("重置").assertIsNotEnabled()
                onNodeWithText("150%").performClick()
                onNodeWithText("取消").performClick()
                runOnIdle { assertEquals(emptyList(), updates) }

                onNodeWithText("界面缩放").performClick()
                onNodeWithText("125%").performClick()
                onNodeWithContentDescription("增大缩放比例").performClick()
                runOnIdle { assertEquals(emptyList(), updates) }
                onNodeWithText("应用").performClick()
                runOnIdle { assertEquals(listOf(1.30f), updates) }
                onNodeWithText("130%").assertExists()

                onNodeWithText("界面缩放").performClick()
                onNodeWithText("重置").performClick()
                onNodeWithText("应用").performClick()
                runOnIdle { assertEquals(listOf(1.30f, 1.0f), updates) }
            }
        } finally {
            Locale.setDefault(previousLocale)
        }
    }
}
