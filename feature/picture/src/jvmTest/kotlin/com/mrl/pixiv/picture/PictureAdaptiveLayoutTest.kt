package com.mrl.pixiv.picture

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import coil3.ColorImage
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import com.mrl.pixiv.common.compose.IllustGridDefaults
import com.mrl.pixiv.common.compose.layout.LocalPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneRole
import com.mrl.pixiv.common.compose.layout.SplitPaneState
import com.mrl.pixiv.common.compose.layout.ThreePaneSplitState
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.ui.CommentEntryGroup
import com.mrl.pixiv.common.compose.ui.illust.SquareIllustItem
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.ImageUrls
import com.mrl.pixiv.common.data.MetaSinglePage
import com.mrl.pixiv.common.data.Type
import com.mrl.pixiv.common.data.User
import com.mrl.pixiv.common.data.setting.PictureDetailLayout
import com.mrl.pixiv.common.router.CommentType
import com.mrl.pixiv.common.router.Destination
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * 验证作品详情三栏左栏高亮与双栏内部 `LocalPaneLayoutInfo` 精准传播及列数响应。
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoilApi::class)
class PictureAdaptiveLayoutTest {
    private val sampleAuthor = User(id = 2751784L, name = "星野澪")
    private val sampleIllust = Illust(
        id = 123849502L,
        title = "星海铁道与黎明前的第四月台",
        type = Type.Illust,
        imageUrls = ImageUrls(),
        user = sampleAuthor,
        pageCount = 4,
        width = 1200,
        height = 900,
        metaSinglePage = MetaSinglePage(),
        totalView = 48920L,
        totalBookmarks = 9640L,
        isBookmarked = false,
        totalComments = 128,
    )
    private val previewHandler = AsyncImagePreviewHandler {
        ColorImage(color = 0xFF2E3B73.toInt(), width = 80, height = 80)
    }

    @Test
    fun resolvePictureActiveDetailMatchesCommentAndAuthorRoutesOnlyWhenSplit() {
        val baseSize = DpSize(900.dp, 800.dp)
        val commentPane = PaneLayoutInfo(
            size = baseSize,
            role = PaneRole.Source,
            isSplit = true,
            activeDetailPayloads = listOf(Destination.Comment(sampleIllust.id, CommentType.ILLUST)),
        )
        assertEquals(
            PictureActiveDetail.Comments,
            resolvePictureActiveDetail(commentPane, sampleIllust.id, sampleAuthor.id),
        )

        val authorPane = commentPane.copy(
            size = baseSize,
            activeDetailPayloads = listOf(Destination.ProfileDetail(sampleAuthor.id)),
        )
        assertEquals(
            PictureActiveDetail.Author,
            resolvePictureActiveDetail(authorPane, sampleIllust.id, sampleAuthor.id),
        )

        // 其他作品评论、其他画师或未分栏时均不高亮
        val otherCommentPane = commentPane.copy(
            size = baseSize,
            activeDetailPayloads = listOf(Destination.Comment(999999L, CommentType.ILLUST)),
        )
        assertEquals(
            PictureActiveDetail.None,
            resolvePictureActiveDetail(otherCommentPane, sampleIllust.id, sampleAuthor.id),
        )
        val singlePane = commentPane.copy(role = PaneRole.Single, isSplit = false)
        assertEquals(
            PictureActiveDetail.None,
            resolvePictureActiveDetail(singlePane, sampleIllust.id, sampleAuthor.id),
        )
    }

    @Test
    fun twoPaneDetailPropagatesRealPaneWidthAndThreePaneActiveDetailHighlight() =
        runDesktopComposeUiTest(width = 960, height = 720, testTimeout = 30.seconds) {
            var activePayloads by mutableStateOf<List<Any>>(
                listOf(Destination.Comment(sampleIllust.id, CommentType.ILLUST)),
            )
            val splitState = SplitPaneState(initialFraction = 0.5f)
            var observedRightPaneWidth by mutableStateOf(0.dp)
            var observedUserSpan by mutableStateOf(0)
            var observedRelatedSpan by mutableStateOf(0)

            setContent {
                val outerPane = PaneLayoutInfo(
                    size = DpSize(960.dp, 720.dp),
                    role = PaneRole.Source,
                    isSplit = true,
                    activeDetailPayloads = activePayloads,
                )
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true,
                    LocalAsyncImagePreviewHandler provides previewHandler,
                    LocalPaneLayoutInfo provides outerPane,
                ) {
                    MaterialExpressiveTheme {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            PictureTwoPaneContent(
                                illust = sampleIllust,
                                pictureSplitState = splitState,
                                lazyListState = rememberLazyListState(),
                                rightListState = rememberLazyListState(),
                                currPageState = remember { mutableStateOf(0) },
                                isBarVisible = true,
                                isAnyBlocked = false,
                                showPreviewControls = false,
                                innerBottomPadding = 0.dp,
                                relatedGridCells = GridCells.Adaptive(150.dp),
                                relatedItemCount = 6,
                                onBack = {},
                                popBackToHomeScreen = {},
                                onMore = {},
                                toolbar = {},
                                imageItems = {
                                    item(key = "hero") { Box(modifier = Modifier.fillMaxSize()) }
                                },
                                detailItems = { _, _, userSpanCount, relatedSpanCount, _ ->
                                    item(key = "probe") {
                                        val rightPaneInfo = currentPaneLayoutInfo()
                                        observedRightPaneWidth = rightPaneInfo.size.width
                                        observedUserSpan = userSpanCount
                                        observedRelatedSpan = relatedSpanCount
                                        val active = resolvePictureActiveDetail(
                                            paneInfo = rightPaneInfo,
                                            illustId = sampleIllust.id,
                                            authorId = sampleAuthor.id,
                                        )
                                        Column(modifier = Modifier.padding(16.dp)) {
                                            ArtworkAuthorGroup(
                                                columns = userSpanCount,
                                                workCount = 0,
                                                authorSelected = active == PictureActiveDetail.Author,
                                                author = {
                                                    ArtworkAuthor(
                                                        user = sampleAuthor,
                                                        isFollowed = false,
                                                        isUpdating = false,
                                                        onOpen = {},
                                                        onFollow = {},
                                                        selected = active == PictureActiveDetail.Author,
                                                    )
                                                },
                                            ) { _, _ -> }
                                            CommentEntryGroup(
                                                count = 128L,
                                                onClick = {},
                                                modifier = Modifier
                                                    .padding(top = 12.dp)
                                                    .testTag(PICTURE_COMMENT_ENTRY_TAG),
                                                selected = active == PictureActiveDetail.Comments,
                                            )
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
            waitForIdle()

            // 初始 50/50：总宽 960dp - 24dp 分隔条 = 936dp -> 右栏 468dp
            assertEquals(468.dp, observedRightPaneWidth, "右栏应通过 LocalPaneLayoutInfo 获得精确宽度")
            val initialUserSpan = observedUserSpan
            val initialRelatedSpan = observedRelatedSpan
            onNodeWithTag(PICTURE_COMMENT_ENTRY_TAG).assertIsSelected()
            onNodeWithTag(PICTURE_AUTHOR_ROW_TAG).assertIsNotSelected()

            // 切换右栏路由为对应作者主页：作者行高亮，评论入口取消高亮
            runOnIdle {
                activePayloads = listOf(Destination.ProfileDetail(sampleAuthor.id))
            }
            waitForIdle()
            onNodeWithTag(PICTURE_AUTHOR_ROW_TAG).assertIsSelected()
            onNodeWithTag(PICTURE_COMMENT_ENTRY_TAG).assertIsNotSelected()

            // 向左拖拽内部分隔条扩大右栏（fraction = 0.35f -> 左 328dp，右 608dp）
            runOnIdle {
                splitState.updateFraction(0.35f)
            }
            waitForIdle()
            assertTrue(observedRightPaneWidth >= 600.dp, "拖拽分隔条后右栏窗格宽应实时增长，实测=$observedRightPaneWidth")
            assertTrue(observedUserSpan > initialUserSpan, "右栏变宽后作者作品列数应随之增加")
            assertTrue(observedRelatedSpan >= initialRelatedSpan, "右栏变宽后相关作品列数应随之增长")
        }

    @Test
    fun resolvePicturePaneModeRespectsThresholdsScalingAndOuterSplit() {
        val wide1440 = PaneLayoutInfo(DpSize(1440.dp, 900.dp), PaneRole.Single, isSplit = false)
        val minDesktop1080 = PaneLayoutInfo(DpSize(1080.dp, 720.dp), PaneRole.Single, isSplit = false)
        val scaled110Percent = PaneLayoutInfo(DpSize(982.dp, 655.dp), PaneRole.Single, isSplit = false)
        val compact700 = PaneLayoutInfo(DpSize(700.dp, 720.dp), PaneRole.Single, isSplit = false)
        val ultrawideOuterSplit = PaneLayoutInfo(
            size = DpSize(1100.dp, 900.dp),
            role = PaneRole.Source,
            isSplit = true,
            activeDetailPayloads = listOf(Destination.Comment(sampleIllust.id, CommentType.ILLUST)),
        )

        assertEquals(
            PicturePaneMode.TWO_PANE,
            resolvePicturePaneMode(wide1440, PictureDetailLayout.TWO_PANE),
        )
        assertEquals(
            PicturePaneMode.THREE_PANE,
            resolvePicturePaneMode(minDesktop1080, PictureDetailLayout.THREE_PANE),
        )
        assertEquals(
            PicturePaneMode.THREE_PANE,
            resolvePicturePaneMode(wide1440, PictureDetailLayout.THREE_PANE),
        )
        assertEquals(
            PicturePaneMode.TWO_PANE,
            resolvePicturePaneMode(scaled110Percent, PictureDetailLayout.THREE_PANE),
        )
        assertEquals(
            PicturePaneMode.SINGLE,
            resolvePicturePaneMode(compact700, PictureDetailLayout.THREE_PANE),
        )
        // 外层已分栏（即使左窗格本身 >= 1040dp）仍强制降级为内部双栏，不出现四栏。
        assertEquals(
            PicturePaneMode.TWO_PANE,
            resolvePicturePaneMode(ultrawideOuterSplit, PictureDetailLayout.THREE_PANE),
        )
    }

    @Test
    fun threePaneAt1080RendersCompactAuthorHeaderThreeWorksAndTwoRelatedColsWithoutMisclick() =
        runDesktopComposeUiTest(width = 1080, height = 720, testTimeout = 30.seconds) {
            val authorWorks = List(6) { index ->
                sampleIllust.copy(id = 2000L + index, title = "作者作品 $index")
            }
            val relatedWorks = List(24) { index ->
                sampleIllust.copy(id = 3000L + index, title = "相关作品 $index")
            }
            val splitState = ThreePaneSplitState()
            var observedLeftWidth by mutableStateOf(0.dp)
            var observedCenterWidth by mutableStateOf(0.dp)
            var observedRightWidth by mutableStateOf(0.dp)
            var observedUserSpan by mutableStateOf(0)
            var observedCompactHeader by mutableStateOf(false)
            var openedListSize = 0
            var openedIndex = -1
            var bookmarkClicked = false

            setContent {
                val outerPane = PaneLayoutInfo(DpSize(1080.dp, 720.dp), PaneRole.Single, isSplit = false)
                val relatedFlow = remember { flowOf(PagingData.from(relatedWorks)) }
                val relatedItems = relatedFlow.collectAsLazyPagingItems()
                val relatedParams = IllustGridDefaults.threePaneRelatedLayoutParameters(
                    paneInfo = outerPane,
                    spanCountPortrait = -1,
                    spanCountLandscape = -1,
                )
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true,
                    LocalAsyncImagePreviewHandler provides previewHandler,
                    LocalPaneLayoutInfo provides outerPane,
                ) {
                    MaterialExpressiveTheme {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            PictureThreePaneContent(
                                illust = sampleIllust,
                                pictureIndex = 0,
                                threePaneSplitState = splitState,
                                lazyListState = rememberLazyListState(),
                                infoListState = rememberLazyListState(),
                                relatedGridState = rememberLazyGridState(),
                                currPageState = remember { mutableStateOf(0) },
                                isBarVisible = true,
                                isAnyBlocked = false,
                                showPreviewControls = false,
                                innerBottomPadding = 0.dp,
                                relatedIllusts = relatedItems,
                                relatedGridCells = relatedParams.gridCells,
                                navToPictureScreen = { _, _, _ -> },
                                onCommitThreePaneSplit = { _, _ -> },
                                onBack = {},
                                popBackToHomeScreen = {},
                                onMore = {},
                                toolbar = {},
                                imageItems = {
                                    item(key = "center_probe") {
                                        observedCenterWidth = currentPaneLayoutInfo().size.width
                                        Box(modifier = Modifier.fillMaxSize())
                                    }
                                },
                                infoItems = { margin, userSpanCount, compactAuthorHeader ->
                                    item(key = "left_probe") {
                                        observedLeftWidth = currentPaneLayoutInfo().size.width
                                        observedUserSpan = userSpanCount
                                        observedCompactHeader = compactAuthorHeader
                                        val visibleWorks = authorWorks.take(userSpanCount)
                                        ArtworkAuthorGroup(
                                            columns = userSpanCount,
                                            workCount = visibleWorks.size,
                                            modifier = Modifier.padding(horizontal = margin),
                                            author = {
                                                ArtworkAuthor(
                                                    user = sampleAuthor,
                                                    isFollowed = false,
                                                    isUpdating = false,
                                                    onOpen = {},
                                                    onFollow = {},
                                                    compact = compactAuthorHeader,
                                                )
                                            },
                                        ) { index, cell ->
                                            SquareIllustItem(
                                                illust = visibleWorks[index],
                                                isBookmarked = true,
                                                onBookmarkClick = { _, _, _ -> bookmarkClicked = true },
                                                navToPictureScreen = {
                                                    openedListSize = authorWorks.size
                                                    openedIndex = index
                                                },
                                                sharedElementSlot = "test:other:$index",
                                                modifier = cell.testTag("compact-author-work-$index"),
                                                shape = RectangleShape,
                                                showLabel = false,
                                                showBookmark = false,
                                            )
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
            waitForIdle()

            assertEquals(280.dp, observedLeftWidth)
            assertEquals(473.dp, observedCenterWidth)
            observedRightWidth = 1080.dp - observedLeftWidth - observedCenterWidth - 48.dp
            assertEquals(279.dp, observedRightWidth)
            assertTrue(observedCompactHeader, "280dp 左栏应启用紧凑两行作者头")
            assertEquals(3, observedUserSpan, "280dp 左栏应展示 3 张作者缩略图")

            // 验证右栏 279dp 在 110dp 紧凑方卡下稳定计算为 2 列，382dp 升为 3 列。
            val relatedParams = IllustGridDefaults.threePaneRelatedLayoutParameters(
                paneInfo = PaneLayoutInfo(DpSize(1080.dp, 720.dp), PaneRole.Single, isSplit = false),
                spanCountPortrait = -1,
                spanCountLandscape = -1,
            )
            val cols279 = computeThreePaneRelatedGridMetrics(
                paneWidth = 279.dp,
                rightInsetPx = 0,
                edgePadding = 16.dp,
                cardGap = 8.dp,
                gridCells = relatedParams.gridCells,
                density = Density(1f),
            )
            val cols382 = computeThreePaneRelatedGridMetrics(
                paneWidth = 382.dp,
                rightInsetPx = 0,
                edgePadding = 16.dp,
                cardGap = 8.dp,
                gridCells = relatedParams.gridCells,
                density = Density(1f),
            )
            assertEquals(2, cols279.spanCount)
            assertEquals(3, cols382.spanCount)

            // 点击紧凑作者缩略图正中心应打开作品并传入完整作者作品列表，而不是误触收藏按钮。
            onNodeWithTag("compact-author-work-1").performMouseInput { click(center) }
            waitForIdle()
            assertFalse(bookmarkClicked, "点击紧凑作者缩略图中心不应误触收藏")
            assertEquals(6, openedListSize)
            assertEquals(1, openedIndex)
        }

    @Test
    fun relatedGridColumnChangeRescalesRowOffsetInsteadOfSkippingRow() =
        runDesktopComposeUiTest(width = 1440, height = 720, testTimeout = 30.seconds) {
            val relatedWorks = List(40) { index ->
                sampleIllust.copy(id = 4000L + index, title = "推荐 $index")
            }
            // 1440dp 净宽 1392dp：初始右栏 376dp（2 列，行步长 176dp），拖宽到 382dp（3 列，行步长 119dp）。
            val splitState = ThreePaneSplitState(
                initialLeftFraction = 376f / 1392f,
                initialRightFraction = 376f / 1392f,
            )
            lateinit var gridState: LazyGridState
            lateinit var scope: CoroutineScope

            setContent {
                val outerPane = PaneLayoutInfo(DpSize(1440.dp, 720.dp), PaneRole.Single, isSplit = false)
                val relatedFlow = remember { flowOf(PagingData.from(relatedWorks)) }
                val relatedItems = relatedFlow.collectAsLazyPagingItems()
                val relatedParams = IllustGridDefaults.threePaneRelatedLayoutParameters(
                    paneInfo = outerPane,
                    spanCountPortrait = -1,
                    spanCountLandscape = -1,
                )
                gridState = rememberLazyGridState()
                scope = rememberCoroutineScope()
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true,
                    LocalAsyncImagePreviewHandler provides previewHandler,
                    LocalPaneLayoutInfo provides outerPane,
                ) {
                    MaterialExpressiveTheme {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            PictureThreePaneContent(
                                illust = sampleIllust,
                                pictureIndex = 0,
                                threePaneSplitState = splitState,
                                lazyListState = rememberLazyListState(),
                                infoListState = rememberLazyListState(),
                                relatedGridState = gridState,
                                currPageState = remember { mutableStateOf(0) },
                                isBarVisible = true,
                                isAnyBlocked = false,
                                showPreviewControls = false,
                                innerBottomPadding = 0.dp,
                                relatedIllusts = relatedItems,
                                relatedGridCells = relatedParams.gridCells,
                                navToPictureScreen = { _, _, _ -> },
                                onCommitThreePaneSplit = { _, _ -> },
                                onBack = {},
                                popBackToHomeScreen = {},
                                onMore = {},
                                toolbar = {},
                                imageItems = { item { Box(modifier = Modifier.fillMaxSize()) } },
                                infoItems = { _, _, _ -> item { Box(modifier = Modifier.fillMaxSize()) } },
                            )
                        }
                    }
                }
            }
            waitForIdle()

            // 在 2 列（行步长 176dp）下滚到第 5 项（索引 5）并向下偏移 150dp（超出 3 列新行高 119dp）。
            runOnIdle {
                scope.launch { gridState.scrollToItem(5, 150) }
            }
            waitForIdle()
            assertEquals(5, gridState.firstVisibleItemIndex)
            assertEquals(150, gridState.firstVisibleItemScrollOffset)

            // 将右栏从 376dp 扩至 386dp 切为 3 列：原第 5 项落入 3 列第 2 行（索引 4,5,6），
            // 验证首行不被 150px 旧偏移整行跳过（否则会跳到索引 7），且偏移按比例缩放至约 101px。
            runOnIdle {
                splitState.updateRightFraction(386f / 1392f)
            }
            waitForIdle()
            assertEquals(4, gridState.firstVisibleItemIndex, "2 列升 3 列时应停留在包含原第 5 项的行 [4,5,6]，而非跳到 7")
            assertTrue(
                gridState.layoutInfo.visibleItemsInfo.any { it.index == 5 },
                "原第 5 项作品在升 3 列后应仍处于视口内",
            )
            assertTrue(
                gridState.firstVisibleItemScrollOffset in 85..115,
                "行内偏移应按比例缩放至约 101px，实测=${gridState.firstVisibleItemScrollOffset}",
            )
        }

    @Test
    fun mangaPageResolutionAndSignedOffsetRestorePreserveMidLandscapeAndLastPage() =
        runDesktopComposeUiTest(width = 640, height = 900, testTimeout = 30.seconds) {
            // 模拟 4 页漫画：第 0/2/3 页为 2:3 竖页，第 1 页为居中的 4:3 横页。
            val pageRatios = listOf(2f / 3f, 4f / 3f, 2f / 3f, 2f / 3f)
            var canvasWidth by mutableStateOf(640.dp)
            lateinit var listState: LazyListState
            lateinit var scope: CoroutineScope

            setContent {
                listState = rememberLazyListState()
                scope = rememberCoroutineScope()
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialExpressiveTheme {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .width(canvasWidth)
                                    .height(900.dp),
                            ) {
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    items(pageRatios.size) { page ->
                                        val pageHeight = canvasWidth / pageRatios[page]
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(pageHeight),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            waitForIdle()

            fun currentResolvedPage(): Int = resolveCurrentArtworkPage(
                layoutInfo = listState.layoutInfo,
                pageCount = pageRatios.size,
                canScrollBackward = listState.canScrollBackward,
                canScrollForward = listState.canScrollForward,
                fallbackIndex = listState.firstVisibleItemIndex,
            )

            // 场景 1：居中 4:3 横页（第 1 页，640dp 下高 480dp，距顶 210dp 居中）变窄至 408dp（高 306dp）。
            runOnIdle {
                scope.launch { listState.scrollToItem(1, -210) }
            }
            waitForIdle()
            assertEquals(1, currentResolvedPage())
            val landscapeAnchor = captureArtworkImageScrollAnchor(listState, pageRatios.size, currentResolvedPage())
            assertNotNull(landscapeAnchor)
            assertEquals(1, landscapeAnchor.pageIndex)

            runOnIdle { canvasWidth = 408.dp }
            waitForIdle()
            val newLandscapeSize = listState.layoutInfo.visibleItemsInfo.first { it.index == 1 }.size
            val signedLandscapeOffset = calculateRestoredImageScrollOffset(
                centerInPageFraction = landscapeAnchor.centerInPageFraction,
                newItemSize = newLandscapeSize,
                viewportHeight = 900,
            )
            assertTrue(signedLandscapeOffset < 0, "居中短横页恢复偏移应为负值，实测=$signedLandscapeOffset")
            runOnIdle {
                scope.launch { listState.scrollToItem(landscapeAnchor.pageIndex, signedLandscapeOffset) }
            }
            waitForIdle()
            assertEquals(1, currentResolvedPage(), "带符号负偏移恢复后居中横页应仍保持为当前页")

            // 场景 2：2:3 竖页中间页（第 2 页，640dp 下高 960dp，滚过 360dp）变窄至 408dp（高 612dp）。
            runOnIdle { canvasWidth = 640.dp }
            waitForIdle()
            runOnIdle {
                scope.launch { listState.scrollToItem(2, 360) }
            }
            waitForIdle()
            assertEquals(2, currentResolvedPage())
            val portraitAnchor = captureArtworkImageScrollAnchor(listState, pageRatios.size, currentResolvedPage())
            assertNotNull(portraitAnchor)

            runOnIdle { canvasWidth = 408.dp }
            waitForIdle()
            val newPortraitSize = listState.layoutInfo.visibleItemsInfo.first { it.index == 2 }.size
            val portraitOffset = calculateRestoredImageScrollOffset(
                centerInPageFraction = portraitAnchor.centerInPageFraction,
                newItemSize = newPortraitSize,
                viewportHeight = 900,
            )
            runOnIdle {
                scope.launch { listState.scrollToItem(portraitAnchor.pageIndex, portraitOffset) }
            }
            waitForIdle()
            assertEquals(2, currentResolvedPage(), "按视口中心锚点恢复后竖页中间页不应跳到下一页")

            // 场景 3：2:3 末页贴底（第 3 页，640dp 下高 960dp）变窄至 408dp（高 612dp < 900dp 视口）。
            runOnIdle { canvasWidth = 640.dp }
            waitForIdle()
            runOnIdle {
                scope.launch { listState.scrollToItem(3, Int.MAX_VALUE / 4) }
            }
            waitForIdle()
            assertEquals(3, currentResolvedPage())
            val lastPageAnchor = captureArtworkImageScrollAnchor(listState, pageRatios.size, currentResolvedPage())
            assertNotNull(lastPageAnchor)
            assertTrue(lastPageAnchor.isAtLastPageBottom)

            runOnIdle { canvasWidth = 408.dp }
            waitForIdle()
            runOnIdle {
                scope.launch { listState.scrollToItem(3, Int.MAX_VALUE / 4) }
            }
            waitForIdle()
            assertEquals(3, currentResolvedPage(), "末页变窄后短于视口且贴底时，页码与翻译目标应仍指向末页")
        }

    @Test
    fun mangaLastPageSwitchFromMultiPaneToSinglePaneStaysOnLastImage() =
        runDesktopComposeUiTest(width = 640, height = 900, testTimeout = 30.seconds) {
            val pageCount = 4
            val pageRatio = 2f / 3f
            var paneMode by mutableStateOf(PicturePaneMode.THREE_PANE)
            var canvasWidth by mutableStateOf(640.dp)
            lateinit var lazyListState: LazyListState
            lateinit var scope: CoroutineScope

            setContent {
                val relatedItems = remember {
                    flowOf(PagingData.from(emptyList<Illust>()))
                }.collectAsLazyPagingItems()
                lazyListState = rememberLazyListState()
                val rightListState = rememberLazyListState()
                val relatedGridState = rememberLazyGridState()
                val currPageState = remember(lazyListState) {
                    derivedStateOf {
                        resolveCurrentArtworkPage(
                            layoutInfo = lazyListState.layoutInfo,
                            pageCount = pageCount,
                            canScrollBackward = lazyListState.canScrollBackward,
                            canScrollForward = lazyListState.canScrollForward,
                            fallbackIndex = lazyListState.firstVisibleItemIndex,
                        )
                    }
                }
                scope = rememberCoroutineScope()
                PictureScrollSyncEffect(
                    illustId = sampleIllust.id,
                    pageCount = pageCount,
                    isUgoira = false,
                    paneMode = paneMode,
                    infoItemCount = 3,
                    relatedRowKeyPrefix = "${sampleIllust.id}_related_",
                    lazyListState = lazyListState,
                    rightListState = rightListState,
                    relatedGridState = relatedGridState,
                    currPageState = currPageState,
                    relatedIllusts = relatedItems,
                    loadedPageAspectRatios = emptyMap(),
                    twoPaneRelatedSpanCount = { 2 },
                )
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialExpressiveTheme {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .width(canvasWidth)
                                    .height(900.dp),
                            ) {
                                LazyColumn(
                                    state = lazyListState,
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    items(pageCount) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(canvasWidth / pageRatio),
                                        )
                                    }
                                    // 单栏模式下图片列表后紧接信息区与多屏相关作品，形成混合列表。
                                    if (paneMode == PicturePaneMode.SINGLE) {
                                        items(24) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(140.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            waitForIdle()

            // 三栏纯图片列表滚至末页底部（第 3 页，640dp 下高 960dp）。
            runOnIdle {
                scope.launch { lazyListState.scrollToItem(pageCount - 1, Int.MAX_VALUE / 4) }
            }
            waitForIdle()
            assertEquals(3, lazyListState.firstVisibleItemIndex)

            // 切至单栏混合列表（末图 960dp > 900dp 视口）：应贴齐末图底边（偏移约 60px），不可跳过末图落到推荐区末尾。
            runOnIdle { paneMode = PicturePaneMode.SINGLE }
            waitForIdle()
            assertEquals(3, lazyListState.firstVisibleItemIndex, "高末图切单栏后应停在末图而非滚过末图进入信息推荐区")
            assertTrue(
                lazyListState.firstVisibleItemScrollOffset in 50..70,
                "960dp 末图在 900dp 视口贴底偏移应约 60px，实测=${lazyListState.firstVisibleItemScrollOffset}",
            )

            // 回到三栏贴底后再切至窄单栏（408dp 下末图高 612dp < 900dp 视口）：应停在末图顶部（偏移 0）。
            runOnIdle {
                paneMode = PicturePaneMode.THREE_PANE
                canvasWidth = 408.dp
            }
            waitForIdle()
            runOnIdle {
                scope.launch { lazyListState.scrollToItem(pageCount - 1, Int.MAX_VALUE / 4) }
            }
            waitForIdle()
            runOnIdle { paneMode = PicturePaneMode.SINGLE }
            waitForIdle()
            assertEquals(3, lazyListState.firstVisibleItemIndex, "短末图切单栏后应完整保留末图在视口内")
            assertEquals(0, lazyListState.firstVisibleItemScrollOffset)
        }

    @Test
    fun twoPaneColumnChangeInInfoSectionUpdatesSpanCountForLaterRelatedResize() =
        runDesktopComposeUiTest(width = 1440, height = 720, testTimeout = 30.seconds) {
            val rowPrefix = "${sampleIllust.id}_related_"
            // 1440dp 净宽 1416dp：初始左 0.60（右栏约 566dp -> 3 列），先在信息区拖到左 0.72（右栏约 396dp -> 2 列），
            // 滚到相关区第 6 行（rowIndex = 5，首作索引 10）后再拖回左 0.60（3 列），应换算到第 4 行（rowIndex = 3）。
            val splitState = SplitPaneState(initialFraction = 0.60f)
            lateinit var rightListState: LazyListState
            lateinit var scope: CoroutineScope
            var latestSpanCount by mutableIntStateOf(0)

            setContent {
                val outerPane = PaneLayoutInfo(DpSize(1440.dp, 720.dp), PaneRole.Single, isSplit = false)
                rightListState = rememberLazyListState()
                scope = rememberCoroutineScope()
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true,
                    LocalAsyncImagePreviewHandler provides previewHandler,
                    LocalPaneLayoutInfo provides outerPane,
                ) {
                    MaterialExpressiveTheme {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            PictureTwoPaneContent(
                                illust = sampleIllust,
                                pictureSplitState = splitState,
                                lazyListState = rememberLazyListState(),
                                rightListState = rightListState,
                                currPageState = remember { mutableStateOf(0) },
                                isBarVisible = true,
                                isAnyBlocked = false,
                                showPreviewControls = false,
                                innerBottomPadding = 0.dp,
                                relatedGridCells = GridCells.Adaptive(150.dp),
                                relatedItemCount = 60,
                                onBack = {},
                                popBackToHomeScreen = {},
                                onMore = {},
                                toolbar = {},
                                onRelatedSpanCountChanged = { latestSpanCount = it },
                                relatedRowKeyPrefix = rowPrefix,
                                infoItemCount = 3,
                                imageItems = { item { Box(modifier = Modifier.fillMaxSize()) } },
                                detailItems = { _, _, _, _, currentRelatedRowCount ->
                                    items(3, key = { "info_$it" }) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(180.dp),
                                        )
                                    }
                                    item(key = KEY_ILLUST_RELATED_TITLE) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp),
                                        )
                                    }
                                    items(currentRelatedRowCount, key = { "$rowPrefix$it" }) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(160.dp),
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
            }
            waitForIdle()
            assertEquals(3, latestSpanCount)

            // 停留在信息区（rowIndex == -1）先缩右栏由 3 列变 2 列。
            runOnIdle { splitState.updateFraction(0.72f) }
            waitForIdle()
            assertEquals(2, latestSpanCount)
            assertEquals(0, rightListState.firstVisibleItemIndex)

            // 滚到 2 列相关区第 6 行（info 3 项 + 标题 1 项 + row 5 = 索引 9，首作索引 5 * 2 = 10）。
            runOnIdle {
                scope.launch { rightListState.scrollToItem(9, 0) }
            }
            waitForIdle()
            assertEquals("$rowPrefix${5}", rightListState.layoutInfo.visibleItemsInfo.first().key)

            // 拖回 3 列：原首作索引 10 应落入 3 列第 4 行（rowIndex = 10 / 3 = 3，列表索引 3 + 1 + 3 = 7），而非留在第 6 行。
            runOnIdle { splitState.updateFraction(0.60f) }
            waitForIdle()
            assertEquals(3, latestSpanCount)
            assertEquals(7, rightListState.firstVisibleItemIndex)
            assertEquals("$rowPrefix${3}", rightListState.layoutInfo.visibleItemsInfo.first().key)
        }

    @Test
    fun threePaneRelatedPositionPreservedAcrossSidePanelToggleWithoutScrollingInfo() =
        runDesktopComposeUiTest(width = 1280, height = 720, testTimeout = 30.seconds) {
            val rowPrefix = "${sampleIllust.id}_related_"
            val relatedWorks = List(40) { index ->
                sampleIllust.copy(id = 6000L + index, title = "推荐 $index")
            }
            var paneMode by mutableStateOf(PicturePaneMode.TWO_PANE)
            lateinit var rightListState: LazyListState
            lateinit var relatedGridState: LazyGridState
            lateinit var scope: CoroutineScope

            setContent {
                val relatedItems = remember {
                    flowOf(PagingData.from(relatedWorks))
                }.collectAsLazyPagingItems()
                val lazyListState = rememberLazyListState()
                rightListState = rememberLazyListState()
                relatedGridState = rememberLazyGridState()
                scope = rememberCoroutineScope()
                PictureScrollSyncEffect(
                    illustId = sampleIllust.id,
                    pageCount = 1,
                    isUgoira = false,
                    paneMode = paneMode,
                    infoItemCount = 3,
                    relatedRowKeyPrefix = rowPrefix,
                    lazyListState = lazyListState,
                    rightListState = rightListState,
                    relatedGridState = relatedGridState,
                    currPageState = remember { mutableStateOf(0) },
                    relatedIllusts = relatedItems,
                    loadedPageAspectRatios = emptyMap(),
                    twoPaneRelatedSpanCount = { 2 },
                )
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    MaterialExpressiveTheme {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            if (paneMode == PicturePaneMode.TWO_PANE) {
                                LazyColumn(
                                    state = rightListState,
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    items(3, key = { "info_$it" }) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(160.dp),
                                        )
                                    }
                                    item(key = KEY_ILLUST_RELATED_TITLE) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp),
                                        )
                                    }
                                    items(20, key = { "$rowPrefix$it" }) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(160.dp),
                                        )
                                    }
                                }
                            } else {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    LazyColumn(
                                        state = rightListState,
                                        modifier = Modifier
                                            .width(320.dp)
                                            .height(720.dp),
                                    ) {
                                        items(3, key = { "info_$it" }) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(160.dp),
                                            )
                                        }
                                    }
                                    LazyVerticalGrid(
                                        state = relatedGridState,
                                        columns = GridCells.Fixed(2),
                                        modifier = Modifier
                                            .width(360.dp)
                                            .height(720.dp),
                                    ) {
                                        item(
                                            key = KEY_ILLUST_RELATED_TITLE,
                                            span = { GridItemSpan(maxLineSpan) },
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(48.dp),
                                            )
                                        }
                                        items(relatedItems.itemCount) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(160.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            waitForIdle()

            // 在双栏滚到相关区位置 A（rowIndex = 4，作品索引 8 -> 三栏网格项 9）。
            runOnIdle {
                scope.launch { rightListState.scrollToItem(8, 0) }
            }
            waitForIdle()
            assertEquals("$rowPrefix${4}", rightListState.layoutInfo.visibleItemsInfo.first().key)

            // 关闭侧栏进入三栏：移交位置 A 至右栏（索引 9），信息栏恢复至信息区（索引 0）。
            runOnIdle { paneMode = PicturePaneMode.THREE_PANE }
            waitForIdle()
            assertEquals(9, relatedGridState.firstVisibleItemIndex)
            assertEquals(0, rightListState.firstVisibleItemIndex)

            // 在三栏继续把右栏滚到位置 B（索引 15）。
            runOnIdle {
                scope.launch { relatedGridState.scrollToItem(15, 0) }
            }
            waitForIdle()
            assertEquals(15, relatedGridState.firstVisibleItemIndex)

            // 再次展开侧栏切回双栏，不滚动信息栏，随后再关闭侧栏回到三栏：右栏应保持在位置 B（15），不被旧位置 A（9）拉回。
            runOnIdle { paneMode = PicturePaneMode.TWO_PANE }
            waitForIdle()
            runOnIdle { paneMode = PicturePaneMode.THREE_PANE }
            waitForIdle()
            assertEquals(15, relatedGridState.firstVisibleItemIndex, "开关侧栏未滚动信息栏时，三栏右栏不应被旧移交标记拉回位置 A")
        }

    @Test
    fun threePaneRelatedAnchorRecoversOnceAfterPagerRecycleAndReload() =
        runDesktopComposeUiTest(width = 1440, height = 720, testTimeout = 30.seconds) {
            val initialWorks = List(30) { index ->
                sampleIllust.copy(id = 7000L + index, title = "首批 $index")
            }
            // 重载后目标作品 7010 在首批中移位到索引 12，验证优先按作品 ID 恢复。
            val reloadedWorks = List(30) { index ->
                val id = when (index) {
                    10 -> 7012L
                    12 -> 7010L
                    else -> 7000L + index
                }
                sampleIllust.copy(id = id, title = "重载 $index")
            }
            val initialFlow = flowOf(PagingData.from(initialWorks))
            val reloadedFlow = MutableSharedFlow<PagingData<Illust>>(replay = 1)
            var activePageKey by mutableStateOf("page-0")
            var useReloadedFlow by mutableStateOf(false)
            lateinit var currentGridState: LazyGridState
            lateinit var scope: CoroutineScope

            setContent {
                val stateHolder = rememberSaveableStateHolder()
                val outerPane = PaneLayoutInfo(DpSize(1440.dp, 720.dp), PaneRole.Single, isSplit = false)
                scope = rememberCoroutineScope()
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true,
                    LocalAsyncImagePreviewHandler provides previewHandler,
                    LocalPaneLayoutInfo provides outerPane,
                ) {
                    MaterialExpressiveTheme {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            stateHolder.SaveableStateProvider(activePageKey) {
                                if (activePageKey == "page-0") {
                                    val relatedItems = remember(useReloadedFlow) {
                                        if (useReloadedFlow) reloadedFlow else initialFlow
                                    }.collectAsLazyPagingItems()
                                    val lazyListState = rememberLazyListState()
                                    val rightListState = rememberLazyListState()
                                    val relatedGridState = rememberLazyGridState()
                                    currentGridState = relatedGridState
                                    PictureScrollSyncEffect(
                                        illustId = sampleIllust.id,
                                        pageCount = 1,
                                        isUgoira = false,
                                        paneMode = PicturePaneMode.THREE_PANE,
                                        infoItemCount = 3,
                                        relatedRowKeyPrefix = "${sampleIllust.id}_related_",
                                        lazyListState = lazyListState,
                                        rightListState = rightListState,
                                        relatedGridState = relatedGridState,
                                        currPageState = remember { mutableStateOf(0) },
                                        relatedIllusts = relatedItems,
                                        loadedPageAspectRatios = emptyMap(),
                                        twoPaneRelatedSpanCount = { 2 },
                                    )
                                    PictureThreePaneContent(
                                        illust = sampleIllust,
                                        pictureIndex = 0,
                                        threePaneSplitState = remember { ThreePaneSplitState() },
                                        lazyListState = lazyListState,
                                        infoListState = rightListState,
                                        relatedGridState = relatedGridState,
                                        currPageState = remember { mutableStateOf(0) },
                                        isBarVisible = true,
                                        isAnyBlocked = false,
                                        showPreviewControls = false,
                                        innerBottomPadding = 0.dp,
                                        relatedIllusts = relatedItems,
                                        relatedGridCells = GridCells.Fixed(2),
                                        navToPictureScreen = { _, _, _ -> },
                                        onCommitThreePaneSplit = { _, _ -> },
                                        onBack = {},
                                        popBackToHomeScreen = {},
                                        onMore = {},
                                        toolbar = {},
                                        imageItems = { item { Box(modifier = Modifier.fillMaxSize()) } },
                                        infoItems = { _, _, _ -> item { Box(modifier = Modifier.fillMaxSize()) } },
                                    )
                                } else {
                                    Box(modifier = Modifier.fillMaxSize())
                                }
                            }
                        }
                    }
                }
            }
            waitForIdle()

            // 初次进入三栏并滚至作品 7010（索引 10 -> 网格项 11）。
            runOnIdle {
                scope.launch { currentGridState.scrollToItem(11, 0) }
            }
            waitForIdle()
            assertEquals(11, currentGridState.firstVisibleItemIndex)

            // 模拟连续翻页导致 page-0 移出组合被回收。
            runOnIdle {
                activePageKey = "page-3"
                useReloadedFlow = true
            }
            waitForIdle()

            // 返回 page-0：此时分页尚在加载（仅有标题项），LazyGridState 会被夹回顶部 0。
            runOnIdle { activePageKey = "page-0" }
            waitForIdle()
            assertEquals(0, currentGridState.firstVisibleItemIndex)

            // 首批推荐数据就绪：应按持久化作品 ID 7010 恢复至索引 12（网格项 13）。
            runOnIdle {
                reloadedFlow.tryEmit(PagingData.from(reloadedWorks))
            }
            waitForIdle()
            assertEquals(13, currentGridState.firstVisibleItemIndex, "回收返回首批就绪后应按作品 ID 恢复一次")

            // 恢复完成后用户手动回顶并再次更新分页数据，不应重复拉回旧锚点。
            runOnIdle {
                scope.launch { currentGridState.scrollToItem(0, 0) }
            }
            waitForIdle()
            assertEquals(0, currentGridState.firstVisibleItemIndex)
            runOnIdle {
                reloadedFlow.tryEmit(PagingData.from(reloadedWorks + sampleIllust.copy(id = 7999L)))
            }
            waitForIdle()
            assertEquals(0, currentGridState.firstVisibleItemIndex, "首批恢复完成后不应再次覆盖用户后续滚动")
        }
}
