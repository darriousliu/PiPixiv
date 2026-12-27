package com.mrl.pixiv.setting

import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import com.mrl.pixiv.common.data.setting.BrowsingSettings
import com.mrl.pixiv.common.data.setting.FullscreenClickPagingMode
import com.mrl.pixiv.common.data.setting.FullscreenWheelAction
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.fullscreen_click_paging_mode
import com.mrl.pixiv.strings.fullscreen_click_paging_mouse_buttons
import com.mrl.pixiv.strings.fullscreen_edge_tap_paging
import com.mrl.pixiv.strings.fullscreen_image_quality
import com.mrl.pixiv.strings.fullscreen_show_arrow_buttons
import com.mrl.pixiv.strings.fullscreen_wheel_action
import com.mrl.pixiv.strings.fullscreen_wheel_action_page
import com.mrl.pixiv.strings.settings_section_fullscreen_preview
import com.mrl.pixiv.strings.tap_image_to_open_full_resolution_preview
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class BrowsingSettingFullscreenTest {
    @Test
    fun mobileUsesEdgeTapSwitchAndHidesDesktopOnlyControls() =
        runDesktopComposeUiTest(width = 412, height = 1400) {
            var settings by mutableStateOf(
                BrowsingSettings(
                    tapImageToOpenFullResolutionPreview = true,
                    fullscreenClickPagingMode = FullscreenClickPagingMode.MOUSE_BUTTONS,
                ),
            )
            setContent {
                MaterialExpressiveTheme {
                    BrowsingSettingContent(
                        browsingSettings = settings,
                        spanCountPortrait = 2,
                        spanCountLandscape = -1,
                        onSpanCountPortraitChange = {},
                        onSpanCountLandscapeChange = {},
                        onBrowsingSettingsChange = { settings = it },
                        onBack = {},
                        isDesktop = false,
                    )
                }
            }
            waitForIdle()

            val sectionTitle = runBlocking { getString(RStrings.settings_section_fullscreen_preview) }
            val qualityTitle = runBlocking { getString(RStrings.fullscreen_image_quality) }
            val arrowTitle = runBlocking { getString(RStrings.fullscreen_show_arrow_buttons) }
            val wheelTitle = runBlocking { getString(RStrings.fullscreen_wheel_action) }
            val desktopClickModeTitle = runBlocking { getString(RStrings.fullscreen_click_paging_mode) }
            val mobileEdgeTapSwitch = runBlocking { getString(RStrings.fullscreen_edge_tap_paging) }

            onNodeWithText(sectionTitle).assertIsDisplayed()
            onNodeWithText(qualityTitle).assertIsDisplayed()
            onNodeWithText(arrowTitle).assertDoesNotExist()
            onNodeWithText(wheelTitle).assertDoesNotExist()
            onNodeWithText(desktopClickModeTitle).assertDoesNotExist()

            // 移动端通过开关控制边缘点击翻页；备份带入 MOUSE_BUTTONS 时按关处理，点击后开启为 EDGE_TAP。
            onNodeWithText(mobileEdgeTapSwitch).assertIsDisplayed().assertIsOff().performClick()
            waitForIdle()
            assertEquals(FullscreenClickPagingMode.EDGE_TAP, settings.fullscreenClickPagingMode)
            onNodeWithText(mobileEdgeTapSwitch).assertIsOn().performClick()
            waitForIdle()
            assertEquals(FullscreenClickPagingMode.OFF, settings.fullscreenClickPagingMode)
        }

    @Test
    fun desktopShowsChoiceMenusAndCollapsesWhenPreviewTapDisabled() =
        runDesktopComposeUiTest(width = 840, height = 1600) {
            var settings by mutableStateOf(
                BrowsingSettings(
                    tapImageToOpenFullResolutionPreview = true,
                    fullscreenShowArrowButtons = true,
                    fullscreenClickPagingMode = FullscreenClickPagingMode.OFF,
                    fullscreenWheelAction = FullscreenWheelAction.ZOOM,
                ),
            )
            setContent {
                MaterialExpressiveTheme {
                    BrowsingSettingContent(
                        browsingSettings = settings,
                        spanCountPortrait = 2,
                        spanCountLandscape = -1,
                        onSpanCountPortraitChange = {},
                        onSpanCountLandscapeChange = {},
                        onBrowsingSettingsChange = { settings = it },
                        onBack = {},
                        isDesktop = true,
                        wheelModifierLabel = "⌘",
                    )
                }
            }
            waitForIdle()

            val tapToggle = runBlocking { getString(RStrings.tap_image_to_open_full_resolution_preview) }
            val arrowTitle = runBlocking { getString(RStrings.fullscreen_show_arrow_buttons) }
            val clickModeTitle = runBlocking { getString(RStrings.fullscreen_click_paging_mode) }
            val mouseButtonsLabel = runBlocking { getString(RStrings.fullscreen_click_paging_mouse_buttons) }
            val wheelTitle = runBlocking { getString(RStrings.fullscreen_wheel_action) }
            val wheelPageLabel = runBlocking { getString(RStrings.fullscreen_wheel_action_page) }

            onNodeWithText(arrowTitle).assertIsDisplayed()
            onNodeWithText(clickModeTitle).assertIsDisplayed().performClick()
            waitForIdle()
            onNodeWithText(mouseButtonsLabel).assertIsDisplayed().performClick()
            waitForIdle()
            assertEquals(FullscreenClickPagingMode.MOUSE_BUTTONS, settings.fullscreenClickPagingMode)

            onNodeWithText(wheelTitle).assertIsDisplayed().performClick()
            waitForIdle()
            onNodeWithText(wheelPageLabel).assertIsDisplayed().performClick()
            waitForIdle()
            assertEquals(FullscreenWheelAction.PAGE, settings.fullscreenWheelAction)

            // 关闭点击打开全屏预览后，折叠全屏子配置。
            onNodeWithText(tapToggle).performClick()
            waitForIdle()
            assertEquals(false, settings.tapImageToOpenFullResolutionPreview)
            onNodeWithText(arrowTitle).assertDoesNotExist()
            onNodeWithText(wheelTitle).assertDoesNotExist()
        }
}
