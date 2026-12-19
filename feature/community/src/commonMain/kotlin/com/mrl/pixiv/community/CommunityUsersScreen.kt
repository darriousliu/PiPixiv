package com.mrl.pixiv.community

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import com.mrl.pixiv.common.compose.IllustGridDefaults
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.pageViewportPadding
import com.mrl.pixiv.common.compose.ui.ContentPullToRefreshBox
import com.mrl.pixiv.common.compose.ui.PagingAppendState
import com.mrl.pixiv.common.compose.ui.PagingContentState
import com.mrl.pixiv.common.compose.ui.UserPreviewCard
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.compose.ui.image.LoadingImage
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.User
import com.mrl.pixiv.common.data.XRestrict
import com.mrl.pixiv.common.data.discovery.CommunityUserPreview
import com.mrl.pixiv.common.data.discovery.CommunityUsersKind
import com.mrl.pixiv.common.repository.BlockingRepositoryV2
import com.mrl.pixiv.common.repository.isSelf
import com.mrl.pixiv.common.repository.requireUserPreferenceFlow
import com.mrl.pixiv.common.repository.util.filterBlockedTags
import com.mrl.pixiv.common.repository.util.isVisibleArtwork
import com.mrl.pixiv.common.repository.viewmodel.follow.FollowState
import com.mrl.pixiv.common.repository.viewmodel.follow.isFollowing
import com.mrl.pixiv.common.router.Destination
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.community_empty_followers
import com.mrl.pixiv.strings.community_empty_users
import com.mrl.pixiv.strings.community_followers
import com.mrl.pixiv.strings.community_recommended_users
import com.mrl.pixiv.strings.community_refresh
import com.mrl.pixiv.strings.community_related_users
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun CommunityUsersScreen(
    kind: CommunityUsersKind,
    modifier: Modifier = Modifier,
    seedUserId: Long? = null,
    viewModel: CommunityUsersViewModel = koinViewModel(key = "community-users-$kind-$seedUserId") {
        parametersOf(kind, seedUserId)
    },
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val users = viewModel.users.collectAsLazyPagingItems()
    val title = when (kind) {
        CommunityUsersKind.RECOMMENDED -> RStrings.community_recommended_users
        CommunityUsersKind.RELATED -> RStrings.community_related_users
        CommunityUsersKind.FOLLOWERS -> RStrings.community_followers
    }
    CommunityUsersScaffold(
        title = stringResource(title),
        modifier = modifier,
        onBack = navigationManager::popBackStack,
        onRefresh = users::refresh,
    ) { padding ->
        val gridState = rememberLazyGridState()
        ContentPullToRefreshBox(
            scrollableState = gridState,
            isRefreshing = users.loadState.refresh is LoadState.Loading,
            hasContent = users.itemCount > 0,
            onRefresh = users::refresh,
            modifier = Modifier
                .fillMaxSize()
                .pageViewportPadding(padding),
        ) {
            CommunityUsersGrid(
                gridState = gridState,
                bottomContentPadding = padding.calculateBottomPadding() + 16.dp,
            ) { activeUserId ->
                if (users.itemCount > 0 && users.loadState.refresh is LoadState.Error) {
                    item(key = "refresh-state", span = { GridItemSpan(maxLineSpan) }) {
                        PagingContentState(
                            loadStates = users.loadState,
                            itemCount = users.itemCount,
                            onRetry = users::retry,
                        )
                    }
                }
                items(
                    count = users.itemCount,
                    key = { index -> "user-$index-${users.peek(index)?.user?.id}" },
                ) { index ->
                    users[index]?.let { preview ->
                        CommunityUserCard(
                            preview = preview,
                            navigationManager = navigationManager,
                            selected = activeUserId == preview.user.id,
                        )
                    }
                }
                if (users.itemCount > 0 && users.loadState.refresh is LoadState.NotLoading && users.loadState.append !is LoadState.NotLoading) {
                    item(key = "append-state", span = { GridItemSpan(maxLineSpan) }) {
                        PagingAppendState(users.loadState, users.itemCount, users::retry)
                    }
                }
            }
            if (users.itemCount == 0) {
                PagingContentState(
                    loadStates = users.loadState,
                    itemCount = users.itemCount,
                    onRetry = users::retry,
                    modifier = Modifier.padding(bottom = padding.calculateBottomPadding()),
                    emptyMessage = stringResource(
                        if (kind == CommunityUsersKind.FOLLOWERS) {
                            RStrings.community_empty_followers
                        } else {
                            RStrings.community_empty_users
                        },
                    ),
                )
            }
        }
    }
}

internal const val COMMUNITY_USER_CARD_TAG_PREFIX = "community_user_card_"

/** 社区用户自适应网格：与关注列表共用 1～3 列断点与间距规则，并按双栏右栏路由解析高亮画师 ID。 */
@Composable
internal fun CommunityUsersGrid(
    gridState: LazyGridState,
    bottomContentPadding: Dp,
    modifier: Modifier = Modifier,
    selectedUserId: Long? = null,
    content: LazyGridScope.(activeUserId: Long?) -> Unit,
) {
    val paneInfo = currentPaneLayoutInfo()
    val layoutParams = IllustGridDefaults.userFollowingParameters(paneInfo)
    // 双栏模式下，右侧详情分支根路由为某位画师主页时，高亮左栏对应画师卡片。
    val activeUserId = selectedUserId
        ?: (paneInfo.activeDetailRoot as? Destination.ProfileDetail)?.userId
    Box(modifier = modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = layoutParams.gridCells,
            modifier = Modifier.fillMaxSize(),
            state = gridState,
            contentPadding = PaddingValues(
                start = layoutParams.edgePadding,
                top = 10.dp,
                end = layoutParams.edgePadding,
                bottom = bottomContentPadding,
            ),
            horizontalArrangement = layoutParams.horizontalArrangement,
            verticalArrangement = layoutParams.verticalArrangement,
        ) {
            content(activeUserId)
        }
        VerticalScrollbar(
            state = gridState,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
}

@Composable
private fun CommunityUserCard(
    preview: CommunityUserPreview,
    navigationManager: NavigationManager,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
) {
    val user = preview.user
    val preference by requireUserPreferenceFlow.collectAsStateWithLifecycle()
    val locallyBlocked = BlockingRepositoryV2.collectUserBlockAsState(user.id)
    val openProfile = { navigationManager.navigateToProfileDetailScreen(user.id) }
    // Keep relationship information available without exposing muted/locally blocked previews.
    val works = if (preview.isMuted || locallyBlocked) emptyList() else preview.illusts
        .filter { it.isVisibleArtwork() && (preference.isR18Enabled || it.xRestrict == XRestrict.Normal) }
        .filterBlockedTags()
        .take(3)
    CommunityUserCardContent(
        user = user,
        works = works,
        following = user.isFollowing,
        isUpdatingFollow = FollowState.isUpdating(user.id),
        modifier = modifier,
        selected = selected,
        showFollow = !user.isSelf,
        onProfileClick = openProfile,
        onWorkClick = navigationManager::navigateToSinglePictureScreen,
        onFollowClick = {
            if (user.isFollowing) FollowState.unFollowUser(user.id) else FollowState.followUser(user.id)
        },
    )
}

@Composable
internal fun CommunityUserCardContent(
    user: User,
    works: List<Illust>,
    following: Boolean,
    isUpdatingFollow: Boolean,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    showFollow: Boolean = true,
    onProfileClick: () -> Unit = {},
    onWorkClick: (Long) -> Unit = {},
    onFollowClick: () -> Unit = {},
) {
    UserPreviewCard(
        userName = user.name,
        userAvatar = user.profileImageUrls.medium,
        isFollowed = following,
        onClick = onProfileClick,
        onFollowClick = onFollowClick,
        modifier = modifier.testTag("$COMMUNITY_USER_CARD_TAG_PREFIX${user.id}"),
        selected = selected,
        isUpdatingFollow = isUpdatingFollow,
        showFollowButton = showFollow,
        subtitle = user.account.takeIf { it.isNotBlank() }?.let { "@$it" },
        thumbnailCount = works.size,
    ) { index, thumbnailModifier ->
        val illust = works[index]
        LoadingImage(
            model = illust.imageUrls.squareMedium.ifBlank { illust.imageUrls.medium },
            contentDescription = illust.title,
            contentScale = ContentScale.Crop,
            modifier = thumbnailModifier.clickable { onWorkClick(illust.id) },
        )
    }
}

@Composable
internal fun CommunityUsersScaffold(
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onRefresh: () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(RStrings.back))
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Rounded.Refresh, stringResource(RStrings.community_refresh))
                    }
                },
            )
        },
    ) { padding -> content(padding) }
}
