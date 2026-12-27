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

/** 导航快照持久化编码上限（按 UTF-16 字符数计，约 64 KB Parcel 空间）。 */
internal const val MAX_PERSISTED_NAVIGATION_CHARS = 32 * 1024

/**
 * 将导航状态快照编码为用于 `SavedState` 持久化的 JSON 字符串，并在超限时渐进收缩：
 * 1. 常规体积直接无损编码；
 * 2. 超限时先移除仅用于实时转场与临时画质切换的 `Destination.Picture.cover`、`Destination.ImagePreview.qualityVariants` 与 `initialPlaceholderUrl`；
 * 3. 若仍超限，按主从拓扑安全规则从最早非根记录开始裁剪；
 * 4. 极端场景（如单条预览携带大量图片 URL）则从栈顶回退至可安全落盘的最长合法前缀（至少保留根页面）。
 */
internal fun encodeNavigationStateForPersistence(
    snapshot: NavigationStateSnapshot,
    maxEncodedChars: Int = MAX_PERSISTED_NAVIGATION_CHARS,
): String {
    val direct = Json.encodeToString(NavigationStateSnapshot.serializer(), snapshot)
    if (direct.length <= maxEncodedChars || snapshot.records.isEmpty()) return direct

    var records = snapshot.records.map { record ->
        when (val destination = record.destination) {
            is Destination.Picture -> if (destination.cover != null) {
                record.copy(destination = destination.copy(cover = null))
            } else {
                record
            }

            is Destination.ImagePreview -> if (
                destination.qualityVariants.isNotEmpty() ||
                destination.initialPlaceholderUrl != null
            ) {
                // 漫画全屏被裁剪候选档位时，先将 imageUrls 回填为原图 URL，确保进程恢复后翻译与原图导出不降质。
                val compactedImageUrls = if (
                    destination.context != null &&
                    destination.qualityVariants.isNotEmpty()
                ) {
                    destination.imageUrls.mapIndexed { index, fallbackUrl ->
                        destination.qualityVariants.getOrNull(index)?.original
                            ?.takeIf { it.isNotBlank() }
                            ?: fallbackUrl
                    }
                } else {
                    destination.imageUrls
                }
                record.copy(
                    destination = destination.copy(
                        imageUrls = compactedImageUrls,
                        qualityVariants = emptyList(),
                        initialPlaceholderUrl = null,
                    ),
                )
            } else {
                record
            }

            else -> record
        }
    }
    var encoded = Json.encodeToString(
        NavigationStateSnapshot.serializer(),
        snapshot.copy(records = records),
    )
    if (encoded.length <= maxEncodedChars) return encoded

    while (encoded.length > maxEncodedChars && records.size > 2) {
        val trimmed = navigationStackEngine.trimHistory(records, records.size - 1)
        if (trimmed.size == records.size) break
        records = trimmed
        encoded = Json.encodeToString(
            NavigationStateSnapshot.serializer(),
            snapshot.copy(records = records),
        )
    }
    if (encoded.length <= maxEncodedChars) return encoded

    while (encoded.length > maxEncodedChars && records.size > 1) {
        records = records.dropLast(1)
        encoded = Json.encodeToString(
            NavigationStateSnapshot.serializer(),
            snapshot.copy(records = records),
        )
    }
    return encoded
}

internal fun decodeNavigationStateSnapshot(saved: String): NavigationStateSnapshot? =
    runCatching {
        Json.decodeFromString(NavigationStateSnapshot.serializer(), saved)
    }.getOrNull()

/** 仅持久化路由参数与主从关系；作品页的内存图片列表缓存不在此处序列化。 */
val NavigationStateSnapshotSaver = Saver<NavigationStateSnapshot, String>(
    save = { encodeNavigationStateForPersistence(it) },
    restore = ::decodeNavigationStateSnapshot,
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
