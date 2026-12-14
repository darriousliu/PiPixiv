package com.mrl.pixiv.common.router

import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.data.search.SearchType
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.ImageUrls
import com.mrl.pixiv.common.data.MetaSinglePage
import com.mrl.pixiv.common.data.Type
import com.mrl.pixiv.common.data.User
import com.mrl.pixiv.common.repository.IllustCacheRepo
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NavigationManagerTest {
    @Test
    fun novelDeepLinkKeepsTheTopVisitForTheSameNovelId() {
        val navigation = NavigationManager(Destination.Main)
        navigation.navigateToNovelDetailScreen(42, markerPage = 3)
        val readingStack = navigation.backStack

        navigation.navigateDeepLink(Destination.NovelDetail(42, translationTargetLanguage = "zh-CN"))

        assertEquals(readingStack.dropLast(1), navigation.backStack.dropLast(1))
        assertEquals(readingStack.last().entryId, navigation.backStack.last().entryId)
        assertEquals(
            Destination.NovelDetail(42, markerPage = 3, translationTargetLanguage = "zh-CN"),
            navigation.currentDestination,
        )
        val translatedStack = navigation.backStack

        navigation.navigateDeepLink(Destination.NovelDetail(42))

        assertEquals(translatedStack, navigation.backStack)

        val otherNovel = Destination.NovelDetail(43, translationTargetLanguage = "zh-CN")
        navigation.navigateDeepLink(otherNovel)

        assertEquals(translatedStack, navigation.backStack.dropLast(1))
        assertEquals(otherNovel, navigation.currentDestination)
    }

    @Test
    fun rightPaneDrillsIntoListsAndReturnsOneVisitAtATime() {
        val navigation = NavigationManager(Destination.Main)
        navigation.navigateToFollowingScreen(1)
        val source = navigation.backStack.last()
        navigation.forEntry(source.entryId).navigateToProfileDetailScreen(2)
        val profile = navigation.backStack.last()

        navigation.forEntry(profile.entryId).navigateToUserIllustScreen(2)

        assertEquals(source.entryId, profile.ownerEntryId)
        assertEquals(source.entryId, navigation.backStack.last().ownerEntryId)
        assertEquals(Destination.UserArtwork(2), navigation.currentDestination)
        navigation.popBackStack()
        assertEquals(profile, navigation.backStack.last())
        navigation.popBackStack()
        assertEquals(source, navigation.backStack.last())
    }

    @Test
    fun selectingAgainFromTheSourceReplacesItsEntireDetailBranch() {
        val navigation = NavigationManager(Destination.Main, Destination.Following(1))
        val source = navigation.backStack.last()
        val left = navigation.forEntry(source.entryId)
        left.navigateToProfileDetailScreen(2)
        val firstProfile = navigation.backStack.last()
        navigation.forEntry(firstProfile.entryId).navigateToUserNovelsScreen(2)

        left.navigateToProfileDetailScreen(3)

        assertEquals(3, navigation.backStack.size)
        assertEquals(source, navigation.backStack[1])
        assertEquals(Destination.ProfileDetail(3), navigation.currentDestination)
        assertEquals(source.entryId, navigation.backStack.last().ownerEntryId)
        assertFalse(navigation.backStack.any { it.entryId == firstProfile.entryId })
    }

    @Test
    fun equalDestinationsStillHaveIndependentVisitIdentities() {
        val navigation = NavigationManager(Destination.Following(1))
        navigation.navigateToProfileDetailScreen(2)
        val first = navigation.backStack.last()
        navigation.forEntry(first.entryId).navigateToProfileDetailScreen(2)
        val second = navigation.backStack.last()

        assertEquals(first.destination, second.destination)
        assertNotEquals(first.entryId, second.entryId)
        assertEquals(first.ownerEntryId, second.ownerEntryId)
        navigation.popBackStack()
        assertEquals(first, navigation.backStack.last())
    }

    @Test
    fun pictureFromEitherPanePreservesTheWholePreviousContext() {
        for (openFromSource in listOf(true, false)) {
            val navigation = NavigationManager(Destination.Following(1))
            val source = navigation.backStack.last()
            navigation.navigateToProfileDetailScreen(2)
            val previousContext = navigation.backStack
            val origin = if (openFromSource) source else navigation.backStack.last()

            navigation.forEntry(origin.entryId).navigateToSinglePictureScreen(99)

            assertNull(navigation.backStack.last().ownerEntryId)
            assertEquals(previousContext, navigation.backStack.dropLast(1))
            navigation.popBackStack()
            assertEquals(previousContext, navigation.backStack)
        }
    }

    @Test
    fun reopeningTheSameCoverDoesNotOverwriteThePreviousPictureSnapshot() {
        val navigation = NavigationManager(Destination.Main)
        val sourceId = navigation.backStack.single().entryId
        val source = navigation.forEntry(sourceId)
        val cover = PictureCoverSource(PictureImageKey(sourceId, "grid:0", 99), "thumbnail")
        val work = Illust(
            id = 99,
            title = "Work",
            type = Type.Illust,
            imageUrls = ImageUrls(),
            user = User(),
            width = 1,
            height = 1,
            metaSinglePage = MetaSinglePage(),
            totalView = 0,
            totalBookmarks = 0,
            isBookmarked = false,
        )
        val feed = mutableListOf(work)
        val openedCacheKeys = mutableListOf<String>()
        try {
            source.navigateToPictureScreen(feed, 0, cover)
            val firstVisit = navigation.backStack.last()
            val first = firstVisit.destination as Destination.Picture
            openedCacheKeys += first.cacheKey
            navigation.popBackStack()

            val updatedWork = work.copy(title = "Updated work")
            feed[0] = updatedWork
            source.navigateToPictureScreen(feed, 0, cover)
            val secondVisit = navigation.backStack.last()
            val second = secondVisit.destination as Destination.Picture
            openedCacheKeys += second.cacheKey

            assertNotEquals(first.cacheKey, second.cacheKey)
            assertEquals(firstVisit.entryId, first.cacheKey)
            assertEquals(secondVisit.entryId, second.cacheKey)
            assertEquals(cover, second.cover)
            assertEquals(listOf(work), IllustCacheRepo[first.cacheKey])
            assertEquals(listOf(updatedWork), IllustCacheRepo[second.cacheKey])
        } finally {
            openedCacheKeys.forEach(IllustCacheRepo::removeList)
        }
    }

    @Test
    fun pictureOwnsItsSidePagesAndLeavesThePriorSplitBoundaryIntact() {
        val navigation = NavigationManager(Destination.Following(1))
        navigation.navigateToProfileDetailScreen(2)
        val priorSplit = navigation.backStack
        navigation.navigate(Destination.Picture(0, "pictures"))
        val picture = navigation.backStack.last()
        val pictureNavigation = navigation.forEntry(picture.entryId)

        pictureNavigation.navigateToCommentScreen(99, CommentType.ILLUST)

        assertNull(picture.ownerEntryId)
        assertEquals(picture.entryId, navigation.backStack.last().ownerEntryId)
        assertEquals(840.dp, picture.destination.paneSpec.minSourceWidth)
        assertTrue(picture.destination.paneSpec.preferredFullWidth)
        assertFalse(picture.destination.paneSpec.canShowAsDetail)
        pictureNavigation.popBackStack()
        assertEquals(priorSplit, navigation.backStack)
    }

    @Test
    fun sourceContentChangesCloseOnlyItsOwnActiveBranch() {
        val navigation = NavigationManager(Destination.Main)
        navigation.navigateToSinglePictureScreen(99)
        val picture = navigation.backStack.last()
        val pictureNavigation = navigation.forEntry(picture.entryId)
        pictureNavigation.navigateToCommentScreen(99, CommentType.ILLUST)
        navigation.navigateToProfileDetailScreen(2)

        pictureNavigation.closeCurrentDetailBranch()

        assertEquals(picture, navigation.backStack.last())
        assertEquals(2, navigation.backStack.size)
    }

    @Test
    fun closingAHiddenBranchDoesNotDeleteTheFullWidthVisitAboveIt() {
        val navigation = NavigationManager(Destination.Following(1))
        val source = navigation.backStack.last()
        navigation.navigateToProfileDetailScreen(2)
        navigation.navigateToSinglePictureScreen(99)
        val history = navigation.backStack

        navigation.closeDetailBranch(source.entryId)

        assertEquals(history, navigation.backStack)
    }

    @Test
    fun independentListsStartSourcesButRightPaneSearchKeepsTheOriginalOwner() {
        val navigation = NavigationManager(Destination.Main)
        navigation.navigateToFollowingScreen(1)
        val source = navigation.backStack.last()
        assertNull(source.ownerEntryId)
        navigation.navigateToProfileDetailScreen(2)

        navigation.navigateToSearchResultScreen("landscape")

        assertEquals(source.entryId, navigation.backStack.last().ownerEntryId)
        assertEquals(Destination.SearchResults("landscape"), navigation.currentDestination)
    }

    @Test
    fun resultsSearchFieldReturnsToSearchOrOpensPrefilledSearch() {
        val searchNavigation = NavigationManager(Destination.Main)
        searchNavigation.navigateToSearchScreen()
        val originalSearch = searchNavigation.backStack.last()
        val originalStack = searchNavigation.backStack
        searchNavigation.forEntry(originalSearch.entryId)
            .navigateToSearchResultScreen("cat", searchType = SearchType.ILLUST)
        val catResults = searchNavigation.backStack.last()

        searchNavigation.forEntry(catResults.entryId)
            .navigateToSearchFromResults("cat", SearchType.ILLUST)

        assertEquals(originalSearch.entryId, searchNavigation.backStack.last().entryId)
        assertEquals(originalStack, searchNavigation.backStack)

        val novelNavigation = NavigationManager(Destination.Main)
        novelNavigation.navigateToNovelDetailScreen(2)
        val novel = novelNavigation.backStack.last()
        novelNavigation.forEntry(novel.entryId)
            .navigateToSearchResultScreen("landscape", searchType = SearchType.NOVEL)
        val landscapeResults = novelNavigation.backStack.last()

        novelNavigation.forEntry(landscapeResults.entryId)
            .navigateToSearchFromResults("landscape", SearchType.NOVEL)

        val prefilledSearch = novelNavigation.backStack.last()
        assertEquals(Destination.Search("landscape", SearchType.NOVEL), prefilledSearch.destination)

        novelNavigation.forEntry(prefilledSearch.entryId)
            .navigateToSearchResultScreen("landscape forest", searchType = SearchType.NOVEL)
        assertEquals(
            Destination.SearchResults("landscape forest", searchType = SearchType.NOVEL),
            novelNavigation.currentDestination,
        )
        novelNavigation.popBackStack()
        assertEquals(prefilledSearch, novelNavigation.backStack.last())
        novelNavigation.popBackStack()
        assertEquals(landscapeResults, novelNavigation.backStack.last())
        novelNavigation.popBackStack()
        assertEquals(novel, novelNavigation.backStack.last())
    }

    @Test
    fun settingsOpenSidePagesButAuthenticationDoesNotBecomeASource() {
        val settings = NavigationManager(Destination.Main)
        settings.navigateToSettingScreen()
        val source = settings.backStack.last()
        settings.navigateToNetworkSettingScreen()
        assertNull(source.ownerEntryId)
        assertEquals(source.entryId, settings.backStack.last().ownerEntryId)
        settings.forEntry(settings.backStack.last().entryId).navigateToNetworkDiagnosticScreen()
        assertEquals(source.entryId, settings.backStack.last().ownerEntryId)

        val authentication = NavigationManager(Destination.LoginOption)
        authentication.navigateToNetworkSettingScreen()
        assertNull(authentication.backStack.last().ownerEntryId)
        val networkEntry = authentication.backStack.last()
        authentication.forEntry(networkEntry.entryId).navigateToNetworkDiagnosticScreen()
        assertEquals(Destination.NetworkDiagnostic, authentication.currentDestination)
        authentication.popBackStack()
        assertEquals(networkEntry, authentication.backStack.last())
    }

    @Test
    fun cancellingAddAccountRestoresTheOriginalSplitVisits() {
        val navigation = NavigationManager(Destination.Main)
        navigation.navigateToSettingScreen()
        val settings = navigation.forEntry(navigation.backStack.last().entryId)
        settings.navigateToNetworkSettingScreen()
        val original = navigation.backStack

        settings.navigateToAddAccountScreen()
        assertEquals(Destination.AddAccount, navigation.currentDestination)
        assertNull(navigation.backStack.last().ownerEntryId)
        val addAccount = navigation.forEntry(navigation.backStack.last().entryId)
        addAccount.navigate(Destination.Login("https://example.test/login", addAccount = true))

        navigation.popBackStack()
        assertEquals(Destination.AddAccount, navigation.currentDestination)
        addAccount.popBackStack()
        assertEquals(original, navigation.backStack)
    }

    @Test
    fun imagePreviewReturnsToTheSameSplitVisits() {
        val navigation = NavigationManager(Destination.Following(1))
        navigation.navigateToProfileDetailScreen(2)
        val split = navigation.backStack

        navigation.navigateToImagePreviewScreen(listOf("image"), 5)

        assertNull(navigation.backStack.last().ownerEntryId)
        assertEquals(Destination.ImagePreview(listOf("image"), 0), navigation.currentDestination)
        navigation.popBackStack()
        assertEquals(split, navigation.backStack)
    }

    @Test
    fun repeatedImagePreviewTapsFromNovelKeepOnePreviewAndReturnToTheSameVisit() {
        val navigation = NavigationManager(Destination.Main)
        navigation.navigateToNovelDetailScreen(42)
        val readingStack = navigation.backStack
        val reader = navigation.forEntry(readingStack.last().entryId)
        val imageUrls = listOf("https://i.pximg.net/image.png")

        reader.navigateToImagePreviewScreen(imageUrls, initialIndex = 0)
        reader.navigateToImagePreviewScreen(imageUrls, initialIndex = 0)

        assertEquals(readingStack.size + 1, navigation.backStack.size)
        assertEquals(Destination.ImagePreview(imageUrls, 0), navigation.currentDestination)
        val preview = navigation.forEntry(navigation.backStack.last().entryId)
        preview.popBackStack()
        preview.popBackStack()
        assertEquals(readingStack, navigation.backStack)
    }

    @Test
    fun staleEntryCallbacksCannotNavigateOrPopTheActiveContext() {
        val navigation = NavigationManager(Destination.Following(1))
        val source = navigation.backStack.last()
        navigation.navigateToProfileDetailScreen(2)
        val oldDetail = navigation.forEntry(navigation.backStack.last().entryId)
        navigation.forEntry(source.entryId).navigateToProfileDetailScreen(3)
        val history = navigation.backStack

        oldDetail.navigateToCommentScreen(1, CommentType.ILLUST)
        oldDetail.popBackStack()

        assertEquals(history, navigation.backStack)
    }

    @Test
    fun changingMainTabsClearsThePreviousContextWithoutReplacingMain() {
        val navigation = NavigationManager(Destination.Main)
        val main = navigation.backStack.single()
        navigation.navigateToFollowingScreen(1)
        navigation.navigateToProfileDetailScreen(2)
        navigation.switchMainPage(MainPage.Home)
        assertEquals(3, navigation.backStack.size)

        navigation.switchMainPage(MainPage.Ranking)

        assertEquals(listOf(main), navigation.backStack)
        assertEquals(MainPage.Ranking, navigation.currentMainPage)
    }

    @Test
    fun coldStartDoesNotInferAnOwnerAndRootBackNeverEmptiesTheStack() {
        val navigation = NavigationManager(Destination.ProfileDetail(2))
        val initial = navigation.backStack.single()
        assertNull(initial.ownerEntryId)

        navigation.popBackStack()
        navigation.forEntry(initial.entryId).popBackStack()

        assertEquals(listOf(initial), navigation.backStack)
    }

    @Test
    fun historyIsAnImmutableSnapshotAndSerializesVisitAndOwnerIdentity() {
        val navigation = NavigationManager(Destination.Main)
        val original = navigation.backStack
        navigation.navigateToProfileDetailScreen(2)
        navigation.navigateToUserIllustScreen(2)
        val serializer = ListSerializer(NavigationRecord.serializer())
        val encoded = Json.encodeToString(serializer, navigation.backStack)

        assertEquals(1, original.size)
        assertEquals(navigation.backStack, Json.decodeFromString(serializer, encoded))
        assertTrue(
            navigation.backStack.drop(1).all { it.ownerEntryId == original.single().entryId })
    }

    @Test
    fun blockManagementReturnsThroughSettingsToProfile() {
        val navigation = NavigationManager(Destination.Main)
        navigation.switchMainPage(MainPage.Profile)
        navigation.navigateToSettingScreen()
        navigation.navigateToBlockSettings()

        assertEquals(
            listOf(Destination.Main, Destination.Setting, Destination.BlockSettings),
            navigation.backStack.map { it.destination },
        )
        val index = navigation.backStack.last()
        val blockSettings = navigation.forEntry(index.entryId)
        blockSettings.navigateToBlockComments()
        val comments = navigation.backStack.last()
        assertEquals(Destination.BlockComments, comments.destination)
        assertEquals(index.entryId, comments.ownerEntryId)

        navigation.forEntry(comments.entryId).navigateToProfileDetailScreen(42)
        assertEquals(index.entryId, navigation.backStack.last().ownerEntryId)
        navigation.popBackStack()
        assertEquals(comments, navigation.backStack.last())

        blockSettings.navigateToCloudMute()
        val cloudMute = navigation.backStack.last()
        assertEquals(Destination.CloudMute, cloudMute.destination)
        assertEquals(index.entryId, cloudMute.ownerEntryId)
        assertFalse(navigation.backStack.contains(comments))

        navigation.forEntry(cloudMute.entryId).popBackStack()
        assertEquals(index, navigation.backStack.last())
        blockSettings.popBackStack()
        assertEquals(Destination.Setting, navigation.currentDestination)
        navigation.popBackStack()
        assertEquals(MainPage.Profile, navigation.currentMainPage)
    }

    @Test
    fun novelDetailAlwaysOpensFullWidthAndDoesNotHostSidePages() {
        for (openFromSource in listOf(true, false)) {
            val navigation = NavigationManager(Destination.Following(1))
            val source = navigation.backStack.last()
            navigation.navigateToProfileDetailScreen(2)
            val previousContext = navigation.backStack
            val origin = if (openFromSource) source else navigation.backStack.last()

            navigation.forEntry(origin.entryId).navigateToNovelDetailScreen(10, markerPage = 3)
            val novel = navigation.backStack.last()

            assertNull(novel.ownerEntryId)
            assertFalse(novel.destination.paneSpec.canShowAsDetail)
            assertFalse(novel.destination.paneSpec.canHostDetail)
            assertTrue(novel.destination.paneSpec.preferredFullWidth)
            assertEquals(previousContext, navigation.backStack.dropLast(1))

            val novelNavigation = navigation.forEntry(novel.entryId)
            novelNavigation.navigateToCommentScreen(10, CommentType.NOVEL)
            assertNull(navigation.backStack.last().ownerEntryId)
            navigation.popBackStack()
            assertEquals(novel, navigation.backStack.last())

            navigation.popBackStack()
            assertEquals(previousContext, navigation.backStack)
        }
    }

    @Test
    fun explicitlyOpeningAFullWidthVisitPreservesThePreviousRightPane() {
        val navigation = NavigationManager(Destination.Following(1))
        val source = navigation.backStack.last()
        navigation.navigateToProfileDetailScreen(2)
        val split = navigation.backStack
        assertEquals(source.entryId, split.last().ownerEntryId)

        navigation.forEntry(split.last().entryId).openInMainPane()

        assertNull(navigation.backStack.last().ownerEntryId)
        assertEquals(split.last().destination, navigation.currentDestination)
        assertNotEquals(split.last().entryId, navigation.backStack.last().entryId)
        navigation.popBackStack()
        assertEquals(split, navigation.backStack)
    }

    @Test
    fun restoringAStateSnapshotKeepsVisitsOwnersAndMainPage() {
        val navigation = NavigationManager(Destination.Main)
        navigation.switchMainPage(MainPage.Latest)
        navigation.navigateToFollowingScreen(1)
        navigation.navigateToProfileDetailScreen(2)
        val snapshot = navigation.saveState()
        val encoded = Json.encodeToString(NavigationStateSnapshot.serializer(), snapshot)
        val restored = NavigationManager()

        restored.restoreState(Json.decodeFromString(NavigationStateSnapshot.serializer(), encoded))

        assertEquals(navigation.backStack, restored.backStack)
        assertEquals(MainPage.Latest, restored.currentMainPage)
        restored.forEntry(restored.backStack.last().entryId).navigateToUserIllustScreen(2)
        assertEquals(snapshot.records.last().ownerEntryId, restored.backStack.last().ownerEntryId)
    }

    @Test
    fun invalidRestorationCannotPairAcrossAFullWidthBoundaryOrOverwriteCurrentState() {
        val navigation = NavigationManager(Destination.Main)
        val initial = navigation.saveState()
        val invalid = NavigationStateSnapshot(
            records = listOf(
                NavigationRecord("list", Destination.Following(1)),
                NavigationRecord("picture", Destination.PictureDeeplink(99)),
                NavigationRecord("comment", Destination.Comment(99, CommentType.ILLUST), "list"),
            ),
            currentMainPage = MainPage.Profile,
        )

        assertFailsWith<IllegalArgumentException> { navigation.restoreState(invalid) }

        assertEquals(initial, navigation.saveState())
    }

    @Test
    fun emptyRestorationCannotRemoveTheRootEntry() {
        val navigation = NavigationManager(Destination.Main)
        val initial = navigation.saveState()

        assertFailsWith<IllegalArgumentException> {
            navigation.restoreState(NavigationStateSnapshot(emptyList(), MainPage.Profile))
        }

        assertEquals(initial, navigation.saveState())
        assertEquals(Destination.Main, navigation.currentDestination)
    }
}
