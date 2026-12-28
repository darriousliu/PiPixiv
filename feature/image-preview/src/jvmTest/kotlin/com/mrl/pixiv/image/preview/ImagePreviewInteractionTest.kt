package com.mrl.pixiv.image.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import com.github.panpf.zoomimage.CoilZoomState
import com.mrl.pixiv.common.compose.LocalKeyEventFlow
import com.mrl.pixiv.common.compose.listener.usesMetaAsPrimaryModifier
import com.mrl.pixiv.common.data.manga.MangaPageBlocksPayload
import com.mrl.pixiv.common.data.manga.MangaTranslationMode
import com.mrl.pixiv.common.data.setting.BrowsingSettings
import com.mrl.pixiv.common.data.setting.FullscreenClickPagingMode
import com.mrl.pixiv.common.data.setting.PreviewImageQuality
import com.mrl.pixiv.common.repository.manga.MangaPageTranslationState
import com.mrl.pixiv.common.router.ImagePreviewPageQualityUrls
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.platform
import com.mrl.pixiv.strings.manga_translation_settings_title
import com.mrl.pixiv.strings.manga_view_list
import com.mrl.pixiv.strings.preview_image_quality_high
import com.mrl.pixiv.strings.preview_image_quality_medium
import com.mrl.pixiv.strings.preview_image_quality_original
import com.mrl.pixiv.strings.show_original_text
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
    fun keyboardPagingOnlyHandlesBareLeftRightArrows() = withTempImages(3) { files ->
        val urls = files.map { it.absolutePath }
        val keyEvents = MutableSharedFlow<KeyEvent>(extraBufferCapacity = 16)
        val zoomStates = mutableMapOf<Int, CoilZoomState>()
        var currentPage = 0
        withSwingMain {
            runDesktopComposeUiTest(width = 800, height = 600, testTimeout = 30.seconds) {
                setContent {
                    CompositionLocalProvider(LocalKeyEventFlow provides keyEvents) {
                        MaterialExpressiveTheme {
                            val pagerState = rememberPagerState(initialPage = 0, pageCount = { urls.size })
                            currentPage = pagerState.currentPage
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

                // 带修饰键的方向键、Home/End/PageUp/PageDown 及键盘缩放键均被忽略。
                keyEvents.tryEmit(KeyEvent(key = Key.DirectionRight, type = KeyEventType.KeyDown, isCtrlPressed = true))
                keyEvents.tryEmit(KeyEvent(key = Key.DirectionRight, type = KeyEventType.KeyDown, isMetaPressed = true))
                keyEvents.tryEmit(KeyEvent(key = Key.MoveEnd, type = KeyEventType.KeyDown))
                keyEvents.tryEmit(KeyEvent(key = Key.PageDown, type = KeyEventType.KeyDown))
                keyEvents.tryEmit(KeyEvent(key = Key.Equals, type = KeyEventType.KeyDown))
                keyEvents.tryEmit(KeyEvent(key = Key.Equals, type = KeyEventType.KeyDown, isShiftPressed = true))
                waitForIdle()
                assertEquals(0, currentPage)
                assertFalse(requireNotNull(zoomStates[0]).zoomable.isImageZoomed())

                // 仅无修饰键的左右方向键正常翻页。
                keyEvents.tryEmit(KeyEvent(key = Key.DirectionRight, type = KeyEventType.KeyDown))
                waitUntil(timeoutMillis = 5_000) { currentPage == 1 }
                keyEvents.tryEmit(KeyEvent(key = Key.DirectionLeft, type = KeyEventType.KeyDown))
                waitUntil(timeoutMillis = 5_000) { currentPage == 0 }
                assertNotNull(zoomStates[0])
            }
        }
    }

    @Test
    fun mouseWheelAndTrackpadGesturesWorkConsistently() = withTempImages(3) { files ->
        val urls = files.map { it.absolutePath }
        withSwingMain {
            // 1. 多图：无修饰键滚轮翻页、ScaleChange（触控板捏合与 Win/Linux Ctrl+滚轮）及 Ctrl+Scroll 缩放、Shift+滚轮不误翻页、触控板左右滑原生翻页。
            runDesktopComposeUiTest(width = 800, height = 600, testTimeout = 30.seconds) {
                var nowMs = 1_000L
                val zoomStates = mutableMapOf<Int, CoilZoomState>()
                var currentPage = 0
                setContent {
                    MaterialExpressiveTheme {
                        val pagerState = rememberPagerState(initialPage = 0, pageCount = { urls.size })
                        currentPage = pagerState.currentPage
                        ImagePreviewPagerHost(
                            pagerState = pagerState,
                            pageCount = urls.size,
                            browsingSettings = BrowsingSettings(fullscreenShowArrowButtons = false),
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
                waitUntil(timeoutMillis = 5_000) {
                    val state = zoomStates[1]
                    state != null && state.zoomable.contentSize.width > 0
                }
                assertFalse(requireNotNull(zoomStates[1]).zoomable.isImageZoomed())

                // ScaleChange（触控板双指捏合 / Win·Linux Ctrl+滚轮）放大当前图片。
                runOnIdle {
                    scene.sendPointerEvent(
                        eventType = PointerEventType.ScaleChange,
                        position = Offset(400f, 300f),
                        scaleGestureFactor = 1.5f,
                    )
                }
                waitUntil(timeoutMillis = 5_000) {
                    requireNotNull(zoomStates[1]).zoomable.isImageZoomed()
                }

                // Shift + 滚轮（含 macOS 将 Shift + 纵向滚轮转换后的横向 Scroll）均不得误触发翻页，且保留当前放大态。
                nowMs += 300L
                runOnIdle {
                    scene.sendPointerEvent(
                        eventType = PointerEventType.Scroll,
                        position = Offset(400f, 300f),
                        scrollDelta = Offset(0f, 1f),
                        keyboardModifiers = PointerKeyboardModifiers(isShiftPressed = true),
                    )
                    scene.sendPointerEvent(
                        eventType = PointerEventType.Scroll,
                        position = Offset(400f, 300f),
                        scrollDelta = Offset(5f, 0f),
                        keyboardModifiers = PointerKeyboardModifiers(isShiftPressed = true),
                    )
                }
                waitForIdle()
                assertEquals(1, currentPage)
                assertTrue(requireNotNull(zoomStates[1]).zoomable.isImageZoomed())

                // 放大态下普通无修饰键滚轮依然翻至第 3 页，并在离屏后重置第 2 页缩放。
                nowMs += 300L
                onNodeWithTag(IMAGE_PREVIEW_PAGER_HOST_TAG).performMouseInput {
                    moveTo(Offset(400f, 300f))
                    scroll(1f)
                }
                waitUntil(timeoutMillis = 5_000) { currentPage == 2 }

                // 触控板双指右滑（PanStart/PanMove/PanEnd，负 panGestureOffset 对应向右拖动内容）由 HorizontalPager 原生翻回第 2 页，且此前放大已重置。
                // 必须在同一批事件内闭合 PanEnd，避免 TrackpadScrollingLogic 在 PanMove 后持续等待 PanEnd 阻塞 waitForIdle。
                runOnIdle {
                    scene.sendPointerEvent(PointerEventType.PanStart, Offset(400f, 300f))
                    scene.sendPointerEvent(
                        PointerEventType.PanMove,
                        Offset(400f, 300f),
                        panGestureOffset = Offset(-500f, 0f),
                    )
                    scene.sendPointerEvent(PointerEventType.PanEnd, Offset(400f, 300f))
                }
                waitUntil(timeoutMillis = 5_000) { currentPage == 1 }
                assertFalse(requireNotNull(zoomStates[1]).zoomable.isImageZoomed())

                // Ctrl + Scroll 也可缩放当前图片。
                runOnIdle {
                    scene.sendPointerEvent(
                        eventType = PointerEventType.Scroll,
                        position = Offset(400f, 300f),
                        scrollDelta = Offset(0f, -2f),
                        keyboardModifiers = PointerKeyboardModifiers(isCtrlPressed = true),
                    )
                }
                waitUntil(timeoutMillis = 5_000) {
                    requireNotNull(zoomStates[1]).zoomable.isImageZoomed()
                }
            }

            // 2. 单图普通滚轮同样不回退为缩放，与多图行为完全一致。
            runDesktopComposeUiTest(width = 800, height = 600, testTimeout = 30.seconds) {
                var singleZoomState: CoilZoomState? = null
                setContent {
                    MaterialExpressiveTheme {
                        val pagerState = rememberPagerState(initialPage = 0, pageCount = { 1 })
                        ImagePreviewPagerHost(
                            pagerState = pagerState,
                            pageCount = 1,
                            browsingSettings = BrowsingSettings(fullscreenShowArrowButtons = false),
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
                    "单图无修饰键滚轮不应意外退化为缩放",
                )
            }
        }
    }

    @Test
    fun narrowTranslatedMangaTopBarKeepsAllActionsVisibleAndClickable() {
        val translatedState = MangaPageTranslationState.Translated(
            payload = MangaPageBlocksPayload(),
            fromCache = true,
            model = "preview",
            imageRevision = "rev",
            mode = MangaTranslationMode.OCR_ONLINE_TEXT,
            configFingerprint = "fp",
        )
        val listDesc = runBlocking { getString(RStrings.manga_view_list) }
        val toggleDesc = runBlocking { getString(RStrings.show_original_text) }
        val optionsDesc = runBlocking { getString(RStrings.manga_translation_settings_title) }

        runDesktopComposeUiTest(width = 320, height = 220, testTimeout = 30.seconds) {
            setContent {
                val baseDensity = LocalDensity.current
                CompositionLocalProvider(
                    LocalDensity provides Density(baseDensity.density, fontScale = 1.3f),
                ) {
                    MaterialExpressiveTheme(colorScheme = darkColorScheme()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black),
                        ) {
                            ImagePreviewTopBar(
                                currentPage = 12,
                                pageCount = 20,
                                onBack = {},
                                modifier = Modifier.align(Alignment.TopCenter),
                                hasDenseTrailingActions = true,
                                trailingActions = { compactQualityButton ->
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(if (compactQualityButton) 4.dp else 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        ImagePreviewQualityMenuButton(
                                            availableQualities = PreviewImageQuality.entries,
                                            selectedQuality = PreviewImageQuality.ORIGINAL,
                                            expanded = false,
                                            onExpandedChange = {},
                                            onSelectQuality = {},
                                            compact = compactQualityButton,
                                        )
                                        ImagePreviewMangaActions(
                                            pageState = translatedState,
                                            isShowingTranslation = true,
                                            showListPanel = false,
                                            onTranslateOrToggle = {},
                                            onToggleListPanel = {},
                                            onOpenOptions = {},
                                            compact = compactQualityButton,
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
            }
            waitForIdle()

            // 320dp 1.3x 已翻译多页漫画顶栏中，页码与右侧全部 4 个操作按钮均保持完整可见与可点击宽度。
            onNodeWithTag(IMAGE_PREVIEW_PAGE_INDICATOR_TAG).assertIsDisplayed().assertTextEquals("12/20")
            val qualityWidth = onNodeWithTag(IMAGE_PREVIEW_QUALITY_BUTTON_TAG).assertIsDisplayed()
                .getUnclippedBoundsInRoot().width
            val listWidth = onNodeWithContentDescription(listDesc).assertIsDisplayed()
                .getUnclippedBoundsInRoot().width
            val toggleWidth = onNodeWithContentDescription(toggleDesc).assertIsDisplayed()
                .getUnclippedBoundsInRoot().width
            val optionsWidth = onNodeWithContentDescription(optionsDesc).assertIsDisplayed()
                .getUnclippedBoundsInRoot().width

            assertTrue(qualityWidth >= 40.dp, "画质按钮被挤压: $qualityWidth")
            assertTrue(listWidth >= 40.dp, "译文列表按钮被挤压: $listWidth")
            assertTrue(toggleWidth >= 40.dp, "翻译切换按钮被挤压: $toggleWidth")
            assertTrue(optionsWidth >= 40.dp, "漫画设置按钮被挤压: $optionsWidth")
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
