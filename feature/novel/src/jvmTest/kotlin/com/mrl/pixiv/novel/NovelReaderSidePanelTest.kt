package com.mrl.pixiv.novel

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import coil3.ColorImage
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import com.mrl.pixiv.common.compose.layout.LocalPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneRole
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastExpanded
import com.mrl.pixiv.common.data.AiType
import com.mrl.pixiv.common.data.ImageUrls
import com.mrl.pixiv.common.data.Novel
import com.mrl.pixiv.common.data.Series
import com.mrl.pixiv.common.data.Tag
import com.mrl.pixiv.common.data.User
import com.mrl.pixiv.common.data.XRestrict
import com.mrl.pixiv.common.data.setting.NovelReaderSettings
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * 验证小说阅读器 `< 840dp` 底部弹层与 `>= 840dp` 右侧停靠侧栏的展开、切换、关闭与缩窄衔接逻辑。
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoilApi::class)
class NovelReaderSidePanelTest {
    private val sampleNovel = Novel(
        id = 903L,
        title = "黎明前的第四月台",
        caption = "在空无一人的第四月台守候首班银河列车的故事。",
        restrict = 0L,
        xRestrict = XRestrict.Normal,
        isOriginal = true,
        imageUrls = ImageUrls(),
        createDate = "2026-10-24T18:30:00+09:00",
        tags = listOf(Tag(name = "星空鉄道", translatedName = "星空铁道")),
        pageCount = 4L,
        textLength = 12840L,
        user = User(id = 2751784L, name = "星野澪"),
        series = Series(id = 77L, title = "星海铁道纪行"),
        isBookmarked = false,
        totalBookmarks = 4210L,
        totalView = 18650L,
        visible = true,
        totalComments = 46,
        isMuted = false,
        isMypixivOnly = false,
        isXRestricted = false,
        novelAiType = AiType.Undefined,
    )
    private val sampleChapters = listOf(
        NovelChapterAnchor(paragraphIndex = 0, title = "潮汐时刻表", order = 1),
        NovelChapterAnchor(paragraphIndex = 4, title = "第四月台的星光", order = 2),
    )
    private val previewHandler = AsyncImagePreviewHandler {
        ColorImage(color = 0xFF3A4F7A.toInt(), width = 120, height = 160)
    }

    @Test
    fun panelToggleAndWidthCoercionStateMachine() {
        // 宽屏展开 -> 点击同项收起 -> 切换至另一项
        assertEquals(
            NovelReaderSidePanelTab.Toc,
            resolveNovelPanelAfterToggle(null, NovelReaderSidePanelTab.Toc, isExpandedWidth = true),
        )
        assertNull(
            resolveNovelPanelAfterToggle(
                NovelReaderSidePanelTab.Toc,
                NovelReaderSidePanelTab.Toc,
                isExpandedWidth = true,
            ),
        )
        assertEquals(
            NovelReaderSidePanelTab.Comments,
            resolveNovelPanelAfterToggle(
                NovelReaderSidePanelTab.Toc,
                NovelReaderSidePanelTab.Comments,
                isExpandedWidth = true,
            ),
        )

        // 窄屏：评论返回 null（走独立路由），目录/排版/信息打开底部弹层
        assertNull(
            resolveNovelPanelAfterToggle(null, NovelReaderSidePanelTab.Comments, isExpandedWidth = false),
        )
        assertEquals(
            NovelReaderSidePanelTab.Typography,
            resolveNovelPanelAfterToggle(null, NovelReaderSidePanelTab.Typography, isExpandedWidth = false),
        )

        // 宽屏拖窄：评论清空，其余面板保留以便无缝降级为 ModalBottomSheet
        assertNull(coerceNovelPanelForWidth(NovelReaderSidePanelTab.Comments, isExpandedWidth = false))
        assertEquals(
            NovelReaderSidePanelTab.Info,
            coerceNovelPanelForWidth(NovelReaderSidePanelTab.Info, isExpandedWidth = false),
        )
    }

    @Test
    fun expandedWidthDocks360DpSidePanelAndSupportsSwitchingBetweenAllFourTabs() =
        runDesktopComposeUiTest(width = 1024, height = 760, testTimeout = 30.seconds) {
            var activePanel by mutableStateOf<NovelReaderSidePanelTab?>(null)
            var readerSettings by mutableStateOf(NovelReaderSettings())
            var embeddedCommentPaneWidth by mutableStateOf(0.dp)

            setContent {
                val paneInfo = PaneLayoutInfo(
                    size = DpSize(1024.dp, 760.dp),
                    role = PaneRole.Single,
                    isSplit = false,
                )
                val isExpanded = paneInfo.sizeClass.isWidthAtLeastExpanded
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true,
                    LocalAsyncImagePreviewHandler provides previewHandler,
                    LocalPaneLayoutInfo provides paneInfo,
                ) {
                    MaterialExpressiveTheme {
                        val appColors = MaterialTheme.colorScheme
                        Row(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            ) {
                                NovelReaderBottomBar(
                                    chrome = NovelReaderBottomChrome.Toolbar,
                                    actions = NovelReaderToolbarActions(
                                        showChapterButtons = true,
                                        canGoPrevious = true,
                                        canGoNext = true,
                                        hasTableOfContents = true,
                                    ),
                                    progressFraction = 0.35f,
                                    progressPercent = 35,
                                    tracksParagraphProgress = true,
                                    onProgressSeekCommit = {},
                                    onPreviousChapter = {},
                                    onNextChapter = {},
                                    onTableOfContentsClick = {
                                        activePanel = resolveNovelPanelAfterToggle(
                                            activePanel,
                                            NovelReaderSidePanelTab.Toc,
                                            isExpanded,
                                        )
                                    },
                                    onToggleDayNightClick = {},
                                    onTypographyClick = {
                                        activePanel = resolveNovelPanelAfterToggle(
                                            activePanel,
                                            NovelReaderSidePanelTab.Typography,
                                            isExpanded,
                                        )
                                    },
                                    onCommentClick = {
                                        activePanel = resolveNovelPanelAfterToggle(
                                            activePanel,
                                            NovelReaderSidePanelTab.Comments,
                                            isExpanded,
                                        )
                                    },
                                    onInteraction = {},
                                    onCapsuleClick = {},
                                    modifier = Modifier.align(Alignment.BottomCenter),
                                    activeSidePanel = activePanel,
                                )
                            }
                            NovelReaderDockedSidePanel(
                                activePanel = activePanel,
                                novel = sampleNovel,
                                chapters = sampleChapters,
                                activeChapterIndex = 0,
                                markerPage = 3,
                                tocOpenSeriesTab = false,
                                readerSettings = readerSettings,
                                appColorScheme = appColors,
                                translatedTitle = null,
                                translatedCaption = null,
                                topBarInsets = WindowInsets(0),
                                bottomInsetPadding = 0.dp,
                                onClose = { activePanel = null },
                                onInNovelChapterClick = {},
                                onSeriesChapterClick = {},
                                onAuthorClick = {},
                                onJumpToMarkerPage = {},
                                onSettingsChange = { readerSettings = it },
                                onResetTypographyDefaults = { readerSettings = NovelReaderSettings() },
                                onMetadataSeriesClick = { activePanel = NovelReaderSidePanelTab.Toc },
                                onMetadataTagClick = {},
                                onMetadataCaptionLinkClick = {},
                                onMetadataCommentClick = { activePanel = NovelReaderSidePanelTab.Comments },
                                commentPanel = { _, _, _ ->
                                    embeddedCommentPaneWidth = LocalPaneLayoutInfo.current?.size?.width ?: 0.dp
                                    Text("内嵌评论列表")
                                },
                                tocSeriesContent = { Text("系列章节列表") },
                            )
                        }
                    }
                }
            }
            waitForIdle()

            // 点击目录展开 360dp 停靠侧栏
            onNodeWithText("目录").performClick()
            waitForIdle()
            onNodeWithTag(NOVEL_SIDE_PANEL_TOC_TAG).assertIsDisplayed()
            onNodeWithText("潮汐时刻表").assertIsDisplayed()
            val panelBounds = onNodeWithTag(NOVEL_SIDE_PANEL_TAG).getUnclippedBoundsInRoot()
            assertTrue(
                abs((panelBounds.right - panelBounds.left).value - 360f) <= 2f,
                "宽屏停靠侧栏宽度应为 360dp，实测=${panelBounds.right - panelBounds.left}",
            )

            // 切换到排版面板
            onNodeWithText("排版").performClick()
            waitForIdle()
            onNodeWithTag(NOVEL_SIDE_PANEL_TYPOGRAPHY_TAG).assertIsDisplayed()
            onNodeWithText("恢复默认").assertIsDisplayed()

            // 切换到作品信息，再点「查看评论」原地切到评论侧栏
            runOnIdle { activePanel = NovelReaderSidePanelTab.Info }
            waitForIdle()
            onNodeWithTag(NOVEL_SIDE_PANEL_INFO_TAG).assertIsDisplayed()
            onNodeWithText("查看评论").performClick()
            waitForIdle()
            onNodeWithTag(NOVEL_SIDE_PANEL_COMMENTS_TAG).assertIsDisplayed()
            onNodeWithText("内嵌评论列表").assertIsDisplayed()
            assertEquals(NovelReaderSidePanelWidth, embeddedCommentPaneWidth, "评论侧栏应获得精确 360dp 窗格宽")

            // 再次点击「评论」入口收起侧栏
            onNodeWithText("评论").performClick()
            waitForIdle()
            onNodeWithTag(NOVEL_SIDE_PANEL_TAG).assertDoesNotExist()
        }

    @Test
    fun compactWidthUsesModalBottomSheetAndShrinkFromWideDropsCommentPanelCleanly() =
        runDesktopComposeUiTest(width = 390, height = 760, testTimeout = 30.seconds) {
            var paneWidth by mutableStateOf(390.dp)
            var activePanel by mutableStateOf<NovelReaderSidePanelTab?>(null)
            var readerSettings by mutableStateOf(NovelReaderSettings())

            setContent {
                val paneInfo = PaneLayoutInfo(
                    size = DpSize(paneWidth, 760.dp),
                    role = PaneRole.Single,
                    isSplit = false,
                )
                val isExpanded = paneInfo.sizeClass.isWidthAtLeastExpanded
                LaunchedEffect(isExpanded) {
                    activePanel = coerceNovelPanelForWidth(activePanel, isExpanded)
                }
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true,
                    LocalAsyncImagePreviewHandler provides previewHandler,
                    LocalPaneLayoutInfo provides paneInfo,
                ) {
                    MaterialExpressiveTheme {
                        val appColors = MaterialTheme.colorScheme
                        Box(modifier = Modifier.fillMaxSize()) {
                            if (isExpanded) {
                                NovelReaderDockedSidePanel(
                                    activePanel = activePanel,
                                    novel = sampleNovel,
                                    chapters = sampleChapters,
                                    activeChapterIndex = 0,
                                    markerPage = null,
                                    tocOpenSeriesTab = false,
                                    readerSettings = readerSettings,
                                    appColorScheme = appColors,
                                    translatedTitle = null,
                                    translatedCaption = null,
                                    topBarInsets = WindowInsets(0),
                                    bottomInsetPadding = 0.dp,
                                    onClose = { activePanel = null },
                                    onInNovelChapterClick = {},
                                    onSeriesChapterClick = {},
                                    onAuthorClick = {},
                                    onJumpToMarkerPage = {},
                                    onSettingsChange = { readerSettings = it },
                                    onResetTypographyDefaults = {},
                                    onMetadataSeriesClick = {},
                                    onMetadataTagClick = {},
                                    onMetadataCaptionLinkClick = {},
                                    onMetadataCommentClick = {},
                                    commentPanel = { _, _, _ -> Text("宽屏评论") },
                                    tocSeriesContent = { Text("系列列表") },
                                )
                            } else {
                                NovelReaderCompactPanelSheets(
                                    activePanel = activePanel,
                                    novel = sampleNovel,
                                    chapters = sampleChapters,
                                    activeChapterIndex = 0,
                                    markerPage = null,
                                    tocOpenSeriesTab = false,
                                    readerSettings = readerSettings,
                                    appColorScheme = appColors,
                                    translatedTitle = null,
                                    translatedCaption = null,
                                    onDismiss = { activePanel = null },
                                    onInNovelChapterClick = {},
                                    onSeriesChapterClick = {},
                                    onAuthorClick = {},
                                    onJumpToMarkerPage = {},
                                    onSettingsChange = { readerSettings = it },
                                    onResetTypographyDefaults = {},
                                    onMetadataSeriesClick = {},
                                    onMetadataTagClick = {},
                                    onMetadataCaptionLinkClick = {},
                                    onMetadataCommentClick = {},
                                    tocSeriesContent = { Text("系列列表") },
                                )
                            }
                        }
                    }
                }
            }
            waitForIdle()

            // 窄屏打开目录：弹出 ModalBottomSheet，不展示停靠侧栏
            runOnIdle { activePanel = NovelReaderSidePanelTab.Toc }
            waitForIdle()
            onNodeWithTag(NOVEL_COMPACT_SHEET_TAG).assertIsDisplayed()
            onNodeWithTag(NOVEL_SIDE_PANEL_TAG).assertDoesNotExist()
            onNodeWithText("潮汐时刻表").assertIsDisplayed()

            // 模拟先拉宽至 960dp 切到评论侧栏，再拖窄回 390dp：评论侧栏应自动关闭无残留
            runOnIdle {
                paneWidth = 960.dp
                activePanel = NovelReaderSidePanelTab.Comments
            }
            waitForIdle()
            onNodeWithTag(NOVEL_SIDE_PANEL_COMMENTS_TAG).assertIsDisplayed()

            runOnIdle { paneWidth = 390.dp }
            waitForIdle()
            assertNull(activePanel, "拖窄至 < 840dp 时宽屏评论侧栏应自动收起避免状态残留")
            onNodeWithTag(NOVEL_SIDE_PANEL_TAG).assertDoesNotExist()
            onNodeWithTag(NOVEL_COMPACT_SHEET_TAG).assertDoesNotExist()

            // 宽屏下点击关闭按钮也可直接关闭侧栏
            runOnIdle {
                paneWidth = 960.dp
                activePanel = NovelReaderSidePanelTab.Typography
            }
            waitForIdle()
            onNodeWithContentDescription("关闭侧栏").performClick()
            waitForIdle()
            assertNull(activePanel)
        }
}
