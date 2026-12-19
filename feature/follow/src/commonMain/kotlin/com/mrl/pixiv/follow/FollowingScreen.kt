package com.mrl.pixiv.follow

//import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.mrl.pixiv.common.analytics.trackTab
import com.mrl.pixiv.common.compose.CardListSpacing
import com.mrl.pixiv.common.compose.IllustGridDefaults
import com.mrl.pixiv.common.compose.IllustGridSpacing
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.effectiveBottomBaseline
import com.mrl.pixiv.common.compose.layout.fabContentBottomPadding
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastMedium
import com.mrl.pixiv.common.compose.layout.pageContentWindowInsets
import com.mrl.pixiv.common.compose.listener.KeyEventListener
import com.mrl.pixiv.common.compose.listener.keyboardScrollerController
import com.mrl.pixiv.common.compose.rememberThrottleClick
import com.mrl.pixiv.common.compose.ui.BackToTopButton
import com.mrl.pixiv.common.compose.ui.ContentPullToRefreshBox
import com.mrl.pixiv.common.compose.ui.PagingAppendState
import com.mrl.pixiv.common.compose.ui.PagingContentState
import com.mrl.pixiv.common.compose.ui.PillFilterChip
import com.mrl.pixiv.common.compose.ui.UserPreviewCard
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.compose.ui.illust.SquareIllustItem
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.user.UserPreview
import com.mrl.pixiv.common.kts.itemIndexKey
import com.mrl.pixiv.common.repository.viewmodel.bookmark.BookmarkState
import com.mrl.pixiv.common.repository.viewmodel.bookmark.isBookmark
import com.mrl.pixiv.common.repository.viewmodel.follow.FollowState
import com.mrl.pixiv.common.repository.viewmodel.follow.isFollowing
import com.mrl.pixiv.common.router.Destination
import com.mrl.pixiv.common.router.NavigateToHorizontalPictureScreen
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.community_empty_users
import com.mrl.pixiv.strings.followed
import com.mrl.pixiv.strings.word_private
import com.mrl.pixiv.strings.word_public
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

enum class FollowingPage {
    Public,
    Private,
}

@Composable
fun FollowingScreen(
    uid: Long,
    modifier: Modifier = Modifier,
    viewModel: FollowingViewModel = koinViewModel { parametersOf(uid) },
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val pages = viewModel.pages
    val pagerState = viewModel.pagerState
    // Collect each available page at a stable call site, independent of the selected tab.
    val followingUsers = pages.map { page ->
        key(page) {
            val source = when (page) {
                FollowingPage.Public -> viewModel.publicFollowingPageSource
                FollowingPage.Private -> viewModel.privateFollowingPageSource
            }
            source.collectAsLazyPagingItems()
        }
    }

    val currentPage = pages.getOrNull(pagerState.currentPage)
    LaunchedEffect(currentPage) {
        if (currentPage != null) {
            trackTab("Following", currentPage)
        }
    }

    FollowingScreenContent(
        pages = pages,
        followingUsers = followingUsers,
        pagerState = pagerState,
        lazyListStates = viewModel.lazyListState,
        lazyGridStates = viewModel.lazyGridState,
        onBack = { navigationManager.popBackStack() },
        navToPictureScreen = navigationManager::navigateToPictureScreen,
        navToUserProfile = navigationManager::navigateToProfileDetailScreen,
        modifier = modifier,
    )
}

@Composable
internal fun FollowingScreenContent(
    pages: List<FollowingPage>,
    followingUsers: List<LazyPagingItems<UserPreview>>,
    pagerState: PagerState,
    lazyListStates: List<LazyListState>,
    lazyGridStates: List<LazyGridState>,
    onBack: () -> Unit,
    navToPictureScreen: NavigateToHorizontalPictureScreen,
    navToUserProfile: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val bottomBaseline = effectiveBottomBaseline()
    val paneSizeClass = currentPaneLayoutInfo().sizeClass
    val isWidthAtLeastMedium = paneSizeClass.isWidthAtLeastMedium
    val controller = remember(isWidthAtLeastMedium, pagerState.currentPage) {
        if (isWidthAtLeastMedium) {
            val lazyGridState = lazyGridStates[pagerState.currentPage]
            keyboardScrollerController(lazyGridState) {
                lazyGridState.layoutInfo.viewportSize.height.toFloat()
            }
        } else {
            val lazyListState = lazyListStates[pagerState.currentPage]
            keyboardScrollerController(lazyListState) {
                lazyListState.layoutInfo.viewportSize.height.toFloat()
            }
        }
    }

    KeyEventListener(controller)

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(text = stringResource(RStrings.followed))
                },
                navigationIcon = {
                    IconButton(
                        onClick = rememberThrottleClick(onClick = onBack),
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(RStrings.back)
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            val scrollState = if (isWidthAtLeastMedium) {
                lazyGridStates[pagerState.currentPage]
            } else {
                lazyListStates[pagerState.currentPage]
            }
            BackToTopButton(
                visibility = scrollState.canScrollBackward,
                modifier = Modifier.padding(bottom = bottomBaseline),
                onBackToTop = {
                    when (scrollState) {
                        is LazyListState -> scope.launch { scrollState.scrollToItem(0) }
                        is LazyGridState -> scope.launch { scrollState.scrollToItem(0) }
                    }
                },
                onRefresh = {
                    followingUsers[pagerState.currentPage].refresh()
                }
            )
        },
        contentWindowInsets = pageContentWindowInsets(),
    ) {
        Column(
            modifier = Modifier
                .padding(it)
                .fillMaxSize(),
        ) {
            if (pages.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = IllustGridSpacing.edgePadding(currentPaneLayoutInfo()),
                            vertical = 4.dp,
                        ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    pages.forEachIndexed { index, page ->
                        PillFilterChip(
                            selected = pagerState.currentPage == index,
                            onClick = {
                                scope.launch {
                                    if (pagerState.currentPage == index) return@launch
                                    pagerState.animateScrollToPage(index)
                                }
                            },
                            label = stringResource(if (page == FollowingPage.Public) RStrings.word_public else RStrings.word_private),
                        )
                    }
                }
            }
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f),
                key = { pages[it] },
            ) { index ->
                FollowingScreenBody(
                    followingUsers = followingUsers[index],
                    bottomContentPadding = bottomBaseline.fabContentBottomPadding(fabCount = 1),
                    navToPictureScreen = navToPictureScreen,
                    navToUserProfile = navToUserProfile,
                    sharedElementGroup = "following:${pages[index].name}",
                    lazyListState = lazyListStates[index],
                    lazyGridState = lazyGridStates[index],
                )
            }
        }
    }
}

@Composable
fun FollowingScreenBody(
    followingUsers: LazyPagingItems<UserPreview>,
    navToPictureScreen: NavigateToHorizontalPictureScreen,
    navToUserProfile: (Long) -> Unit,
    sharedElementGroup: String,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
    lazyListState: LazyListState = rememberLazyListState(),
    lazyGridState: LazyGridState = rememberLazyGridState(),
    showIllusts: Boolean = true,
    selectedUserId: Long? = null,
) {
    val pullRefreshState = rememberPullToRefreshState()
    val paneInfo = currentPaneLayoutInfo()
    val isWidthAtLeastMedium = paneInfo.sizeClass.isWidthAtLeastMedium
    // 跨 600dp 断点切换单列列表与多列网格时（例如点击画师进入分栏或拖拽分隔条），同步首可见项避免滚动位跳回顶部。
    var previousIsWide by remember { mutableStateOf(isWidthAtLeastMedium) }
    LaunchedEffect(isWidthAtLeastMedium) {
        if (previousIsWide != isWidthAtLeastMedium) {
            if (isWidthAtLeastMedium) {
                lazyGridState.scrollToItem(
                    index = lazyListState.firstVisibleItemIndex,
                    scrollOffset = lazyListState.firstVisibleItemScrollOffset,
                )
            } else {
                lazyListState.scrollToItem(
                    index = lazyGridState.firstVisibleItemIndex,
                    scrollOffset = lazyGridState.firstVisibleItemScrollOffset,
                )
            }
            previousIsWide = isWidthAtLeastMedium
        }
    }
    // 双栏模式下，右侧详情分支根路由为某位画师主页时，高亮左栏对应画师卡片。
    val activeUserId = selectedUserId
        ?: (paneInfo.activeDetailRoot as? Destination.ProfileDetail)?.userId

    val isRefreshing = followingUsers.loadState.refresh is LoadState.Loading
    ContentPullToRefreshBox(
        scrollableState = if (isWidthAtLeastMedium) lazyGridState else lazyListState,
        isRefreshing = isRefreshing,
        hasContent = followingUsers.itemCount > 0,
        onRefresh = { followingUsers.refresh() },
        modifier = modifier.fillMaxSize(),
        state = pullRefreshState,
    ) {
        if (isWidthAtLeastMedium) {
            val layoutParams = IllustGridDefaults.userFollowingParameters(paneInfo)
            LazyVerticalGrid(
                columns = layoutParams.gridCells,
                state = lazyGridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = layoutParams.edgePadding,
                    top = 10.dp,
                    end = layoutParams.edgePadding,
                    bottom = bottomContentPadding,
                ),
                horizontalArrangement = layoutParams.horizontalArrangement,
                verticalArrangement = layoutParams.verticalArrangement,
            ) {
                items(
                    followingUsers.itemCount,
                    key = followingUsers.itemIndexKey { index, user -> "${index}_${user.user.id}" }
                ) { index ->
                    val userPreview = followingUsers[index] ?: return@items
                    FollowingUserCard(
                        illusts = userPreview.illusts.toImmutableList(),
                        userName = userPreview.user.name,
                        userId = userPreview.user.id,
                        userAvatar = userPreview.user.profileImageUrls.medium,
                        isFollowed = userPreview.user.isFollowing,
                        navToPictureScreen = navToPictureScreen,
                        navToUserProfile = {
                            navToUserProfile(userPreview.user.id)
                        },
                        sharedElementGroup = "$sharedElementGroup:$index:${userPreview.user.id}",
                        selected = activeUserId == userPreview.user.id,
                        showIllusts = showIllusts,
                    )
                }
                if (
                    followingUsers.itemCount > 0 &&
                    followingUsers.loadState.refresh is LoadState.NotLoading &&
                    followingUsers.loadState.append !is LoadState.NotLoading
                ) {
                    item(key = "append_state", span = { GridItemSpan(maxLineSpan) }) {
                        PagingAppendState(
                            followingUsers.loadState,
                            followingUsers.itemCount,
                            followingUsers::retry
                        )
                    }
                }
            }
            VerticalScrollbar(
                state = lazyGridState,
                modifier = Modifier.align(Alignment.CenterEnd)
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = lazyListState,
                contentPadding = PaddingValues(
                    start = CardListSpacing.edgePadding(),
                    top = 10.dp,
                    end = CardListSpacing.edgePadding(),
                    bottom = bottomContentPadding,
                ),
                verticalArrangement = CardListSpacing.itemArrangement(),
            ) {
                items(
                    count = followingUsers.itemCount,
                    key = followingUsers.itemIndexKey { index, item -> "${index}_${item.user.id}" }
                ) { index ->
                    val userPreview = followingUsers[index] ?: return@items
                    FollowingUserCard(
                        illusts = userPreview.illusts.toImmutableList(),
                        userName = userPreview.user.name,
                        userId = userPreview.user.id,
                        userAvatar = userPreview.user.profileImageUrls.medium,
                        isFollowed = userPreview.user.isFollowing,
                        navToPictureScreen = navToPictureScreen,
                        navToUserProfile = {
                            navToUserProfile(userPreview.user.id)
                        },
                        sharedElementGroup = "$sharedElementGroup:$index:${userPreview.user.id}",
                        selected = activeUserId == userPreview.user.id,
                        showIllusts = showIllusts,
                    )
                }
                if (
                    followingUsers.itemCount > 0 &&
                    followingUsers.loadState.refresh is LoadState.NotLoading &&
                    followingUsers.loadState.append !is LoadState.NotLoading
                ) {
                    item(key = "append_state") {
                        PagingAppendState(
                            followingUsers.loadState,
                            followingUsers.itemCount,
                            followingUsers::retry
                        )
                    }
                }
            }
            VerticalScrollbar(
                state = lazyListState,
                modifier = Modifier.align(Alignment.CenterEnd)
            )
        }
        PagingContentState(
            loadStates = followingUsers.loadState,
            itemCount = followingUsers.itemCount,
            onRetry = followingUsers::retry,
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    bottom = if (followingUsers.itemCount > 0) bottomContentPadding else effectiveBottomBaseline(),
                ),
            emptyMessage = stringResource(RStrings.community_empty_users),
        )
    }
}

private const val PREVIEW_SIZE = 3

@Composable
fun FollowingUserCard(
    illusts: ImmutableList<Illust>,
    userName: String,
    userId: Long,
    userAvatar: String,
    isFollowed: Boolean,
    navToPictureScreen: NavigateToHorizontalPictureScreen,
    navToUserProfile: () -> Unit,
    sharedElementGroup: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    showIllusts: Boolean = true,
    isUpdatingFollow: Boolean = FollowState.isUpdating(userId),
) {
    val preview = if (showIllusts) illusts.take(PREVIEW_SIZE) else emptyList()
    UserPreviewCard(
        userName = userName,
        userAvatar = userAvatar,
        isFollowed = isFollowed,
        onClick = navToUserProfile,
        onFollowClick = {
            if (isFollowed) {
                FollowState.unFollowUser(userId)
            } else {
                FollowState.followUser(userId)
            }
        },
        modifier = modifier,
        selected = selected,
        isUpdatingFollow = isUpdatingFollow,
        thumbnailCount = preview.size,
    ) { index, thumbnailModifier ->
        val illust = preview[index]
        val isBookmarked = illust.isBookmark
        SquareIllustItem(
            illust = illust,
            isBookmarked = isBookmarked,
            onBookmarkClick = { restrict, tags, isEdit ->
                if (isEdit || !isBookmarked) {
                    BookmarkState.bookmarkIllust(illust.id, restrict, tags)
                } else {
                    BookmarkState.deleteBookmarkIllust(illust.id)
                }
            },
            navToPictureScreen = { cover ->
                navToPictureScreen(illusts, index, cover)
            },
            sharedElementSlot = "$sharedElementGroup:$index",
            modifier = thumbnailModifier,
            shape = RectangleShape,
        )
    }
}

@Preview
@Composable
private fun FollowingUserCardPreview() {
    FollowingUserCard(
        illusts = persistentListOf(),
        userName = "asdasd",
        userId = 0,
        userAvatar = "http://iph.href.lu/200x200",
        isFollowed = false,
        navToPictureScreen = { _, _, _ -> },
        navToUserProfile = { },
        sharedElementGroup = "following-preview",
    )
}
