package com.mrl.pixiv.search

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.layout.LocalPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.PaneRole
import com.mrl.pixiv.common.data.Tag
import com.mrl.pixiv.common.data.search.SearchType
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.back
import org.jetbrains.compose.resources.stringResource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * 验证搜索输入页在宽屏（>= 600dp）下顶栏胶囊、筛选芯片与列表同轴居中对齐（最宽 700dp），且绝不与左上角返回键重叠。
 */
@OptIn(ExperimentalTestApi::class)
class SearchAdaptiveLayoutTest {
    @Test
    fun wideSearchBarAlignsCoaxiallyWithFiltersAndListWithoutOverlappingBackButton() =
        runDesktopComposeUiTest(width = 1280, height = 800, testTimeout = 30.seconds) {
            var paneWidth by mutableStateOf(600.dp)
            val textState = TextFieldState()
            val focusRequester = FocusRequester()
            var backDescription = ""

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
                        backDescription = stringResource(RStrings.back)
                        SearchScreenContent(
                            searchTextState = textState,
                            focusRequester = focusRequester,
                            searchType = SearchType.ILLUST,
                            isIdSearch = false,
                            history = listOf("葬送的芙莉莲", "原创风景"),
                            suggestions = listOf(Tag("フリーレン", "芙莉莲")),
                            onBack = {},
                            onSearch = {},
                            onToggleIdSearch = {},
                            onSearchTypeChange = {},
                            onHistoryClick = {},
                            onDeleteHistory = {},
                            onSuggestionClick = {},
                            onSuggestionLongClick = {},
                            modifier = Modifier
                                .width(paneWidth)
                                .fillMaxSize(),
                        )
                    }
                }
            }

            // 1. 刚好到达 600dp 断点：搜索胶囊不与左上角返回键重叠，并与下方筛选区和历史条目左右边缘完全对齐。
            waitForIdle()
            val back600 = onNodeWithContentDescription(backDescription, useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            val pill600 = onNodeWithTag(SEARCH_INPUT_PILL_TAG, useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            val filters600 = onNodeWithTag(SEARCH_FILTERS_COLUMN_TAG, useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            val history600 = onNodeWithTag("${SEARCH_HISTORY_ITEM_TAG_PREFIX}0", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            assertTrue(
                pill600.left >= back600.right,
                "600dp 宽屏下搜索胶囊左缘 (${pill600.left}) 不应与返回按钮右缘 (${back600.right}) 重叠",
            )
            assertEquals(pill600.left, filters600.left, "600dp 下搜索胶囊与筛选区左缘应对齐")
            assertEquals(pill600.right, filters600.right, "600dp 下搜索胶囊与筛选区右缘应对齐")
            assertEquals(pill600.left, history600.left, "600dp 下搜索胶囊与搜索历史条目左缘应对齐")
            assertEquals(pill600.right, history600.right, "600dp 下搜索胶囊与搜索历史条目右缘应对齐")

            // 2. 1280dp 桌面宽屏：居中收束到 700dp 最大宽度，且切换到补全词列表后依旧同轴对齐。
            runOnIdle { paneWidth = 1280.dp }
            waitForIdle()
            val pill1280 = onNodeWithTag(SEARCH_INPUT_PILL_TAG, useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            val filters1280 = onNodeWithTag(SEARCH_FILTERS_COLUMN_TAG, useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            val history1280 = onNodeWithTag("${SEARCH_HISTORY_ITEM_TAG_PREFIX}0", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            assertEquals(SearchWideMaxWidth, pill1280.right - pill1280.left, "1280dp 下搜索胶囊宽度应上限为 700dp")
            assertEquals(pill1280.left, filters1280.left, "1280dp 下搜索胶囊与筛选区左缘应对齐")
            assertEquals(pill1280.right, filters1280.right, "1280dp 下搜索胶囊与筛选区右缘应对齐")
            assertEquals(pill1280.left, history1280.left, "1280dp 下搜索胶囊与搜索历史条目左缘应对齐")
            assertEquals(pill1280.right, history1280.right, "1280dp 下搜索胶囊与搜索历史条目右缘应对齐")

            runOnIdle { textState.setTextAndPlaceCursorAtEnd("芙莉莲") }
            waitForIdle()
            val suggestion1280 = onNodeWithTag("${SEARCH_SUGGESTION_ITEM_TAG_PREFIX}0", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            assertEquals(pill1280.left, suggestion1280.left, "1280dp 下补全建议条目左缘应与搜索胶囊对齐")
            assertEquals(pill1280.right, suggestion1280.right, "1280dp 下补全建议条目右缘应与搜索胶囊对齐")

            // 3. 390dp 窄屏回退为贴近返回键的常规全宽胶囊与 16dp 边距列表。
            runOnIdle {
                textState.setTextAndPlaceCursorAtEnd("")
                paneWidth = 390.dp
            }
            waitForIdle()
            val pill390 = onNodeWithTag(SEARCH_INPUT_PILL_TAG, useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            val history390 = onNodeWithTag("${SEARCH_HISTORY_ITEM_TAG_PREFIX}0", useUnmergedTree = true)
                .getUnclippedBoundsInRoot()
            assertTrue(pill390.left > history390.left, "窄屏搜索胶囊应位于返回按钮右侧，而非与列表共用 64dp 居中安全区")
            assertEquals(16.dp, history390.left, "窄屏列表左缘应保持 16dp 边距")
        }
}
