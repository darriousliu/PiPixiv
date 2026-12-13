package com.mrl.pixiv.setting.ai

import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import com.mrl.pixiv.common.ai.AiGatewayPresetId
import com.mrl.pixiv.common.ai.AiServicePresets
import com.mrl.pixiv.common.ai.discovery.AiGatewayScope
import com.mrl.pixiv.common.ai.discovery.AiLanScanProgress
import com.mrl.pixiv.common.ai.discovery.DiscoveredAiGateway
import com.mrl.pixiv.common.data.setting.AiProvider
import com.mrl.pixiv.common.data.setting.AiTranslationConfig
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalTestApi::class)
class AiServicePresetSettingTest {
    @Test
    fun desktopOnlyShowsRunningLocalGatewaysBeforeLanAndMobileHidesLocal() {
        val previousLocale = Locale.getDefault()
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        try {
            runDesktopComposeUiTest(width = 420, height = 800, testTimeout = 30.seconds) {
                var isDesktop by mutableStateOf(true)
                val magpiePreset = AiServicePresets.gatewayPresetById(AiGatewayPresetId.MAGPIE)
                var runningLocal by mutableStateOf(
                    listOf(
                        DiscoveredAiGateway(
                            gateway = magpiePreset,
                            host = "127.0.0.1",
                            port = 3425,
                            scope = AiGatewayScope.LOCAL,
                            endpoint = "http://127.0.0.1:3425/v1",
                            requiresAuth = false,
                        )
                    )
                )
                setContent {
                    MaterialExpressiveTheme {
                        AiServicePresetSheetContent(
                            currentConfig = AiTranslationConfig(provider = AiProvider.OPENAI),
                            isDesktop = isDesktop,
                            localRunningGateways = runningLocal,
                            isProbingLocal = false,
                            lanProgress = AiLanScanProgress(),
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
}
