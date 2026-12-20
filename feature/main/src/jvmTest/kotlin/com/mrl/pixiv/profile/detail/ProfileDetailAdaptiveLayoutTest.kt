package com.mrl.pixiv.profile.detail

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
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.layout.LocalPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneRole
import com.mrl.pixiv.common.data.AiType
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.ImageUrls
import com.mrl.pixiv.common.data.MetaSinglePage
import com.mrl.pixiv.common.data.Novel
import com.mrl.pixiv.common.data.Series
import com.mrl.pixiv.common.data.Type
import com.mrl.pixiv.common.data.User
import com.mrl.pixiv.common.data.XRestrict
import com.mrl.pixiv.common.data.user.Profile
import com.mrl.pixiv.common.data.user.UserDetailResp
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.back
import kotlinx.collections.immutable.persistentListOf
import org.jetbrains.compose.resources.stringResource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * 验证画师主页在窗格宽度 < 840dp（含手机与双栏右栏挂载态）保持上下纵向流，
 * 在 >= 840dp 切换为左 320dp 粘性资料栏 + 右作品区横向双区布局。
 */
@OptIn(ExperimentalTestApi::class)
class ProfileDetailAdaptiveLayoutTest {
    private val sampleArtist = User(
        id = 2751784L,
        name = "望月けい",
        account = "mochizuki",
        comment = "自由插画师，主要创作角色设计与背景插画。",
    )

    private fun sampleIllust(id: Long, type: Type = Type.Illust) = Illust(
        id = id,
        title = "作品 $id",
        type = type,
        imageUrls = ImageUrls(),
        user = sampleArtist,
        width = 800,
        height = 1000,
        metaSinglePage = MetaSinglePage(),
        totalView = 100L,
        totalBookmarks = 20L,
        isBookmarked = false,
    )

    private fun sampleNovel(id: Long) = Novel(
        id = id,
        title = "短篇小说 $id",
        caption = "简介",
        restrict = 0L,
        xRestrict = XRestrict.Normal,
        isOriginal = true,
        imageUrls = ImageUrls(),
        createDate = "2026-03-01T00:00:00+09:00",
        tags = emptyList(),
        pageCount = 1L,
        textLength = 2500L,
        user = sampleArtist,
        series = Series(),
        isBookmarked = false,
        totalBookmarks = 12L,
        totalView = 90L,
        visible = true,
        isMuted = false,
        isMypixivOnly = false,
        isXRestricted = false,
        novelAiType = AiType.NotAiGeneratedWork,
    )

    private val sampleState = ProfileDetailState(
        userInfo = UserDetailResp(
            user = sampleArtist,
            profile = Profile(
                totalFollowUsers = 128,
                totalIllusts = 64,
                isPremium = true,
            ),
        ),
        userIllusts = persistentListOf(sampleIllust(1L), sampleIllust(2L), sampleIllust(3L)),
        userMangas = persistentListOf(sampleIllust(11L, Type.Manga)),
        userNovels = persistentListOf(sampleNovel(21L)),
        userBookmarksIllusts = persistentListOf(sampleIllust(31L)),
        userBookmarksNovels = persistentListOf(sampleNovel(41L)),
    )

    @Test
    fun switchesBetweenVerticalFlowBelow840dpAndHorizontalTwoZoneAt840dpAndAbove() =
        runDesktopComposeUiTest(width = 1280, height = 800, testTimeout = 30.seconds) {
            var paneWidth by mutableStateOf(390.dp)
            var paneRole by mutableStateOf(PaneRole.Single)
            var isSplit by mutableStateOf(false)
            var backDescription = ""

            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true,
                    LocalPaneLayoutInfo provides PaneLayoutInfo(
                        size = DpSize(paneWidth, 800.dp),
                        role = paneRole,
                        isSplit = isSplit,
                    ),
                ) {
                    MaterialExpressiveTheme {
                        backDescription = stringResource(RStrings.back)
                        ProfileDetailContent(
                            state = sampleState,
                            isBlocked = false,
                            isSelf = false,
                            isFollowing = false,
                            isUpdatingFollow = false,
                            onBack = {},
                            onOpenImage = {},
                            onToggleFollow = {},
                            onPrivateFollow = {},
                            onBlockUser = {},
                            onRemoveBlockUser = {},
                            onFollowing = {},
                            onCopy = {},
                            onLoadWebProfile = {},
                            onReportUser = {},
                            onRelatedUsers = {},
                            onMangaSeries = {},
                            onOpenIllustsAll = {},
                            onOpenMangasAll = {},
                            onOpenNovelsAll = {},
                            onOpenBookmarksIllustsAll = {},
                            onOpenBookmarksNovelsAll = {},
                            navToPictureScreen = { _, _, _ -> },
                            onNovelClick = {},
                            onSeriesClick = {},
                            modifier = Modifier
                                .width(paneWidth)
                                .fillMaxSize(),
                        )
                    }
                }
            }

            // 1. 390dp 窄屏：纵向流，保留左上角返回键。
            waitForIdle()
            onNodeWithTag(PROFILE_NARROW_LIST_TAG).assertIsDisplayed()
            assertEquals(0, onAllNodesWithTag(PROFILE_WIDE_SIDEBAR_TAG).fetchSemanticsNodes().size)
            onNodeWithContentDescription(backDescription).assertIsDisplayed()

            // 2. 560dp 双栏右栏挂载态（< 840dp）：仍自动维持纵向流并保留返回键。
            runOnIdle {
                paneWidth = 560.dp
                paneRole = PaneRole.Detail
                isSplit = true
            }
            waitForIdle()
            onNodeWithTag(PROFILE_NARROW_LIST_TAG).assertIsDisplayed()
            assertEquals(0, onAllNodesWithTag(PROFILE_WIDE_SIDEBAR_TAG).fetchSemanticsNodes().size)
            onNodeWithContentDescription(backDescription).assertIsDisplayed()

            // 3. 1024dp 独立宽屏（>= 840dp）：切换为左 320dp 资料栏 + 右作品区横向双区布局。
            runOnIdle {
                paneWidth = 1024.dp
                paneRole = PaneRole.Single
                isSplit = false
            }
            waitForIdle()
            assertEquals(0, onAllNodesWithTag(PROFILE_NARROW_LIST_TAG).fetchSemanticsNodes().size)
            val sidebarBounds = onNodeWithTag(PROFILE_WIDE_SIDEBAR_TAG).getUnclippedBoundsInRoot()
            val showcaseBounds = onNodeWithTag(PROFILE_WIDE_SHOWCASE_TAG).getUnclippedBoundsInRoot()
            assertEquals(ProfileWideSidebarWidth, sidebarBounds.right - sidebarBounds.left, "左侧资料栏应固定为 320dp")
            assertEquals(sidebarBounds.top, showcaseBounds.top, "左右两区应顶部对齐")
            assertTrue(showcaseBounds.left > sidebarBounds.right, "右侧作品区应位于资料栏右侧")
            assertEquals(
                1024.dp - 24.dp - ProfileWideSidebarWidth - ProfileWidePaneSpacing,
                showcaseBounds.right - showcaseBounds.left,
                "右侧作品区应占满扣除左栏与间距后的全部剩余宽度",
            )
            onNodeWithContentDescription(backDescription).assertIsDisplayed()
        }
}
