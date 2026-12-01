package com.mrl.pixiv.search.result

import com.mrl.pixiv.common.data.AppViewMode
import com.mrl.pixiv.common.data.setting.SearchResultIllustLayout
import kotlin.test.Test
import kotlin.test.assertEquals

class SearchResultLayoutTest {
    @Test
    fun illustrationSearchUsesSquareLayoutByDefault() {
        val layout = resolveSearchResultContentLayout(AppViewMode.ILLUST)

        assertEquals(SearchResultContentLayout.SQUARE_ILLUST, layout)
    }

    @Test
    fun illustrationSearchCanSelectOriginalAspectRatioLayout() {
        val layout = resolveSearchResultContentLayout(
            AppViewMode.ILLUST,
            SearchResultIllustLayout.ORIGINAL_ASPECT_RATIO,
        )

        assertEquals(SearchResultContentLayout.ORIGINAL_ASPECT_RATIO_ILLUST, layout)
    }

    @Test
    fun novelSearchUsesNovelGridRegardlessOfIllustrationLayout() {
        SearchResultIllustLayout.entries.forEach { illustLayout ->
            val layout = resolveSearchResultContentLayout(
                AppViewMode.NOVEL,
                illustLayout,
            )

            assertEquals(SearchResultContentLayout.NOVEL_GRID, layout)
        }
    }
}
