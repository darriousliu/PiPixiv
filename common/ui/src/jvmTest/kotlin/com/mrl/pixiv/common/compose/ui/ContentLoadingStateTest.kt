package com.mrl.pixiv.common.compose.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.paging.CombinedLoadStates
import androidx.paging.LoadState
import androidx.paging.LoadStates
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalTestApi::class)
class ContentLoadingStateTest {
    @Test
    fun pullingDuringInitialLoadDoesNotRestartTheRequest() = runDesktopComposeUiTest(
        width = 390,
        height = 640,
        testTimeout = 30.seconds,
    ) {
        var refreshes = 0
        setContent {
            MaterialExpressiveTheme {
                val list = rememberLazyListState()
                ContentPullToRefreshBox(
                    isRefreshing = true,
                    hasContent = false,
                    onRefresh = { refreshes++ },
                    modifier = Modifier.fillMaxSize(),
                    scrollableState = list,
                ) {
                    LazyColumn(Modifier.fillMaxSize().testTag("loading-list"), state = list) {
                        item { ContentLoadingState() }
                    }
                }
            }
        }
        repeat(2) {
            onNodeWithTag("loading-list").performTouchInput { swipeDown() }
        }
        runOnIdle { assertEquals(0, refreshes) }
        onAllNodes(progress).assertCountEquals(1)
    }

    @Test
    fun onlyOneProgressIndicatorIsShownAcrossInitialRefreshAndAppendLoading() =
        runDesktopComposeUiTest(
            width = 390,
            height = 640,
            testTimeout = 30.seconds,
        ) {
            var count by mutableStateOf(0)
            var loads by mutableStateOf(states(LoadState.Loading, LoadState.Loading))
            setContent {
                MaterialExpressiveTheme {
                    ContentPullToRefreshBox(
                        isRefreshing = loads.refresh is LoadState.Loading,
                        hasContent = count > 0,
                        onRefresh = {},
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        if (count > 0) Text(
                            "Existing content",
                            Modifier.testTag("retained-content")
                        )
                        PagingContentState(loads, count, {})
                        Box(Modifier.align(Alignment.BottomCenter)) {
                            PagingAppendState(loads, count, {})
                        }
                    }
                }
            }
            mainClock.advanceTimeBy(ContentLoadingRevealDelay.inWholeMilliseconds + 100)
            onAllNodes(progress).assertCountEquals(1)
            // 条目先于 loadState 到达：居中加载淡出，这一轮从空列表开始，顶部也不出指示器。
            runOnIdle { count = 12 }
            onNodeWithTag("retained-content").assertExists()
            onAllNodes(progress).assertCountEquals(0)
            runOnIdle { loads = states(idle, LoadState.Loading) }
            onAllNodes(progress).assertCountEquals(1)
            runOnIdle { loads = states(idle, idle) }
            onAllNodes(progress).assertCountEquals(0)
        }

    @Test
    fun centeredLoadingAppearsOnlyAfterTheRevealDelay() = runDesktopComposeUiTest(
        width = 390,
        height = 640,
        testTimeout = 30.seconds,
    ) {
        mainClock.autoAdvance = false
        setContent {
            MaterialExpressiveTheme { ContentLoadingState() }
        }
        mainClock.advanceTimeBy(100)
        onAllNodes(progress).assertCountEquals(0)
        mainClock.advanceTimeBy(100)
        onAllNodes(progress).assertCountEquals(1)
    }

    @Test
    fun listArrivingWithinTheRevealDelayNeverShowsAnyIndicator() = runDesktopComposeUiTest(
        width = 390,
        height = 640,
        testTimeout = 30.seconds,
    ) {
        mainClock.autoAdvance = false
        var count by mutableStateOf(0)
        var loads by mutableStateOf(states(LoadState.Loading, idle))
        setContent {
            MaterialExpressiveTheme {
                ContentPullToRefreshBox(
                    isRefreshing = loads.refresh is LoadState.Loading,
                    hasContent = count > 0,
                    onRefresh = {},
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (count > 0) Text("Existing content")
                    PagingContentState(loads, count, {})
                }
            }
        }
        mainClock.advanceTimeBy(100)
        onAllNodes(progress).assertCountEquals(0)
        // 条目先到、loadState 晚一帧，再到请求结束，整个过程都不应出现任何进度指示。
        runOnIdle { count = 12 }
        repeat(4) {
            mainClock.advanceTimeBy(50)
            onAllNodes(progress).assertCountEquals(0)
        }
        runOnIdle { loads = states(idle, idle) }
        repeat(10) {
            mainClock.advanceTimeBy(50)
            onAllNodes(progress).assertCountEquals(0)
        }
    }

    @Test
    fun refreshStartedWithContentShowsTopIndicatorOnlyWhileTheRequestRuns() =
        runDesktopComposeUiTest(
            width = 390,
            height = 640,
            testTimeout = 30.seconds,
        ) {
            var refreshing by mutableStateOf(false)
            setContent {
                MaterialExpressiveTheme {
                    ContentPullToRefreshBox(
                        isRefreshing = refreshing,
                        hasContent = true,
                        onRefresh = {},
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Text("Existing content")
                    }
                }
            }
            onAllNodes(progress).assertCountEquals(0)
            runOnIdle { refreshing = true }
            onAllNodes(progress).assertCountEquals(1)
            runOnIdle { refreshing = false }
            onAllNodes(progress).assertCountEquals(0)
        }

    @Test
    fun localInvalidationKeepsContentWithoutShowingOrRestartingRefresh() = runDesktopComposeUiTest {
        var refreshing by mutableStateOf(false)
        var requests = 0
        setContent {
            MaterialExpressiveTheme {
                val list = rememberLazyListState()
                ContentPullToRefreshBox(
                    isRefreshing = refreshing,
                    hasContent = true,
                    onRefresh = { requests++ },
                    showRefreshIndicator = false,
                    scrollableState = list,
                ) {
                    LazyColumn(Modifier.fillMaxSize().testTag("history"), state = list) {
                        item { Text("保留的历史记录") }
                    }
                }
            }
        }
        runOnIdle { refreshing = true }
        onAllNodes(progress).assertCountEquals(0)
        onNodeWithTag("history").performTouchInput { swipeDown() }
        runOnIdle {
            assertEquals(0, requests)
            refreshing = false
        }
        onNodeWithTag("history").performTouchInput { swipeDown() }
        runOnIdle { assertEquals(1, requests) }
    }

    @Test
    fun refreshFailureKeepsContentAndExposesASingleWorkingRetry() = runDesktopComposeUiTest(
        width = 320,
        height = 640,
        testTimeout = 30.seconds,
    ) {
        var retries = 0
        val failure = LoadState.Error(IllegalStateException("offline"))
        val loads = states(failure, failure)
        setContent {
            MaterialExpressiveTheme {
                Box(Modifier.fillMaxSize()) {
                    Text("Existing content", Modifier.testTag("retained-content"))
                    PagingContentState(loads, 12, { retries++ })
                    PagingAppendState(loads, 12, { retries++ })
                }
            }
        }
        onNodeWithTag("retained-content").assertExists()
        onAllNodes(hasClickAction()).assertCountEquals(1)
        onAllNodes(hasClickAction()).onFirst().performClick()
        runOnIdle { assertEquals(1, retries) }
    }

    private fun states(refresh: LoadState, append: LoadState): CombinedLoadStates {
        return CombinedLoadStates(refresh, idle, append, LoadStates(refresh, idle, append))
    }

    private companion object {
        val idle = LoadState.NotLoading(endOfPaginationReached = true)
        val progress = SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo)
    }
}
