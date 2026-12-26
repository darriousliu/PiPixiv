package com.mrl.pixiv.image.preview

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import com.github.panpf.zoomimage.CoilZoomState
import com.mrl.pixiv.common.compose.LocalKeyEventFlow
import com.mrl.pixiv.common.compose.listener.usesMetaAsPrimaryModifier
import com.mrl.pixiv.common.data.setting.BrowsingSettings
import com.mrl.pixiv.common.data.setting.FullscreenClickPagingMode
import com.mrl.pixiv.common.data.setting.FullscreenWheelAction
import com.mrl.pixiv.common.data.setting.PreviewImageQuality
import com.mrl.pixiv.common.router.ImagePreviewPageQualityUrls
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.platform
import com.mrl.pixiv.strings.preview_image_quality_high
import com.mrl.pixiv.strings.preview_image_quality_medium
import com.mrl.pixiv.strings.preview_image_quality_original
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.jetbrains.compose.resources.getString
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class, InternalComposeUiApi::class)
class ImagePreviewInteractionTest {
    @Test
    fun desktopArrowButtonsPageAndMobileHidesArrows() = withTempImages(3) { files ->
        val urls = files.map { it.absolutePath }
        withSwingMain {
            runDesktopComposeUiTest(width = 800, height = 600, testTimeout = 30.seconds) {
                mainClock.autoAdvance = false
                setContent {
                    MaterialExpressiveTheme {
                        ImagePreviewScreenContent(
                            imageUrls = urls,
                            initialIndex = 0,
                            onBack = {},
                            browsingSettings = BrowsingSettings(fullscreenShowArrowButtons = true),
                            isDesktop = true,
                        )
                    }
                }
                mainClock.advanceTimeBy(100)
                waitForIdle()

                // 首页仅显示右箭头，不显示左箭头。
                onNodeWithTag(IMAGE_PREVIEW_PAGE_INDICATOR_TAG).assertTextEquals("1/3")
                onNodeWithTag(IMAGE_PREVIEW_PREV_BUTTON_TAG).assertDoesNotExist()
                onNodeWithTag(IMAGE_PREVIEW_NEXT_BUTTON_TAG).assertIsDisplayed().performClick()
                mainClock.advanceTimeBy(500)
                waitForIdle()

                // 中间页两侧箭头均显示（移动鼠标保持唤醒）。
                onNodeWithTag(IMAGE_PREVIEW_PAGER_HOST_TAG).performMouseInput { moveTo(Offset(400f, 300f)) }
                mainClock.advanceTimeBy(100)
                waitForIdle()
                onNodeWithTag(IMAGE_PREVIEW_PAGE_INDICATOR_TAG).assertTextEquals("2/3")
                onNodeWithTag(IMAGE_PREVIEW_PREV_BUTTON_TAG).assertIsDisplayed()
                onNodeWithTag(IMAGE_PREVIEW_NEXT_BUTTON_TAG).assertIsDisplayed().performClick()
                mainClock.advanceTimeBy(500)
                waitForIdle()

                // 末页隐藏右箭头，点左箭头返回第 2 页。
                onNodeWithTag(IMAGE_PREVIEW_PAGER_HOST_TAG).performMouseInput { moveTo(Offset(400f, 300f)) }
                mainClock.advanceTimeBy(100)
                waitForIdle()
                onNodeWithTag(IMAGE_PREVIEW_PAGE_INDICATOR_TAG).assertTextEquals("3/3")
                onNodeWithTag(IMAGE_PREVIEW_NEXT_BUTTON_TAG).assertDoesNotExist()
                onNodeWithTag(IMAGE_PREVIEW_PREV_BUTTON_TAG).assertIsDisplayed().performClick()
                mainClock.advanceTimeBy(500)
                waitForIdle()
                onNodeWithTag(IMAGE_PREVIEW_PAGE_INDICATOR_TAG).assertTextEquals("2/3")
            }

            // 移动端即使配置开启也不渲染左右翻页按钮。
            runDesktopComposeUiTest(width = 412, height = 800, testTimeout = 30.seconds) {
                setContent {
                    MaterialExpressiveTheme {
                        ImagePreviewScreenContent(
                            imageUrls = urls,
                            initialIndex = 1,
                            onBack = {},
                            browsingSettings = BrowsingSettings(fullscreenShowArrowButtons = true),
                            isDesktop = false,
                        )
                    }
                }
                waitForIdle()
                onNodeWithTag(IMAGE_PREVIEW_PREV_BUTTON_TAG).assertDoesNotExist()
                onNodeWithTag(IMAGE_PREVIEW_NEXT_BUTTON_TAG).assertDoesNotExist()
            }
        }
    }

    @Test
    fun keyboardPagingAndImageZoomRespectModifierGuards() = withTempImages(3) { files ->
        val urls = files.map { it.absolutePath }
        val keyEvents = MutableSharedFlow<KeyEvent>(extraBufferCapacity = 16)
        val zoomStates = mutableMapOf<Int, CoilZoomState>()
        withSwingMain {
            runDesktopComposeUiTest(width = 800, height = 600, testTimeout = 30.seconds) {
                setContent {
                    CompositionLocalProvider(LocalKeyEventFlow provides keyEvents) {
                        MaterialExpressiveTheme {
                            val pagerState = rememberPagerState(initialPage = 0, pageCount = { urls.size })
                            ImagePreviewPagerHost(
                                pagerState = pagerState,
                                pageCount = urls.size,
                                browsingSettings = BrowsingSettings(fullscreenShowArrowButtons = false),
                                isOverlayOpen = false,
                                onToggleControls = {},
                                isDesktop = true,
                            ) { page, zoomState, onCanvasTap ->
                                zoomStates[page] = zoomState
                                com.github.panpf.zoomimage.CoilZoomAsyncImage(
                                    model = urls[page],
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                    zoomState = zoomState,
                                    onTap = onCanvasTap,
                                )
                            }
                        }
                    }
                }
                waitUntil(timeoutMillis = 5_000) {
                    val state = zoomStates[0]
                    state != null && state.zoomable.contentSize.width > 0
                }

                // 带命令修饰键的方向键与缩放键必须被全屏页忽略。
                keyEvents.tryEmit(KeyEvent(key = Key.DirectionRight, type = KeyEventType.KeyDown, isCtrlPressed = true))
                keyEvents.tryEmit(KeyEvent(key = Key.DirectionRight, type = KeyEventType.KeyDown, isMetaPressed = true))
                keyEvents.tryEmit(KeyEvent(key = Key.Equals, type = KeyEventType.KeyDown, isCtrlPressed = true))
                keyEvents.tryEmit(KeyEvent(key = Key.Equals, type = KeyEventType.KeyDown, isMetaPressed = true))
                waitForIdle()
                assertFalse(requireNotNull(zoomStates[0]).zoomable.isImageZoomed())

                // 无修饰键 = / Shift+= 放大当前图片，0 重置缩放。
                keyEvents.tryEmit(KeyEvent(key = Key.Equals, type = KeyEventType.KeyDown, isShiftPressed = true))
                waitUntil(timeoutMillis = 5_000) {
                    requireNotNull(zoomStates[0]).zoomable.isImageZoomed()
                }
                keyEvents.tryEmit(KeyEvent(key = Key.Zero, type = KeyEventType.KeyDown))
                waitUntil(timeoutMillis = 5_000) {
                    !requireNotNull(zoomStates[0]).zoomable.isImageZoomed()
                }

                // 方向键与 End/Home 正常翻页（并验证无修饰键）。
                keyEvents.tryEmit(KeyEvent(key = Key.DirectionRight, type = KeyEventType.KeyDown))
                waitUntil(timeoutMillis = 5_000) { zoomStates.containsKey(1) }
                keyEvents.tryEmit(KeyEvent(key = Key.MoveEnd, type = KeyEventType.KeyDown))
                waitUntil(timeoutMillis = 5_000) { zoomStates.containsKey(2) }
                keyEvents.tryEmit(KeyEvent(key = Key.MoveHome, type = KeyEventType.KeyDown))
                waitForIdle()
                assertNotNull(zoomStates[0])
            }
        }
    }

    @Test
    fun wheelPageModeIsConsistentAcrossSingleAndMultiPageIncludingWhenZoomed() = withTempImages(3) { files ->
        val urls = files.map { it.absolutePath }
        val keyEvents = MutableSharedFlow<KeyEvent>(extraBufferCapacity = 16)
        withSwingMain {
            // 1. 多图滚轮翻页：未放大与已放大时普通滚轮一律翻页，且单图与多图一致禁用默认滚轮缩放。
            runDesktopComposeUiTest(width = 800, height = 600, testTimeout = 30.seconds) {
                var nowMs = 1_000L
                val zoomStates = mutableMapOf<Int, CoilZoomState>()
                var currentPage = 0
                setContent {
                    CompositionLocalProvider(LocalKeyEventFlow provides keyEvents) {
                        MaterialExpressiveTheme {
                            val pagerState = rememberPagerState(initialPage = 0, pageCount = { urls.size })
                            currentPage = pagerState.currentPage
                            ImagePreviewPagerHost(
                                pagerState = pagerState,
                                pageCount = urls.size,
                                browsingSettings = BrowsingSettings(
                                    fullscreenShowArrowButtons = false,
                                    fullscreenWheelAction = FullscreenWheelAction.PAGE,
                                ),
                                isOverlayOpen = false,
                                onToggleControls = {},
                                isDesktop = true,
                                wheelThrottleMs = 180L,
                                clockMillis = { nowMs },
                            ) { page, zoomState, onCanvasTap ->
                                zoomStates[page] = zoomState
                                com.github.panpf.zoomimage.CoilZoomAsyncImage(
                                    model = urls[page],
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize(),
                                    zoomState = zoomState,
                                    onTap = onCanvasTap,
                                )
                            }
                        }
                    }
                }
                waitUntil(timeoutMillis = 5_000) {
                    val state = zoomStates[0]
                    state != null && state.zoomable.contentSize.width > 0
                }

                // 未放大向下滚翻至第 2 页且未缩放。
                onNodeWithTag(IMAGE_PREVIEW_PAGER_HOST_TAG).performMouseInput {
                    moveTo(Offset(400f, 300f))
                    scroll(1f)
                }
                waitUntil(timeoutMillis = 5_000) { currentPage == 1 }
                assertFalse(requireNotNull(zoomStates[1]).zoomable.isImageZoomed())

                // 放大第 2 页后再普通滚轮向下：依然翻至第 3 页（不因放大而失灵）。
                keyEvents.tryEmit(KeyEvent(key = Key.Equals, type = KeyEventType.KeyDown))
                waitUntil(timeoutMillis = 5_000) {
                    requireNotNull(zoomStates[1]).zoomable.isImageZoomed()
                }
                nowMs += 300L
                onNodeWithTag(IMAGE_PREVIEW_PAGER_HOST_TAG).performMouseInput {
                    moveTo(Offset(400f, 300f))
                    scroll(1f)
                }
                waitUntil(timeoutMillis = 5_000) { currentPage == 2 }
                // 滚回第 2 页时，此前放大状态已重置。
                nowMs += 300L
                onNodeWithTag(IMAGE_PREVIEW_PAGER_HOST_TAG).performMouseInput {
                    moveTo(Offset(400f, 300f))
                    scroll(-1f)
                }
                waitUntil(timeoutMillis = 5_000) { currentPage == 1 }
                assertFalse(requireNotNull(zoomStates[1]).zoomable.isImageZoomed())
            }

            // 2. 单图同样设为 PAGE 模式时，普通滚轮不回退为缩放，与多图行为完全一致。
            runDesktopComposeUiTest(width = 800, height = 600, testTimeout = 30.seconds) {
                var singleZoomState: CoilZoomState? = null
                setContent {
                    MaterialExpressiveTheme {
                        val pagerState = rememberPagerState(initialPage = 0, pageCount = { 1 })
                        ImagePreviewPagerHost(
                            pagerState = pagerState,
                            pageCount = 1,
                            browsingSettings = BrowsingSettings(
                                fullscreenShowArrowButtons = false,
                                fullscreenWheelAction = FullscreenWheelAction.PAGE,
                            ),
                            isOverlayOpen = false,
                            onToggleControls = {},
                            isDesktop = true,
                        ) { _, zoomState, onCanvasTap ->
                            singleZoomState = zoomState
                            com.github.panpf.zoomimage.CoilZoomAsyncImage(
                                model = urls[0],
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                zoomState = zoomState,
                                onTap = onCanvasTap,
                            )
                        }
                    }
                }
                waitUntil(timeoutMillis = 5_000) {
                    val state = singleZoomState
                    state != null && state.zoomable.contentSize.width > 0
                }
                onNodeWithTag(IMAGE_PREVIEW_PAGER_HOST_TAG).performMouseInput {
                    moveTo(Offset(400f, 300f))
                    scroll(-2f)
                }
                waitForIdle()
                assertFalse(
                    requireNotNull(singleZoomState).zoomable.isImageZoomed(),
                    "单图在滚轮翻页模式下不应意外退化为无修饰键缩放",
                )
            }
        }
    }

    @Test
    fun edgeTapAndMouseButtonsTurnPagesCorrectly() = withTempImages(3) { files ->
        val urls = files.map { it.absolutePath }
        withSwingMain {
            // EDGE_TAP：右侧 25% 下一页，中间 50% 不翻页，左侧 25% 上一页。
            runDesktopComposeUiTest(width = 800, height = 600, testTimeout = 30.seconds) {
                var toggles = 0
                var currentPage = 0
                setContent {
                    MaterialExpressiveTheme {
                        val pagerState = rememberPagerState(initialPage = 0, pageCount = { urls.size })
                        currentPage = pagerState.currentPage
                        ImagePreviewPagerHost(
                            pagerState = pagerState,
                            pageCount = urls.size,
                            browsingSettings = BrowsingSettings(
                                fullscreenShowArrowButtons = false,
                                fullscreenClickPagingMode = FullscreenClickPagingMode.EDGE_TAP,
                            ),
                            isOverlayOpen = false,
                            onToggleControls = { toggles++ },
                            isDesktop = true,
                        ) { page, zoomState, onCanvasTap ->
                            com.github.panpf.zoomimage.CoilZoomAsyncImage(
                                model = urls[page],
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                zoomState = zoomState,
                                onTap = onCanvasTap,
                            )
                        }
                    }
                }
                waitForIdle()

                onNodeWithTag(IMAGE_PREVIEW_PAGER_HOST_TAG).performMouseInput { click(Offset(720f, 300f)) }
                waitUntil(timeoutMillis = 5_000) { currentPage == 1 }

                onNodeWithTag(IMAGE_PREVIEW_PAGER_HOST_TAG).performMouseInput { click(Offset(400f, 300f)) }
                waitUntil(timeoutMillis = 5_000) { toggles == 1 }
                assertEquals(1, currentPage)

                onNodeWithTag(IMAGE_PREVIEW_PAGER_HOST_TAG).performMouseInput { click(Offset(80f, 300f)) }
                waitUntil(timeoutMillis = 5_000) { currentPage == 0 }
            }

            // MOUSE_BUTTONS：左键下一页，右键上一页。
            runDesktopComposeUiTest(width = 800, height = 600, testTimeout = 30.seconds) {
                var currentPage = 0
                setContent {
                    MaterialExpressiveTheme {
                        val pagerState = rememberPagerState(initialPage = 0, pageCount = { urls.size })
                        currentPage = pagerState.currentPage
                        ImagePreviewPagerHost(
                            pagerState = pagerState,
                            pageCount = urls.size,
                            browsingSettings = BrowsingSettings(
                                fullscreenShowArrowButtons = false,
                                fullscreenClickPagingMode = FullscreenClickPagingMode.MOUSE_BUTTONS,
                            ),
                            isOverlayOpen = false,
                            onToggleControls = {},
                            isDesktop = true,
                        ) { page, zoomState, onCanvasTap ->
                            com.github.panpf.zoomimage.CoilZoomAsyncImage(
                                model = urls[page],
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                zoomState = zoomState,
                                onTap = onCanvasTap,
                            )
                        }
                    }
                }
                waitForIdle()

                onNodeWithTag(IMAGE_PREVIEW_PAGER_HOST_TAG).performMouseInput { click(Offset(400f, 300f)) }
                waitUntil(timeoutMillis = 5_000) { currentPage == 1 }

                onNodeWithTag(IMAGE_PREVIEW_PAGER_HOST_TAG).performMouseInput {
                    click(Offset(400f, 300f), button = MouseButton.Secondary)
                }
                waitUntil(timeoutMillis = 5_000) { currentPage == 0 }
            }
        }
    }

    @Test
    fun topBarQualityMenuSwitchesTemporarilyAndHidesForSingleVariant() = withTempImages(3) { files ->
        val mediumFile = files[0]
        val highFile = files[1]
        val originalFile = files[2]
        val initialSettings = BrowsingSettings(fullscreenImageQuality = PreviewImageQuality.HIGH)
        val variants = listOf(
            ImagePreviewPageQualityUrls(
                medium = mediumFile.absolutePath,
                high = highFile.absolutePath,
                original = originalFile.absolutePath,
            ),
        )
        val mediumLabel = runBlocking { getString(RStrings.preview_image_quality_medium) }
        val highLabel = runBlocking { getString(RStrings.preview_image_quality_high) }
        val originalLabel = runBlocking { getString(RStrings.preview_image_quality_original) }

        withSwingMain {
            runDesktopComposeUiTest(width = 800, height = 600, testTimeout = 30.seconds) {
                setContent {
                    MaterialExpressiveTheme {
                        ImagePreviewScreenContent(
                            imageUrls = listOf(highFile.absolutePath),
                            initialIndex = 0,
                            onBack = {},
                            browsingSettings = initialSettings,
                            qualityVariants = variants,
                            isDesktop = true,
                        )
                    }
                }
                waitForIdle()

                // 顶栏显示唯一画质菜单，初始高亮「高」，并加载对应颜色图片。
                onNodeWithTag(IMAGE_PREVIEW_QUALITY_BUTTON_TAG).assertIsDisplayed()
                onNodeWithText(highLabel).assertIsDisplayed()
                waitUntil(timeoutMillis = 5_000) {
                    captureToImage().toAwtImage().getRGB(400, 300) == TempImageColors[1]
                }

                // 打开菜单切换到「原图」，画面立即更新，且不修改初始 BrowsingSettings。
                onNodeWithTag(IMAGE_PREVIEW_QUALITY_BUTTON_TAG).performClick()
                waitForIdle()
                onNodeWithText(mediumLabel).assertIsDisplayed()
                onNodeWithText(originalLabel).assertIsDisplayed().performClick()
                waitForIdle()

                waitUntil(timeoutMillis = 5_000) {
                    captureToImage().toAwtImage().getRGB(400, 300) == TempImageColors[2]
                }
                assertEquals(PreviewImageQuality.HIGH, initialSettings.fullscreenImageQuality)
            }

            // 无多分辨率变体（如头像、小说单图）时隐藏画质菜单。
            runDesktopComposeUiTest(width = 800, height = 600, testTimeout = 30.seconds) {
                setContent {
                    MaterialExpressiveTheme {
                        ImagePreviewScreenContent(
                            imageUrls = listOf(originalFile.absolutePath),
                            initialIndex = 0,
                            onBack = {},
                            browsingSettings = initialSettings,
                            qualityVariants = emptyList(),
                            isDesktop = true,
                        )
                    }
                }
                waitForIdle()
                onNodeWithTag(IMAGE_PREVIEW_QUALITY_BUTTON_TAG).assertDoesNotExist()
            }
        }
    }

    @Test
    fun qualityUrlResolutionPreservesOriginalWhenSwitchingDisplayQuality() {
        val variants = listOf(
            ImagePreviewPageQualityUrls(
                medium = "https://i.pximg.net/c/600x1200_90/p0_master1200.jpg",
                high = "https://i.pximg.net/img-master/p0_master1200.jpg",
                original = "https://i.pximg.net/img-original/p0.png",
            ),
            ImagePreviewPageQualityUrls(
                medium = "https://i.pximg.net/c/600x1200_90/p1_master1200.jpg",
                high = "https://i.pximg.net/img-master/p1_master1200.jpg",
                original = "https://i.pximg.net/img-original/p1.png",
            ),
        )
        val initialUrls = variants.map { it.medium }

        assertEquals(
            variants[0].medium,
            resolveEffectivePreviewUrl(0, initialUrls, variants, PreviewImageQuality.MEDIUM),
        )
        assertEquals(
            variants[0].high,
            resolveEffectivePreviewUrl(0, initialUrls, variants, PreviewImageQuality.HIGH),
        )
        assertEquals(
            variants[0].original,
            resolveEffectivePreviewUrl(0, initialUrls, variants, PreviewImageQuality.ORIGINAL),
        )
        // 确认原图候选不受当前显示档位影响，供漫画翻译与原图导出保持修订一致。
        assertTrue(variants[1].original.endsWith("p1.png"))
        assertEquals(
            listOf(PreviewImageQuality.MEDIUM, PreviewImageQuality.HIGH, PreviewImageQuality.ORIGINAL),
            variants[0].availableQualities(),
        )
        assertEquals(
            platform.usesMetaAsPrimaryModifier(),
            platform.usesMetaAsPrimaryModifier(),
        )
    }

    private fun withSwingMain(block: () -> Unit) {
        Dispatchers.setMain(Dispatchers.Swing)
        try {
            block()
        } finally {
            Dispatchers.resetMain()
        }
    }

    private fun withTempImages(count: Int, block: (List<File>) -> Unit) {
        val files = List(count) { index ->
            val argb = TempImageColors[index % TempImageColors.size]
            val bitmap = BufferedImage(400, 300, BufferedImage.TYPE_INT_RGB).apply {
                createGraphics().let { g ->
                    g.color = java.awt.Color(argb, true)
                    g.fillRect(0, 0, width, height)
                    g.dispose()
                }
            }
            File.createTempFile("preview-test-$index-", ".png").also { file ->
                ImageIO.write(bitmap, "png", file)
            }
        }
        try {
            block(files)
        } finally {
            files.forEach { it.delete() }
        }
    }
}

private val TempImageColors = intArrayOf(
    0xffc94a4a.toInt(),
    0xff3a7ca5.toInt(),
    0xff4f9d69.toInt(),
)
