package com.mrl.pixiv.artwork

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.layout.LocalPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneRole
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.illustrations
import com.mrl.pixiv.strings.manga
import org.jetbrains.compose.resources.stringResource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** 验证画师作品集三栏 Tab 在窄屏等分全宽、Medium+（>= 600dp）切换左对齐自然宽度滚动 Tab 栏。 */
@OptIn(ExperimentalTestApi::class)
class ArtworkAdaptiveLayoutTest {
    @Test
    fun tabsSwitchToLeftAlignedScrollableOnMediumAndAbove() =
        runDesktopComposeUiTest(width = 1200, height = 300, testTimeout = 30.seconds) {
            var paneWidth by mutableStateOf(390.dp)
            var illustLabel = ""
            var mangaLabel = ""

            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalPaneLayoutInfo provides PaneLayoutInfo(
                        size = DpSize(paneWidth, 300.dp),
                        role = PaneRole.Single,
                        isSplit = false,
                    ),
                ) {
                    MaterialExpressiveTheme {
                        illustLabel = stringResource(RStrings.illustrations)
                        mangaLabel = stringResource(RStrings.manga)
                        ArtworkTabs(
                            selectedIndex = 0,
                            pages = ArtworkPage.entries,
                            onSelect = {},
                            modifier = Modifier.width(paneWidth),
                        )
                    }
                }
            }

            // 1. 390dp 窄屏：PrimaryTabRow 三栏等分全宽。
            waitForIdle()
            val narrowFirst = onNode(isSelectable() and hasText(illustLabel)).getUnclippedBoundsInRoot()
            val narrowLast = onNode(isSelectable() and hasText(mangaLabel)).getUnclippedBoundsInRoot()
            assertEquals(0.dp, narrowFirst.left, "窄屏首 Tab 应贴左边缘")
            assertEquals(390.dp, narrowLast.right, "窄屏末 Tab 应铺满右边缘")

            // 2. 1024dp 宽屏：PrimaryScrollableTabRow 从 24dp 边距起排，按自然宽度左对齐铺开。
            runOnIdle { paneWidth = 1024.dp }
            waitForIdle()
            val wideFirst = onNode(isSelectable() and hasText(illustLabel)).getUnclippedBoundsInRoot()
            val wideLast = onNode(isSelectable() and hasText(mangaLabel)).getUnclippedBoundsInRoot()
            assertEquals(24.dp, wideFirst.left, "宽屏滚动 Tab 应从 24dp 边缘内距起排")
            assertTrue(
                wideLast.right < 600.dp,
                "宽屏三栏 Tab 应按自然宽度左对齐而非占满全宽，实际右缘=${wideLast.right}",
            )
        }
}
