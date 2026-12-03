package com.mrl.pixiv.common.repository.paging

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.mrl.pixiv.common.data.Filter
import com.mrl.pixiv.common.data.Novel
import com.mrl.pixiv.common.data.novel.NovelSeriesDetail
import com.mrl.pixiv.common.data.novel.NovelSeriesResp
import com.mrl.pixiv.common.repository.PixivRepository
import com.mrl.pixiv.common.repository.requireUserPreferenceValue
import com.mrl.pixiv.common.repository.util.filterBlockedTags
import com.mrl.pixiv.common.repository.util.filterNormalNovel
import com.mrl.pixiv.common.repository.util.queryParams

class NovelSeriesPagingSource(
    private val seriesId: Long,
    private val onSeriesDetail: (NovelSeriesDetail) -> Unit = {},
    private val onHiddenNovels: (isInitial: Boolean, hiddenNovelIds: List<Long>) -> Unit = { _, _ -> },
    private val loadInitial: suspend (Long) -> NovelSeriesResp = {
        PixivRepository.getNovelSeries(
            seriesId = it,
            filter = Filter.ANDROID,
            offset = null,
        )
    },
    private val loadMore: suspend (Map<String, String>) -> NovelSeriesResp = {
        PixivRepository.loadMoreNovelSeries(it)
    },
    private val isR18Enabled: () -> Boolean = {
        requireUserPreferenceValue.isR18Enabled
    },
    private val filterBlocked: (List<Novel>) -> List<Novel> = {
        it.filterBlockedTags()
    },
) : PagingSource<String, Novel>() {
    override suspend fun load(params: LoadParams<String>): LoadResult<String, Novel> = try {
        val isInitial = params.key.isNullOrBlank()
        val response = if (isInitial) {
            loadInitial(seriesId)
        } else {
            loadMore(params.key.orEmpty().queryParams)
        }
        val distinctNovels = response.novels.distinctBy(Novel::id)
        val visibleNovels = if (isR18Enabled()) {
            distinctNovels
        } else {
            distinctNovels.filterNormalNovel()
        }.let(filterBlocked)

        val visibleNovelIds = visibleNovels.mapTo(mutableSetOf(), Novel::id)
        val hiddenNovelIds = distinctNovels.map(Novel::id).filterNot { it in visibleNovelIds }
        onHiddenNovels(isInitial, hiddenNovelIds)
        if (isInitial) {
            onSeriesDetail(response.novelSeriesDetail)
        }

        LoadResult.Page(
            data = visibleNovels,
            prevKey = null,
            nextKey = response.nextUrl?.takeIf(String::isNotBlank),
        )
    } catch (error: Exception) {
        LoadResult.Error(error)
    }

    override fun getRefreshKey(state: PagingState<String, Novel>): String? = null
}
