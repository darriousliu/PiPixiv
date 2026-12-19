package com.mrl.pixiv.history

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.layout.LocalPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneRole
import com.mrl.pixiv.common.router.Destination
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.cloud_history
import com.mrl.pixiv.strings.local_history
import org.jetbrains.compose.resources.stringResource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * 验证历史记录页的两项自适应改造：
 * 1. 包含「本地 / 云端」双 Tab 且窗格 >= 600dp 时切换为左对齐自然宽度滚动 Tab 栏，单 Tab 保持等宽；
 * 2. History | HistorySetting 双栏打开历史设置时，顶栏右上角设置齿轮切换为 FilledTonal 高亮态。
 */
@OptIn(ExperimentalTestApi::class)
class HistoryAdaptiveLayoutTest {
    @Test
    fun tabsSwitchToScrollableOnMediumWhenMultipleSourcesAndHighlightSettingsInSplit() =
        runDesktopComposeUiTest(width = 1200, height = 300, testTimeout = 30.seconds) {
            var paneWidth by mutableStateOf(390.dp)
            var isSplit by mutableStateOf(false)
            var activeDetailPayloads by mutableStateOf<List<Any>>(emptyList())
            var sources by mutableStateOf(listOf(HistorySource.Local, HistorySource.Cloud))
            var localLabel = ""
            var cloudLabel = ""

            setContent {
                val searchState = rememberTextFieldState()
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalPaneLayoutInfo provides PaneLayoutInfo(
                        size = DpSize(paneWidth, 300.dp),
                        role = if (isSplit) PaneRole.Source else PaneRole.Single,
                        isSplit = isSplit,
                        activeDetailPayloads = activeDetailPayloads,
                    ),
                ) {
                    MaterialExpressiveTheme {
                        localLabel = stringResource(RStrings.local_history)
                        cloudLabel = stringResource(RStrings.cloud_history)
                        Column(modifier = Modifier.width(paneWidth)) {
                            HistoryAppBar(
                                searchState = searchState,
                                onSettings = {},
                            )
                            HistorySourceTabs(
                                sources = sources,
                                selectedIndex = 0,
                                onSelect = {},
                            )
                        }
                    }
                }
            }

            // 1. 390dp 窄屏：本地/云端均分全宽，设置图标非激活态。
            waitForIdle()
            val narrowLocal = onNode(isSelectable() and hasText(localLabel)).getUnclippedBoundsInRoot()
            val narrowCloud = onNode(isSelectable() and hasText(cloudLabel)).getUnclippedBoundsInRoot()
            assertEquals(0.dp, narrowLocal.left, "窄屏首 Tab 应贴左边缘")
            assertEquals(390.dp, narrowCloud.right, "窄屏末 Tab 应铺满右边缘")
            onNodeWithTag(HISTORY_SETTINGS_BUTTON_TAG).assertIsNotSelected()

            // 2. 1024dp 宽屏且多来源：左对齐自然宽度滚动 Tab 栏。
            runOnIdle { paneWidth = 1024.dp }
            waitForIdle()
            val wideLocal = onNode(isSelectable() and hasText(localLabel)).getUnclippedBoundsInRoot()
            val wideCloud = onNode(isSelectable() and hasText(cloudLabel)).getUnclippedBoundsInRoot()
            assertEquals(24.dp, wideLocal.left, "宽屏滚动 Tab 应从 24dp 边缘内距起排")
            assertTrue(
                wideCloud.right < 500.dp,
                "宽屏本地/云端 Tab 应自然宽度左对齐而非占满全宽，实际右缘=${wideCloud.right}",
            )

            // 3. History | HistorySetting 双栏打开设置且左栏收窄至 440dp：
            //    设置齿轮切换为 FilledTonal 激活高亮态，Tab 回退等分全宽。
            runOnIdle {
                paneWidth = 440.dp
                isSplit = true
                activeDetailPayloads = listOf(Destination.HistorySetting)
            }
            waitForIdle()
            onNodeWithTag(HISTORY_SETTINGS_BUTTON_TAG).assertIsSelected()
            val splitCloud = onNode(isSelectable() and hasText(cloudLabel)).getUnclippedBoundsInRoot()
            assertEquals(440.dp, splitCloud.right, "收窄左栏（< 600dp）时 Tab 应回退等分全宽")

            // 4. 仅剩单一来源「本地」且宽屏 1024dp：保持 PrimaryTabRow 铺满全宽，关闭双栏后设置图标恢复普通态。
            runOnIdle {
                paneWidth = 1024.dp
                isSplit = false
                activeDetailPayloads = emptyList()
                sources = listOf(HistorySource.Local)
            }
            waitForIdle()
            onNodeWithTag(HISTORY_SETTINGS_BUTTON_TAG).assertIsNotSelected()
            val singleLocal = onNode(isSelectable() and hasText(localLabel)).getUnclippedBoundsInRoot()
            assertEquals(0.dp, singleLocal.left, "单来源 Tab 应保持 PrimaryTabRow 起始边缘")
            assertEquals(1024.dp, singleLocal.right, "单来源 Tab 应保持 PrimaryTabRow 占满全宽")
        }
}
