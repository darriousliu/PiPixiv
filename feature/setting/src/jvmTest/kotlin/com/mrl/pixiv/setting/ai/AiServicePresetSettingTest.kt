package com.mrl.pixiv.setting.ai

import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import com.mrl.pixiv.common.ai.AiGatewayPresetId
import com.mrl.pixiv.common.ai.AiServicePresets
import com.mrl.pixiv.common.ai.discovery.AiGatewayScope
import com.mrl.pixiv.common.ai.discovery.AiLanScanProgress
import com.mrl.pixiv.common.ai.discovery.AiLanScanState
import com.mrl.pixiv.common.ai.discovery.DiscoveredAiGateway
import com.mrl.pixiv.common.data.manga.MangaTranslationSettings
import com.mrl.pixiv.common.data.setting.AiProvider
import com.mrl.pixiv.common.data.setting.AiTranslationConfig
import com.mrl.pixiv.common.data.setting.PreviewImageQuality
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalTestApi::class)
class AiServicePresetSettingTest {
    @Test
    fun desktopOnlyShowsRunningLocalGatewaysBeforeLanAndUsesStandaloneBadges() {
        val previousLocale = Locale.getDefault()
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        try {
            runDesktopComposeUiTest(width = 420, height = 800, testTimeout = 30.seconds) {
                var isDesktop by mutableStateOf(true)
                val magpiePreset = AiServicePresets.gatewayPresetById(AiGatewayPresetId.MAGPIE)
                val xinferencePreset = AiServicePresets.gatewayPresetById(AiGatewayPresetId.XINFERENCE)
                var runningLocal by mutableStateOf(
                    listOf(
                        DiscoveredAiGateway(
                            gateway = magpiePreset,
                            host = "127.0.0.1",
                            port = 3425,
                            scope = AiGatewayScope.LOCAL,
                            endpoint = "http://127.0.0.1:3425/v1",
                            modelCount = 3,
                            requiresAuth = false,
                        )
                    )
                )
                val lanProgress = AiLanScanProgress(
                    scannedSteps = 1,
                    totalSteps = 1,
                    services = listOf(
                        DiscoveredAiGateway(
                            gateway = xinferencePreset,
                            host = "192.168.1.20",
                            port = 9997,
                            scope = AiGatewayScope.LAN,
                            endpoint = "http://192.168.1.20:9997/v1",
                            requiresAuth = true,
                        )
                    ),
                    state = AiLanScanState.COMPLETED,
                )
                setContent {
                    MaterialExpressiveTheme {
                        AiServicePresetSheetContent(
                            currentConfig = AiTranslationConfig(provider = AiProvider.OPENAI),
                            isDesktop = isDesktop,
                            localRunningGateways = runningLocal,
                            isProbingLocal = false,
                            lanProgress = lanProgress,
                            onRetryLocalProbe = {},
                            onStartLanScan = {},
                            onStopLanScan = {},
                            onSelectOnlinePreset = {},
                            onSelectLocalGateway = {},
                            onSelectLanGateway = {},
                        )
                    }
                }

                val localTop = onNodeWithText("本机服务").getUnclippedBoundsInRoot().top
                val lanTop = onNodeWithText("局域网服务").getUnclippedBoundsInRoot().top
                assertTrue(localTop < lanTop, "桌面端本机服务应排在局域网服务之前")
                // 仅展示本地已启动的 Magpie，不铺出未运行的 Ollama / LM Studio 等。
                onNodeWithText("Magpie").assertExists()
                onNodeWithText("Ollama").assertDoesNotExist()
                onNodeWithText("LM Studio").assertDoesNotExist()
                // 多项元信息拆分为独立标签，不使用中点拼接，也去掉「支持」「仅」前缀。
                onNodeWithText("3 个模型").assertExists()
                onNodeWithText("需 API Key").assertExists()
                assertTrue(onAllNodesWithText("Responses").fetchSemanticsNodes().isNotEmpty())
                assertTrue(onAllNodesWithText("Chat Completions").fetchSemanticsNodes().isNotEmpty())
                assertEquals(0, onAllNodes(hasText("·", substring = true)).fetchSemanticsNodes().size)

                runOnUiThread { runningLocal = emptyList() }
                waitForIdle()
                onNodeWithText("未检测到本机服务").assertExists()
                onNodeWithText("Magpie").assertDoesNotExist()

                runOnUiThread { isDesktop = false }
                waitForIdle()

                onNodeWithText("本机服务").assertDoesNotExist()
                onNodeWithText("局域网服务").assertExists()
                onNodeWithText("在线服务").assertExists()
            }
        } finally {
            Locale.setDefault(previousLocale)
        }
    }

    @Test
    fun chatOnlyPresetDisablesResponseApiAndCustomEndpointRestoresIt() {
        val previousLocale = Locale.getDefault()
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        try {
            runDesktopComposeUiTest(width = 420, height = 900, testTimeout = 30.seconds) {
                var config by mutableStateOf(
                    AiTranslationConfig(
                        provider = AiProvider.OPENAI,
                        endpoint = "https://api.openai.com/v1",
                        responseApi = true,
                    )
                )
                setContent {
                    MaterialExpressiveTheme {
                        AiTranslationSettingContent(
                            currentConfig = config,
                            stickToBottomDuringTranslation = false,
                            onStickToBottomDuringTranslationChange = {},
                            onBack = {},
                            onSave = { updated, _ -> config = updated },
                            fetchModels = { emptyList() },
                            onOpenTranslationData = {},
                            isDesktop = false,
                        )
                    }
                }

                onNodeWithText("使用 Response API").performScrollTo().assertIsEnabled()

                onNodeWithText("服务预设").performScrollTo().performClick()
                onNodeWithText("硅基流动").performScrollTo().performClick()
                waitForIdle()

                assertFalse(config.responseApi)
                onNodeWithText("使用 Response API").performScrollTo().assertIsNotEnabled()
                onNodeWithText("当前预设仅支持传统 Chat Completions 接口").assertExists()

                onNodeWithText("接口地址").performScrollTo().performClick()
                onNode(hasSetTextAction()).performTextReplacement("https://custom-relay.example.com/v1")
                onNodeWithText("保存").performClick()
                waitForIdle()

                onNodeWithText("自定义").assertExists()
                onNodeWithText("使用 Response API").performScrollTo().assertIsEnabled()
            }
        } finally {
            Locale.setDefault(previousLocale)
        }
    }

    @Test
    fun settingGroupsSeparateNovelAndMangaAndApiKeyDialogShowsEmptyOptInOnlyForLocalNetwork() {
        val previousLocale = Locale.getDefault()
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        try {
            runDesktopComposeUiTest(width = 420, height = 900, testTimeout = 30.seconds) {
                var config by mutableStateOf(
                    AiTranslationConfig(
                        provider = AiProvider.OPENAI,
                        endpoint = "https://api.openai.com/v1",
                    )
                )
                var mangaSettings by mutableStateOf(MangaTranslationSettings())
                var openedBrowsingSettings = 0
                setContent {
                    MaterialExpressiveTheme {
                        AiTranslationSettingContent(
                            currentConfig = config,
                            stickToBottomDuringTranslation = false,
                            onStickToBottomDuringTranslationChange = {},
                            onBack = {},
                            onSave = { updated, _ -> config = updated },
                            fetchModels = { emptyList() },
                            onOpenTranslationData = {},
                            mangaSettings = mangaSettings,
                            previewImageQuality = PreviewImageQuality.HIGH,
                            isLocalOcrAvailable = true,
                            onMangaSettingsChange = { mangaSettings = it },
                            onOpenBrowsingSettings = { openedBrowsingSettings++ },
                            isDesktop = false,
                        )
                    }
                }

                // 通用分组与小说/漫画分组均明确独立呈现。
                onNodeWithText("连接").performScrollTo().assertExists()
                onNodeWithText("请求").performScrollTo().assertExists()
                onNodeWithText("小说翻译").performScrollTo().assertExists()
                onNodeWithText("漫画翻译").performScrollTo().assertExists()
                onNodeWithText("数据与用量").performScrollTo().assertExists()

                // 详情页使用原图翻译默认开启，关闭后展开「预览图片质量」跳转项并直达浏览设置。
                assertTrue(mangaSettings.detailUseOriginalImage)
                onNodeWithText("详情页使用原图翻译").performScrollTo().assertExists()
                onNodeWithText("前往浏览设置调整画质").assertDoesNotExist()
                onNodeWithText("详情页使用原图翻译").performClick()
                waitForIdle()
                assertFalse(mangaSettings.detailUseOriginalImage)
                onNodeWithText("前往浏览设置调整画质").performScrollTo().assertExists().performClick()
                waitForIdle()
                assertEquals(1, openedBrowsingSettings)

                // 在线服务 API Key 弹窗不展示「允许空 API Key」。
                onNodeWithText("API Key").performScrollTo().performClick()
                waitForIdle()
                onNodeWithText("允许空 API Key").assertDoesNotExist()
                onNodeWithText("取消").performClick()
                waitForIdle()

                // 切换为局域网地址后，先填写密钥再勾选「允许空 API Key」，应立即清空并禁用输入框。
                onNodeWithText("接口地址").performScrollTo().performClick()
                onNode(hasSetTextAction()).performTextReplacement("http://192.168.1.20:11434/v1")
                onNodeWithText("保存").performClick()
                waitForIdle()

                val textField = SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)
                onNodeWithText("API Key").performScrollTo().performClick()
                waitForIdle()
                onNode(textField).assertIsEnabled().performTextReplacement("lan-secret")
                onNodeWithText("允许空 API Key").assertExists().performClick()
                waitForIdle()
                onNode(textField).assertIsNotEnabled().assert(hasText(""))
                onNodeWithText("保存").performClick()
                waitForIdle()

                assertTrue(config.allowEmptyApiKey)
                assertEquals("", config.apiKey)
                onNodeWithText("已允许空 API Key").performScrollTo().assertExists()

                // 再次打开弹窗时输入框保持禁用且为空，取消勾选后恢复可编辑。
                onNodeWithText("API Key").performScrollTo().performClick()
                waitForIdle()
                onNode(textField).assertIsNotEnabled().assert(hasText(""))
                onNodeWithText("允许空 API Key").performClick()
                waitForIdle()
                onNode(textField).assertIsEnabled()
                onNodeWithText("取消").performClick()
                waitForIdle()

                // 切回在线地址后自动重置 allowEmptyApiKey。
                onNodeWithText("接口地址").performScrollTo().performClick()
                onNode(hasSetTextAction()).performTextReplacement("https://api.openai.com/v1")
                onNodeWithText("保存").performClick()
                waitForIdle()

                assertFalse(config.allowEmptyApiKey)
            }
        } finally {
            Locale.setDefault(previousLocale)
        }
    }
}
