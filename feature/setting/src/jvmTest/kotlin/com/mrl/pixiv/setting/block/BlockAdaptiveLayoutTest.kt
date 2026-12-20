package com.mrl.pixiv.setting.block

import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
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
import com.mrl.pixiv.common.data.Tag
import com.mrl.pixiv.common.data.User
import com.mrl.pixiv.common.data.mute.ForText
import com.mrl.pixiv.common.data.mute.MutedResp
import com.mrl.pixiv.common.data.mute.MutedTag
import com.mrl.pixiv.common.data.mute.MutedUser
import com.mrl.pixiv.common.datasource.local.entity.BlockTagEntity
import com.mrl.pixiv.common.router.Destination
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.back
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * 验证屏蔽体系（屏蔽主入口双栏高亮、云端屏蔽 720dp 响应式双列、本地屏蔽单列 640dp 居中）的自适应布局行为。
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoilApi::class)
class BlockAdaptiveLayoutTest {
    private val previewHandler = AsyncImagePreviewHandler {
        ColorImage(color = 0xFF6750A4.toInt(), width = 80, height = 80)
    }

    private val sampleCloudMuteData = MutedResp(
        forText = ForText(muteLimitCountIfNoPremium = 1, muteLimitCountIfPremium = 500),
        muteLimitCount = 500,
        mutedCount = 4,
        mutedUsers = listOf(
            MutedUser(isPremiumSlot = false, user = User(id = 89412035L, name = "AI量産工房_09")),
            MutedUser(isPremiumSlot = true, user = User(id = 73104928L, name = "無断転載まとめ")),
        ),
        mutedUsersCount = 2,
        mutedTags = listOf(
            MutedTag(isPremiumSlot = true, tag = Tag(name = "AI生成")),
            MutedTag(isPremiumSlot = true, tag = Tag(name = "R-18G")),
        ),
        mutedTagsCount = 2,
    )

    @Test
    fun resolveSelectedBlockEntryMapsAllSixBlockDestinationsAndIgnoresOthers() {
        assertNull(resolveSelectedBlockEntry(null))
        assertNull(resolveSelectedBlockEntry(Destination.Setting))
        assertNull(resolveSelectedBlockEntry(Destination.ProfileDetail(18492031L)))

        assertEquals(BlockSettingsEntry.CloudMute, resolveSelectedBlockEntry(Destination.CloudMute))
        assertEquals(BlockSettingsEntry.Illust, resolveSelectedBlockEntry(Destination.BlockIllust))
        assertEquals(BlockSettingsEntry.Novel, resolveSelectedBlockEntry(Destination.BlockNovel))
        assertEquals(BlockSettingsEntry.User, resolveSelectedBlockEntry(Destination.BlockUser))
        assertEquals(BlockSettingsEntry.Tag, resolveSelectedBlockEntry(Destination.BlockTag))
        assertEquals(BlockSettingsEntry.Comment, resolveSelectedBlockEntry(Destination.BlockComments))
    }

    @Test
    fun blockSettingsHighlightsActiveDetailRootAndPersistsWhenCommentsDrillIntoProfile() =
        runDesktopComposeUiTest(width = 640, height = 900, testTimeout = 30.seconds) {
            var isSplit by mutableStateOf(false)
            var activeDetailPayloads by mutableStateOf<List<Any>>(emptyList())
            val counts = mapOf(
                BlockCategory.Illust to 7,
                BlockCategory.Novel to 6,
                BlockCategory.User to 6,
                BlockCategory.Tag to 9,
                BlockCategory.Comment to 5,
            )

            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true,
                    LocalPaneLayoutInfo provides PaneLayoutInfo(
                        size = DpSize(if (isSplit) 420.dp else 640.dp, 900.dp),
                        role = if (isSplit) PaneRole.Source else PaneRole.Single,
                        isSplit = isSplit,
                        activeDetailPayloads = activeDetailPayloads,
                    ),
                ) {
                    MaterialExpressiveTheme {
                        BlockSettingsContent(
                            counts = counts,
                            onOpenCloud = {},
                            onOpenLocal = {},
                            onBack = {},
                            modifier = Modifier
                                .width(if (isSplit) 420.dp else 640.dp)
                                .fillMaxSize(),
                        )
                    }
                }
            }

            // 1. 单页未分栏态：所有入口均不高亮。
            waitForIdle()
            BlockSettingsEntry.entries.forEach { entry ->
                onNodeWithTag("$BLOCK_SETTINGS_ROW_TAG_PREFIX${entry.name}").assertNotSelected()
            }

            // 2. 双栏打开云端屏蔽：仅高亮「Pixiv 云端屏蔽」。
            runOnIdle {
                isSplit = true
                activeDetailPayloads = listOf(Destination.CloudMute)
            }
            waitForIdle()
            onNodeWithTag("$BLOCK_SETTINGS_ROW_TAG_PREFIX${BlockSettingsEntry.CloudMute.name}").assertIsSelected()
            onNodeWithTag("$BLOCK_SETTINGS_ROW_TAG_PREFIX${BlockSettingsEntry.Comment.name}").assertNotSelected()

            // 3. 切换右栏至屏蔽标签：高亮切换至「屏蔽标签」。
            runOnIdle {
                activeDetailPayloads = listOf(Destination.BlockTag)
            }
            waitForIdle()
            onNodeWithTag("$BLOCK_SETTINGS_ROW_TAG_PREFIX${BlockSettingsEntry.Tag.name}").assertIsSelected()
            onNodeWithTag("$BLOCK_SETTINGS_ROW_TAG_PREFIX${BlockSettingsEntry.CloudMute.name}").assertNotSelected()

            // 4. 右栏在屏蔽评论中继续钻取画师主页：根路由仍为 BlockComments，左栏持续高亮「屏蔽评论」。
            runOnIdle {
                activeDetailPayloads = listOf(
                    Destination.BlockComments,
                    Destination.ProfileDetail(18492031L),
                )
            }
            waitForIdle()
            onNodeWithTag("$BLOCK_SETTINGS_ROW_TAG_PREFIX${BlockSettingsEntry.Comment.name}").assertIsSelected()
            onNodeWithTag("$BLOCK_SETTINGS_ROW_TAG_PREFIX${BlockSettingsEntry.Tag.name}").assertNotSelected()

            // 5. 回退单页后清除左栏高亮。
            runOnIdle {
                isSplit = false
                activeDetailPayloads = emptyList()
            }
            waitForIdle()
            onNodeWithTag("$BLOCK_SETTINGS_ROW_TAG_PREFIX${BlockSettingsEntry.Comment.name}").assertNotSelected()
        }

    @Test
    fun cloudMuteSwitchesBetweenStackedSingleColumnAndDualColumnsAt720dp() =
        runDesktopComposeUiTest(width = 1280, height = 960, testTimeout = 30.seconds) {
            var paneWidth by mutableStateOf(390.dp)

            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true,
                    LocalAsyncImagePreviewHandler provides previewHandler,
                ) {
                    MaterialExpressiveTheme {
                        CloudMutePage(
                            state = CloudMuteState(data = sampleCloudMuteData),
                            onBack = {},
                            onRefresh = {},
                            onAdd = {},
                            onImport = {},
                            onRemoveUser = {},
                            onRemoveTag = {},
                            modifier = Modifier
                                .width(paneWidth)
                                .fillMaxHeight(),
                        )
                    }
                }
            }

            // 1. 390dp 窄屏：单列上下堆叠，屏蔽用户在屏蔽标签上方。
            waitForIdle()
            val phoneUsers = onNodeWithTag(CLOUD_MUTE_USERS_SECTION_TAG).getUnclippedBoundsInRoot()
            val phoneTags = onNodeWithTag(CLOUD_MUTE_TAGS_SECTION_TAG).getUnclippedBoundsInRoot()
            assertTrue(
                phoneTags.top >= phoneUsers.bottom,
                "390dp 窄屏下屏蔽标签应在屏蔽用户下方: users=$phoneUsers, tags=$phoneTags",
            )

            // 2. 500dp 窄右栏（< 720dp）：保持单列上下堆叠。
            runOnIdle { paneWidth = 500.dp }
            waitForIdle()
            val splitNarrowUsers = onNodeWithTag(CLOUD_MUTE_USERS_SECTION_TAG).getUnclippedBoundsInRoot()
            val splitNarrowTags = onNodeWithTag(CLOUD_MUTE_TAGS_SECTION_TAG).getUnclippedBoundsInRoot()
            assertTrue(
                splitNarrowTags.top >= splitNarrowUsers.bottom,
                "500dp 窄右栏下应保持单列上下堆叠: users=$splitNarrowUsers, tags=$splitNarrowTags",
            )

            // 3. 720dp 竖屏平板（== 720dp）：切换为左屏蔽用户、右屏蔽标签的等宽双列。
            runOnIdle { paneWidth = 720.dp }
            waitForIdle()
            val tabletUsers = onNodeWithTag(CLOUD_MUTE_USERS_SECTION_TAG).assertIsDisplayed().getUnclippedBoundsInRoot()
            val tabletTags = onNodeWithTag(CLOUD_MUTE_TAGS_SECTION_TAG).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue(
                tabletTags.left >= tabletUsers.right,
                "720dp 窗格下屏蔽标签应在屏蔽用户右侧: users=$tabletUsers, tags=$tabletTags",
            )
            assertTrue(
                abs((tabletUsers.right - tabletUsers.left).value - (tabletTags.right - tabletTags.left).value) <= 2f,
                "720dp 双列宽度应相等: users=$tabletUsers, tags=$tabletTags",
            )

            // 4. 1280dp 桌面宽屏：顶栏保持全宽，内容区收束在 960dp 居中并保持左右等宽双列。
            runOnIdle { paneWidth = 1280.dp }
            waitForIdle()
            val wideTopBar = onNodeWithTag(CLOUD_MUTE_TOP_BAR_TAG).getUnclippedBoundsInRoot()
            assertEquals(1280.dp, wideTopBar.right - wideTopBar.left, "宽屏顶栏应保持全窗格宽")
            val wideOverview = onNodeWithTag(CLOUD_MUTE_OVERVIEW_TAG).getUnclippedBoundsInRoot()
            assertEquals(CloudMuteWideMaxWidth, wideOverview.right - wideOverview.left, "双列态外层容器应上限为 960dp")
            assertEquals(160.dp, wideOverview.left, "1280dp 下 960dp 容器应水平居中")
            val wideUsers = onNodeWithTag(CLOUD_MUTE_USERS_SECTION_TAG).assertIsDisplayed().getUnclippedBoundsInRoot()
            val wideTags = onNodeWithTag(CLOUD_MUTE_TAGS_SECTION_TAG).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue(
                wideTags.left >= wideUsers.right,
                "1280dp 下屏蔽标签应在屏蔽用户右侧: users=$wideUsers, tags=$wideTags",
            )

            // 5. 缩窄至 719dp（< 720dp）：回退单列上下堆叠。
            runOnIdle { paneWidth = 719.dp }
            waitForIdle()
            val collapsedUsers = onNodeWithTag(CLOUD_MUTE_USERS_SECTION_TAG).getUnclippedBoundsInRoot()
            val collapsedTags = onNodeWithTag(CLOUD_MUTE_TAGS_SECTION_TAG).getUnclippedBoundsInRoot()
            assertTrue(
                collapsedTags.top >= collapsedUsers.bottom,
                "719dp 窗格下应回退单列上下堆叠: users=$collapsedUsers, tags=$collapsedTags",
            )
        }

    @Test
    fun blockListPageKeepsTopBarFullWidthAndCentersItemsTo640dpOnWidePane() =
        runDesktopComposeUiTest(width = 1280, height = 800, testTimeout = 30.seconds) {
            var paneWidth by mutableStateOf(390.dp)
            var backDescription = ""
            val tags = listOf(
                BlockTagEntity(tag = ".*(抽奖|福利).*", isRegex = true),
                BlockTagEntity(tag = "AI生成", isRegex = false),
            )

            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true,
                    LocalPaneLayoutInfo provides PaneLayoutInfo(
                        size = DpSize(paneWidth, 800.dp),
                        role = PaneRole.Detail,
                        isSplit = paneWidth >= 804.dp,
                    ),
                ) {
                    MaterialExpressiveTheme {
                        backDescription = stringResource(RStrings.back)
                        BlockTagPage(
                            tags = tags,
                            onRemove = {},
                            onAdd = { _, _ -> },
                            onBack = {},
                            modifier = Modifier
                                .width(paneWidth)
                                .fillMaxSize(),
                        )
                    }
                }
            }

            // 1. 390dp 窄屏：条目占满扣除左右 16dp 边距后的宽度。
            waitForIdle()
            val narrowItem = onNodeWithTag("${BLOCK_LIST_ITEM_TAG_PREFIX}0").getUnclippedBoundsInRoot()
            assertEquals(390.dp - 32.dp, narrowItem.right - narrowItem.left)
            onNodeWithContentDescription(backDescription).assertIsDisplayed()

            // 2. 1280dp 宽屏：顶栏全宽且保留返回键，分段条目居中收束至 640dp（left = 320dp）。
            runOnIdle { paneWidth = 1280.dp }
            waitForIdle()
            val wideTopBar = onNodeWithTag(BLOCK_LIST_TOP_BAR_TAG).getUnclippedBoundsInRoot()
            assertEquals(1280.dp, wideTopBar.right - wideTopBar.left, "宽屏顶栏应保持全窗格宽")
            onNodeWithContentDescription(backDescription).assertIsDisplayed()
            val wideItem = onNodeWithTag("${BLOCK_LIST_ITEM_TAG_PREFIX}0").getUnclippedBoundsInRoot()
            assertEquals(SingleColumnWidths.Form, wideItem.right - wideItem.left, "宽屏条目应上限为 640dp")
            assertEquals(320.dp, wideItem.left, "1280dp 下 640dp 条目应水平居中")
        }

    private fun SemanticsNodeInteraction.assertNotSelected(): SemanticsNodeInteraction = assert(
        SemanticsMatcher("is not selected") { node ->
            node.config.getOrNull(SemanticsProperties.Selected) != true
        },
    )
}
