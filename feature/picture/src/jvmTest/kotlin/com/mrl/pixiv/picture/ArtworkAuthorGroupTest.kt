package com.mrl.pixiv.picture

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.IllustGridSpacing
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalTestApi::class)
class ArtworkAuthorGroupTest {
    private val density = Density(2f)
    private val colors = listOf(Color(0xFF5C9EAD), Color(0xFFB57EDC), Color(0xFFE3A869), Color(0xFF7FB77E))

    @Test
    fun otherWorksFillTheSegmentEdgeToEdge() = runDesktopComposeUiTest(
        width = 840,
        height = 520,
        testTimeout = 30.seconds,
    ) {
        val workCount = 3
        setContent {
            CompositionLocalProvider(LocalDensity provides density) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    Surface(Modifier.fillMaxSize()) {
                        Box(Modifier.padding(16.dp)) {
                            ArtworkAuthorGroup(
                                columns = artworkAuthorColumnCount(paneWidth = 420.dp, edgePadding = 16.dp),
                                workCount = workCount,
                                modifier = Modifier.fillMaxWidth().testTag("group"),
                                author = { Text("Author") },
                            ) { index, cell ->
                                // 用纯色块代替作品缩略图，只验证贴边与间隔。
                                Box(
                                    cell.aspectRatio(1f)
                                        .background(colors[index % colors.size])
                                        .testTag("work-$index")
                                )
                            }
                        }
                    }
                }
            }
        }
        val directory = File("build/reports/artwork-author-preview").apply { mkdirs() }
        ImageIO.write(captureToImage().toAwtImage(), "png", File(directory, "author-group.png"))

        val group = onNodeWithTag("group").fetchSemanticsNode().boundsInRoot
        val first = onNodeWithTag("work-0").fetchSemanticsNode().boundsInRoot
        val second = onNodeWithTag("work-1").fetchSemanticsNode().boundsInRoot
        val last = onNodeWithTag("work-${workCount - 1}").fetchSemanticsNode().boundsInRoot
        val gap = with(density) { IllustGridSpacing.Seamless.toPx() }
        assertClose(group.left, first.left, "首张作品贴分段左边")
        assertClose(group.right, last.right, "末张作品贴分段右边")
        assertClose(group.bottom, first.bottom, "作品贴分段底边")
        assertClose(gap, second.left - first.right, "作品之间只留贴边间隔")
        assertTrue(first.top > group.top, "作者信息保持在作品上方")
    }

    private fun assertClose(expected: Float, actual: Float, message: String) {
        assertTrue(abs(expected - actual) <= 1f, "$message: expected $expected, actual $actual")
    }
}
