package com.mrl.pixiv

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.layout.LocalMainNavigationBottomInset
import com.mrl.pixiv.common.compose.layout.PaneHost
import com.mrl.pixiv.common.compose.layout.PaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneRole
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastMedium
import com.mrl.pixiv.common.router.Destination
import com.mrl.pixiv.common.router.MainPage
import androidx.compose.ui.unit.DpSize
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** 导航属于主页面：侧栏和固定底栏只占用主页面自身的空间，浮动底栏覆盖在主页面内容上。 */
@OptIn(ExperimentalTestApi::class)
class MainNavigationLayoutTest {
    @Test
    fun railSitsBesideTheMainContent() = runDesktopComposeUiTest(
        width = 1200,
        height = 800,
        testTimeout = 30.seconds,
    ) {
        var selected: MainPage? = null
        var baseline = 0.dp
        setMainNavigation(
            layoutType = NavigationSuiteType.WideNavigationRailCollapsed,
            onSelectPage = { selected = it },
            onBaseline = { baseline = it },
        )
        writeImage("rail.png")

        val root = onRoot().fetchSemanticsNode().boundsInRoot
        val content = onNodeWithTag("content").fetchSemanticsNode().boundsInRoot
        val items = navigationItemBounds().sortedBy { it.top }
        assertEquals(5, items.size)
        assertTrue(content.left >= items.maxOf { it.right }, "内容位于侧栏右侧")
        assertEquals(root.right, content.right)
        assertEquals(root.height, content.height)
        assertEquals(Dp.Unspecified, baseline, "侧栏模式下列表使用系统导航栏留白")

        onRoot().performTouchInput { click(items[1].center) }
        runOnIdle { assertEquals(MainPage.Ranking, selected) }
    }

    @Test
    fun fixedBottomBarSitsBelowTheMainContent() = runDesktopComposeUiTest(
        width = 412,
        height = 915,
        testTimeout = 30.seconds,
    ) {
        var selected: MainPage? = null
        var baseline = Dp.Unspecified
        setMainNavigation(
            layoutType = NavigationSuiteType.ShortNavigationBarCompact,
            onSelectPage = { selected = it },
            onBaseline = { baseline = it },
        )
        writeImage("bottom-bar.png")

        val root = onRoot().fetchSemanticsNode().boundsInRoot
        val content = onNodeWithTag("content").fetchSemanticsNode().boundsInRoot
        val items = navigationItemBounds().sortedBy { it.left }
        assertEquals(5, items.size)
        assertTrue(content.bottom <= items.minOf { it.top }, "内容位于底栏上方")
        assertEquals(root.width, content.width)
        assertEquals(0.dp, baseline, "固定底栏已让出位置，列表无需额外留白")

        onRoot().performTouchInput { click(items[4].center) }
        runOnIdle { assertEquals(MainPage.Profile, selected) }
    }

    @Test
    fun floatingBarOverlaysTheMainContentAndReportsItsBaseline() = runDesktopComposeUiTest(
        width = 412,
        height = 915,
        testTimeout = 30.seconds,
    ) {
        var baseline = Dp.Unspecified
        setMainNavigation(
            layoutType = NavigationSuiteType.ShortNavigationBarCompact,
            useLiquidGlassNavigation = true,
            onBaseline = { baseline = it },
        )
        writeImage("floating-bar.png")

        val root = onRoot().fetchSemanticsNode().boundsInRoot
        assertEquals(root, onNodeWithTag("content").fetchSemanticsNode().boundsInRoot, "内容延伸到浮动底栏下方")
        runOnIdle { assertTrue(baseline > 0.dp, "列表按浮动底栏高度留白") }
    }

    @Test
    fun railPaneLayoutSubtractsRailWidthAndPreservesActiveDetail() = runDesktopComposeUiTest(
        width = 640,
        height = 800,
        testTimeout = 30.seconds,
    ) {
        var contentPane: PaneLayoutInfo? = null
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                MaterialTheme {
                    PaneHost(
                        role = PaneRole.Source,
                        isSplit = true,
                        sizeProvider = { DpSize(640.dp, 800.dp) },
                        activeDetailPayloads = listOf(Destination.About, Destination.AppLog),
                    ) {
                        MainNavigationLayout(
                            selectedPage = MainPage.Profile,
                            hasNewVersion = false,
                            layoutType = NavigationSuiteType.WideNavigationRailCollapsed,
                            useLiquidGlassNavigation = false,
                            onSelectPage = {},
                        ) {
                            contentPane = currentPaneLayoutInfo()
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("content"),
                            )
                        }
                    }
                }
            }
        }

        val contentBounds = onNodeWithTag("content").fetchSemanticsNode().boundsInRoot
        runOnIdle {
            val pane = requireNotNull(contentPane)
            // 扣除侧栏后实际内容区宽应与实测内容宽度一致且 < 600dp（回退 Compact）。
            assertEquals(contentBounds.width.dp, pane.size.width)
            assertTrue(pane.size.width < 600.dp, "扣除侧栏后内容窗格应小于 600dp，实际为 ${pane.size.width}")
            assertEquals(false, pane.sizeClass.isWidthAtLeastMedium)
            assertEquals(PaneRole.Source, pane.role)
            assertEquals(true, pane.isSplit)
            assertEquals(Destination.About, pane.activeDetailRoot)
            assertEquals(Destination.AppLog, pane.activeDetailTop)
        }
    }

    private fun DesktopComposeUiTest.setMainNavigation(
        layoutType: NavigationSuiteType,
        useLiquidGlassNavigation: Boolean = false,
        onSelectPage: (MainPage) -> Unit = {},
        onBaseline: (Dp) -> Unit,
    ) {
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                MaterialTheme {
                    MainNavigationLayout(
                        selectedPage = MainPage.Home,
                        hasNewVersion = false,
                        layoutType = layoutType,
                        useLiquidGlassNavigation = useLiquidGlassNavigation,
                        onSelectPage = onSelectPage,
                    ) {
                        onBaseline(LocalMainNavigationBottomInset.current)
                        Box(Modifier.fillMaxSize().testTag("content"))
                    }
                }
            }
        }
    }

    private fun DesktopComposeUiTest.navigationItemBounds(): List<Rect> =
        onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected))
            .fetchSemanticsNodes()
            .map { it.boundsInRoot }

    private fun DesktopComposeUiTest.writeImage(name: String) {
        val directory = File("build/reports/main-navigation").apply { mkdirs() }
        ImageIO.write(captureToImage().toAwtImage(), "png", File(directory, name))
    }
}
