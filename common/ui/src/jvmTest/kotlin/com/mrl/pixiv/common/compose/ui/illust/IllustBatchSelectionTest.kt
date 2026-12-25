package com.mrl.pixiv.common.compose.ui.illust

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.LocalKeyEventFlow
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.ImageUrls
import com.mrl.pixiv.common.data.MetaSinglePage
import com.mrl.pixiv.common.data.Type
import com.mrl.pixiv.common.data.User
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.batch_download_confirm_title
import com.mrl.pixiv.strings.batch_download_skip_ugoira
import com.mrl.pixiv.strings.batch_download_start
import com.mrl.pixiv.strings.download
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalSharedTransitionApi::class)
class IllustBatchSelectionTest {
    @Test
    fun controllerFiltersBlockedWorksSupportsRangeAndFreezesSnapshot() {
        var blockedIds = setOf(2L)
        val controller = IllustBatchSelectionController(isBlocked = { it.id in blockedIds })
        val items = listOf(
            sampleIllust(id = 1L, pageCount = 3),
            sampleIllust(id = 2L, pageCount = 1),
            sampleIllust(id = 3L, type = Type.Ugoira, pageCount = 1),
            sampleIllust(id = 4L, pageCount = 2),
        )
        controller.registerItemsProvider("list") { items }

        // 被屏蔽作品不能进入多选。
        controller.enterAndSelect(items[1])
        assertFalse(controller.isActive)

        // 进入多选并连选 1..4，自动跳过被屏蔽的第 2 项。
        controller.enterAndSelect(items[0])
        controller.selectRange(items[3])
        assertEquals(listOf(1L, 3L, 4L), controller.snapshotForSubmit().map { it.id })
        assertEquals(3, controller.summary.selectedWorkCount)
        assertEquals(6, controller.summary.totalOutputCount)
        assertEquals(1, controller.summary.ugoiraCount)

        // 跳过动图并实时复核新屏蔽的作品。
        blockedIds = setOf(2L, 4L)
        assertEquals(listOf(1L), controller.snapshotForSubmit(skipUgoira = true).map { it.id })

        // selectAll 同样排除已屏蔽作品。
        controller.clearSelection()
        controller.selectAll()
        assertEquals(listOf(1L, 3L), controller.snapshotForSubmit().map { it.id })
    }

    @Test
    fun hostScopesMultiSelectExitsOnScopeChangeAndRespectsPermissionDecision() =
        runDesktopComposeUiTest(width = 480, height = 720) {
            val illust1 = sampleIllust(id = 101L, pageCount = 2)
            val illust2 = sampleIllust(id = 102L, pageCount = 1)
            val previewIllust = sampleIllust(id = 999L, pageCount = 1)
            var scopeKey by mutableStateOf("tab-1")
            var allowEnqueue by mutableStateOf(false)
            val openedIds = mutableListOf<Long>()
            var submittedIds: List<Long> = emptyList()
            val controller = IllustBatchSelectionController(isBlocked = { false })

            setContent {
                val keyEvents = remember { MutableSharedFlow<KeyEvent>() }
                CompositionLocalProvider(
                    LocalKeyEventFlow provides keyEvents,
                    LocalInspectionMode provides true,
                ) {
                    MaterialExpressiveTheme {
                        SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
                            IllustBatchSelectionHost(
                                scopeKey = scopeKey,
                                controller = controller,
                                onEnqueueBatch = { takeSnapshot, _ ->
                                    if (!allowEnqueue) {
                                        false
                                    } else {
                                        submittedIds = takeSnapshot().map { it.id }
                                        true
                                    }
                                },
                            ) { hostController, _, _, _ ->
                                RegisterIllustBatchItems(hostController, token = "grid", active = true) {
                                    listOf(illust1, illust2)
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    // 未包裹 ProvideIllustBatchSelection 的预览卡不能触发多选。
                                    SquareIllustItem(
                                        illust = previewIllust,
                                        isBookmarked = false,
                                        onBookmarkClick = { _, _, _ -> },
                                        navToPictureScreen = { openedIds += previewIllust.id },
                                        sharedElementSlot = "preview:999",
                                        modifier = Modifier
                                            .width(120.dp)
                                            .testTag("preview_card"),
                                    )
                                    ProvideIllustBatchSelection(hostController) {
                                        SquareIllustItem(
                                            illust = illust1,
                                            isBookmarked = false,
                                            onBookmarkClick = { _, _, _ -> },
                                            navToPictureScreen = { openedIds += illust1.id },
                                            sharedElementSlot = "grid:101",
                                            modifier = Modifier
                                                .width(120.dp)
                                                .testTag("grid_card_1"),
                                        )
                                        SquareIllustItem(
                                            illust = illust2,
                                            isBookmarked = false,
                                            onBookmarkClick = { _, _, _ -> },
                                            navToPictureScreen = { openedIds += illust2.id },
                                            sharedElementSlot = "grid:102",
                                            modifier = Modifier
                                                .width(120.dp)
                                                .testTag("grid_card_2"),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 1. 作用域外的预览卡长按不会进入多选，点击仍走普通打开。
            onNodeWithTag("preview_card").performTouchInput { longClick() }
            waitForIdle()
            assertFalse(controller.isActive)
            onNodeWithTag("preview_card").performClick()
            waitForIdle()
            assertEquals(listOf(999L), openedIds)

            // 2. 作用域内长按进入多选，连续快速点击不受 1000ms 防连点节流影响。
            onNodeWithTag("grid_card_1").performTouchInput { longClick() }
            waitForIdle()
            assertTrue(controller.isActive)
            assertTrue(controller.isSelected(101L))
            onNodeWithTag("grid_card_2").performClick()
            waitForIdle()
            assertTrue(controller.isSelected(102L))
            onNodeWithTag(ILLUSTRATION_BATCH_TOOLBAR_TAG).assertIsDisplayed()

            // 3. 授权被拒时保留多选态；授权通过后冻结快照并退出多选。
            val downloadDesc = runBlocking { getString(RStrings.download) }
            onNodeWithContentDescription(downloadDesc).performClick()
            waitForIdle()
            assertTrue(controller.isActive)
            assertTrue(submittedIds.isEmpty())

            allowEnqueue = true
            onNodeWithContentDescription(downloadDesc).performClick()
            waitForIdle()
            assertFalse(controller.isActive)
            assertEquals(listOf(101L, 102L), submittedIds)

            // 4. scopeKey 切换时自动退出多选。
            onNodeWithTag("grid_card_1").performTouchInput { longClick() }
            waitForIdle()
            assertTrue(controller.isActive)
            runOnIdle { scopeKey = "tab-2" }
            waitForIdle()
            assertFalse(controller.isActive)
            assertEquals(0, controller.summary.selectedWorkCount)
        }

    @Test
    fun confirmDialogDisablesStartWhenAllSelectedAreUgoiraAndSkipped() =
        runDesktopComposeUiTest(width = 480, height = 720) {
            val controller = IllustBatchSelectionController(isBlocked = { false })
            val ugoiras = List(51) { index ->
                sampleIllust(id = 1000L + index, type = Type.Ugoira, pageCount = 1)
            }
            var confirmedSkipUgoira: Boolean? = null

            var confirmedCount = 0

            setContent {
                val keyEvents = remember { MutableSharedFlow<KeyEvent>() }
                CompositionLocalProvider(
                    LocalKeyEventFlow provides keyEvents,
                    LocalInspectionMode provides true,
                ) {
                    MaterialExpressiveTheme {
                        IllustBatchSelectionHost(
                            scopeKey = "confirm-test",
                            controller = controller,
                            onEnqueueBatch = { takeSnapshot, skipUgoira ->
                                confirmedSkipUgoira = skipUgoira
                                confirmedCount = takeSnapshot().size
                                true
                            },
                        ) { hostController, _, _, _ ->
                            RegisterIllustBatchItems(hostController, token = "ugoira-list", active = true) {
                                ugoiras
                            }
                        }
                    }
                }
            }

            runOnIdle {
                controller.enter()
                controller.selectAll()
            }
            waitForIdle()

            val downloadDesc = runBlocking { getString(RStrings.download) }
            val confirmTitle = runBlocking { getString(RStrings.batch_download_confirm_title) }
            val skipUgoiraText = runBlocking { getString(RStrings.batch_download_skip_ugoira, 51) }
            val startText = runBlocking { getString(RStrings.batch_download_start) }

            onNodeWithContentDescription(downloadDesc).performClick()
            waitForIdle()
            onNodeWithText(confirmTitle).assertIsDisplayed()
            onNodeWithText(startText).assertIsEnabled()

            // 勾选跳过动图后有效数量归零，开始下载按钮应禁用。
            onNodeWithText(skipUgoiraText).performClick()
            waitForIdle()
            onNodeWithText(startText).assertIsNotEnabled()

            // 取消勾选后恢复可用并可正常提交。
            onNodeWithText(skipUgoiraText).performClick()
            waitForIdle()
            onNodeWithText(startText).assertIsEnabled().performClick()
            waitForIdle()
            assertEquals(false, confirmedSkipUgoira)
            assertEquals(51, confirmedCount)
            assertFalse(controller.isActive)
        }

    private fun sampleIllust(
        id: Long,
        type: Type = Type.Illust,
        pageCount: Int = 1,
    ) = Illust(
        id = id,
        title = "Illust $id",
        type = type,
        imageUrls = ImageUrls(),
        user = User(id = id, name = "Author $id"),
        width = 400,
        height = 400,
        pageCount = pageCount,
        metaSinglePage = MetaSinglePage(),
        totalView = 10,
        totalBookmarks = 5,
        isBookmarked = false,
    )
}
