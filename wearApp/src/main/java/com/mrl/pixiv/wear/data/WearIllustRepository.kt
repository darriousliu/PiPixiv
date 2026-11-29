package com.mrl.pixiv.wear.data

import com.mrl.pixiv.common.data.Constants
import com.mrl.pixiv.wear.network.WearApiClient
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Parameters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * 插画数据仓库，负责图片列表、详情与收藏操作。
 *
 * 令牌过期（401）时自动刷新一次并重试，刷新失败则抛出异常由界面引导重新登录。
 */
class WearIllustRepository(
    private val tokenStore: WearTokenStore,
    private val onTokenExpired: suspend () -> Boolean,
) {
    private val client: HttpClient by lazy {
        WearApiClient.createAppApi { tokenStore.currentAccessToken() }
    }

    /** 避免并发刷新令牌导致 refresh_token 被重复消费。 */
    private val refreshMutex = Mutex()

    /** 仓库自用的协程作用域，用于在锁外执行令牌刷新。 */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * 获取推荐插画列表。
     *
     * @param offset 分页偏移量，从 0 开始。
     */
    suspend fun getRecommend(offset: Int = 0): List<WearIllust> = withTokenRetry {
        client.get("v1/illust/recommended") {
            parameter("filter", "for_android")
            parameter("include_ranking_label", "true")
            parameter("offset", offset)
        }.requireSuccess().body<WearIllustListResponse>().illusts
    }

    /**
     * 按分类拉取作品列表。
     *
     * @param category 首页分类（排行榜 / 关注 / 新作等）。
     */
    suspend fun loadCategory(category: HomeCategory, offset: Int = 0): List<WearIllust> =
        withTokenRetry {
            when (category) {
                HomeCategory.Recommend -> getRecommendDirect(offset)

                HomeCategory.New -> client.get("v1/illust/new") {
                    parameter("filter", "for_android")
                    parameter("offset", offset)
                }.requireSuccess().body<WearIllustListResponse>().illusts

                HomeCategory.Following -> client.get("v2/illust/follow") {
                    parameter("restrict", "public")
                    parameter("offset", offset)
                }.requireSuccess().body<WearIllustListResponse>().illusts

                HomeCategory.Manga -> client.get("v1/manga/recommended") {
                    parameter("filter", "for_android")
                    parameter("offset", offset)
                }.requireSuccess().body<WearIllustListResponse>().illusts
            }
        }

    private suspend fun getRecommendDirect(offset: Int): List<WearIllust> = client
        .get("v1/illust/recommended") {
            parameter("filter", "for_android")
            parameter("include_ranking_label", "true")
            parameter("offset", offset)
        }.requireSuccess().body<WearIllustListResponse>().illusts

    /**
     * 按关键词搜索作品。
     *
     * @param word 搜索词。
     * @param sort 排序方式（date_desc / date_asc / popular_desc）。
     */
    suspend fun searchIllust(
        word: String,
        sort: String = "date_desc",
        offset: Int = 0,
    ): List<WearIllust> = withTokenRetry {
        client.get("v1/search/illust") {
            parameter("word", word)
            parameter("sort", sort)
            parameter("search_target", "partial_match_for_tags")
            parameter("filter", "for_android")
            parameter("offset", offset)
        }.requireSuccess().body<WearIllustListResponse>().illusts
    }

    /** 按标签搜索（等价于把标签名当作关键词）。 */
    suspend fun searchByTag(tag: String, offset: Int = 0): List<WearIllust> =
        withTokenRetry {
            client.get("v1/search/illust") {
                parameter("word", tag)
                parameter("search_target", "exact_match_for_tags")
                parameter("filter", "for_android")
                parameter("offset", offset)
            }.requireSuccess().body<WearIllustListResponse>().illusts
        }

    /** 获取热门标签列表。 */
    suspend fun getTrendingTags(): List<WearTag> = withTokenRetry {
        client.get("v1/trending-tags/illust") {
            parameter("filter", "for_android")
        }.requireSuccess().body<WearTrendingTagsResponse>().trendTags
            .map { WearTag(name = it.tag, translatedName = it.translatedName) }
    }

    /** 获取作品的相关推荐。 */
    suspend fun getRelated(illustId: Long): List<WearIllust> = withTokenRetry {
        client.get("v2/illust/related") {
            parameter("illust_id", illustId)
            parameter("filter", "for_android")
        }.requireSuccess().body<WearIllustListResponse>().illusts
    }

    /** 获取插画详情。 */
    suspend fun getDetail(illustId: Long): WearIllust = withTokenRetry {
        client.get("v1/illust/detail") {
            parameter("illust_id", illustId)
            parameter("filter", "for_android")
        }.requireSuccess().body<WearIllustDetailResponse>().illust
    }

    /**
     * 切换收藏状态，返回操作后的收藏状态。
     *
     * Pixiv 的收藏接口要求 form body，不能用 query 参数。
     */
    suspend fun toggleBookmark(illustId: Long, currentlyBookmarked: Boolean): Boolean =
        withTokenRetry {
            val path = if (currentlyBookmarked) {
                "v1/illust/bookmark/delete"
            } else {
                "v2/illust/bookmark/add"
            }
            client.submitForm(
                url = Constants.PIXIV_API_BASE_URL + path,
                formParameters = Parameters.build {
                    append("illust_id", illustId.toString())
                    if (!currentlyBookmarked) {
                        append("restrict", "public")
                    }
                },
            ).requireSuccess()
            !currentlyBookmarked
        }

    /** 获取当前登录账号的详细资料。 */
    suspend fun getMyUserDetail(): WearUserDetail = withTokenRetry {
        val userId = tokenStore.currentUserId()
            ?: error("缺少账号信息，请重新登录")
        client.get("v1/user/detail") {
            parameter("user_id", userId)
            parameter("filter", "for_android")
        }.requireSuccess().body<WearUserDetail>()
    }

    /** 获取当前账号的收藏列表。 */
    suspend fun getBookmarks(offset: Int = 0): List<WearIllust> = withTokenRetry {
        val userId = tokenStore.currentUserId()
            ?: error("缺少账号信息，请重新登录")
        client.get("v1/user/bookmarks/illust") {
            parameter("user_id", userId)
            parameter("restrict", "public")
            parameter("filter", "for_android")
            parameter("offset", offset)
        }.requireSuccess().body<WearIllustListResponse>().illusts
    }

    /**
     * 执行请求，遇到 401 时刷新令牌并重试一次。
     */
    private suspend fun <T> withTokenRetry(block: suspend () -> T): T {
        val first = runCatching { block() }
        val error = first.exceptionOrNull()
        if (error !is TokenExpiredException) {
            return first.getOrThrow()
        }

        // 刷新涉及网络请求，不能放在 Mutex 内执行：
        // 否则网络抖动时锁会被长时间占用，后续所有请求一起卡住。
        // 这里用「发起者模式」：只有第一个协程真正刷新，其余协程等待其结果。
        val refreshed = refreshTokenOnce()
        if (!refreshed) throw error
        return block()
    }

    /** 当前进行中的刷新任务，用于合并并发刷新请求。 */
    private var refreshJob: Deferred<Boolean>? = null

    /**
     * 启动或复用一次令牌刷新，返回刷新是否成功。
     *
     * 锁仅在读写进度引用时持有，网络请求在锁外执行。
     */
    private suspend fun refreshTokenOnce(): Boolean {
        val job = refreshMutex.withLock {
            refreshJob?.takeIf { it.isActive } ?: scope.async {
                runCatching { onTokenExpired() }.getOrDefault(false)
            }.also { refreshJob = it }
        }
        return runCatching { job.await() }.getOrDefault(false)
    }
}

/**
 * 令牌失效时抛出的专用异常，便于上层区分「需要重新登录」与其他网络错误。
 */
class TokenExpiredException : IllegalStateException("Pixiv 登录状态已失效，请重新登录")

/**
 * 校验响应状态码，401 转换为 [TokenExpiredException]，其余非 2xx 抛出带错误信息的异常。
 */
private suspend fun HttpResponse.requireSuccess(): HttpResponse {
    if (status.value in 200..299) return this
    if (status.value == 401) throw TokenExpiredException()
    // 尽量把服务端返回的错误描述带出来，便于定位问题。
    val body = try {
        bodyAsText()
    } catch (_: Throwable) {
        ""
    }
    val message = try {
        (Json.parseToJsonElement(body) as? JsonObject)
            ?.get("error")
            ?.let { (it as? JsonObject)?.get("message") }
            ?.toString()
            ?.trim('"')
    } catch (_: Throwable) {
        null
    }
    error("请求失败：${status.value} ${message ?: status.description}")
}
