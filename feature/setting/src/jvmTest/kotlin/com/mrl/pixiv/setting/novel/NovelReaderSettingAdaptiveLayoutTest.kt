package com.mrl.pixiv.setting.novel

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.data.setting.NovelReaderSettings
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * 验证小说阅读设置页依据实际窗格宽度在单列上下排布（< 640dp）与左右双栏（>= 640dp）之间切换。
 */
@OptIn(ExperimentalTestApi::class)
class NovelReaderSettingAdaptiveLayoutTest {

    @Test
    fun switchesBetweenStackedNarrowLayoutAndSideBySideWideLayoutAt640Dp() =
        runDesktopComposeUiTest(width = 1100, height = 900, testTimeout = 30.seconds) {
            var paneWidth by mutableStateOf(500.dp)

            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true,
                ) {
                    MaterialExpressiveTheme {
                        NovelReaderSettingContent(
                            settings = NovelReaderSettings(),
                            onBack = {},
                            onSettingsChange = {},
                            onResetDefaults = {},
                            modifier = Modifier
                                .width(paneWidth)
                                .fillMaxHeight(),
                        )
                    }
                }
            }

            // 1. 窄窗格（500dp < 640dp）：预览卡在上方，控制区在下方单列排布。
            waitForIdle()
            val narrowPreview = onNodeWithTag(NOVEL_READER_PREVIEW_CARD_TAG).assertIsDisplayed().getUnclippedBoundsInRoot()
            val narrowControls = onNodeWithTag(NOVEL_READER_CONTROLS_TAG).getUnclippedBoundsInRoot()
            assertTrue(
                narrowControls.top >= narrowPreview.bottom,
                "500dp 窄窗格下控制区应位于预览卡下方: preview=$narrowPreview, controls=$narrowControls",
            )

            // 2. 宽窗格（720dp >= 640dp）：左实时预览卡 + 右控制区横向并排。
            runOnIdle { paneWidth = 720.dp }
            waitForIdle()
            val tabletPreview = onNodeWithTag(NOVEL_READER_PREVIEW_CARD_TAG).assertIsDisplayed().getUnclippedBoundsInRoot()
            val tabletControls = onNodeWithTag(NOVEL_READER_CONTROLS_TAG).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue(
                tabletControls.left >= tabletPreview.right,
                "720dp 窗格下控制区应位于预览卡右侧: preview=$tabletPreview, controls=$tabletControls",
            )

            // 3. 桌面宽屏（1024dp >= 640dp）：保持左右双栏，左预览右控件。
            runOnIdle { paneWidth = 1024.dp }
            waitForIdle()
            val widePreview = onNodeWithTag(NOVEL_READER_PREVIEW_CARD_TAG).assertIsDisplayed().getUnclippedBoundsInRoot()
            val wideControls = onNodeWithTag(NOVEL_READER_CONTROLS_TAG).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue(
                wideControls.left >= widePreview.right,
                "1024dp 窗格下控制区应位于预览卡右侧: preview=$widePreview, controls=$wideControls",
            )

            // 4. 缩窄回 639dp（< 640dp）：自动回退为上下单列。
            runOnIdle { paneWidth = 639.dp }
            waitForIdle()
            val collapsedPreview = onNodeWithTag(NOVEL_READER_PREVIEW_CARD_TAG).assertIsDisplayed().getUnclippedBoundsInRoot()
            val collapsedControls = onNodeWithTag(NOVEL_READER_CONTROLS_TAG).getUnclippedBoundsInRoot()
            assertTrue(
                collapsedControls.top >= collapsedPreview.bottom,
                "639dp 窗格下应回退为上下单列: preview=$collapsedPreview, controls=$collapsedControls",
            )
        }
}
