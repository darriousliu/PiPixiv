package com.mrl.pixiv.common.compose.ui

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ContentPullToRefreshBoxTest {
    @Test
    fun indicatorShowsOnlyForARefreshThatStartedWithContent() {
        assertTrue(showsRefreshIndicator(isRefreshing = true, hasContent = true, startedWithContent = true))
    }

    @Test
    fun initialLoadIntoAnEmptyListNeverShowsTheIndicator() {
        assertFalse(showsRefreshIndicator(isRefreshing = true, hasContent = false, startedWithContent = false))
        // 条目在请求结束前到达：这一轮仍由居中加载负责，不中途拉出顶部指示器。
        assertFalse(showsRefreshIndicator(isRefreshing = true, hasContent = true, startedWithContent = false))
    }

    @Test
    fun indicatorRetractsAsSoonAsTheListRequestEnds() {
        assertFalse(showsRefreshIndicator(isRefreshing = false, hasContent = true, startedWithContent = true))
        assertFalse(showsRefreshIndicator(isRefreshing = false, hasContent = false, startedWithContent = false))
    }

    @Test
    fun clearedListDuringRefreshHandsOverToTheCenteredLoading() {
        assertFalse(showsRefreshIndicator(isRefreshing = true, hasContent = false, startedWithContent = true))
    }
}
