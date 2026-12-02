package com.mrl.pixiv.ranking

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalTestApi::class)
class RankingPagerSyncTest {
    private val modes = listOf(RankingMode.DAY, RankingMode.WEEK, RankingMode.MONTH)

    @Test
    fun swipingBackToFirstModeUpdatesSelectedMode() =
        runDesktopComposeUiTest(width = 412, height = 915, testTimeout = 30.seconds) {
            var currentMode by mutableStateOf(RankingMode.DAY)
            lateinit var pagerState: PagerState
            lateinit var scope: CoroutineScope

            setContent {
                pagerState = rememberPagerState { modes.size }
                scope = rememberCoroutineScope()
                SyncRankingPagerWithMode(
                    pagerState = pagerState,
                    availableModes = modes,
                    currentMode = currentMode,
                    onSelectMode = { currentMode = it },
                )
                HorizontalPager(pagerState, Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize())
                }
            }

            runOnIdle { scope.launch { pagerState.scrollToPage(1) } }
            waitForIdle()
            runOnIdle { assertEquals(RankingMode.WEEK, currentMode) }

            // 回到进入页面时的首个榜单，旧实现会因读到过期模式而跳过更新。
            runOnIdle { scope.launch { pagerState.scrollToPage(0) } }
            waitForIdle()
            runOnIdle {
                assertEquals(RankingMode.DAY, currentMode)
                assertEquals(0, pagerState.currentPage)
            }
        }

    @Test
    fun externalModeChangeScrollsPager() =
        runDesktopComposeUiTest(width = 412, height = 915, testTimeout = 30.seconds) {
            var currentMode by mutableStateOf(RankingMode.DAY)
            lateinit var pagerState: PagerState

            setContent {
                pagerState = rememberPagerState { modes.size }
                SyncRankingPagerWithMode(
                    pagerState = pagerState,
                    availableModes = modes,
                    currentMode = currentMode,
                    onSelectMode = { currentMode = it },
                )
                HorizontalPager(pagerState, Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize())
                }
            }

            runOnIdle { currentMode = RankingMode.MONTH }
            waitForIdle()
            runOnIdle {
                assertEquals(2, pagerState.currentPage)
                assertEquals(RankingMode.MONTH, currentMode)
            }
        }
}
