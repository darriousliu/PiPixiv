package com.mrl.pixiv.comment

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import com.mrl.pixiv.common.compose.layout.LocalPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneRole
import com.mrl.pixiv.common.data.User
import com.mrl.pixiv.common.data.comment.Comment
import com.mrl.pixiv.common.router.CommentType
import com.mrl.pixiv.common.router.Destination
import com.mrl.pixiv.common.router.ReportType
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.datetime.LocalDateTime
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * 验证评论页宽屏 720dp 居中收束、原地推入回复子视图复用底部输入栏以及举报分栏源项高亮。
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoilApi::class)
class CommentAdaptiveLayoutTest {
    private val sampleTime = LocalDateTime(2026, 10, 24, 18, 42)
    private val parentComment = Comment(
        id = 101L,
        comment = "第四月台的星光倒影色调太绝了！",
        date = sampleTime,
        user = User(id = 11L, name = "白石凛"),
        hasReplies = true,
    )
    private val secondComment = Comment(
        id = 102L,
        comment = "期待下一话银河终点站的连载！",
        date = sampleTime,
        user = User(id = 12L, name = "风间朔"),
        hasReplies = false,
    )
    private val childReply = Comment(
        id = 1011L,
        comment = "谢谢凛！水面反光叠了两层颗粒笔刷。",
        date = sampleTime,
        user = User(id = 13L, name = "星野澪"),
        hasReplies = false,
    )
    private val previewHandler = AsyncImagePreviewHandler {
        ColorImage(color = 0xFF6750A4.toInt(), width = 80, height = 80)
    }

    @Test
    fun wideStandaloneCapsStreamAndInputTo720DpWhileNarrowPaneFillsWidth() =
        runDesktopComposeUiTest(width = 1280, height = 800, testTimeout = 30.seconds) {
            val commentsFlow = MutableStateFlow(PagingData.from(listOf(parentComment, secondComment)))
            val repliesFlow = MutableStateFlow(PagingData.empty<Comment>())

            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true,
                    LocalAsyncImagePreviewHandler provides previewHandler,
                    LocalPaneLayoutInfo provides PaneLayoutInfo(
                        size = DpSize(1280.dp, 800.dp),
                        role = PaneRole.Single,
                        isSplit = false,
                    ),
                ) {
                    MaterialExpressiveTheme {
                        val comments = commentsFlow.collectAsLazyPagingItems()
                        val replies = repliesFlow.collectAsLazyPagingItems()
                        CommentContent(
                            state = CommentState(),
                            comments = comments,
                            replies = replies,
                            currentInput = remember { TextFieldState() },
                            subCommentInput = remember { TextFieldState() },
                            emojis = persistentListOf(),
                            stamps = persistentListOf(),
                            listState = rememberLazyListState(),
                            repliesListState = rememberLazyListState(),
                            onBack = {},
                            onSetReplyTarget = {},
                            onSetSubCommentReplyTarget = {},
                            onExpandComment = {},
                            onInsertEmoji = { _, _ -> },
                            onSendStamp = { _, _ -> },
                            onSendText = {},
                            onBlockComment = {},
                            onReportComment = {},
                            onNavToUserProfile = {},
                            onDeleteComment = {},
                            isOwnComment = { false },
                            isCommentBlocked = { false },
                        )
                    }
                }
            }
            waitForIdle()

            val itemBounds = onNodeWithTag("${COMMENT_ITEM_TAG_PREFIX}${parentComment.id}")
                .getUnclippedBoundsInRoot()
            val inputBounds = onNodeWithTag(COMMENT_INPUT_COLUMN_TAG)
                .getUnclippedBoundsInRoot()

            val itemWidth = itemBounds.right - itemBounds.left
            val inputWidth = inputBounds.right - inputBounds.left
            assertTrue(abs(itemWidth.value - 720f) <= 2f, "宽屏评论条目应居中收束在 720dp，实测=$itemWidth")
            assertTrue(abs(inputWidth.value - 720f) <= 2f, "宽屏底部输入框应居中收束在 720dp，实测=$inputWidth")
            assertTrue(itemBounds.left > 200.dp, "评论条目应在 1280dp 视口中水平居中，left=${itemBounds.left}")
            assertTrue(abs(itemBounds.left.value - inputBounds.left.value) <= 2f, "列表与底部输入框左缘应对齐")
        }

    @Test
    fun clickingViewRepliesPushesInlineRepliesViewReusingBottomInputAndBackReturnsToMainList() =
        runDesktopComposeUiTest(width = 420, height = 800, testTimeout = 30.seconds) {
            val commentsFlow = MutableStateFlow(PagingData.from(listOf(parentComment, secondComment)))
            val repliesFlow = MutableStateFlow(PagingData.from(listOf(childReply)))
            var commentState by mutableStateOf(CommentState())
            var exitCount = 0
            var sentSubCommentFlag: Boolean? = null

            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true,
                    LocalAsyncImagePreviewHandler provides previewHandler,
                    LocalPaneLayoutInfo provides PaneLayoutInfo(
                        size = DpSize(420.dp, 800.dp),
                        role = PaneRole.Detail,
                        isSplit = true,
                    ),
                ) {
                    MaterialExpressiveTheme {
                        val comments = commentsFlow.collectAsLazyPagingItems()
                        val replies = repliesFlow.collectAsLazyPagingItems()
                        val mainInput = remember { TextFieldState() }
                        val subInput = remember { TextFieldState("支持一下") }
                        CommentContent(
                            state = commentState,
                            comments = comments,
                            replies = replies,
                            currentInput = mainInput,
                            subCommentInput = subInput,
                            emojis = persistentListOf(),
                            stamps = persistentListOf(),
                            listState = rememberLazyListState(),
                            repliesListState = rememberLazyListState(),
                            onBack = { exitCount++ },
                            onSetReplyTarget = { commentState = commentState.copy(replyTarget = it) },
                            onSetSubCommentReplyTarget = {
                                commentState = commentState.copy(subCommentReplyTarget = it)
                            },
                            onExpandComment = {
                                commentState = if (it == null) {
                                    commentState.copy(expandedComment = null, subCommentReplyTarget = null)
                                } else {
                                    commentState.copy(expandedComment = it)
                                }
                            },
                            onInsertEmoji = { _, _ -> },
                            onSendStamp = { _, _ -> },
                            onSendText = { isSub -> sentSubCommentFlag = isSub },
                            onBlockComment = {},
                            onReportComment = {},
                            onNavToUserProfile = {},
                            onDeleteComment = {},
                            isOwnComment = { false },
                            isCommentBlocked = { false },
                        )
                    }
                }
            }
            waitForIdle()

            // 主列表态：点击「查看回复」原地切入回复子视图。
            onNodeWithTag(COMMENT_TOP_BAR_TITLE_TAG).assertTextEquals("查看评论")
            onNodeWithText("查看回复").performClick()
            waitForIdle()

            // 原地回复子视图：顶栏标题变为「回复」，展示父评论与子回复，底部输入框默认回复父评论。
            onNodeWithTag(COMMENT_TOP_BAR_TITLE_TAG).assertTextEquals("回复")
            onNodeWithTag("${COMMENT_ITEM_TAG_PREFIX}${parentComment.id}").assertIsDisplayed()
            onNodeWithTag("${COMMENT_REPLY_ITEM_TAG_PREFIX}${childReply.id}").assertIsDisplayed()
            onNodeWithText("回复: ${parentComment.user.name}").assertIsDisplayed()
            onNodeWithContentDescription("发送").performClick()
            waitForIdle()
            assertEquals(true, sentSubCommentFlag, "回复子视图中发送应走子回复路径")

            // 点击顶栏返回按钮：先退回主评论列表，不退出评论页。
            onNodeWithContentDescription("返回").performClick()
            waitForIdle()
            onNodeWithTag(COMMENT_TOP_BAR_TITLE_TAG).assertTextEquals("查看评论")
            assertEquals(0, exitCount, "从回复子视图返回不应直接退出整个评论页")

            // 在主评论列表再次点击返回，才退出评论页。
            onNodeWithContentDescription("返回").performClick()
            waitForIdle()
            assertEquals(1, exitCount)
        }

    @Test
    fun splitReportDetailHighlightsReportedCommentAndMatchesType() =
        runDesktopComposeUiTest(width = 480, height = 720, testTimeout = 30.seconds) {
            val matchingPane = PaneLayoutInfo(
                size = DpSize(480.dp, 720.dp),
                role = PaneRole.Source,
                isSplit = true,
                activeDetailPayloads = listOf(Destination.Report(parentComment.id, ReportType.ILLUST_COMMENT)),
            )
            val mismatchedPane = matchingPane.copy(
                size = DpSize(480.dp, 720.dp),
                activeDetailPayloads = listOf(Destination.Report(parentComment.id, ReportType.NOVEL_COMMENT)),
            )
            assertEquals(parentComment.id, resolveReportedCommentId(matchingPane, CommentType.ILLUST))
            assertNull(resolveReportedCommentId(mismatchedPane, CommentType.ILLUST))

            val commentsFlow = MutableStateFlow(PagingData.from(listOf(parentComment, secondComment)))
            val repliesFlow = MutableStateFlow(PagingData.empty<Comment>())

            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true,
                    LocalAsyncImagePreviewHandler provides previewHandler,
                    LocalPaneLayoutInfo provides matchingPane,
                ) {
                    MaterialExpressiveTheme {
                        val comments = commentsFlow.collectAsLazyPagingItems()
                        val replies = repliesFlow.collectAsLazyPagingItems()
                        CommentContent(
                            state = CommentState(),
                            comments = comments,
                            replies = replies,
                            currentInput = remember { TextFieldState() },
                            subCommentInput = remember { TextFieldState() },
                            emojis = persistentListOf(),
                            stamps = persistentListOf(),
                            listState = rememberLazyListState(),
                            repliesListState = rememberLazyListState(),
                            onBack = {},
                            onSetReplyTarget = {},
                            onSetSubCommentReplyTarget = {},
                            onExpandComment = {},
                            onInsertEmoji = { _, _ -> },
                            onSendStamp = { _, _ -> },
                            onSendText = {},
                            onBlockComment = {},
                            onReportComment = {},
                            onNavToUserProfile = {},
                            onDeleteComment = {},
                            reportedCommentId = resolveReportedCommentId(matchingPane, CommentType.ILLUST),
                            isOwnComment = { false },
                            isCommentBlocked = { false },
                        )
                    }
                }
            }
            waitForIdle()

            onNodeWithTag("${COMMENT_ITEM_TAG_PREFIX}${parentComment.id}").assertIsSelected()
            onNodeWithTag("${COMMENT_ITEM_TAG_PREFIX}${secondComment.id}").assertIsNotSelected()
        }
}
