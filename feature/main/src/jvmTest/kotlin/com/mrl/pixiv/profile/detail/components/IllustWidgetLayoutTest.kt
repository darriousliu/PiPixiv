package com.mrl.pixiv.profile.detail.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class IllustWidgetLayoutTest {
    @Test
    fun resizingUpdatesBothRowsAndKeepsPartialRowsAtTheSameCellWidth() =
        runDesktopComposeUiTest(width = 900, height = 500) {
            var width by mutableStateOf(304.dp)
            var itemCount by mutableIntStateOf(24)
            setContent {
                MaterialExpressiveTheme {
                    Box(Modifier.fillMaxSize()) {
                        IllustWidgetLayout(
                            title = "插画作品",
                            endText = "查看全部",
                            itemCount = itemCount,
                            onAllClick = {},
                            modifier = Modifier.width(width),
                        ) { _, _ ->
                            Box(Modifier.fillMaxWidth().aspectRatio(1f).testTag("thumbnail"))
                        }
                    }
                }
            }

            val thumbnails = onAllNodesWithTag("thumbnail", useUnmergedTree = true)
            thumbnails.assertCountEquals(6)
            runOnIdle { width = 824.dp }
            thumbnails.assertCountEquals(16)

            runOnIdle { itemCount = 9 }
            thumbnails.assertCountEquals(9)
            thumbnails[8].assertWidthIsEqualTo(96.dp)
        }
}
