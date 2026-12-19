package com.mrl.pixiv.setting

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.layout.LocalPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneRole
import com.mrl.pixiv.common.router.Destination
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds

/**
 * 验证设置主目录在单页与主从双栏模式下的左栏高亮映射与 UI 选中态同步。
 */
@OptIn(ExperimentalTestApi::class)
class SettingAdaptiveLayoutTest {

    @Test
    fun resolveSelectedSettingItemMapsDirectAndDrilledDownRoutes() {
        assertNull(resolveSelectedSettingItem(null))
        assertNull(resolveSelectedSettingItem(Destination.About))

        assertEquals(SettingPage.Appearance, resolveSelectedSettingItem(Destination.AppearanceSetting))
        assertEquals(SettingPage.NovelReader, resolveSelectedSettingItem(Destination.NovelReaderSetting))
        assertEquals(SettingPage.AccountManagement, resolveSelectedSettingItem(Destination.AccountManagement))
        assertEquals(SettingPage.Network, resolveSelectedSettingItem(Destination.NetworkSetting))
        assertEquals(SettingPage.Network, resolveSelectedSettingItem(Destination.NetworkDiagnostic))
        assertEquals(SettingPage.Browsing, resolveSelectedSettingItem(Destination.BrowsingSetting))
        assertEquals(SettingPage.Search, resolveSelectedSettingItem(Destination.SearchSetting))
        assertEquals(SettingPage.History, resolveSelectedSettingItem(Destination.HistorySetting))
        assertEquals(SettingPage.Privacy, resolveSelectedSettingItem(Destination.PrivacySetting))
        assertEquals(SettingPage.AiTranslation, resolveSelectedSettingItem(Destination.AiTranslationSetting))
        assertEquals(SettingPage.AiTranslation, resolveSelectedSettingItem(Destination.AiTranslationData))
        assertEquals(SettingPage.AppData, resolveSelectedSettingItem(Destination.AppData))
        assertEquals(SettingPage.AppData, resolveSelectedSettingItem(Destination.DataRecovery()))
        assertEquals(SettingPage.Download, resolveSelectedSettingItem(Destination.FileNameFormat))
        assertEquals(SettingPage.Block, resolveSelectedSettingItem(Destination.BlockSettings))
        assertEquals(SettingPage.Block, resolveSelectedSettingItem(Destination.BlockUser))
        assertEquals(SettingPage.Block, resolveSelectedSettingItem(Destination.CloudMute))
    }

    @Test
    fun highlightsActiveDetailRootInSplitPaneAndClearsInSinglePane() =
        runDesktopComposeUiTest(width = 640, height = 1100, testTimeout = 30.seconds) {
            var isSplit by mutableStateOf(false)
            var activeDetailPayloads by mutableStateOf<List<Any>>(emptyList())

            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true,
                    LocalPaneLayoutInfo provides PaneLayoutInfo(
                        size = DpSize(if (isSplit) 420.dp else 640.dp, 1100.dp),
                        role = if (isSplit) PaneRole.Source else PaneRole.Single,
                        isSplit = isSplit,
                        activeDetailPayloads = activeDetailPayloads,
                    ),
                ) {
                    MaterialExpressiveTheme {
                        SettingContent(
                            currentLanguage = "DEFAULT",
                            languages = emptyList(),
                            hasPendingRecovery = false,
                            themeColorName = "默认",
                            onLanguageChange = {},
                            onBack = {},
                            onNavigate = {},
                            onExportToken = {},
                            onSignOut = {},
                            topEntryId = "setting",
                            modifier = Modifier
                                .width(if (isSplit) 420.dp else 640.dp)
                                .fillMaxSize(),
                        )
                    }
                }
            }

            // 1. 单页未分栏态：任何入口均不高亮。
            waitForIdle()
            onNodeWithTag("$SETTING_ROW_TAG_PREFIX${SettingPage.Appearance.name}").assertNotSelected()
            onNodeWithTag("$SETTING_ROW_TAG_PREFIX${SettingPage.Network.name}").assertNotSelected()

            // 2. 双栏打开外观设置：仅「外观」高亮。
            runOnIdle {
                isSplit = true
                activeDetailPayloads = listOf(Destination.AppearanceSetting)
            }
            waitForIdle()
            onNodeWithTag("$SETTING_ROW_TAG_PREFIX${SettingPage.Appearance.name}").assertIsSelected()
            onNodeWithTag("$SETTING_ROW_TAG_PREFIX${SettingPage.Network.name}").assertNotSelected()

            // 3. 右栏打开网络设置并继续下钻至网络自检：左栏仍稳定高亮「网络」。
            runOnIdle {
                activeDetailPayloads = listOf(
                    Destination.NetworkSetting,
                    Destination.NetworkDiagnostic,
                )
            }
            waitForIdle()
            onNodeWithTag("$SETTING_ROW_TAG_PREFIX${SettingPage.Appearance.name}").assertNotSelected()
            onNodeWithTag("$SETTING_ROW_TAG_PREFIX${SettingPage.Network.name}").assertIsSelected()

            // 4. 右栏打开 AI 翻译数据二级子页：滚动可见后验证「AI 翻译」高亮。
            runOnIdle {
                activeDetailPayloads = listOf(Destination.AiTranslationData)
            }
            waitForIdle()
            onNode(hasScrollToKeyAction()).performScrollToKey("content")
            waitForIdle()
            onNodeWithTag("$SETTING_ROW_TAG_PREFIX${SettingPage.AiTranslation.name}").assertIsSelected()
            onNodeWithTag("$SETTING_ROW_TAG_PREFIX${SettingPage.Network.name}").assertNotSelected()

            // 5. 退出双栏回退单页后清除高亮。
            runOnIdle {
                isSplit = false
                activeDetailPayloads = emptyList()
            }
            waitForIdle()
            onNodeWithTag("$SETTING_ROW_TAG_PREFIX${SettingPage.AiTranslation.name}").assertNotSelected()
        }

    private fun SemanticsNodeInteraction.assertNotSelected(): SemanticsNodeInteraction = assert(
        SemanticsMatcher("is not selected") { node ->
            node.config.getOrNull(SemanticsProperties.Selected) != true
        },
    )
}
