package com.mrl.pixiv

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import com.mrl.pixiv.common.compose.LocalSharedTransitionScope
import com.mrl.pixiv.common.compose.navigationSharedImage
import com.mrl.pixiv.common.router.MainPage
import com.mrl.pixiv.common.router.PictureImageKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.MainCoroutineDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.io.File
import javax.imageio.ImageIO
import javax.swing.SwingUtilities
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** 主页面自带导航后，列表封面仍需与作品详情页的图片匹配，打开和返回详情时都播放共享元素过渡。 */
@OptIn(ExperimentalTestApi::class, ExperimentalSharedTransitionApi::class, ExperimentalCoroutinesApi::class)
class MainSharedElementTest {
    // 主页面内容的生命周期需要在主线程更新。
    private object SwingMainDispatcher : MainCoroutineDispatcher() {
        override val immediate: MainCoroutineDispatcher get() = this
        override fun isDispatchNeeded(context: CoroutineContext): Boolean =
            !SwingUtilities.isEventDispatchThread()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            SwingUtilities.invokeLater(block)
        }
    }

    @Test
    fun coverMorphsWithoutMainNavigation() = assertCoverMorphs("plain", layoutType = null)

    @Test
    fun coverMorphsBesideTheRail() =
        assertCoverMorphs("rail", NavigationSuiteType.WideNavigationRailCollapsed)

    @Test
    fun coverMorphsAboveTheFixedBottomBar() =
        assertCoverMorphs("bottom-bar", NavigationSuiteType.ShortNavigationBarCompact)

    @Test
    fun coverMorphsUnderTheFloatingBar() = assertCoverMorphs(
        "floating-bar",
        NavigationSuiteType.ShortNavigationBarCompact,
        useLiquidGlassNavigation = true,
    )

    private fun assertCoverMorphs(
        name: String,
        layoutType: NavigationSuiteType?,
        useLiquidGlassNavigation: Boolean = false,
    ) = withSwingMain {
        runDesktopComposeUiTest(width = 900, height = 700, testTimeout = 30.seconds) {
            checkCoverMorphs(name, layoutType, useLiquidGlassNavigation)
        }
    }

    private inline fun withSwingMain(block: () -> Unit) {
        Dispatchers.setMain(SwingMainDispatcher)
        try {
            block()
        } finally {
            Dispatchers.resetMain()
        }
    }

    private fun DesktopComposeUiTest.checkCoverMorphs(
        name: String,
        layoutType: NavigationSuiteType?,
        useLiquidGlassNavigation: Boolean,
    ) {
        val key = PictureImageKey(entryId = "main", slot = "latest-trending:0", illustId = 1L)
        var showDetail by mutableStateOf(false)
        var transitionScope: SharedTransitionScope? = null
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                MaterialTheme {
                    SharedTransitionLayout(Modifier.fillMaxSize()) {
                        transitionScope = this
                        CompositionLocalProvider(LocalSharedTransitionScope provides this) {
                            // 与 NavDisplay 一样，为每个页面提供导航动画作用域。
                            AnimatedContent(
                                targetState = showDetail,
                                transitionSpec = { fadeIn(tween(600)) togetherWith fadeOut(tween(600)) },
                            ) { detail ->
                                CompositionLocalProvider(LocalNavAnimatedContentScope provides this) {
                                    if (detail) {
                                        Cover(key, offset = 420, size = 400)
                                    } else if (layoutType == null) {
                                        Cover(key, offset = 140, size = 120)
                                    } else {
                                        MainNavigationLayout(
                                            selectedPage = MainPage.Latest,
                                            hasNewVersion = false,
                                            layoutType = layoutType,
                                            useLiquidGlassNavigation = useLiquidGlassNavigation,
                                            onSelectPage = {},
                                        ) {
                                            MainPageContent(selectedPage = MainPage.Latest, usePager = true) {
                                                Cover(key, offset = 40, size = 120)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        waitForIdle()

        fun morphsWhen(target: Boolean, image: String): Boolean {
            mainClock.autoAdvance = false
            showDetail = target
            var morphed = false
            repeat(20) { frame ->
                mainClock.advanceTimeByFrame()
                waitForIdle()
                if (frame == 8) writeImage(image)
                morphed = morphed || transitionScope?.isTransitionActive == true
            }
            mainClock.autoAdvance = true
            waitForIdle()
            return morphed
        }
        assertTrue(morphsWhen(true, "$name-open.png"), "$name：打开详情时封面应播放共享元素过渡")
        assertTrue(morphsWhen(false, "$name-return.png"), "$name：返回列表时封面应播放共享元素过渡")
    }

    @Composable
    private fun Cover(key: PictureImageKey, offset: Int, size: Int) {
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier.offset(offset.dp, offset.dp)
                    .size(size.dp)
                    .navigationSharedImage(key)
                    .background(Color.Red)
            )
        }
    }

    private fun DesktopComposeUiTest.writeImage(name: String) {
        val directory = File("build/reports/main-shared-element").apply { mkdirs() }
        ImageIO.write(captureToImage().toAwtImage(), "png", File(directory, name))
    }
}
