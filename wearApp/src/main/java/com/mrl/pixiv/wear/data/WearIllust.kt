package com.mrl.pixiv.wear.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 列表中的插画条目。
 *
 * 只保留手表端列表展示所需字段，避免解析大体积的完整插画详情。
 */
@Serializable
data class WearIllust(
    val id: Long = 0,
    val title: String = "",
    val description: String = "",
    val type: String = "illust",
    @SerialName("image_urls") val imageUrls: WearImageUrls = WearImageUrls(),
    @SerialName("user") val user: WearUser = WearUser(),
    @SerialName("tags") val tags: List<WearTag> = emptyList(),
    @SerialName("meta_pages") val metaPages: List<WearMetaPage> = emptyList(),
    @SerialName("total_view") val totalView: Int = 0,
    @SerialName("total_bookmarks") val totalBookmarks: Int = 0,
    @SerialName("is_bookmarked") val isBookmarked: Boolean = false,
    @SerialName("bookmark_count") val bookmarkCount: Int = 0,
    @SerialName("create_date") val createDate: String = "",
    @SerialName("page_count") val pageCount: Int = 1,
) {
    /**
     * 缩略图地址。手表屏幕小、内存有限，优先使用中等尺寸，
     * 避免直接加载 large 或 original 导致 OOM。
     */
    val thumbnailUrl: String
        get() = imageUrls.medium.ifEmpty { imageUrls.squareMedium }

    /** 详情页使用的大图地址。 */
    val largeImageUrl: String
        get() = imageUrls.large.ifEmpty { imageUrls.medium }

    /**
     * 多页作品的所有页大图地址。
     *
     * 单页作品没有 `meta_pages`，回退到主图。
     */
    val pageUrls: List<String>
        get() = metaPages.mapNotNull { it.imageUrls.large.ifEmpty { it.imageUrls.medium } }
            .filter { it.isNotEmpty() }
            .ifEmpty { listOf(largeImageUrl) }
}

/** 作品标签。 */
@Serializable
data class WearTag(
    val name: String = "",
    val translatedName: String? = null,
)

/** 多页作品中的单页信息。 */
@Serializable
data class WearMetaPage(
    @SerialName("image_urls") val imageUrls: WearImageUrls = WearImageUrls(),
)

/** 插画各尺寸图片地址。 */
@Serializable
data class WearImageUrls(
    @SerialName("square_medium") val squareMedium: String = "",
    val medium: String = "",
    val large: String = "",
    @SerialName("original") val original: String = "",
)

/** 创作者简要信息。 */
@Serializable
data class WearUser(
    val id: Long = 0,
    val name: String = "",
    val account: String = "",
    @SerialName("profile_image_urls") val profileImageUrls: WearProfileImageUrls =
        WearProfileImageUrls(),
)

/** 头像各尺寸地址。 */
@Serializable
data class WearProfileImageUrls(
    @SerialName("px_16x16") val px16x16: String = "",
    @SerialName("px_50x50") val px50x50: String = "",
    @SerialName("px_170x170") val px170x170: String = "",
)

/** 当前账号的详细资料。 */
@Serializable
data class WearUserDetail(
    @SerialName("user") val user: WearUser = WearUser(),
    @SerialName("profile") val profile: WearUserProfile = WearUserProfile(),
)

/** 用户主页信息，含统计数据。 */
@Serializable
data class WearUserProfile(
    val webpage: String? = null,
    @SerialName("total_illusts") val totalIllusts: Int = 0,
    @SerialName("total_manga") val totalManga: Int = 0,
    @SerialName("total_novels") val totalNovels: Int = 0,
)

/** 列表响应。 */
@Serializable
data class WearIllustListResponse(
    val illusts: List<WearIllust> = emptyList(),
    @SerialName("next_url") val nextUrl: String? = null,
)

/** 热门标签响应。 */
@Serializable
data class WearTrendingTagsResponse(
    @SerialName("trend_tags") val trendTags: List<WearTrendTag> = emptyList(),
)

/** 单个热门标签。 */
@Serializable
data class WearTrendTag(
    val tag: String = "",
    @SerialName("translated_name") val translatedName: String? = null,
)

/**
 * 首页分类。
 *
 * 手表端用折叠列表展示，避免顶部横滑占用过多圆屏空间。
 * 日榜/周榜需 Pixiv Premium，故不列入。
 */
enum class HomeCategory(val displayName: String) {
    Recommend("推荐"),
    New("新作"),
    Following("关注"),
    Manga("漫画"),
}

/** 插画详情响应。 */
@Serializable
data class WearIllustDetailResponse(
    val illust: WearIllust = WearIllust(),
)
