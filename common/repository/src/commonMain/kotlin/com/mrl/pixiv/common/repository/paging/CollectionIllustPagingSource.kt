package com.mrl.pixiv.common.repository.paging

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.Restrict
import com.mrl.pixiv.common.data.user.UserBookmarksQuery
import com.mrl.pixiv.common.repository.PixivRepository
import com.mrl.pixiv.common.repository.requireUserPreferenceValue
import com.mrl.pixiv.common.repository.util.filterBlockedTags
import com.mrl.pixiv.common.repository.util.filterNormalIllust
import com.mrl.pixiv.common.repository.util.queryParams
import com.mrl.pixiv.common.repository.viewmodel.bookmark.BookmarkState

class CollectionIllustPagingSource(
    private val userId: Long,
    private val query: UserBookmarksQuery
) : PagingSource<UserBookmarksQuery, Illust>() {
    private val bookmarkGeneration = BookmarkState.accountGeneration

    override suspend fun load(params: LoadParams<UserBookmarksQuery>): LoadResult<UserBookmarksQuery, Illust> {
        return try {
            val resp = if (params.key == null) {
                with(query) {
                    PixivRepository.getUserBookmarksIllust(restrict, userId, tag, maxBookmarkId)
                }
            } else {
                PixivRepository.loadMoreUserBookmarksIllust(params.key?.toMap() ?: emptyMap())
            }
            val currentRestrict = params.key?.restrict ?: query.restrict
            val query = resp.nextUrl?.queryParams
            val validIllusts = resp.illusts.filter { it.id > 0 }.distinctBy { it.id }
            val illusts = if (requireUserPreferenceValue.isR18Enabled) {
                validIllusts
            } else {
                validIllusts.filterNormalIllust()
            }.filterBlockedTags()
            if (currentRestrict != Restrict.ALL) {
                illusts.forEach {
                    BookmarkState.updateIllustBookmarkDetail(
                        illustId = it.id,
                        isBookmarked = true,
                        restrict = currentRestrict,
                        generation = bookmarkGeneration,
                    )
                }
            }
            if (query != null) {
                val nextKey = UserBookmarksQuery(
                    restrict = query["restrict"]?.let { Restrict.fromValue(it) } ?: Restrict.PUBLIC,
                    tag = query["tag"],
                    userId = query["user_id"]?.toLongOrNull() ?: userId,
                    maxBookmarkId = query["max_bookmark_id"]?.toLongOrNull()
                )
                LoadResult.Page(
                    data = illusts,
                    prevKey = params.key,
                    nextKey = nextKey
                )
            } else {
                LoadResult.Page(
                    data = illusts,
                    prevKey = params.key,
                    nextKey = null
                )
            }
        } catch (e: Exception) {
            LoadResult.Error(e)
        }
    }

    override fun getRefreshKey(state: PagingState<UserBookmarksQuery, Illust>): UserBookmarksQuery? {
        return null
    }
}
