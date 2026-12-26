package com.mrl.pixiv.navigation

import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.dokar.sonner.LocalToastContentColor
import com.dokar.sonner.Toast
import com.dokar.sonner.Toaster
import com.dokar.sonner.ToasterState
import com.dokar.sonner.rememberToasterState
import com.mrl.pixiv.MainScreen
import com.mrl.pixiv.artwork.ArtworkScreen
import com.mrl.pixiv.collection.CollectionScreen
import com.mrl.pixiv.collection.tags.BookmarkedTagsScreen
import com.mrl.pixiv.comment.BlockCommentsScreen
import com.mrl.pixiv.comment.CommentScreen
import com.mrl.pixiv.common.analytics.logScreenView
import com.mrl.pixiv.common.analytics.recordCrashScreen
import com.mrl.pixiv.common.animation.DefaultFloatAnimationSpec
import com.mrl.pixiv.common.compose.LocalSharedTransitionScope
import com.mrl.pixiv.common.compose.LocalToaster
import com.mrl.pixiv.common.compose.adaptive.AdaptivePanelHost
import com.mrl.pixiv.common.compose.layout.PaneInputScope
import com.mrl.pixiv.common.compose.layout.PaneInputState
import com.mrl.pixiv.common.compose.listener.EscBackHandler
import com.mrl.pixiv.common.repository.IllustCacheRepo
import com.mrl.pixiv.common.repository.recovery.DataRecoveryRepository
import com.mrl.pixiv.common.repository.SettingRepository.collectAsStateWithLifecycle
import com.mrl.pixiv.common.repository.requireUserPreferenceFlow
import com.mrl.pixiv.common.router.CommentType
import com.mrl.pixiv.common.router.Destination
import com.mrl.pixiv.common.router.LocalNavigationManager
import com.mrl.pixiv.common.router.MainPage
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.NavigationRecord
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.router.rememberNavigationState
import com.mrl.pixiv.common.toast.ToastMessage
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.ToastUtil
import com.mrl.pixiv.community.CommunityUsersScreen
import com.mrl.pixiv.community.NotificationScreen
import com.mrl.pixiv.follow.FollowingScreen
import com.mrl.pixiv.history.HistoryScreen
import com.mrl.pixiv.image.preview.ImagePreviewScreen
import com.mrl.pixiv.login.LoginOptionScreen
import com.mrl.pixiv.login.LoginScreen
import com.mrl.pixiv.login.oauth.OAuthLoginScreen
import com.mrl.pixiv.login.oauth.WebCookieLoginScreen
import com.mrl.pixiv.manga.MangaSeriesScreen
import com.mrl.pixiv.manga.MangaWatchlistScreen
import com.mrl.pixiv.manga.UserMangaSeriesScreen
import com.mrl.pixiv.novel.NovelScreen
import com.mrl.pixiv.novel.readlater.NovelReadLaterScreen
import com.mrl.pixiv.novel.series.NovelSeriesScreen
import com.mrl.pixiv.picture.HorizontalSwipePictureScreen
import com.mrl.pixiv.picture.PictureDeeplinkScreen
import com.mrl.pixiv.profile.detail.ProfileDetailScreen
import com.mrl.pixiv.profile.marker.NovelMarkersScreen
import com.mrl.pixiv.profile.reading.ReadingScreen
import com.mrl.pixiv.profile.statistics.StatisticsScreen
import com.mrl.pixiv.report.ReportScreen
import com.mrl.pixiv.search.SearchScreen
import com.mrl.pixiv.search.result.SearchResultsScreen
import com.mrl.pixiv.setting.BrowsingSettingScreen
import com.mrl.pixiv.setting.FileNameFormatScreen
import com.mrl.pixiv.setting.HistorySettingScreen
import com.mrl.pixiv.setting.PrivacySettingScreen
import com.mrl.pixiv.setting.SearchSettingScreen
import com.mrl.pixiv.setting.SettingScreen
import com.mrl.pixiv.setting.about.AboutScreen
import com.mrl.pixiv.setting.account.AccountManagementScreen
import com.mrl.pixiv.setting.ai.AiTranslationDataScreen
import com.mrl.pixiv.setting.ai.AiTranslationSettingScreen
import com.mrl.pixiv.setting.novel.NovelReaderSettingScreen
import com.mrl.pixiv.setting.appdata.AppDataScreen
import com.mrl.pixiv.setting.appearance.AppearanceSettingScreen
import com.mrl.pixiv.setting.applog.AppLogScreen
import com.mrl.pixiv.setting.block.BlockIllustScreen
import com.mrl.pixiv.setting.block.BlockNovelScreen
import com.mrl.pixiv.setting.block.BlockSettingsScreen
import com.mrl.pixiv.setting.block.BlockTagScreen
import com.mrl.pixiv.setting.block.BlockUserScreen
import com.mrl.pixiv.setting.block.CloudMuteScreen
import com.mrl.pixiv.setting.download.DownloadScreen
import com.mrl.pixiv.setting.gallery.ComponentGalleryScreen
import com.mrl.pixiv.setting.network.NetworkDiagnosticScreen
import com.mrl.pixiv.setting.network.NetworkSettingScreen
import com.mrl.pixiv.setting.recovery.DataRecoveryScreen
import com.mrl.pixiv.splash.StartupMigration
import com.mrl.pixiv.strings.data_recovery_view
import com.mrl.pixiv.strings.recovery_pending_notice
import kotlinx.collections.immutable.toImmutableList
import kotlinx.serialization.InternalSerializationApi
import kotlinx.serialization.serializer
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf

@Composable
fun Navigation3MainGraph(
    startDestination: Destination,
    modifier: Modifier = Modifier,
    navigationManager: NavigationManager = koinInject { parametersOf(arrayOf(startDestination)) }
) {
    val toastState = rememberToasterState()
    val recovery: DataRecoveryRepository = koinInject()

    rememberNavigationState(navigationManager)
    val topRecord = navigationManager.backStack.last()
    val recoverySnackbar = rememberHomeRecoveryNotice(
        visible = topRecord.destination == Destination.Main &&
            navigationManager.currentMainPage == MainPage.Home,
        recovery = recovery,
        onView = { navigationManager.navigate(Destination.DataRecovery()) },
    )
    val recoverySnackbarState = rememberUpdatedState(recoverySnackbar)

    // 记忆化全量路由注册表，避免每次推入或返回重组时重新构建全部路由闭包并破坏 NavEntry 装饰缓存。
    val destinationEntryProvider = remember(navigationManager, recoverySnackbarState) {
        buildDestinationEntryProvider(navigationManager, recoverySnackbarState)
    }
    val saveableStateHolder = rememberBoundedSaveableStateHolder(
        activeKeysProvider = { navigationManager.backStack.map(NavigationRecord::entryId) },
    )
    val saveableDecorator = rememberSaveableStateHolderNavEntryDecorator<NavigationRecord>(
        saveableStateHolder = saveableStateHolder,
    )
    val viewModelDecorator = rememberViewModelStoreNavEntryDecorator<NavigationRecord>()
    val pictureCacheDecorator = rememberPictureCacheDecorator(navigationManager)
    val entryDecorators = remember(saveableDecorator, viewModelDecorator, pictureCacheDecorator) {
        listOf(saveableDecorator, viewModelDecorator, pictureCacheDecorator)
    }
    val recordEntryProvider = remember(navigationManager, destinationEntryProvider) {
        { record: NavigationRecord, inputState: PaneInputState ->
            val destinationEntry = destinationEntryProvider(record.destination)
            NavEntry(
                key = record,
                contentKey = record.entryId,
                metadata = destinationEntry.metadata + navigationRecordMetadata(record),
            ) {
                val scopedNavigation = remember(navigationManager, record.entryId) {
                    navigationManager.forEntry(record.entryId)
                }
                CompositionLocalProvider(LocalNavigationManager provides scopedNavigation) {
                    PaneInputScope(record.entryId, inputState) {
                        destinationEntry.Content()
                    }
                }
            }
        }
    }

    HandleDeeplink(navigationManager)
    LogScreen(navigationManager)
    EscBackHandler()
    CompositionLocalProvider(
        LocalToaster provides toastState,
    ) {
        Box(modifier = modifier.fillMaxSize()) {
            SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
                CompositionLocalProvider(
                    LocalSharedTransitionScope provides this,
                ) {
                    // 导航栏属于主页面，其余页面铺满窗口；这里只提供各页面共用的背景底色。
                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        contentColor = MaterialTheme.colorScheme.onBackground,
                    ) {
                        AdaptivePanelHost(
                            backStack = navigationManager.backStack,
                            onBack = navigationManager::popBackStack,
                            sharedTransitionScope = this@SharedTransitionLayout,
                            entryMetadataOf = NavigationRecord::toAdaptiveEntryMetadata,
                            modifier = Modifier.fillMaxSize(),
                            entryDecorators = entryDecorators,
                            entryProvider = recordEntryProvider,
                        )
                    }
                }
            }
            PlatformToastHost(
                toastState = toastState,
                modifier = Modifier.align(Alignment.TopCenter),
            )
            SessionExpiredPrompt(navigationManager)
        }
    }
}

private fun buildDestinationEntryProvider(
    navigationManager: NavigationManager,
    recoverySnackbarState: State<SnackbarHostState?>,
): (Destination) -> NavEntry<Destination> = entryProvider {
    entry<Destination.LoginOption> {
        LoginOptionScreen()
    }
    entry<Destination.AddAccount> {
        LoginOptionScreen(addAccount = true)
    }
    // 登录页
    entry<Destination.Login> {
        LoginScreen(startUrl = it.startUrl, addAccount = it.addAccount)
    }
    // OAuth Token 登录页
    entry<Destination.OAuthLogin> {
        OAuthLoginScreen()
    }
    entry<Destination.WebCookieLogin> {
        WebCookieLoginScreen()
    }
    entry<Destination.Main> {
        val migration: StartupMigration = koinInject()
        if (navigationManager.currentDestination == Destination.Main) {
            LaunchedEffect(migration) { migration.onHomeEntered() }
        }
        MainScreen(homeSnackbarHost = {
            val snackbar = recoverySnackbarState.value
            if (snackbar != null) SnackbarHost(snackbar)
        })
    }

    // 用户详情页
    entry<Destination.ProfileDetail> {
        ProfileDetailScreen(
            uid = it.userId
        )
    }

    // 作品详情页（深度链接）
    entry<Destination.PictureDeeplink>(
        metadata = NavDisplay.transitionSpec {
            scaleIn(initialScale = 0.9f) + fadeIn() togetherWith
                scaleOut(targetScale = 1.1f) + fadeOut()
        } + NavDisplay.predictivePopTransitionSpec {
            scaleIn(initialScale = 1.1f) + fadeIn() togetherWith
                scaleOut(targetScale = 0.9f) + fadeOut()
        },
    ) {
        PictureDeeplinkScreen(
            illustId = it.illustId,
        )
    }

    entry<Destination.ImagePreview>(
        metadata = NavDisplay.transitionSpec {
            fadeIn(DefaultFloatAnimationSpec) togetherWith
                fadeOut(DefaultFloatAnimationSpec)
        } + NavDisplay.predictivePopTransitionSpec {
            fadeIn(DefaultFloatAnimationSpec) togetherWith
                fadeOut(DefaultFloatAnimationSpec)
        },
    ) {
        val entryNavigation = currentNavigationManager()
        val browsingSettings by requireUserPreferenceFlow.collectAsStateWithLifecycle { browsingSettings }
        ImagePreviewScreen(
            imageUrls = it.imageUrls,
            initialIndex = it.initialIndex,
            onBack = entryNavigation::popBackStack,
            sharedImage = it.sharedImage,
            previewContext = it.context,
            onOpenAiSettings = { entryNavigation.navigate(Destination.AiTranslationSetting) },
            browsingSettings = browsingSettings,
            qualityVariants = it.qualityVariants,
            initialPlaceholderUrl = it.initialPlaceholderUrl,
        )
    }

    // 搜索页
    entry<Destination.Search> {
        SearchScreen(initialQuery = it.initialQuery, searchType = it.searchType)
    }

    // 搜索结果页
    entry<Destination.SearchResults> {
        SearchResultsScreen(
            searchWords = it.searchWords,
            searchType = it.searchType,
            isIdSearch = it.isIdSearch,
        )
    }

    // 设置与二级设置页
    entry<Destination.Setting> {
        SettingScreen()
    }
    entry<Destination.AccountManagement> {
        AccountManagementScreen()
    }
    entry<Destination.NetworkSetting> {
        NetworkSettingScreen()
    }
    entry<Destination.NetworkDiagnostic> {
        NetworkDiagnosticScreen()
    }
    entry<Destination.AppearanceSetting> {
        AppearanceSettingScreen()
    }
    entry<Destination.BrowsingSetting> {
        BrowsingSettingScreen()
    }
    entry<Destination.SearchSetting> {
        SearchSettingScreen()
    }
    entry<Destination.HistorySetting> {
        HistorySettingScreen()
    }
    entry<Destination.PrivacySetting> {
        PrivacySettingScreen()
    }
    entry<Destination.FileNameFormat> {
        FileNameFormatScreen()
    }
    entry<Destination.AiTranslationSetting> {
        AiTranslationSettingScreen()
    }
    entry<Destination.AiTranslationData> {
        AiTranslationDataScreen()
    }
    entry<Destination.NovelReaderSetting> {
        NovelReaderSettingScreen()
    }

    // 浏览记录与个人收藏
    entry<Destination.History> {
        HistoryScreen()
    }
    entry<Destination.Statistics> {
        StatisticsScreen()
    }
    entry<Destination.Reading> {
        ReadingScreen()
    }
    entry<Destination.NovelReadLater> {
        NovelReadLaterScreen()
    }
    entry<Destination.Collection> {
        CollectionScreen(uid = it.userId, isNovel = it.isNovel)
    }
    entry<Destination.BookmarkedTags> {
        BookmarkedTagsScreen()
    }
    entry<Destination.NovelMarkers> {
        NovelMarkersScreen()
    }
    entry<Destination.Following> {
        FollowingScreen(uid = it.userId)
    }

    // 横向滑动作品详情页
    entry<Destination.Picture>(
        metadata = NavDisplay.transitionSpec {
            scaleIn(
                DefaultFloatAnimationSpec,
                initialScale = 0.9f
            ) + fadeIn(
                DefaultFloatAnimationSpec
            ) togetherWith scaleOut(
                DefaultFloatAnimationSpec,
                targetScale = 1.1f
            ) + fadeOut(DefaultFloatAnimationSpec)
        } + NavDisplay.predictivePopTransitionSpec {
            scaleIn(
                DefaultFloatAnimationSpec,
                initialScale = 1.1f
            ) + fadeIn(
                DefaultFloatAnimationSpec
            ) togetherWith scaleOut(
                DefaultFloatAnimationSpec,
                0.9f
            ) + fadeOut(DefaultFloatAnimationSpec)
        }
    ) {
        val illusts = remember(it.cacheKey) { IllustCacheRepo[it.cacheKey].toImmutableList() }
        HorizontalSwipePictureScreen(
            illusts = illusts,
            index = it.index,
            cover = it.cover,
        )
    }

    entry<Destination.UserArtwork> {
        ArtworkScreen(
            userId = it.userId,
            initialType = it.initialType,
        )
    }
    entry<Destination.UserNovels> {
        ArtworkScreen(
            userId = it.userId,
            initialNovel = true,
        )
    }
    entry<Destination.BlockSettings> {
        BlockSettingsScreen()
    }
    entry<Destination.BlockIllust> {
        BlockIllustScreen()
    }
    entry<Destination.BlockNovel> {
        BlockNovelScreen()
    }
    entry<Destination.BlockUser> {
        BlockUserScreen()
    }
    entry<Destination.BlockTag> {
        BlockTagScreen()
    }
    entry<Destination.BlockComments> {
        BlockCommentsScreen()
    }
    entry<Destination.AppData> {
        AppDataScreen()
    }
    entry<Destination.DataRecovery> { destination ->
        DataRecoveryScreen(
            afterLogin = destination.afterLogin,
            onBack = currentNavigationManager()::popBackStack,
        )
    }
    entry<Destination.Download> {
        DownloadScreen()
    }
    entry<Destination.About> {
        AboutScreen()
    }
    entry<Destination.AppLog> {
        AppLogScreen()
    }
    entry<Destination.ComponentGallery> {
        ComponentGalleryScreen()
    }
    entry<Destination.Comment> {
        CommentScreen(
            id = it.id,
            type = it.type,
        )
    }
    entry<Destination.Report> {
        ReportScreen(
            id = it.id,
            type = it.type,
        )
    }
    entry<Destination.NovelDetail> {
        NovelScreen(
            novelId = it.novelId,
            markerPage = it.markerPage,
            translationTargetLanguage = it.translationTargetLanguage,
            commentPanel = { activeNovelId, topBarInsets, onClose ->
                key(activeNovelId) {
                    CommentScreen(
                        id = activeNovelId,
                        type = CommentType.NOVEL,
                        onBack = onClose,
                        topBarWindowInsets = topBarInsets,
                    )
                }
            },
        )
    }
    entry<Destination.NovelSeries> {
        NovelSeriesScreen(
            seriesId = it.seriesId,
        )
    }
    entry<Destination.MangaSeries> {
        MangaSeriesScreen(seriesId = it.seriesId)
    }
    entry<Destination.MangaWatchlist> {
        MangaWatchlistScreen()
    }
    entry<Destination.UserMangaSeries> {
        UserMangaSeriesScreen(userId = it.userId)
    }
    entry<Destination.Notifications> { destination ->
        val entryNavigation = currentNavigationManager()
        NotificationScreen(
            notificationId = destination.notificationId,
            title = destination.title,
            onViewMore = { id, title -> entryNavigation.navigateToNotifications(id, title) },
        )
    }
    entry<Destination.CommunityUsers> {
        CommunityUsersScreen(kind = it.kind, seedUserId = it.seedUserId)
    }
    entry<Destination.CloudMute> {
        CloudMuteScreen()
    }
}

@Composable
private fun rememberHomeRecoveryNotice(
    visible: Boolean,
    recovery: DataRecoveryRepository,
    onView: () -> Unit,
): SnackbarHostState? {
    val hasPending by recovery.hasPending.collectAsStateWithLifecycle()
    if (!visible && !hasPending) return null
    val snackbar = remember { SnackbarHostState() }
    var shown by rememberSaveable { mutableStateOf(false) }
    val message = stringResource(RStrings.recovery_pending_notice)
    val viewLabel = stringResource(RStrings.data_recovery_view)
    LaunchedEffect(visible, hasPending) {
        if (!visible || !hasPending || shown) return@LaunchedEffect
        shown = true
        if (snackbar.showSnackbar(message, viewLabel, withDismissAction = true) ==
            SnackbarResult.ActionPerformed
        ) {
            onView()
        }
    }
    return snackbar.takeIf { visible && hasPending }
}

@Composable
internal expect fun PlatformToastHost(
    toastState: ToasterState,
    modifier: Modifier = Modifier,
)

@Composable
internal fun SonnerToastMessage(toastState: ToasterState) {
    LaunchedEffect(toastState) {
        ToastUtil.toastFlow.collect {
            toastState.show(it)
        }
    }
    Toaster(
        state = toastState,
        darkTheme = isSystemInDarkTheme(),
        richColors = true,
        alignment = Alignment.TopCenter,
        showCloseButton = true,
        messageSlot = { ToastMessageContent(it) },
    )
}

@Composable
internal fun ToastMessageContent(toast: Toast) {
    val contentColor = LocalToastContentColor.current
    when (val message = toast.message) {
        is String -> BasicText(text = message, color = { contentColor })
        is StringResource -> BasicText(
            text = stringResource(message),
            color = { contentColor }
        )

        is ToastMessage.Compose -> message.content()
        else -> BasicText(text = toast.message.toString(), color = { contentColor })
    }
}

@Composable
internal expect fun HandleDeeplink(
    navigationManager: NavigationManager,
)

private class ScreenLogTracker {
    var lastTopEntryId: String? = null
    var lastMainPage: MainPage? = null
    var initialized: Boolean = false
}

@Composable
private fun LogScreen(
    navigationManager: NavigationManager,
) {
    val topEntryId = navigationManager.topEntryId
    val destination = navigationManager.currentDestination
    val mainPage = if (destination == Destination.Main) navigationManager.currentMainPage else null
    val tracker = remember { ScreenLogTracker() }
    SideEffect {
        if (!tracker.initialized || tracker.lastTopEntryId != topEntryId || tracker.lastMainPage != mainPage) {
            tracker.initialized = true
            tracker.lastTopEntryId = topEntryId
            tracker.lastMainPage = mainPage
            val screen = mainPage ?: destination
            val name = screenName(screen)
            recordCrashScreen(name)
            when (screen) {
                is MainPage.Home,
                is MainPage.Ranking,
                is MainPage.Latest,
                is Destination.Following,
                is Destination.SearchResults -> Unit

                else -> logScreenView(name)
            }
        }
    }
}

@OptIn(InternalSerializationApi::class)
private fun screenName(screen: Any): String =
    screen::class.serializer().descriptor.serialName.substringAfterLast('.')
