package com.mrl.pixiv.common.router

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mrl.pixiv.common.adaptive.AdaptiveBackStackEngine
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.Type
import com.mrl.pixiv.common.data.discovery.CommunityUsersKind
import com.mrl.pixiv.common.data.search.SearchType
import com.mrl.pixiv.common.repository.IllustCacheRepo
import org.koin.core.annotation.Single

typealias NavigateToHorizontalPictureScreen = (
    illusts: List<Illust>,
    index: Int,
    cover: PictureCoverSource?,
) -> Unit

/** 返回栈最大深度，避免长时间链式浏览无限堆积页面状态与内存缓存。 */
internal const val MAX_BACK_STACK_SIZE = 32

internal val navigationStackEngine = AdaptiveBackStackEngine<Destination, NavigationRecord>(
    specOf = Destination::paneSpec,
    createRecord = ::NavigationRecord,
    maxHistorySize = MAX_BACK_STACK_SIZE,
)

@Single
@Stable
class NavigationManager(
    vararg initialBackStack: Destination
) {
    // 空参数构造时不立即分配状态容器，使 forEntry 创建作用域实例时实现零冗余状态分配。
    private var sharedStore: NavigationStore? =
        if (initialBackStack.isEmpty()) null else NavigationStore(initialBackStack.asList())
    private var sourceEntryId: String? = null

    private constructor(store: NavigationStore, sourceEntryId: String) : this() {
        this.sharedStore = store
        this.sourceEntryId = sourceEntryId
    }

    private fun requireStore(): NavigationStore =
        sharedStore ?: NavigationStore(emptyList()).also { sharedStore = it }

    val backStack: List<NavigationRecord>
        get() = requireStore().records

    val currentDestination: Destination
        get() = backStack.last().destination

    val topEntryId: String?
        get() = backStack.lastOrNull()?.entryId

    /** 当前作用域管理器绑定的导航条目 ID；根管理器为 `null`。 */
    val entryId: String?
        get() = sourceEntryId

    val currentMainPage: MainPage
        get() = requireStore().currentMainPage

    /** 派生绑定到指定条目的作用域管理器，共享同一底层存储并精确识别点击来源窗格。 */
    fun forEntry(entryId: String): NavigationManager = NavigationManager(requireStore(), entryId)

    fun saveState(): NavigationStateSnapshot {
        val store = requireStore()
        return NavigationStateSnapshot(store.records, store.currentMainPage)
    }

    /**
     * 将快照恢复至共享存储，已按条目 ID 派生的作用域管理器也会同步感知。
     * 作品列表的图片内存缓存不在此处恢复。
     */
    fun restoreState(snapshot: NavigationStateSnapshot) {
        navigationStackEngine.validateRestoredRecords(snapshot.records)
        val store = requireStore()
        store.records = navigationStackEngine.trimHistory(snapshot.records).toList()
        store.currentMainPage = snapshot.currentMainPage
    }

    fun popBackStack() {
        val store = requireStore()
        val current = store.records
        val next = navigationStackEngine.pop(current, sourceEntryId)
        if (next !== current) {
            store.records = next
        }
    }

    fun navigate(destination: Destination) {
        pushDestination { destination }
    }

    fun navigateDeepLink(destination: Destination) {
        val store = requireStore()
        val records = store.records
        val top = records.lastOrNull()
        val currentNovel = top?.destination as? Destination.NovelDetail
        if (destination is Destination.NovelDetail && destination.novelId == currentNovel?.novelId) {
            // 同一篇小说已在栈顶时保留当前访问，仅更新目标翻译语言；进程重建恢复的阅读页不携带翻译语言。
            val language = destination.translationTargetLanguage
            if (language != null && language != currentNovel.translationTargetLanguage) {
                store.records = records.dropLast(1) +
                    top.copy(destination = currentNovel.copy(translationTargetLanguage = language))
            }
            return
        }
        navigate(destination)
    }

    private inline fun pushDestination(createDestination: (entryId: String) -> Destination) {
        val store = requireStore()
        val current = store.records
        val next = navigationStackEngine.push(current, sourceEntryId, createDestination)
        if (next !== current) {
            store.records = next
        }
    }

    /** 显式以独立全宽页重新打开当前来源页面。 */
    fun openInMainPane() {
        val store = requireStore()
        val current = store.records
        val next = navigationStackEngine.openIndependent(current, sourceEntryId)
        if (next !== current) {
            store.records = next
        }
    }

    fun closeDetailBranch(ownerEntryId: String) {
        val store = requireStore()
        val current = store.records
        val next = navigationStackEngine.closeDetailBranch(current, ownerEntryId)
        if (next !== current) {
            store.records = next
        }
    }

    /** 当来源栏内部更改选中内容但未新增导航记录时，关闭其当前挂载的右侧详情分支。 */
    fun closeCurrentDetailBranch() {
        val store = requireStore()
        val current = store.records
        val next = navigationStackEngine.closeCurrentDetailBranch(current, sourceEntryId)
        if (next !== current) {
            store.records = next
        }
    }

    fun switchMainPage(page: MainPage) {
        val store = requireStore()
        if (store.currentMainPage != page) {
            popBackToMainScreen()
            store.currentMainPage = page
        }
    }

    fun loginToMainScreen(showDataRecovery: Boolean = false) {
        val store = requireStore()
        store.currentMainPage = MainPage.Home
        val home = navigationStackEngine.newRootRecord(Destination.Main)
        store.records = if (showDataRecovery) {
            listOf(home, navigationStackEngine.newRootRecord(Destination.DataRecovery(afterLogin = true)))
        } else {
            listOf(home)
        }
    }

    fun popBackToMainScreen() {
        val store = requireStore()
        val records = store.records
        val mainIndex = records.indexOfLast { it.destination == Destination.Main }
        if (mainIndex >= 0 && mainIndex + 1 < records.size) {
            store.records = records.subList(0, mainIndex + 1).toList()
        }
    }

    fun navigateToPictureScreen(
        illusts: List<Illust>,
        index: Int,
        cover: PictureCoverSource? = null,
    ) {
        pushDestination { entryId ->
            IllustCacheRepo[entryId] = illusts.toList()
            Destination.Picture(
                index = index,
                cacheKey = entryId,
                cover = cover,
            )
        }
    }

    fun navigateToSinglePictureScreen(illustId: Long) {
        navigate(Destination.PictureDeeplink(illustId))
    }

    fun navigateToImagePreviewScreen(
        imageUrls: List<String>,
        initialIndex: Int,
        sharedImage: PictureImageKey? = null,
        context: ImagePreviewContext? = null,
        qualityVariants: List<ImagePreviewPageQualityUrls> = emptyList(),
        initialPlaceholderUrl: String? = null,
    ) {
        if (imageUrls.isEmpty()) return
        navigate(
            Destination.ImagePreview(
                imageUrls = imageUrls,
                initialIndex = initialIndex.coerceIn(0, imageUrls.lastIndex),
                sharedImage = sharedImage,
                context = context,
                qualityVariants = qualityVariants,
                initialPlaceholderUrl = initialPlaceholderUrl,
            )
        )
    }

    fun navigateToSearchResultScreen(
        searchWord: String,
        isIdSearch: Boolean = false,
        searchType: SearchType = SearchType.ILLUST,
    ) {
        navigate(destination = Destination.SearchResults(searchWord, isIdSearch, searchType))
    }

    fun navigateToProfileDetailScreen(userId: Long) {
        navigate(destination = Destination.ProfileDetail(userId))
    }

    fun navigateToFollowingScreen(userId: Long) {
        navigate(destination = Destination.Following(userId))
    }

    fun navigateToCollectionScreen(userId: Long, isNovel: Boolean = false) {
        navigate(destination = Destination.Collection(userId, isNovel))
    }

    fun navigateToBookmarkedTagsScreen() {
        navigate(destination = Destination.BookmarkedTags)
    }

    fun navigateToNovelMarkersScreen() {
        navigate(destination = Destination.NovelMarkers)
    }

    fun navigateToSearchScreen(
        initialQuery: String = "",
        searchType: SearchType? = null,
    ) {
        val destination = Destination.Search(initialQuery, searchType)
        if (backStack.lastOrNull()?.destination != destination) {
            navigate(destination)
        }
    }

    /** 结果页点搜索词：上一页就是搜索页则返回它，否则打开预填当前搜索词的搜索页。 */
    fun navigateToSearchFromResults(searchWord: String, searchType: SearchType) {
        val records = backStack
        val sourceIndex = navigationStackEngine.activeSourceIndex(records, sourceEntryId)
        if (sourceIndex < 0) return
        val previous = records.getOrNull(sourceIndex - 1)
        if (previous?.destination is Destination.Search) {
            popBackStack()
        } else {
            navigateToSearchScreen(searchWord, searchType)
        }
    }

    fun navigateToHistoryScreen() {
        navigate(destination = Destination.History)
    }

    fun navigateToStatisticsScreen() {
        navigate(destination = Destination.Statistics)
    }

    fun navigateToReadingScreen() {
        navigate(destination = Destination.Reading)
    }

    fun navigateToNovelReadLaterScreen() {
        navigate(destination = Destination.NovelReadLater)
    }

    fun navigateToSettingScreen() {
        navigate(destination = Destination.Setting)
    }

    fun navigateToAccountManagementScreen() {
        navigate(Destination.AccountManagement)
    }

    fun navigateToLoginOptionScreen() {
        requireStore().records = listOf(navigationStackEngine.newRootRecord(Destination.LoginOption))
    }

    fun navigateToAddAccountScreen() {
        navigate(Destination.AddAccount)
    }

    fun navigateToUserIllustScreen(userId: Long, initialType: Type = Type.Illust) {
        navigate(destination = Destination.UserArtwork(userId, initialType))
    }

    fun navigateToUserNovelsScreen(userId: Long) {
        navigate(destination = Destination.UserNovels(userId))
    }

    fun navigateToBlockSettings() {
        navigate(destination = Destination.BlockSettings)
    }

    fun navigateToCloudMute() {
        navigate(destination = Destination.CloudMute)
    }

    fun navigateToBlockIllust() {
        navigate(destination = Destination.BlockIllust)
    }

    fun navigateToBlockNovel() {
        navigate(destination = Destination.BlockNovel)
    }

    fun navigateToBlockUser() {
        navigate(destination = Destination.BlockUser)
    }

    fun navigateToBlockTag() {
        navigate(destination = Destination.BlockTag)
    }

    fun navigateToBlockComments() {
        navigate(destination = Destination.BlockComments)
    }

    fun navigateToAppDataScreen() {
        navigate(destination = Destination.AppData)
    }

    fun navigateToNetworkSettingScreen() {
        navigate(destination = Destination.NetworkSetting)
    }

    fun navigateToNetworkDiagnosticScreen() {
        navigate(destination = Destination.NetworkDiagnostic)
    }

    fun navigateToAppearanceSettingScreen() {
        navigate(destination = Destination.AppearanceSetting)
    }

    fun navigateToBrowsingSettingScreen() {
        navigate(destination = Destination.BrowsingSetting)
    }

    fun navigateToSearchSettingScreen() {
        navigate(destination = Destination.SearchSetting)
    }

    fun navigateToHistorySettingScreen() {
        navigate(destination = Destination.HistorySetting)
    }

    fun navigateToPrivacySettingScreen() {
        navigate(destination = Destination.PrivacySetting)
    }

    fun navigateToFileNameFormatScreen() {
        navigate(destination = Destination.FileNameFormat)
    }

    fun navigateToAiTranslationSettingScreen() {
        navigate(destination = Destination.AiTranslationSetting)
    }

    fun navigateToAiTranslationDataScreen() {
        navigate(destination = Destination.AiTranslationData)
    }

    fun navigateToNovelReaderSettingScreen() {
        navigate(destination = Destination.NovelReaderSetting)
    }

    fun navigateToDownloadScreen() {
        navigate(destination = Destination.Download)
    }

    fun navigateToAboutScreen() {
        navigate(destination = Destination.About)
    }

    fun navigateToAppLogScreen() {
        navigate(destination = Destination.AppLog)
    }

    fun navigateToComponentGalleryScreen() {
        navigate(destination = Destination.ComponentGallery)
    }

    fun navigateToCommentScreen(id: Long, type: CommentType) {
        navigate(destination = Destination.Comment(id, type))
    }

    fun navigateToReportCommentScreen(commentId: Long, type: ReportType) {
        navigateToReportScreen(commentId, type)
    }

    fun navigateToReportScreen(id: Long, type: ReportType) {
        navigate(destination = Destination.Report(id, type))
    }

    fun navigateToNovelDetailScreen(
        novelId: Long,
        markerPage: Int? = null,
        translationTargetLanguage: String? = null,
    ) {
        navigate(
            destination = Destination.NovelDetail(
                novelId = novelId,
                markerPage = markerPage,
                translationTargetLanguage = translationTargetLanguage,
            )
        )
    }

    fun navigateToNovelSeriesScreen(seriesId: Long) {
        navigate(destination = Destination.NovelSeries(seriesId))
    }

    fun navigateToMangaSeriesScreen(seriesId: Long) {
        navigate(Destination.MangaSeries(seriesId))
    }

    fun navigateToMangaWatchlistScreen() {
        navigate(Destination.MangaWatchlist)
    }

    fun navigateToUserMangaSeriesScreen(userId: Long) {
        navigate(Destination.UserMangaSeries(userId))
    }

    fun navigateToNotifications(notificationId: Long? = null, title: String? = null) {
        navigate(Destination.Notifications(notificationId, title))
    }

    fun navigateToRecommendedUsers() {
        navigate(Destination.CommunityUsers(CommunityUsersKind.RECOMMENDED))
    }

    fun navigateToRelatedUsers(userId: Long) {
        navigate(
            Destination.CommunityUsers(
                CommunityUsersKind.RELATED,
                userId
            )
        )
    }

    fun navigateToFollowers() {
        navigate(Destination.CommunityUsers(CommunityUsersKind.FOLLOWERS))
    }
}

private class NavigationStore(initialDestinations: List<Destination>) {
    var records by mutableStateOf(initialDestinations.map(navigationStackEngine::newRootRecord))
    var currentMainPage by mutableStateOf<MainPage>(MainPage.Home)
}
