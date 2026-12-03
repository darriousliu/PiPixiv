package com.mrl.pixiv.setting

import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import com.mrl.pixiv.setting.block.BlockCategory
import com.mrl.pixiv.setting.block.BlockSettingsContent
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalTestApi::class)
class BlockSettingsIndexTest {
    @Test
    fun indexShowsLocalCountsAndOpensPagesOnlyWhenSelected() {
        val previousLocale = Locale.getDefault()
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        try {
            runDesktopComposeUiTest(width = 390, height = 700, testTimeout = 30.seconds) {
                val counts = mutableStateOf(BlockCategory.entries.associateWith { 0 })
                var cloudOpens = 0
                val openedCategories = mutableListOf<BlockCategory>()
                setContent {
                    MaterialExpressiveTheme {
                        BlockSettingsContent(
                            counts = counts.value,
                            onOpenCloud = { cloudOpens++ },
                            onOpenLocal = { openedCategories += it },
                            onBack = {},
                        )
                    }
                }

                onNodeWithText("Pixiv 账号").assertIsDisplayed()
                onNodeWithText("本机屏蔽").assertIsDisplayed()
                onNode(hasText("屏蔽评论") and hasText("0")).performScrollTo().assertIsDisplayed()

                runOnIdle {
                    assertEquals(0, cloudOpens)
                    assertEquals(emptyList(), openedCategories)
                    counts.value = counts.value + (BlockCategory.Comment to 12)
                }
                onNode(hasText("屏蔽评论") and hasText("12")).performClick()
                onNodeWithText("Pixiv 云端屏蔽").performScrollTo().performClick()

                runOnIdle {
                    assertEquals(listOf(BlockCategory.Comment), openedCategories)
                    assertEquals(1, cloudOpens)
                }
            }
        } finally {
            Locale.setDefault(previousLocale)
        }
    }
}
