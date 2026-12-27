package com.mrl.pixiv.common.router

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation3.runtime.NavKey
import com.mrl.pixiv.common.data.Type
import com.mrl.pixiv.common.data.discovery.CommunityUsersKind
import com.mrl.pixiv.common.data.search.SearchType
import com.mrl.pixiv.common.data.setting.PreviewImageQuality
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
@Stable
sealed class Destination : NavKey {
    @Serializable
    data object LoginOption : Destination()

    @Serializable
    data object AddAccount : Destination()

    @Serializable
    data class Login(
        val startUrl: String,
        val addAccount: Boolean = false,
    ) : Destination()

    @Serializable
    data object OAuthLogin : Destination()

    @Serializable
    data object WebCookieLogin : Destination()

    @Serializable
    data object Main : Destination()

    @Serializable
    data class ProfileDetail(
        val userId: Long,
    ) : Destination()

    @Serializable
    data class Picture(
        val index: Int,
        val cacheKey: String,
        val cover: PictureCoverSource? = null,
    ) : Destination()

    @Serializable
    data class PictureDeeplink(
        val illustId: Long,
    ) : Destination()

    @Serializable
    data class ImagePreview(
        val imageUrls: List<String>,
        val initialIndex: Int,
        val sharedImage: PictureImageKey? = null,
        val context: ImagePreviewContext? = null,
        val qualityVariants: List<ImagePreviewPageQualityUrls> = emptyList(),
        val initialPlaceholderUrl: String? = null,
    ) : Destination()

    @Serializable
    data class Search(
        val initialQuery: String = "",
        val searchType: SearchType? = null,
    ) : Destination()

    @Serializable
    data class SearchResults(
        val searchWords: String,
        val isIdSearch: Boolean = false,
        val searchType: SearchType = SearchType.ILLUST,
    ) : Destination()

    @Serializable
    data object Setting : Destination()

    @Serializable
    data object AccountManagement : Destination()

    @Serializable
    data object NetworkSetting : Destination()

    @Serializable
    data object NetworkDiagnostic : Destination()

    @Serializable
    data object AppearanceSetting : Destination()

    @Serializable
    data object BrowsingSetting : Destination()

    @Serializable
    data object SearchSetting : Destination()

    @Serializable
    data object HistorySetting : Destination()

    @Serializable
    data object PrivacySetting : Destination()

    @Serializable
    data object FileNameFormat : Destination()

    @Serializable
    data object AiTranslationSetting : Destination()

    @Serializable
    data object AiTranslationData : Destination()

    @Serializable
    data object NovelReaderSetting : Destination()

    @Serializable
    data object History : Destination()

    @Serializable
    data object Statistics : Destination()

    @Serializable
    data object Reading : Destination()

    @Serializable
    data object NovelReadLater : Destination()

    @Serializable
    data class Collection(
        val userId: Long,
        val isNovel: Boolean,
    ) : Destination()

    @Serializable
    data object BookmarkedTags : Destination()

    @Serializable
    data object NovelMarkers : Destination()

    @Serializable
    data class Following(
        val userId: Long,
    ) : Destination()

    @Serializable
    data class UserArtwork(
        val userId: Long,
        val initialType: Type = Type.Illust,
    ) : Destination()

    @Serializable
    data class UserNovels(
        val userId: Long,
    ) : Destination()

    @Serializable
    data object BlockSettings : Destination()

    @Serializable
    data object CloudMute : Destination()

    @Serializable
    data class Notifications(
        val notificationId: Long? = null,
        val title: String? = null,
    ) : Destination()

    @Serializable
    data class CommunityUsers(
        val kind: CommunityUsersKind,
        val seedUserId: Long? = null,
    ) : Destination()

    @Serializable
    data object BlockIllust : Destination()

    @Serializable
    data object BlockNovel : Destination()

    @Serializable
    data object BlockUser : Destination()

    @Serializable
    data object BlockTag : Destination()

    @Serializable
    data object BlockComments : Destination()

    @Serializable
    data object AppData : Destination()

    @Serializable
    data class DataRecovery(val afterLogin: Boolean = false) : Destination()

    @Serializable
    data object Download : Destination()

    @Serializable
    data object About : Destination()

    @Serializable
    data object AppLog : Destination()

    @Serializable
    data object ComponentGallery : Destination()

    @Serializable
    data class Comment(
        val id: Long,
        // type 保留给导航类判别字段，业务类型使用独立的序列化名称。
        @SerialName("commentType") val type: CommentType,
    ) : Destination()

    @Serializable
    data class Report(
        val id: Long,
        @SerialName("reportType") val type: ReportType,
    ) : Destination()

    @Serializable
    data class NovelDetail(
        val novelId: Long,
        val markerPage: Int? = null,
        val translationTargetLanguage: String? = null,
    ) : Destination()

    @Serializable
    data class NovelSeries(
        val seriesId: Long,
    ) : Destination()

    @Serializable
    data class MangaSeries(val seriesId: Long) : Destination()

    @Serializable
    data object MangaWatchlist : Destination()

    @Serializable
    data class UserMangaSeries(val userId: Long) : Destination()
}

/** [slot] identifies an artwork occurrence within one navigation entry. */
@Serializable
data class PictureImageKey(
    val entryId: String,
    val slot: String,
    val illustId: Long,
    val page: Int = 0,
)

@Serializable
data class PictureCoverSource(
    val key: PictureImageKey,
    val thumbnailUrl: String,
)

/** 单页图片在全屏预览中可用的多档清晰度地址候选，用于页内临时切换画质及保留漫画翻译原图修订。 */
@Serializable
@Immutable
data class ImagePreviewPageQualityUrls(
    val medium: String = "",
    val high: String = "",
    val original: String = "",
) {
    /** 按目标画质解析当前页显示地址，缺省档位按相近清晰度回退。 */
    fun urlFor(quality: PreviewImageQuality, fallback: String): String = when (quality) {
        PreviewImageQuality.MEDIUM -> listOf(medium, high, original, fallback)
        PreviewImageQuality.HIGH -> listOf(high, medium, original, fallback)
        PreviewImageQuality.ORIGINAL -> listOf(original, high, medium, fallback)
    }.firstOrNull { it.isNotBlank() } ?: fallback

    /** 返回当前页实际存在且互不重复的可选画质档位。 */
    fun availableQualities(): List<PreviewImageQuality> = buildList {
        if (medium.isNotBlank()) add(PreviewImageQuality.MEDIUM)
        if (high.isNotBlank() && high != medium) add(PreviewImageQuality.HIGH)
        if (original.isNotBlank() && original != high && original != medium) {
            add(PreviewImageQuality.ORIGINAL)
        }
    }

    /** 是否存在至少两个不同的可用画质链接。 */
    fun hasMultipleQualities(): Boolean = availableQualities().size > 1
}

/** 供全屏看图页识别当前漫画作品上下文以启用漫画翻译（普通插图、动图及头像等非漫画预览传 null）。 */
@Serializable
@Stable
data class ImagePreviewContext(
    val illustId: Long,
    val title: String = "",
    val tags: List<String> = emptyList(),
    val illustBookStyle: Int = 0,
    /** 与 `Destination.ImagePreview.imageUrls` 一一对应的作品页码列表，空时默认 `0..lastIndex`。 */
    val pageIndices: List<Int> = emptyList(),
)

/**
 * 打开页面时与上一页共享的图片。新增共享元素入口时需要同步登记，
 * 返回该页面时才会保留共享元素过渡。
 */
val Destination.sharedImageFromOpener: PictureImageKey?
    get() = when (this) {
        is Destination.Picture -> cover?.key
        is Destination.ImagePreview -> sharedImage
        else -> null
    }

@Serializable
sealed class MainPage(
    @Transient
    val icon: ImageVector = Icons.Rounded.Home,
) {
    @Serializable
    data object Home : MainPage(
        icon = Icons.Rounded.Home
    )

    @Serializable
    data object Ranking : MainPage(
        icon = Icons.Rounded.Equalizer
    )

    @Serializable
    data object Latest : MainPage(
        icon = Icons.Rounded.Favorite
    )

    @Serializable
    data object Search : MainPage(
        icon = Icons.Rounded.Search
    )

    @Serializable
    data object Profile : MainPage(
        icon = Icons.Rounded.AccountCircle
    )
}

@Serializable
enum class CommentType {
    ILLUST,
    NOVEL,
}

@Serializable
enum class ReportType {
    USER,
    ILLUST,
    NOVEL,
    ILLUST_COMMENT,
    NOVEL_COMMENT,
}
