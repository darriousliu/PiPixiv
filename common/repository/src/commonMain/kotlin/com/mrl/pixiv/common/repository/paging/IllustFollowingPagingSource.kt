package com.mrl.pixiv.common.repository.paging

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.Restrict
import com.mrl.pixiv.common.data.user.IllustsWithNextUrl
import com.mrl.pixiv.common.repository.PixivRepository
import com.mrl.pixiv.common.repository.requireUserPreferenceValue
import com.mrl.pixiv.common.repository.util.filterBlockedTags
import com.mrl.pixiv.common.repository.util.filterNormalIllust
import com.mrl.pixiv.common.repository.util.filterVisibleIllust
import com.mrl.pixiv.common.repository.util.queryParams
import kotlinx.coroutines.CancellationException

class IllustFollowingPagingSource(
    private val restrict: Restrict,
    private val loadPage: suspend (offset: Long?) -> IllustsWithNextUrl = { offset ->
        PixivRepository.getFollowingIllusts(
            restrict = restrict,
            offset = offset,
        )
    },
    private val filterByPreference: (List<Illust>) -> List<Illust> = { illusts ->
        (if (requireUserPreferenceValue.isR18Enabled) illusts else illusts.filterNormalIllust())
            .filterBlockedTags()
    },
) : PagingSource<Long, Illust>() {
    override fun getRefreshKey(state: PagingState<Long, Illust>): Long? {
        return null
    }

    override suspend fun load(params: LoadParams<Long>): LoadResult<Long, Illust> {
        return try {
            var currentOffset = params.key
            var resp = loadPage(currentOffset)
            var illusts = resp.illusts
                .filterVisibleIllust()
                .distinctBy { it.id }
                .let(filterByPreference)
            var nextKey = resp.nextUrl?.queryParams["offset"]?.toLongOrNull()
                ?.takeIf { it > (currentOffset ?: 0L) }

            // 整页作品均被过滤（例如全为已删除或非公开占位项）时继续向后拉取，避免刷新直接落入空态。
            while (illusts.isEmpty() && nextKey != null) {
                currentOffset = nextKey
                resp = loadPage(currentOffset)
                illusts = resp.illusts
                    .filterVisibleIllust()
                    .distinctBy { it.id }
                    .let(filterByPreference)
                nextKey = resp.nextUrl?.queryParams["offset"]?.toLongOrNull()
                    ?.takeIf { it > currentOffset }
            }

            LoadResult.Page(
                data = illusts,
                prevKey = null,
                nextKey = nextKey,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            LoadResult.Error(e)
        }
    }
}
