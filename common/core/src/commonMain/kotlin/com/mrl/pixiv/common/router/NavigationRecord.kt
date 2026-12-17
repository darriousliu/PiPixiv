package com.mrl.pixiv.common.router

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import com.mrl.pixiv.common.adaptive.AdaptiveNavEntryRecord
import com.mrl.pixiv.common.adaptive.PaneSpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 每次页面访问拥有独立标识，即使与另一条访问的目标路由与参数完全相同也互不混淆。 */
@Immutable
@Serializable
data class NavigationRecord(
    override val entryId: String,
    override val destination: Destination,
    override val ownerEntryId: String? = null,
) : NavKey, AdaptiveNavEntryRecord<Destination>

@Serializable
data class NavigationStateSnapshot(
    val records: List<NavigationRecord>,
    val currentMainPage: MainPage,
)

/** 仅持久化路由参数与主从关系；作品页的内存图片列表缓存不在此处序列化。 */
val NavigationStateSnapshotSaver = Saver<NavigationStateSnapshot, String>(
    save = { Json.encodeToString(NavigationStateSnapshot.serializer(), it) },
    restore = {
        runCatching {
            Json.decodeFromString(NavigationStateSnapshot.serializer(), it)
        }.getOrNull()
    },
)

/** 兼容业务层旧名称的类型别名，实际实现由解耦后的通用 [PaneSpec] 提供。 */
typealias DestinationPaneSpec = PaneSpec

private val sourcePaneSpec = PaneSpec.Source
private val detailPaneSpec = PaneSpec.Detail
// 主页面的分栏宽度包含其自带的 96dp 折叠侧栏，内容区仍保留默认的最小宽度。
private val mainPaneSpec = sourcePaneSpec.copy(
    canShowAsDetail = false,
    minSourceWidth = sourcePaneSpec.minSourceWidth + 96.dp,
)
private val picturePaneSpec = PaneSpec.fullWidthHost(minSourceWidth = 840.dp)
private val exclusivePaneSpec = PaneSpec.Exclusive

/** 路由的分栏能力独立于当前窗口尺寸；窗口缩放不会修改导航历史记录。 */
val Destination.paneSpec: PaneSpec
    get() = when (this) {
        Destination.Main -> mainPaneSpec

        is Destination.Search,
        is Destination.SearchResults,
        Destination.Setting,
        Destination.BlockSettings,
        Destination.History,
        Destination.Statistics,
        Destination.Reading,
        Destination.NovelReadLater,
        is Destination.Collection,
        Destination.BookmarkedTags,
        Destination.NovelMarkers,
        is Destination.Following,
        is Destination.UserArtwork,
        is Destination.UserNovels,
        is Destination.NovelSeries,
        is Destination.MangaSeries,
        Destination.MangaWatchlist,
        is Destination.UserMangaSeries,
        is Destination.CommunityUsers,
        Destination.Download -> sourcePaneSpec

        is Destination.Notifications -> if (notificationId == null) sourcePaneSpec else detailPaneSpec

        is Destination.Picture,
        is Destination.PictureDeeplink -> picturePaneSpec

        Destination.LoginOption,
        Destination.AddAccount,
        is Destination.Login,
        Destination.OAuthLogin,
        Destination.WebCookieLogin,
        is Destination.ImagePreview,
        is Destination.NovelDetail -> exclusivePaneSpec

        is Destination.DataRecovery -> if (afterLogin) exclusivePaneSpec else detailPaneSpec

        is Destination.ProfileDetail,
        is Destination.Comment,
        is Destination.Report,
        Destination.NetworkSetting,
        Destination.NetworkDiagnostic,
        Destination.AppearanceSetting,
        Destination.BrowsingSetting,
        Destination.SearchSetting,
        Destination.HistorySetting,
        Destination.PrivacySetting,
        Destination.FileNameFormat,
        Destination.AiTranslationSetting,
        Destination.AiTranslationData,
        Destination.NovelReaderSetting,
        Destination.BlockIllust,
        Destination.BlockNovel,
        Destination.BlockUser,
        Destination.BlockTag,
        Destination.CloudMute,
        Destination.BlockComments,
        Destination.AccountManagement,
        Destination.AppData,
        Destination.AppLog,
        Destination.ComponentGallery,
        Destination.About -> detailPaneSpec
    }
