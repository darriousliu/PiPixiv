package com.mrl.pixiv.common.compose.ui.novel

import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class NovelCardTest {
    @Test
    fun seriesLinkAndNovelTitleOpenSeparateDestinations() = runDesktopComposeUiTest {
        val opened = mutableListOf<String>()
        setContent {
            MaterialExpressiveTheme {
                NovelCard(
                    title = "Novel title",
                    coverUrl = "",
                    onClick = { opened += "novel" },
                    seriesTitle = "Series",
                    onSeriesClick = { opened += "series" },
                )
            }
        }

        onNode(hasText("Series") and hasClickAction())
            .performTouchInput { click() }
        onNodeWithText("Novel title", useUnmergedTree = true)
            .performTouchInput { click() }
        runOnIdle { assertEquals(listOf("series", "novel"), opened) }
    }
}
