package com.mrl.pixiv.common.repository.paging

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.mrl.pixiv.common.data.Filter
import com.mrl.pixiv.common.data.Novel
import com.mrl.pixiv.common.repository.PixivRepository
import com.mrl.pixiv.common.repository.requireUserPreferenceValue
import com.mrl.pixiv.common.repository.util.filterBlockedTags
import com.mrl.pixiv.common.repository.util.filterNormalNovel
import com.mrl.pixiv.common.repository.util.filterVisibleNovel
import com.mrl.pixiv.common.repository.util.queryParams

class UserNovelsPagingSource(
    private val userId: Long
) : PagingSource<String, Novel>() {
    override suspend fun load(params: LoadParams<String>): LoadResult<String, Novel> {
        if (userId <= 0) {
            return LoadResult.Page(data = emptyList(), prevKey = null, nextKey = null)
        }
        return try {
            val resp = if (params.key.isNullOrEmpty()) {
                PixivRepository.getUserNovels(
                    filter = Filter.ANDROID,
                    userId = userId,
                    offset = null
                )
            } else {
                PixivRepository.loadMoreUserNovels(params.key?.queryParams ?: emptyMap())
            }
            val visibleNovels = resp.novels.filterVisibleNovel().distinctBy { it.id }
            val novels = if (requireUserPreferenceValue.isR18Enabled) {
                visibleNovels
            } else {
                visibleNovels.filterNormalNovel()
            }.filterBlockedTags()
            LoadResult.Page(
                data = novels,
                prevKey = params.key,
                nextKey = resp.nextUrl?.takeIf { it.isNotBlank() }
            )
        } catch (e: Exception) {
            LoadResult.Error(e)
        }
    }

    override fun getRefreshKey(state: PagingState<String, Novel>): String? {
        return null
    }
}
