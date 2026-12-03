package com.mrl.pixiv

import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.SettingRepository.collectAsStateWithLifecycle
import com.mrl.pixiv.common.repository.VersionManager
import com.mrl.pixiv.common.router.MainPage
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.home.HomeScreen
import com.mrl.pixiv.latest.LatestScreen
import com.mrl.pixiv.profile.ProfileScreen
import com.mrl.pixiv.ranking.RankingScreen
import com.mrl.pixiv.search.preview.SearchPreviewScreen

/**
 * 主页面自带底栏与侧栏，随主页面一同过渡；其他页面铺满窗口，
 * 进出主页面时不需要显示或隐藏导航，也就不会改变正在过渡的页面尺寸。
 */
@Composable
fun MainScreen(
    modifier: Modifier = Modifier,
    homeSnackbarHost: @Composable () -> Unit = {},
) {
    val navigationManager = currentNavigationManager()
    val page = navigationManager.currentMainPage
    val hasNewVersion by VersionManager.hasNewVersion.collectAsStateWithLifecycle()
    val useLiquidGlassNavigation by SettingRepository.userPreferenceFlow.collectAsStateWithLifecycle {
        useLiquidGlassNavigation
    }
    val layoutType = NavigationSuiteScaffoldDefaults.navigationSuiteType(currentWindowAdaptiveInfoV2())
    MainNavigationLayout(
        selectedPage = page,
        hasNewVersion = hasNewVersion,
        layoutType = layoutType,
        useLiquidGlassNavigation = useLiquidGlassNavigation,
        onSelectPage = { screen ->
            if (page != screen) navigationManager.switchMainPage(screen)
        },
        modifier = modifier,
    ) {
        MainPageContent(
            selectedPage = page,
            usePager = layoutType.isBottomNavigation,
        ) {
            when (it) {
                MainPage.Home -> HomeScreen(snackbarHost = homeSnackbarHost)
                MainPage.Ranking -> RankingScreen()
                MainPage.Latest -> LatestScreen()
                MainPage.Search -> SearchPreviewScreen()
                MainPage.Profile -> ProfileScreen()
            }
        }
    }
}
