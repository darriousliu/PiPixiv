package com.mrl.pixiv.latest

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.paging.compose.collectAsLazyPagingItems
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastMedium
import com.mrl.pixiv.common.compose.listener.KeyEventListener
import com.mrl.pixiv.common.compose.listener.keyboardScrollerController
import com.mrl.pixiv.common.data.AppViewMode
import com.mrl.pixiv.common.data.Restrict
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.SettingRepository.collectAsStateWithLifecycle
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.follow.FollowingScreenBody
import com.mrl.pixiv.follow.FollowingViewModel
import kotlinx.coroutines.flow.SharedFlow
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import com.mrl.pixiv.follow.FollowingPage as FollowingTab

@Composable
fun FollowingPage(
    uid: Long,
    refreshFlow: SharedFlow<LatestPage>,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
    viewModel: FollowingViewModel = koinViewModel { parametersOf(uid) },
) {
    val navigationManager = currentNavigationManager()
    val paneSizeClass = currentPaneLayoutInfo().sizeClass
    val isWidthAtLeastMedium = paneSizeClass.isWidthAtLeastMedium
    val appViewMode by SettingRepository.userPreferenceFlow.collectAsStateWithLifecycle { appViewMode }
    var selectedPage by rememberSaveable(uid) { mutableIntStateOf(0) }
    val pageIndex = selectedPage.coerceIn(viewModel.pages.indices)
    val followingUsersByPage = viewModel.pages.map { page ->
        key(page) {
            val source = when (page) {
                FollowingTab.Public -> viewModel.publicFollowingPageSource
                FollowingTab.Private -> viewModel.privateFollowingPageSource
            }
            source.collectAsLazyPagingItems()
        }
    }
    val followingUsers = followingUsersByPage[pageIndex]
    val listState = viewModel.lazyListState[pageIndex]
    val gridState = viewModel.lazyGridState[pageIndex]
    val controller = remember(isWidthAtLeastMedium, pageIndex) {
        if (isWidthAtLeastMedium) {
            keyboardScrollerController(gridState) {
                gridState.layoutInfo.viewportSize.height.toFloat()
            }
        } else {
            keyboardScrollerController(listState) {
                listState.layoutInfo.viewportSize.height.toFloat()
            }
        }
    }

    KeyEventListener(controller)
    LaunchedEffect(refreshFlow, followingUsers) {
        refreshFlow.collect {
            followingUsers.refresh()
        }
    }
    Column(modifier = modifier.fillMaxSize()) {
        if (viewModel.pages.size > 1) {
            LatestFilterRow(
                selected = if (viewModel.pages[pageIndex] == FollowingTab.Public) Restrict.PUBLIC else Restrict.PRIVATE,
                onSelect = { restrict ->
                    val page = if (restrict == Restrict.PUBLIC) FollowingTab.Public else FollowingTab.Private
                    selectedPage = viewModel.pages.indexOf(page)
                },
            )
        }
        FollowingScreenBody(
            followingUsers = followingUsers,
            bottomContentPadding = bottomContentPadding,
            navToPictureScreen = navigationManager::navigateToPictureScreen,
            navToUserProfile = navigationManager::navigateToProfileDetailScreen,
            sharedElementGroup = "latest-following:${viewModel.pages[pageIndex].name}",
            modifier = Modifier.weight(1f),
            lazyListState = listState,
            lazyGridState = gridState,
            showIllusts = appViewMode == AppViewMode.ILLUST,
        )
    }
}
