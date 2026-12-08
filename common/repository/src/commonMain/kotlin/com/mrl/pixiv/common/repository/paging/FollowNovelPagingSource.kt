package com.mrl.pixiv.common.repository.paging

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.mrl.pixiv.common.data.Novel
import com.mrl.pixiv.common.data.Restrict
import com.mrl.pixiv.common.data.user.UserNovelsResp
import com.mrl.pixiv.common.repository.PixivRepository
import com.mrl.pixiv.common.repository.requireUserPreferenceValue
import com.mrl.pixiv.common.repository.util.filterBlockedTags
import com.mrl.pixiv.common.repository.util.filterNormalNovel
import com.mrl.pixiv.common.repository.util.filterVisibleNovel
import com.mrl.pixiv.common.repository.util.queryParams
import kotlinx.coroutines.CancellationException

class FollowNovelPagingSource(
    private val restrict: Restrict = Restrict.ALL,
    private val loadInitial: suspend () -> UserNovelsResp = {
        PixivRepository.getFollowNovels(
            restrict = restrict,
            offset = null
        )
    },
    private val loadMore: suspend (Map<String, String>) -> UserNovelsResp = {
        PixivRepository.loadMoreFollowNovels(it)
    },
    private val filterByPreference: (List<Novel>) -> List<Novel> = { novels ->
        (if (requireUserPreferenceValue.isR18Enabled) novels else novels.filterNormalNovel())
            .filterBlockedTags()
    },
) : PagingSource<String, Novel>() {
    override suspend fun load(params: LoadParams<String>): LoadResult<String, Novel> {
        return try {
            val visitedKeys = mutableSetOf<String>()
            var currentKey = params.key?.takeIf { it.isNotBlank() }
            currentKey?.let(visitedKeys::add)

            var resp = if (currentKey == null) {
                loadInitial()
            } else {
                loadMore(currentKey.queryParams)
            }
            var novels = resp.novels
                .filterVisibleNovel()
                .distinctBy { it.id }
                .let(filterByPreference)
            var nextKey = resp.nextUrl?.takeIf { it.isNotBlank() && it !in visitedKeys }

            // 整页均被过滤时继续请求下一页，避免动态列表提前落入空态。
            while (novels.isEmpty() && nextKey != null) {
                currentKey = nextKey
                visitedKeys.add(currentKey)
                resp = loadMore(currentKey.queryParams)
                novels = resp.novels
                    .filterVisibleNovel()
                    .distinctBy { it.id }
                    .let(filterByPreference)
                nextKey = resp.nextUrl?.takeIf { it.isNotBlank() && it !in visitedKeys }
            }

            LoadResult.Page(
                data = novels,
                prevKey = null,
                nextKey = nextKey,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            LoadResult.Error(e)
        }
    }

    override fun getRefreshKey(state: PagingState<String, Novel>): String? {
        return null
    }
}
