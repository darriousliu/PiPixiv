package com.mrl.pixiv

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.ComposeFoundationFlags
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.layout.AdaptiveVerticalStaggeredGrid
import com.mrl.pixiv.di.Initialization
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.time.Duration.Companion.seconds

@OptIn(
    ExperimentalTestApi::class,
    ExperimentalSharedTransitionApi::class,
    ExperimentalFoundationApi::class,
)
class StaggeredGridCacheWindowRegressionTest {
    @Test
    fun shrinkingTailAppendStateAndScrollingDoesNotCrashWithIndexOutOfBounds() {
        val previousFlag = ComposeFoundationFlags.isUsingCacheWindowInStaggeredGrids
        try {
            Initialization.configureComposeFlags()
            assertFalse(ComposeFoundationFlags.isUsingCacheWindowInStaggeredGrids)

            runDesktopComposeUiTest(width = 400, height = 500, testTimeout = 30.seconds) {
                val gridState = LazyStaggeredGridState()
                var showAppendState by mutableStateOf(true)
                val heights = listOf(220.dp, 200.dp, 220.dp, 200.dp, 350.dp)

                setContent {
                    SharedTransitionLayout {
                        AdaptiveVerticalStaggeredGrid(
                            columns = StaggeredGridCells.Adaptive(150.dp),
                            state = gridState,
                            modifier = Modifier.fillMaxSize(),
                            verticalItemSpacing = 0.dp,
                            horizontalArrangement = Arrangement.spacedBy(0.dp),
                        ) {
                            items(
                                count = heights.size,
                                key = { index -> "${index}_illust" },
                            ) { index ->
                                Spacer(Modifier.height(heights[index]))
                            }
                            if (showAppendState) {
                                item(key = "append_state", span = StaggeredGridItemSpan.FullLine) {
                                    Spacer(Modifier.height(80.dp))
                                }
                            }
                        }
                    }
                }

                waitForIdle()
                // 先向下滚动使索引 5 的 append_state 可见并写入缓存。
                runOnIdle {
                    runBlocking {
                        gridState.scrollBy(370f)
                    }
                }
                waitForIdle()

                // 向上微滑一次（仍保持索引 5 可见），在开启 CacheWindow 时会使尾部缓存残留在缩容后不被清理。
                runOnIdle {
                    runBlocking {
                        gridState.scrollBy(-40f)
                    }
                }
                waitForIdle()

                // append 结束后移除尾部项，总条目数由 6 缩减为 5。
                runOnIdle {
                    showAppendState = false
                }
                waitForIdle()

                // 向上滚离底部后再分步向下滚动，验证不再触发 IndexOutOfBoundsException: Index 5, size 5。
                runOnIdle {
                    runBlocking {
                        gridState.scrollBy(-180f)
                    }
                }
                waitForIdle()

                repeat(6) {
                    runOnIdle {
                        runBlocking {
                            gridState.scrollBy(40f)
                        }
                    }
                    waitForIdle()
                }

                runOnIdle {
                    assertEquals(5, gridState.layoutInfo.totalItemsCount)
                }
            }
        } finally {
            ComposeFoundationFlags.isUsingCacheWindowInStaggeredGrids = previousFlag
        }
    }
}
