package com.mrl.pixiv.comment

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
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
import com.mrl.pixiv.common.compose.layout.SingleColumnWidths
import com.mrl.pixiv.common.data.User
import com.mrl.pixiv.common.data.comment.Comment
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.back
import kotlinx.datetime.LocalDateTime
import org.jetbrains.compose.resources.stringResource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

/**
 * 验证屏蔽评论页宽屏保持顶栏全宽与返回按钮，并将评论分段条目居中收束至 640dp。
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoilApi::class)
class BlockCommentsAdaptiveLayoutTest {
    private val previewHandler = AsyncImagePreviewHandler {
        ColorImage(color = 0xFF6750A4.toInt(), width = 80, height = 80)
    }

    private val sampleComments = listOf(
        Comment(
            id = 5019281L,
            comment = "前排接稿宣传，主页有委托排期欢迎私信",
            date = LocalDateTime(2026, 3, 18, 21, 42),
            user = User(id = 18492031L, name = "星野アオイ"),
        ),
        Comment(
            id = 5017610L,
            comment = "第七章男主已经掉进时间循环里了，结局直接反转",
            date = LocalDateTime(2026, 3, 16, 14, 8),
            user = User(id = 37192045L, name = "剧透预警机"),
        ),
    )

    @Test
    fun keepsTopBarFullWidthAndCentersCommentsTo640dpOnWidePane() =
        runDesktopComposeUiTest(width = 1280, height = 800, testTimeout = 30.seconds) {
            var paneWidth by mutableStateOf(390.dp)
            var backDescription = ""

            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true,
                    LocalAsyncImagePreviewHandler provides previewHandler,
                    LocalPaneLayoutInfo provides PaneLayoutInfo(
                        size = DpSize(paneWidth, 800.dp),
                        role = PaneRole.Detail,
                        isSplit = paneWidth >= 804.dp,
                    ),
                ) {
                    MaterialExpressiveTheme {
                        backDescription = stringResource(RStrings.back)
                        BlockCommentsPage(
                            blockedComments = sampleComments,
                            emojis = emptyList(),
                            onNavToUserProfile = {},
                            onRemoveBlock = {},
                            onRestore = {},
                            onBack = {},
                            modifier = Modifier
                                .width(paneWidth)
                                .fillMaxSize(),
                        )
                    }
                }
            }

            // 1. 390dp 窄屏：评论条目占满扣除左右 16dp 边距后的宽度。
            waitForIdle()
            val narrowItem = onNodeWithTag("${BLOCK_COMMENTS_ITEM_TAG_PREFIX}5019281").getUnclippedBoundsInRoot()
            assertEquals(390.dp - 32.dp, narrowItem.right - narrowItem.left)
            onNodeWithContentDescription(backDescription).assertIsDisplayed()

            // 2. 1280dp 宽屏：顶栏保持全宽并保留返回按钮，评论条目居中收束至 640dp（left = 320dp）。
            runOnIdle { paneWidth = 1280.dp }
            waitForIdle()
            val wideTopBar = onNodeWithTag(BLOCK_COMMENTS_TOP_BAR_TAG).getUnclippedBoundsInRoot()
            assertEquals(1280.dp, wideTopBar.right - wideTopBar.left, "宽屏顶栏应保持全窗格宽")
            onNodeWithContentDescription(backDescription).assertIsDisplayed()
            val wideItem = onNodeWithTag("${BLOCK_COMMENTS_ITEM_TAG_PREFIX}5019281").getUnclippedBoundsInRoot()
            assertEquals(SingleColumnWidths.Form, wideItem.right - wideItem.left, "宽屏评论条目应上限为 640dp")
            assertEquals(320.dp, wideItem.left, "1280dp 下 640dp 评论条目应水平居中")
        }
}
