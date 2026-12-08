package com.mrl.pixiv.common.repository.paging

import androidx.paging.PagingSource
import com.mrl.pixiv.common.data.AiType
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.ImageUrls
import com.mrl.pixiv.common.data.MetaSinglePage
import com.mrl.pixiv.common.data.Novel
import com.mrl.pixiv.common.data.Restrict
import com.mrl.pixiv.common.data.Series
import com.mrl.pixiv.common.data.Type
import com.mrl.pixiv.common.data.User
import com.mrl.pixiv.common.data.XRestrict
import com.mrl.pixiv.common.data.user.IllustsWithNextUrl
import com.mrl.pixiv.common.data.user.UserNovelsResp
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class IllustFollowingPagingSourceTest {

    @Test
    fun filtersDeletedHiddenAndMutedIllustsFromFollowingFeed() = runTest {
        val source = IllustFollowingPagingSource(
            restrict = Restrict.ALL,
            loadPage = {
                IllustsWithNextUrl(
                    illusts = listOf(
                        illust(id = 0L, visible = false, userId = 0L),
                        illust(id = 101L, visible = false),
                        illust(id = 102L, visible = true, isMuted = true),
                        illust(id = 103L, visible = true),
                        illust(id = 103L, visible = true),
                        illust(id = 104L, visible = null, isMuted = null),
                    ),
                    nextUrl = "https://app-api.pixiv.net/v2/illust/follow?restrict=all&offset=30",
                )
            },
            filterByPreference = { it },
        )

        val result = source.load(PagingSource.LoadParams.Refresh(null, 20, false))
        val page = assertIs<PagingSource.LoadResult.Page<Long, Illust>>(result)

        assertEquals(listOf(103L, 104L), page.data.map(Illust::id))
        assertEquals(30L, page.nextKey)
    }

    @Test
    fun skipsPagesContainingOnlyDeletedIllustsAndStopsOnNonAdvancingOffset() = runTest {
        val requestedOffsets = mutableListOf<Long?>()
        val source = IllustFollowingPagingSource(
            restrict = Restrict.ALL,
            loadPage = { offset ->
                requestedOffsets.add(offset)
                when (offset) {
                    null -> IllustsWithNextUrl(
                        illusts = listOf(illust(id = 0L, visible = false, userId = 0L)),
                        nextUrl = "https://app-api.pixiv.net/v2/illust/follow?restrict=all&offset=30",
                    )

                    30L -> IllustsWithNextUrl(
                        illusts = listOf(illust(id = 201L, visible = true)),
                        // 服务端异常返回未递增的 offset 时必须终止，避免死循环。
                        nextUrl = "https://app-api.pixiv.net/v2/illust/follow?restrict=all&offset=30",
                    )

                    else -> error("Unexpected offset: $offset")
                }
            },
            filterByPreference = { it },
        )

        val result = source.load(PagingSource.LoadParams.Refresh(null, 20, false))
        val page = assertIs<PagingSource.LoadResult.Page<Long, Illust>>(result)

        assertEquals(listOf(null, 30L), requestedOffsets)
        assertEquals(listOf(201L), page.data.map(Illust::id))
        assertNull(page.nextKey)
    }

    @Test
    fun filtersHiddenNovelsAndSkipsEmptyPageInFollowNovelFeed() = runTest {
        val requestedCursors = mutableListOf<Map<String, String>>()
        val nextUrl = "https://app-api.pixiv.net/v1/novel/follow?restrict=all&offset=30"
        val source = FollowNovelPagingSource(
            restrict = Restrict.ALL,
            loadInitial = {
                UserNovelsResp(
                    novels = listOf(
                        novel(id = 0L, visible = false),
                        novel(id = 301L, visible = false),
                        novel(id = 302L, visible = true, isMuted = true),
                    ),
                    nextUrl = nextUrl,
                )
            },
            loadMore = { params ->
                requestedCursors.add(params)
                UserNovelsResp(
                    novels = listOf(novel(id = 303L, visible = true)),
                    nextUrl = nextUrl,
                )
            },
            filterByPreference = { it },
        )

        val result = source.load(PagingSource.LoadParams.Refresh(null, 30, false))
        val page = assertIs<PagingSource.LoadResult.Page<String, Novel>>(result)

        assertEquals(listOf(mapOf("restrict" to "all", "offset" to "30")), requestedCursors)
        assertEquals(listOf(303L), page.data.map(Novel::id))
        assertNull(page.nextKey)
    }

    private fun illust(
        id: Long,
        visible: Boolean?,
        isMuted: Boolean? = false,
        userId: Long = 99L,
    ) = Illust(
        id = id,
        title = "Illust $id",
        type = Type.Illust,
        imageUrls = ImageUrls(),
        user = User(id = userId, name = if (userId > 0) "Author" else ""),
        width = 360,
        height = 360,
        metaSinglePage = MetaSinglePage(),
        totalView = 0,
        totalBookmarks = 0,
        isBookmarked = false,
        visible = visible,
        isMuted = isMuted,
    )

    private fun novel(
        id: Long,
        visible: Boolean,
        isMuted: Boolean = false,
    ) = Novel(
        id = id,
        title = "Novel $id",
        caption = "",
        restrict = 0,
        xRestrict = XRestrict.Normal,
        isOriginal = true,
        imageUrls = ImageUrls(),
        createDate = "",
        tags = emptyList(),
        pageCount = 1,
        textLength = 100,
        user = User(id = if (id > 0) 99L else 0L, name = "Author"),
        series = Series(),
        isBookmarked = false,
        totalBookmarks = 0,
        totalView = 0,
        visible = visible,
        isMuted = isMuted,
        isMypixivOnly = false,
        isXRestricted = false,
        novelAiType = AiType.NotAiGeneratedWork,
    )
}
