package com.mrl.pixiv.community

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.layout.LocalPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneRole
import com.mrl.pixiv.common.data.User
import com.mrl.pixiv.common.router.Destination
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * 验证社区发现用户列表（推荐作者/相似作者/我的粉丝）的自适应列数与双栏左栏选中高亮。
 */
@OptIn(ExperimentalTestApi::class)
class CommunityUsersAdaptiveLayoutTest {
    private val sampleUsers = listOf(
        User(id = 3001L, name = "画师一", account = "artist_one"),
        User(id = 3002L, name = "画师二", account = "artist_two"),
        User(id = 3003L, name = "画师三", account = "artist_three"),
    )

    @Test
    fun adaptsColumnsByPaneWidthAndHighlightsActiveSplitProfile() =
        runDesktopComposeUiTest(width = 1200, height = 800, testTimeout = 30.seconds) {
            var paneWidth by mutableStateOf(540.dp)
            var isSplit by mutableStateOf(true)
            var activePayloads by mutableStateOf<List<Any>>(listOf(Destination.ProfileDetail(3002L)))
            val gridState = LazyGridState()

            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalPaneLayoutInfo provides PaneLayoutInfo(
                        size = DpSize(paneWidth, 800.dp),
                        role = if (isSplit) PaneRole.Source else PaneRole.Single,
                        isSplit = isSplit,
                        activeDetailPayloads = activePayloads,
                    ),
                ) {
                    MaterialExpressiveTheme {
                        CommunityUsersGrid(
                            gridState = gridState,
                            bottomContentPadding = 24.dp,
                            modifier = Modifier
                                .width(paneWidth)
                                .fillMaxSize(),
                        ) { activeUserId ->
                            items(sampleUsers.size) { index ->
                                val user = sampleUsers[index]
                                CommunityUserCardContent(
                                    user = user,
                                    works = emptyList(),
                                    following = false,
                                    isUpdatingFollow = false,
                                    selected = activeUserId == user.id,
                                )
                            }
                        }
                    }
                }
            }

            // 1. 540dp 双栏窄左栏（< 600dp）：自动单列，展示 @account 副标题，并高亮右栏打开的画师。
            waitForIdle()
            runOnIdle {
                assertTrue(gridState.layoutInfo.visibleItemsInfo.all { it.column == 0 }, "540dp 窄左栏应为单列")
            }
            onNodeWithText("@artist_two").assertIsDisplayed()
            onNodeWithTag("${COMMUNITY_USER_CARD_TAG_PREFIX}3002").assertIsSelected()
            onNodeWithTag("${COMMUNITY_USER_CARD_TAG_PREFIX}3001").assertIsNotSelected()

            // 2. 720dp 宽窗格展开为 2 列。
            runOnIdle { paneWidth = 720.dp }
            waitForIdle()
            runOnIdle {
                assertEquals(
                    setOf(0, 1),
                    gridState.layoutInfo.visibleItemsInfo.map { it.column }.toSet(),
                    "720dp 应展开为 2 列",
                )
            }

            // 3. 1200dp 单栏展开为 3 列，且关闭双栏后自动取消选中态。
            runOnIdle {
                paneWidth = 1200.dp
                isSplit = false
                activePayloads = emptyList()
            }
            waitForIdle()
            runOnIdle {
                assertEquals(
                    setOf(0, 1, 2),
                    gridState.layoutInfo.visibleItemsInfo.map { it.column }.toSet(),
                    "1200dp 应展开为 3 列",
                )
            }
            onNodeWithTag("${COMMUNITY_USER_CARD_TAG_PREFIX}3002").assertIsNotSelected()
        }
}
