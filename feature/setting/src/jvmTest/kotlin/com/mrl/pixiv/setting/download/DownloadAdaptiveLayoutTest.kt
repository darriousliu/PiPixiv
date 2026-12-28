package com.mrl.pixiv.setting.download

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
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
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
import com.mrl.pixiv.common.datasource.local.entity.DownloadEntity
import com.mrl.pixiv.common.datasource.local.entity.DownloadStatus
import com.mrl.pixiv.common.router.Destination
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * 验证下载管理页 < 600dp 全宽等分 Tab、>= 600dp 自然宽度 Tab 与 720dp 列表左缘同轴居中，
 * 以及右栏打开下载设置时顶栏齿轮按钮的分栏高亮。
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoilApi::class)
class DownloadAdaptiveLayoutTest {
    private val sampleDownloads = listOf(
        DownloadEntity(
            illustId = 124908312L,
            index = 0,
            title = "星海列车与夜航灯塔",
            userId = 1001L,
            userName = "藤原あき",
            thumbnailUrl = "",
            originalUrl = "",
            status = DownloadStatus.RUNNING.value,
            progress = 0.68f,
            createTime = 1_700_000_000_000L,
        ),
        DownloadEntity(
            illustId = 124812098L,
            index = 0,
            title = "深海图书馆的守夜人",
            userId = 1002L,
            userName = "久远寺",
            thumbnailUrl = "",
            originalUrl = "",
            status = DownloadStatus.FAILED.value,
            progress = 0f,
            createTime = 1_699_999_000_000L,
        ),
        DownloadEntity(
            illustId = 124790331L,
            index = 0,
            title = "晨雾森林与白鹿",
            userId = 1003L,
            userName = "Aoi Ogata",
            thumbnailUrl = "",
            originalUrl = "",
            status = DownloadStatus.SUCCESS.value,
            progress = 1f,
            createTime = 1_699_998_000_000L,
        ),
    )

    @Test
    fun adaptsTabBarAlignmentAndSettingsHighlightAcrossPaneWidths() =
        runDesktopComposeUiTest(width = 1280, height = 800, testTimeout = 30.seconds) {
            var paneWidth by mutableStateOf(390.dp)
            var isSplit by mutableStateOf(false)
            var activePayloads by mutableStateOf<List<Any>>(emptyList())

            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true,
                    LocalPaneLayoutInfo provides PaneLayoutInfo(
                        size = DpSize(paneWidth, 800.dp),
                        role = if (isSplit) PaneRole.Source else PaneRole.Single,
                        isSplit = isSplit,
                        activeDetailPayloads = activePayloads,
                    ),
                ) {
                    MaterialExpressiveTheme {
                        DownloadScreenContent(
                            groups = groupDownloadsByIllust(sampleDownloads),
                            filterStatus = DownloadState.FILTER_ALL,
                            onFilterChange = {},
                            onOpenWork = {},
                            onRetryPage = {},
                            onDeletePage = {},
                            onRetryGroup = {},
                            onDeleteGroup = {},
                            onBack = {},
                            onSettings = {},
                            modifier = Modifier
                                .width(paneWidth)
                                .fillMaxSize(),
                        )
                    }
                }
            }

            // 1. 390dp 窄屏（< 600dp）：使用全宽等分 PrimaryTabRow，齿轮未选中。
            waitForIdle()
            onNodeWithTag(DOWNLOAD_FIXED_TAB_ROW_TAG).assertIsDisplayed()
            onNodeWithTag(DOWNLOAD_SCROLLABLE_TAB_ROW_TAG).assertDoesNotExist()
            onNodeWithTag(DOWNLOAD_SETTINGS_BUTTON_TAG).assertIsNotSelected()
            val narrowTab0 = onNodeWithTag("${DOWNLOAD_TAB_TAG_PREFIX}0").getUnclippedBoundsInRoot()
            val narrowTab3 = onNodeWithTag("${DOWNLOAD_TAB_TAG_PREFIX}3").getUnclippedBoundsInRoot()
            assertEquals(
                narrowTab0.right - narrowTab0.left,
                narrowTab3.right - narrowTab3.left,
                "390dp 窄屏下 4 个 Tab 应保持等宽",
            )
            assertTrue(
                (narrowTab3.right - narrowTab0.left) >= 390.dp - 4.dp,
                "390dp 窄屏下 4 个 Tab 应等分占满整行: total=${narrowTab3.right - narrowTab0.left}",
            )

            // 2. 720dp 中等窗格（>= 600dp）：自然宽度 Tab 与列表共享 16dp 左缘，不拉伸占满 688dp。
            runOnIdle { paneWidth = 720.dp }
            waitForIdle()
            onNodeWithTag(DOWNLOAD_SCROLLABLE_TAB_ROW_TAG).assertIsDisplayed()
            onNodeWithTag(DOWNLOAD_FIXED_TAB_ROW_TAG).assertDoesNotExist()
            val mediumTab0 = onNodeWithTag("${DOWNLOAD_TAB_TAG_PREFIX}0").getUnclippedBoundsInRoot()
            val mediumTab3 = onNodeWithTag("${DOWNLOAD_TAB_TAG_PREFIX}3").getUnclippedBoundsInRoot()
            val mediumItem0 = onNodeWithTag("${DOWNLOAD_ITEM_TAG_PREFIX}0").getUnclippedBoundsInRoot()
            assertEquals(mediumItem0.left, mediumTab0.left, "720dp 下首 Tab 左缘应与下载卡片左缘同轴对齐")
            assertEquals(16.dp, mediumItem0.left)
            assertTrue(
                (mediumTab3.right - mediumTab0.left) < (mediumItem0.right - mediumItem0.left),
                "720dp 下 Tab 应保持自然宽度而非拉伸占满列表宽度",
            )

            // 3. 1280dp 宽屏：TopAppBar 保持 1280dp 全宽，列表收束至 720dp 居中，首 Tab 与列表精确同轴（280dp）。
            runOnIdle { paneWidth = 1280.dp }
            waitForIdle()
            val wideTopBar = onNodeWithTag(DOWNLOAD_TOP_BAR_TAG).getUnclippedBoundsInRoot()
            assertEquals(1280.dp, wideTopBar.right - wideTopBar.left, "1280dp 下顶栏应保持全窗格宽")
            val wideTab0 = onNodeWithTag("${DOWNLOAD_TAB_TAG_PREFIX}0").getUnclippedBoundsInRoot()
            val wideTab3 = onNodeWithTag("${DOWNLOAD_TAB_TAG_PREFIX}3").getUnclippedBoundsInRoot()
            val wideItem0 = onNodeWithTag("${DOWNLOAD_ITEM_TAG_PREFIX}0").getUnclippedBoundsInRoot()
            assertEquals(DownloadListMaxWidth, wideItem0.right - wideItem0.left, "宽屏下载卡片应上限 720dp")
            assertEquals(280.dp, wideItem0.left, "1280dp 下 720dp 下载列表应居中")
            assertEquals(wideItem0.left, wideTab0.left, "1280dp 下首 Tab 左缘应与居中列表左缘精确同轴")
            assertTrue(
                (wideTab3.right - wideTab0.left) < DownloadListMaxWidth,
                "1280dp 下 Tab 应保持自然宽度而非拉伸至 720dp",
            )

            // 4. 460dp 双栏左栏打开 FileNameFormat 右栏：左栏自动回退等分 Tab，右上齿轮高亮。
            runOnIdle {
                paneWidth = 460.dp
                isSplit = true
                activePayloads = listOf(Destination.FileNameFormat)
            }
            waitForIdle()
            onNodeWithTag(DOWNLOAD_FIXED_TAB_ROW_TAG).assertIsDisplayed()
            onNodeWithTag(DOWNLOAD_SCROLLABLE_TAB_ROW_TAG).assertDoesNotExist()
            onNodeWithTag(DOWNLOAD_SETTINGS_BUTTON_TAG).assertIsSelected()
        }

    @Test
    fun togglesMultiPageWorkGroupExpansionInVirtualList() =
        runDesktopComposeUiTest(width = 411, height = 800, testTimeout = 30.seconds) {
            val multiPageDownloads = listOf(
                DownloadEntity(
                    illustId = 9001L,
                    index = 0,
                    title = "多页漫画合集",
                    userId = 2001L,
                    userName = "画师甲",
                    thumbnailUrl = "",
                    originalUrl = "",
                    status = DownloadStatus.SUCCESS.value,
                    progress = 1f,
                    createTime = 1_700_000_000_000L,
                ),
                DownloadEntity(
                    illustId = 9001L,
                    index = 1,
                    title = "多页漫画合集",
                    userId = 2001L,
                    userName = "画师甲",
                    thumbnailUrl = "",
                    originalUrl = "",
                    status = DownloadStatus.FAILED.value,
                    progress = 0f,
                    createTime = 1_700_000_000_001L,
                ),
            )
            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalInspectionMode provides true,
                    LocalPaneLayoutInfo provides PaneLayoutInfo(
                        size = DpSize(411.dp, 800.dp),
                        role = PaneRole.Single,
                        isSplit = false,
                    ),
                ) {
                    MaterialExpressiveTheme {
                        DownloadScreenContent(
                            groups = groupDownloadsByIllust(multiPageDownloads),
                            filterStatus = DownloadState.FILTER_ALL,
                            onFilterChange = {},
                            onOpenWork = {},
                            onRetryPage = {},
                            onDeletePage = {},
                            onRetryGroup = {},
                            onDeleteGroup = {},
                            onBack = {},
                            onSettings = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }

            waitForIdle()
            onNodeWithTag("${DOWNLOAD_ITEM_TAG_PREFIX}0").assertIsDisplayed()
            onNodeWithTag("${DOWNLOAD_GROUP_PAGE_TAG_PREFIX}9001_0").assertDoesNotExist()

            // 点击汇总行展开子页，再次点击收起。
            onNodeWithTag("${DOWNLOAD_ITEM_TAG_PREFIX}0").performClick()
            waitForIdle()
            onNodeWithTag("${DOWNLOAD_GROUP_PAGE_TAG_PREFIX}9001_0").assertIsDisplayed()
            onNodeWithTag("${DOWNLOAD_GROUP_PAGE_TAG_PREFIX}9001_1").assertIsDisplayed()

            onNodeWithTag("${DOWNLOAD_ITEM_TAG_PREFIX}0").performClick()
            waitForIdle()
            onNodeWithTag("${DOWNLOAD_GROUP_PAGE_TAG_PREFIX}9001_0").assertDoesNotExist()
        }

    @Test
    fun singleDownloadItemHeightIsNotStretchedByLargeThumbnail() =
        runDesktopComposeUiTest(width = 1600, height = 800, testTimeout = 30.seconds) {
            // 模拟 Coil 内存缓存命中未下采样的大尺寸方形位图（540x540），验证卡片高度不被撑高到 270dp。
            val largeThumbnailHandler = AsyncImagePreviewHandler {
                ColorImage(color = 0xFF6750A4.toInt(), width = 540, height = 540)
            }
            val singleItems = listOf(
                DownloadEntity(
                    illustId = 8001L,
                    index = 0,
                    title = "くろおに",
                    userId = 3001L,
                    userName = "森倉円",
                    thumbnailUrl = "https://example.com/8001_square.jpg",
                    originalUrl = "",
                    status = DownloadStatus.SUCCESS.value,
                    progress = 1f,
                    createTime = 1_700_000_000_002L,
                ),
                DownloadEntity(
                    illustId = 8002L,
                    index = 2,
                    title = "はためかせる 赤",
                    userId = 3001L,
                    userName = "森倉円",
                    thumbnailUrl = "https://example.com/8002_square.jpg",
                    originalUrl = "",
                    status = DownloadStatus.SUCCESS.value,
                    progress = 1f,
                    createTime = 1_700_000_000_001L,
                ),
            )
            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(2f),
                    LocalInspectionMode provides true,
                    LocalAsyncImagePreviewHandler provides largeThumbnailHandler,
                    LocalPaneLayoutInfo provides PaneLayoutInfo(
                        size = DpSize(800.dp, 400.dp),
                        role = PaneRole.Single,
                        isSplit = false,
                    ),
                ) {
                    MaterialExpressiveTheme {
                        DownloadScreenContent(
                            groups = groupDownloadsByIllust(singleItems),
                            filterStatus = DownloadState.FILTER_ALL,
                            onFilterChange = {},
                            onOpenWork = {},
                            onRetryPage = {},
                            onDeletePage = {},
                            onRetryGroup = {},
                            onDeleteGroup = {},
                            onBack = {},
                            onSettings = {},
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }

            waitForIdle()
            val item0Bounds = onNodeWithTag("${DOWNLOAD_ITEM_TAG_PREFIX}0").getUnclippedBoundsInRoot()
            val item1Bounds = onNodeWithTag("${DOWNLOAD_ITEM_TAG_PREFIX}1").getUnclippedBoundsInRoot()
            val item0Height = item0Bounds.bottom - item0Bounds.top
            val item1Height = item1Bounds.bottom - item1Bounds.top
            assertTrue(
                item0Height in 80.dp..120.dp,
                "大图缩略图不应把单页下载卡片撑高: height=$item0Height",
            )
            assertTrue(
                item1Height in 80.dp..120.dp,
                "带页码胶囊的单页下载卡片高度应保持紧凑: height=$item1Height",
            )
        }
}
