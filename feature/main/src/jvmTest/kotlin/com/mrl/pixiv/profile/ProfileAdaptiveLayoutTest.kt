package com.mrl.pixiv.profile

import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import com.mrl.pixiv.MainNavigationLayout
import com.mrl.pixiv.common.compose.layout.LocalPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneHost
import com.mrl.pixiv.common.compose.layout.PaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneRole
import com.mrl.pixiv.common.data.User
import com.mrl.pixiv.common.data.setting.SettingTheme
import com.mrl.pixiv.common.router.Destination
import com.mrl.pixiv.common.router.MainPage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * 验证「我的」页基于实际内容窗格宽度的单/双列响应与双栏左栏选中高亮状态。
 */
@OptIn(ExperimentalTestApi::class)
class ProfileAdaptiveLayoutTest {
    private val sampleUser = User(
        id = 10086L,
        name = "TestArtist",
    )

    @Test
    fun wideContentUsesCenteredTwoColumnsAndNarrowSplitPaneFallsBackToSingleColumn() =
        runDesktopComposeUiTest(width = 1200, height = 800, testTimeout = 30.seconds) {
            var paneSize by mutableStateOf(DpSize(1200.dp, 800.dp))
            var isSplit by mutableStateOf(false)

            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialExpressiveTheme {
                        PaneHost(
                            role = if (isSplit) PaneRole.Source else PaneRole.Single,
                            isSplit = isSplit,
                            sizeProvider = { paneSize },
                        ) {
                            MainNavigationLayout(
                                selectedPage = MainPage.Profile,
                                hasNewVersion = false,
                                layoutType = NavigationSuiteType.WideNavigationRailCollapsed,
                                useLiquidGlassNavigation = false,
                                onSelectPage = {},
                            ) {
                                ProfileContent(
                                    user = sampleUser,
                                    currentTheme = SettingTheme.SYSTEM.name,
                                    hasNewVersion = false,
                                    onProfile = {},
                                    onFollowing = {},
                                    onFollowers = {},
                                    onCollection = {},
                                    onReading = {},
                                    onHistory = {},
                                    onDownloads = {},
                                    onStatistics = {},
                                    onNotifications = {},
                                    onSettings = {},
                                    onAbout = {},
                                    onChangeTheme = {},
                                )
                            }
                        }
                    }
                }
            }

            // 1200dp 单栏扣除 96dp 侧栏后内容区约 1104dp >= 600dp：居中双列，每列上限 420dp。
            val wideIdentity = onNodeWithTag("profile_identity_column").getUnclippedBoundsInRoot()
            val wideMenus = onNodeWithTag("profile_menus_column").getUnclippedBoundsInRoot()
            assertEquals(wideIdentity.top, wideMenus.top, "宽内容区两列应顶部对齐并排")
            assertTrue(wideMenus.left > wideIdentity.right, "菜单列应位于资料列右侧")
            assertTrue(wideIdentity.right - wideIdentity.left <= 420.dp, "左列宽度不应超过 420dp")
            assertTrue(wideMenus.right - wideMenus.left <= 420.dp, "右列宽度不应超过 420dp")

            // 模拟 Main | Detail 双栏左栏宽 640dp（扣除 96dp 侧栏后实际内容区 < 600dp）：必须回退单列。
            runOnIdle {
                paneSize = DpSize(640.dp, 800.dp)
                isSplit = true
            }
            waitForIdle()
            val narrowIdentity = onNodeWithTag("profile_identity_column").getUnclippedBoundsInRoot()
            val narrowMenus = onNodeWithTag("profile_menus_column").getUnclippedBoundsInRoot()
            assertTrue(
                narrowMenus.top >= narrowIdentity.bottom,
                "双栏左栏内容区小于 600dp 时应回退单列：menus.top=${narrowMenus.top}, identity.bottom=${narrowIdentity.bottom}",
            )
            assertEquals(narrowIdentity.left, narrowMenus.left, "单列模式下资料卡与菜单左缘应对齐")
        }

    @Test
    fun splitDetailBranchHighlightsMatchingProfileEntryAndClearsWhenClosed() =
        runDesktopComposeUiTest(width = 720, height = 800, testTimeout = 30.seconds) {
            var paneInfo by mutableStateOf(
                PaneLayoutInfo(
                    size = DpSize(720.dp, 800.dp),
                    role = PaneRole.Source,
                    isSplit = true,
                    activeDetailPayloads = listOf(Destination.ProfileDetail(sampleUser.id)),
                )
            )

            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalPaneLayoutInfo provides paneInfo,
                ) {
                    MaterialExpressiveTheme {
                        ProfileContent(
                            user = sampleUser,
                            currentTheme = SettingTheme.SYSTEM.name,
                            hasNewVersion = false,
                            onProfile = {},
                            onFollowing = {},
                            onFollowers = {},
                            onCollection = {},
                            onReading = {},
                            onHistory = {},
                            onDownloads = {},
                            onStatistics = {},
                            onNotifications = {},
                            onSettings = {},
                            onAbout = {},
                            onChangeTheme = {},
                        )
                    }
                }
            }

            val aboutRow = isSelectable() and (hasText("关于") or hasText("About"))

            // 1. 右栏打开本人主页：高亮个人资料卡，「关于」不高亮。
            onNodeWithTag("profile_identity_card").assertIsSelected()
            onNode(aboutRow).assertIsNotSelected()

            // 2. 右栏打开 About 并继续下钻至 AppLog：根路由仍为 About，「关于」保持高亮。
            runOnIdle {
                paneInfo = PaneLayoutInfo(
                    size = DpSize(720.dp, 800.dp),
                    role = PaneRole.Source,
                    isSplit = true,
                    activeDetailPayloads = listOf(Destination.About, Destination.AppLog),
                )
            }
            waitForIdle()
            onNodeWithTag("profile_identity_card").assertIsNotSelected()
            onNode(aboutRow).assertIsSelected()

            // 3. 退出分栏或窗口缩窄回退单栏：自动取消全部高亮。
            runOnIdle {
                paneInfo = PaneLayoutInfo(
                    size = DpSize(390.dp, 800.dp),
                    role = PaneRole.Single,
                    isSplit = false,
                    activeDetailPayloads = emptyList(),
                )
            }
            waitForIdle()
            onNodeWithTag("profile_identity_card").assertIsNotSelected()
            onNode(aboutRow).assertIsNotSelected()
        }
}
