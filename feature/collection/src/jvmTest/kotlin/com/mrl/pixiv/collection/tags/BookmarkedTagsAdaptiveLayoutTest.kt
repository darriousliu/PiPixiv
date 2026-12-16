package com.mrl.pixiv.collection.tags

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.layout.LocalPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneRole
import com.mrl.pixiv.common.compose.layout.SingleColumnWidths
import com.mrl.pixiv.common.data.Tag
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.delete
import org.jetbrains.compose.resources.stringResource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

/**
 * 验证收藏标签页宽屏 640dp 单列居中与行尾删除按钮，及窄屏隐藏行尾删除按钮的行为。
 */
@OptIn(ExperimentalTestApi::class)
class BookmarkedTagsAdaptiveLayoutTest {
    private val sampleTags = listOf(
        Tag(name = "風景", translatedName = "风景"),
        Tag(name = "オリジナル", translatedName = "原创"),
    )

    @Test
    fun widePaneCentersTo640dpWithTrailingDeleteButtonWhileCompactHidesDeleteButton() =
        runDesktopComposeUiTest(width = 1200, height = 800, testTimeout = 30.seconds) {
            var paneWidth by mutableStateOf(390.dp)
            var deleteDescription = ""
            val removedTags = mutableListOf<String>()

            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalPaneLayoutInfo provides PaneLayoutInfo(
                        size = DpSize(paneWidth, 800.dp),
                        role = PaneRole.Single,
                        isSplit = false,
                    ),
                ) {
                    MaterialExpressiveTheme {
                        deleteDescription = stringResource(RStrings.delete)
                        BookmarkedTagsContent(
                            tags = sampleTags,
                            onBack = {},
                            onTagClick = {},
                            onRemoveTag = { removedTags += it.name },
                            modifier = Modifier
                                .width(paneWidth)
                                .fillMaxSize(),
                        )
                    }
                }
            }

            // 1. 窄屏（390dp）：保持常规单列，不展示行尾显式删除按钮。
            waitForIdle()
            val narrowItem = onNodeWithTag("${BOOKMARKED_TAG_ITEM_TAG_PREFIX}0").getUnclippedBoundsInRoot()
            assertEquals(390.dp - 32.dp, narrowItem.right - narrowItem.left, "窄屏条目应铺满扣除 16dp 边距后的宽度")
            onAllNodesWithContentDescription(deleteDescription).assertCountEquals(0)

            // 2. 宽屏（1200dp）：条目收束至 640dp 并水平居中，每行行尾展示删除按钮且可触发删除回调。
            runOnIdle { paneWidth = 1200.dp }
            waitForIdle()
            val wideItem = onNodeWithTag("${BOOKMARKED_TAG_ITEM_TAG_PREFIX}0").getUnclippedBoundsInRoot()
            assertEquals(SingleColumnWidths.Form, wideItem.right - wideItem.left, "宽屏条目宽度应上限为 640dp")
            assertEquals(280.dp, wideItem.left, "1200dp 下 640dp 条目应水平居中")
            val deleteButtons = onAllNodesWithContentDescription(deleteDescription)
            deleteButtons.assertCountEquals(sampleTags.size)
            deleteButtons[0].performClick()
            waitForIdle()
            assertEquals(listOf("風景"), removedTags)
        }
}
