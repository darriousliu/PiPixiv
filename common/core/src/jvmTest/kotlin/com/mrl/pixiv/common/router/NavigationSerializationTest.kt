package com.mrl.pixiv.common.router

import androidx.compose.runtime.saveable.SaverScope
import com.mrl.pixiv.common.data.search.SearchType
import com.mrl.pixiv.common.data.Type
import com.mrl.pixiv.common.data.discovery.CommunityUsersKind
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NavigationSerializationTest {
    private val saverScope = SaverScope { true }

    @Test
    fun commentStateCanBeSavedAndRestoredForBothContentTypes() {
        CommentType.entries.forEach { type ->
            assertRoundTrip(Destination.Comment(123, type))
        }
    }

    @Test
    fun reportStateCanBeSavedAndRestoredForEveryReportType() {
        ReportType.entries.forEach { type ->
            assertRoundTrip(Destination.Report(456, type))
        }
    }

    @Test
    fun restoringACommentAndReportBranchKeepsItsOwnerAndBackNavigation() {
        val navigation = NavigationManager(Destination.Main)
        navigation.switchMainPage(MainPage.Ranking)
        navigation.navigateToNovelDetailScreen(123)
        navigation.navigateToCommentScreen(123, CommentType.NOVEL)
        navigation.navigateToReportCommentScreen(456, ReportType.NOVEL_COMMENT)
        val snapshot = navigation.saveState()

        // 与后台保存导航状态相同，按基类序列化整个访问记录，不能只测试具体子类。
        val encoded = Json.encodeToString(NavigationStateSnapshot.serializer(), snapshot)
        val restored = NavigationManager()
        restored.restoreState(Json.decodeFromString(NavigationStateSnapshot.serializer(), encoded))

        assertEquals(snapshot, restored.saveState())
        restored.popBackStack()
        assertEquals(Destination.Comment(123, CommentType.NOVEL), restored.currentDestination)
        restored.popBackStack()
        assertEquals(Destination.NovelDetail(123), restored.currentDestination)
        assertEquals(MainPage.Ranking, restored.currentMainPage)
    }

    @Test
    fun userReportFromProfileKeepsItsDestinationAndBackNavigationAfterRestore() {
        val navigation = NavigationManager(Destination.Main)
        navigation.navigateToProfileDetailScreen(9)
        navigation.navigateToReportScreen(9, ReportType.USER)
        val report = Destination.Report(9, ReportType.USER)
        assertEquals(report, navigation.currentDestination)

        val snapshot = navigation.saveState()
        val encoded = Json.encodeToString(NavigationStateSnapshot.serializer(), snapshot)
        val restored = NavigationManager()
        restored.restoreState(Json.decodeFromString(NavigationStateSnapshot.serializer(), encoded))

        assertEquals(report, restored.currentDestination)
        restored.popBackStack()
        assertEquals(Destination.ProfileDetail(9), restored.currentDestination)
    }

    @OptIn(ExperimentalSerializationApi::class)
    @Test
    fun everyDestinationCanBeSavedAndRestoredWithTheDefaultJsonDiscriminator() {
        val destinations = listOf(
            Destination.LoginOption,
            Destination.AddAccount,
            Destination.Login("https://example.test/login"),
            Destination.Login("https://example.test/login", addAccount = true),
            Destination.OAuthLogin,
            Destination.WebCookieLogin,
            Destination.Main,
            Destination.ProfileDetail(1),
            Destination.Picture(
                index = 2,
                cacheKey = "pictures",
                cover = PictureCoverSource(PictureImageKey("grid", "feed:2", 42), "thumbnail"),
            ),
            Destination.PictureDeeplink(3),
            Destination.ImagePreview(
                listOf("image"),
                0,
                sharedImage = PictureImageKey("pictures", "detail:2", 42, page = 1),
            ),
            Destination.Search("風景", SearchType.NOVEL),
            Destination.SearchResults("query", true, SearchType.NOVEL),
            Destination.Setting,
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
            Destination.History,
            Destination.Statistics,
            Destination.Reading,
            Destination.NovelReadLater,
            Destination.Collection(4, true),
            Destination.BookmarkedTags,
            Destination.NovelMarkers,
            Destination.Following(5),
            Destination.UserArtwork(6, Type.Illust),
            Destination.UserNovels(7),
            Destination.BlockSettings,
            Destination.BlockIllust,
            Destination.BlockNovel,
            Destination.BlockUser,
            Destination.BlockTag,
            Destination.BlockComments,
            Destination.AppData,
            Destination.AccountManagement,
            Destination.DataRecovery(),
            Destination.DataRecovery(afterLogin = true),
            Destination.Download,
            Destination.About,
            Destination.AppLog,
            Destination.ComponentGallery,
            Destination.Comment(8, CommentType.ILLUST),
            Destination.Report(9, ReportType.USER),
            Destination.NovelDetail(10, markerPage = 3, translationTargetLanguage = "zh-CN"),
            Destination.NovelSeries(11),
            Destination.MangaSeries(12),
            Destination.MangaWatchlist,
            Destination.UserMangaSeries(13),
            Destination.Notifications(14, "Updates"),
            Destination.CommunityUsers(CommunityUsersKind.RELATED, 15),
            Destination.CloudMute,
        )
        // 新增路由时必须补全样本，防止其他业务字段再次与判别字段冲突。
        val subtypes = Destination.serializer().descriptor.getElementDescriptor(1)
        assertEquals(subtypes.elementsCount, destinations.map { it::class }.toSet().size)
        destinations.forEach(::assertRoundTrip)
    }

    @Test
    fun navigationJsonSavedBeforeTheFixRemainsReadable() {
        val saved = """
            {"records":[
              {"entryId":"main","destination":{"type":"com.mrl.pixiv.common.router.Destination.Main"}},
              {"entryId":"search","destination":{"type":"com.mrl.pixiv.common.router.Destination.Search"},"ownerEntryId":"main"},
              {"entryId":"novel","destination":{"type":"com.mrl.pixiv.common.router.Destination.NovelDetail","novelId":123}}
            ],"currentMainPage":{"type":"com.mrl.pixiv.common.router.MainPage.Profile"}}
        """.trimIndent()
        val restored = NavigationManager()
        restored.restoreState(assertNotNull(NavigationStateSnapshotSaver.restore(saved)))

        assertEquals(Destination.NovelDetail(123), restored.currentDestination)
        assertNull(restored.backStack.last().ownerEntryId)
        restored.popBackStack()
        assertEquals(Destination.Search(), restored.currentDestination)
        assertEquals("main", restored.backStack.last().ownerEntryId)
        assertEquals(MainPage.Profile, restored.currentMainPage)
    }

    @Test
    fun deepBackStackTrimsOldestEntriesWhileKeepingValidSplitTopology() {
        val navigation = NavigationManager(Destination.Main)
        val rootId = navigation.backStack.single().entryId
        // 模拟 PIPIXIV-1H 长时间链式浏览：Picture -> ProfileDetail -> UserArtwork -> Picture。
        repeat(50) { round ->
            val cover = PictureCoverSource(
                key = PictureImageKey(navigation.backStack.last().entryId, "grid:$round", 1000L + round),
                thumbnailUrl = "https://i.pximg.net/c/600x1200_90/img-master/${100000 + round}_p0.jpg",
            )
            navigation.navigate(Destination.Picture(index = 0, cacheKey = "pic-$round", cover = cover))
            navigation.navigateToProfileDetailScreen(2000L + round)
            navigation.navigateToUserIllustScreen(2000L + round)
        }
        assertTrue(navigation.backStack.size in (MAX_BACK_STACK_SIZE - 3)..MAX_BACK_STACK_SIZE)
        assertEquals(rootId, navigation.backStack.first().entryId)
        assertEquals(Destination.UserArtwork(2049L), navigation.currentDestination)
        val restored = NavigationManager()
        restored.restoreState(navigation.saveState())
        assertEquals(navigation.backStack, restored.backStack)

        // 同一来源栏内部持续深入右侧详情分支时，裁剪后仍须保留该来源栏及其最新详情归属。
        val splitNavigation = NavigationManager(Destination.Main)
        splitNavigation.navigateToFollowingScreen(1L)
        val owner = splitNavigation.backStack.last()
        var currentEntryId = owner.entryId
        repeat(MAX_BACK_STACK_SIZE + 10) { idx ->
            splitNavigation.forEntry(currentEntryId).navigateToProfileDetailScreen(100L + idx)
            currentEntryId = splitNavigation.backStack.last().entryId
        }
        assertEquals(MAX_BACK_STACK_SIZE, splitNavigation.backStack.size)
        assertEquals(Destination.Main, splitNavigation.backStack.first().destination)
        assertEquals(owner.entryId, splitNavigation.backStack[1].entryId)
        assertEquals(owner.entryId, splitNavigation.backStack.last().ownerEntryId)
        assertEquals(Destination.ProfileDetail(100L + MAX_BACK_STACK_SIZE + 9), splitNavigation.currentDestination)
        val restoredSplit = NavigationManager()
        restoredSplit.restoreState(splitNavigation.saveState())
        assertEquals(splitNavigation.backStack, restoredSplit.backStack)
    }

    @Test
    fun oversizedNavigationSnapshotCompactsWithinPersistenceBudgetAndRemainsRestorable() {
        val records = buildList {
            add(NavigationRecord("root", Destination.Main))
            repeat(20) { idx ->
                val picId = "pic-$idx"
                add(
                    NavigationRecord(
                        entryId = picId,
                        destination = Destination.Picture(
                            index = idx,
                            cacheKey = picId,
                            cover = PictureCoverSource(
                                key = PictureImageKey("root", "grid:$idx", idx.toLong()),
                                thumbnailUrl = "https://i.pximg.net/c/600x1200_90/img-master/img/2026/12/19/09/00/00/${100000 + idx}_p0_master1200.jpg",
                            ),
                        ),
                    )
                )
                add(
                    NavigationRecord(
                        entryId = "comment-$idx",
                        destination = Destination.Comment(idx.toLong(), CommentType.ILLUST),
                        ownerEntryId = picId,
                    )
                )
            }
        }
        val snapshot = NavigationStateSnapshot(records, MainPage.Ranking)
        val budget = 1_500
        val compactJson = encodeNavigationStateForPersistence(snapshot, maxEncodedChars = budget)
        assertEquals(true, compactJson.length <= budget)
        val compactSnapshot = assertNotNull(decodeNavigationStateSnapshot(compactJson))
        val restoredCompact = NavigationManager()
        restoredCompact.restoreState(compactSnapshot)
        assertEquals("root", restoredCompact.backStack.first().entryId)
        assertEquals(records.last().entryId, restoredCompact.backStack.last().entryId)
        assertEquals(records.last().ownerEntryId, restoredCompact.backStack.last().ownerEntryId)
        assertEquals(MainPage.Ranking, restoredCompact.currentMainPage)

        // 单条超大预览路由超过持久化上限时，自动回退至可安全落盘的合法前缀而非抛异常。
        val navigation = NavigationManager(Destination.Main)
        navigation.navigateToProfileDetailScreen(42L)
        val hugeUrls = (0 until 600).map {
            "https://i.pximg.net/img-original/img/2026/12/19/09/40/00/123456789_p${it}_master1200.jpg"
        }
        navigation.navigateToImagePreviewScreen(hugeUrls, initialIndex = 0)
        val saved = with(NavigationStateSnapshotSaver) {
            assertNotNull(saverScope.save(navigation.saveState()))
        }
        assertEquals(true, saved.length <= MAX_PERSISTED_NAVIGATION_CHARS)
        val restoredHuge = NavigationManager()
        restoredHuge.restoreState(assertNotNull(NavigationStateSnapshotSaver.restore(saved)))
        assertEquals(Destination.Main, restoredHuge.backStack.first().destination)

        // 携带多档画质候选的全屏预览路由正常往返序列化，且超限时优先剥离候选变体以保住主体路由。
        val variants = (0 until 40).map { idx ->
            ImagePreviewPageQualityUrls(
                medium = "https://i.pximg.net/c/600x1200_90/img-master/img/2026/12/26/00/00/00/12345_p${idx}_master1200.jpg",
                high = "https://i.pximg.net/img-master/img/2026/12/26/00/00/00/12345_p${idx}_master1200.jpg",
                original = "https://i.pximg.net/img-original/img/2026/12/26/00/00/00/12345_p${idx}.png",
            )
        }
        val previewWithVariants = Destination.ImagePreview(
            imageUrls = variants.map { it.high },
            initialIndex = 2,
            qualityVariants = variants,
            initialPlaceholderUrl = variants[2].medium,
        )
        assertRoundTrip(previewWithVariants)

        val variantSnapshot = NavigationStateSnapshot(
            records = listOf(
                NavigationRecord("root", Destination.Main),
                NavigationRecord("preview", previewWithVariants),
            ),
            currentMainPage = MainPage.Home,
        )
        val strippedOnlyBudget = encodeNavigationStateForPersistence(
            snapshot = NavigationStateSnapshot(
                records = listOf(
                    NavigationRecord("root", Destination.Main),
                    NavigationRecord(
                        "preview",
                        previewWithVariants.copy(qualityVariants = emptyList(), initialPlaceholderUrl = null),
                    ),
                ),
                currentMainPage = MainPage.Home,
            ),
            maxEncodedChars = Int.MAX_VALUE,
        ).length + 32
        val compactedVariants = encodeNavigationStateForPersistence(
            snapshot = variantSnapshot,
            maxEncodedChars = strippedOnlyBudget,
        )
        assertEquals(true, compactedVariants.length <= strippedOnlyBudget)
        val restoredVariants = assertNotNull(decodeNavigationStateSnapshot(compactedVariants))
        val restoredPreview = restoredVariants.records.last().destination as Destination.ImagePreview
        assertEquals(previewWithVariants.imageUrls, restoredPreview.imageUrls)
        assertEquals(emptyList(), restoredPreview.qualityVariants)
        assertEquals(null, restoredPreview.initialPlaceholderUrl)

        // 漫画全屏在超限裁剪掉 qualityVariants 时，须将 imageUrls 回填为原图地址，防止进程恢复后原图翻译/导出降质。
        val mangaPreviewWithVariants = Destination.ImagePreview(
            imageUrls = variants.map { it.medium },
            initialIndex = 0,
            context = ImagePreviewContext(
                illustId = 999L,
                title = "Long Manga",
                tags = listOf("manga"),
                illustBookStyle = 1,
                pageIndices = variants.indices.toList(),
            ),
            qualityVariants = variants,
            initialPlaceholderUrl = variants[0].medium,
        )
        val mangaVariantSnapshot = NavigationStateSnapshot(
            records = listOf(
                NavigationRecord("root", Destination.Main),
                NavigationRecord("manga-preview", mangaPreviewWithVariants),
            ),
            currentMainPage = MainPage.Home,
        )
        val mangaStrippedBudget = encodeNavigationStateForPersistence(
            snapshot = NavigationStateSnapshot(
                records = listOf(
                    NavigationRecord("root", Destination.Main),
                    NavigationRecord(
                        "manga-preview",
                        mangaPreviewWithVariants.copy(
                            imageUrls = variants.map { it.original },
                            qualityVariants = emptyList(),
                            initialPlaceholderUrl = null,
                        ),
                    ),
                ),
                currentMainPage = MainPage.Home,
            ),
            maxEncodedChars = Int.MAX_VALUE,
        ).length + 32
        val compactedManga = encodeNavigationStateForPersistence(
            snapshot = mangaVariantSnapshot,
            maxEncodedChars = mangaStrippedBudget,
        )
        val restoredManga = (assertNotNull(decodeNavigationStateSnapshot(compactedManga))
            .records.last().destination as Destination.ImagePreview)
        assertEquals(variants.map { it.original }, restoredManga.imageUrls)
        assertEquals(emptyList(), restoredManga.qualityVariants)
    }

    private fun assertRoundTrip(destination: Destination) {
        val snapshot = NavigationStateSnapshot(
            listOf(NavigationRecord("entry", destination)),
            MainPage.Home,
        )
        val encoded = Json.encodeToString(NavigationStateSnapshot.serializer(), snapshot)
        assertEquals(snapshot, Json.decodeFromString(NavigationStateSnapshot.serializer(), encoded))
        val saved = with(NavigationStateSnapshotSaver) {
            assertNotNull(saverScope.save(snapshot))
        }
        assertEquals(snapshot, NavigationStateSnapshotSaver.restore(saved))
    }
}
