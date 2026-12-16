package com.mrl.pixiv.picture

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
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
import com.mrl.pixiv.common.compose.layout.SplitPaneState
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.ui.CommentEntryGroup
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.ImageUrls
import com.mrl.pixiv.common.data.MetaSinglePage
import com.mrl.pixiv.common.data.Type
import com.mrl.pixiv.common.data.User
import com.mrl.pixiv.common.router.CommentType
import com.mrl.pixiv.common.router.Destination
import kotlin.test.Test
import kotlin.test.assertEquals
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
}
