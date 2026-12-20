package com.mrl.pixiv.profile.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.mrl.pixiv.common.compose.IllustGridSpacing
import com.mrl.pixiv.common.compose.layout.LocalPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.pageViewportPadding
import com.mrl.pixiv.common.compose.ui.FollowButton
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.data.user.UserDetailResp
import com.mrl.pixiv.common.router.NavigateToHorizontalPictureScreen
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.allowRgb565
import com.mrl.pixiv.common.util.throttleClick
import com.mrl.pixiv.profile.detail.components.IllustWidget
import com.mrl.pixiv.profile.detail.components.NovelBookmarkWidget
import com.mrl.pixiv.profile.detail.components.NovelWorksWidget
import com.mrl.pixiv.profile.detail.components.shouldShowNovelWorks
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.block_user
import com.mrl.pixiv.strings.illust_and_manga_liked
import com.mrl.pixiv.strings.illustration_count
import com.mrl.pixiv.strings.illustration_works
import com.mrl.pixiv.strings.manga
import com.mrl.pixiv.strings.more
import com.mrl.pixiv.strings.private_follow
import com.mrl.pixiv.strings.report_user
import com.mrl.pixiv.strings.view_all
import org.jetbrains.compose.resources.stringResource

internal val ProfileWideSidebarWidth = 320.dp
internal val ProfileWidePaneSpacing = 24.dp
internal const val PROFILE_WIDE_SIDEBAR_TAG = "profile_wide_sidebar"
internal const val PROFILE_WIDE_SHOWCASE_TAG = "profile_wide_showcase"
internal const val PROFILE_NARROW_LIST_TAG = "profile_narrow_list"

internal const val KEY_USER_ILLUSTS = "user_illusts"
internal const val KEY_USER_MANGAS = "user_mangas"
internal const val KEY_USER_NOVELS = "user_novels"
internal const val KEY_USER_BOOKMARKS_ILLUSTS = "user_bookmarks_illusts"
internal const val KEY_USER_BOOKMARKS_NOVELS = "user_bookmarks_novels"

/** 宽窗格（>= 840dp）画师主页顶部标准导航栏：保留返回键与更多操作菜单。 */
@Composable
internal fun ProfileWideTopAppBar(
    userId: Long,
    isSelf: Boolean,
    isFollowing: Boolean,
    isUpdatingFollow: Boolean,
    onBack: () -> Unit,
    onPrivateFollow: (Long) -> Unit,
    onBlockUser: (Long) -> Unit,
    onReportUser: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showMenu by rememberSaveable { mutableStateOf(false) }
    TopAppBar(
        title = {},
        modifier = modifier,
        navigationIcon = {
            IconButton(
                onClick = throttleClick(onClick = onBack),
                shapes = IconButtonDefaults.shapes(),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(RStrings.back),
                )
            }
        },
        actions = {
            if (!isSelf) {
                Box {
                    IconButton(
                        onClick = throttleClick { showMenu = true },
                        shapes = IconButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(RStrings.more),
                        )
                    }
                    ProfileMoreMenu(
                        expanded = showMenu,
                        userId = userId,
                        isFollowing = isFollowing,
                        isUpdatingFollow = isUpdatingFollow,
                        onDismissRequest = { showMenu = false },
                        onPrivateFollow = onPrivateFollow,
                        onBlockUser = onBlockUser,
                        onReportUser = onReportUser,
                    )
                }
            }
        },
    )
}

/** 画师主页右上角更多操作菜单（悄悄关注、屏蔽用户、举报用户），宽窄布局共用。 */
@Composable
internal fun ProfileMoreMenu(
    expanded: Boolean,
    userId: Long,
    isFollowing: Boolean,
    isUpdatingFollow: Boolean,
    onDismissRequest: () -> Unit,
    onPrivateFollow: (Long) -> Unit,
    onBlockUser: (Long) -> Unit,
    onReportUser: () -> Unit,
) {
    DropdownMenuPopup(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
    ) {
        val showPrivateFollow = !isFollowing
        val groupCount = if (showPrivateFollow) 2 else 1
        if (showPrivateFollow) {
            DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, groupCount)) {
                DropdownMenuItem(
                    enabled = userId > 0 && !isUpdatingFollow,
                    text = { Text(stringResource(RStrings.private_follow)) },
                    shape = MenuDefaults.itemShape(0, 1).shape,
                    onClick = {
                        onPrivateFollow(userId)
                        onDismissRequest()
                    },
                )
            }
            Spacer(modifier = Modifier.height(MenuDefaults.GroupSpacing))
        }
        DropdownMenuGroup(shapes = MenuDefaults.groupShape(groupCount - 1, groupCount)) {
            DropdownMenuItem(
                text = { Text(stringResource(RStrings.block_user)) },
                shape = MenuDefaults.itemShape(0, 2).shape,
                onClick = {
                    onBlockUser(userId)
                    onDismissRequest()
                },
            )
            DropdownMenuItem(
                enabled = userId > 0,
                text = { Text(stringResource(RStrings.report_user)) },
                shape = MenuDefaults.itemShape(1, 2).shape,
                onClick = {
                    onDismissRequest()
                    onReportUser()
                },
            )
        }
    }
}

/**
 * 独立宽屏（>= 840dp）画师主页横向双区布局：
 * 左侧 320dp 粘性资料栏（支持独立纵向滚动，防止矮窗口裁切），
 * 右侧作品区重新注入扣除左侧宽度后的 [LocalPaneLayoutInfo]，确保缩略图与小说网格列数精确适配。
 */
@Composable
internal fun ProfileWideTwoZoneBody(
    state: ProfileDetailState,
    comment: String,
    isSelf: Boolean,
    isFollowing: Boolean,
    isUpdatingFollow: Boolean,
    innerPadding: PaddingValues,
    lazyListState: LazyListState,
    onOpenImage: (String) -> Unit,
    onToggleFollow: () -> Unit,
    onFollowing: () -> Unit,
    onCopyId: () -> Unit,
    onMoreInfo: () -> Unit,
    onRelatedUsers: () -> Unit,
    onMangaSeries: () -> Unit,
    onOpenIllustsAll: () -> Unit,
    onOpenMangasAll: () -> Unit,
    onOpenNovelsAll: () -> Unit,
    onOpenBookmarksIllustsAll: () -> Unit,
    onOpenBookmarksNovelsAll: () -> Unit,
    navToPictureScreen: NavigateToHorizontalPictureScreen,
    onNovelClick: (Long) -> Unit,
    onSeriesClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val paneInfo = currentPaneLayoutInfo()
    val edgePadding = IllustGridSpacing.edgePadding(paneInfo)
    val bottomPadding = innerPadding.calculateBottomPadding()
    val userInfo = state.userInfo
    // 向右栏作品区注入扣除左侧 320dp 资料栏、起始边距与栏间空隙后的实际窗格尺寸。
    val showcasePaneInfo = remember(paneInfo, edgePadding) {
        paneInfo.withSizeProvider {
            val parentSize = paneInfo.size
            DpSize(
                width = (parentSize.width - edgePadding - ProfileWideSidebarWidth - ProfileWidePaneSpacing)
                    .coerceAtLeast(0.dp),
                height = parentSize.height,
            )
        }
    }

    Row(
        modifier = modifier
            .pageViewportPadding(innerPadding)
            .fillMaxSize()
            .padding(start = edgePadding),
        horizontalArrangement = Arrangement.spacedBy(ProfileWidePaneSpacing),
    ) {
        Column(
            modifier = Modifier
                .width(ProfileWideSidebarWidth)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(top = 8.dp, bottom = bottomPadding + 24.dp)
                .testTag(PROFILE_WIDE_SIDEBAR_TAG),
        ) {
            ProfileWideIdentityCard(
                userInfo = userInfo,
                comment = comment,
                isSelf = isSelf,
                isFollowing = isFollowing,
                isUpdatingFollow = isUpdatingFollow,
                onOpenImage = onOpenImage,
                onToggleFollow = onToggleFollow,
                onFollowing = onFollowing,
                onCopyId = onCopyId,
                onMoreInfo = onMoreInfo,
                onRelatedUsers = onRelatedUsers,
                onMangaSeries = onMangaSeries,
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .testTag(PROFILE_WIDE_SHOWCASE_TAG),
        ) {
            CompositionLocalProvider(LocalPaneLayoutInfo provides showcasePaneInfo) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = lazyListState,
                    contentPadding = PaddingValues(
                        top = 8.dp,
                        end = edgePadding,
                        bottom = bottomPadding + 24.dp,
                    ),
                ) {
                    profileWorkSections(
                        state = state,
                        userInfo = userInfo,
                        onOpenIllustsAll = onOpenIllustsAll,
                        onOpenMangasAll = onOpenMangasAll,
                        onOpenNovelsAll = onOpenNovelsAll,
                        onOpenBookmarksIllustsAll = onOpenBookmarksIllustsAll,
                        onOpenBookmarksNovelsAll = onOpenBookmarksNovelsAll,
                        navToPictureScreen = navToPictureScreen,
                        onNovelClick = onNovelClick,
                        onSeriesClick = onSeriesClick,
                    )
                }
                VerticalScrollbar(
                    state = lazyListState,
                    modifier = Modifier.align(Alignment.CenterEnd),
                )
            }
        }
    }
}

@Composable
private fun ProfileWideIdentityCard(
    userInfo: UserDetailResp,
    comment: String,
    isSelf: Boolean,
    isFollowing: Boolean,
    isUpdatingFollow: Boolean,
    onOpenImage: (String) -> Unit,
    onToggleFollow: () -> Unit,
    onFollowing: () -> Unit,
    onCopyId: () -> Unit,
    onMoreInfo: () -> Unit,
    onRelatedUsers: () -> Unit,
    onMangaSeries: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val avatarUrl = userInfo.user.profileImageUrls.medium
    val backgroundUrl = userInfo.profile.backgroundImageURL.ifEmpty { avatarUrl }
    val progressiveBlur = remember { supportsProgressiveBlur() }
    val cardColor = MaterialTheme.colorScheme.surfaceContainerLow

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = cardColor,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.fillMaxWidth()) {
                ProfileWideBanner(
                    backgroundUrl = backgroundUrl,
                    progressiveBlur = progressiveBlur,
                    height = 96.dp,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, top = 66.dp, end = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    ProfileAvatar(
                        url = avatarUrl,
                        size = 80.dp,
                        onClick = {
                            if (avatarUrl.isNotBlank()) onOpenImage(avatarUrl)
                        },
                        contentDescription = userInfo.user.name,
                        ringColor = cardColor,
                    )
                    if (userInfo.user.id > 0 && !isSelf) {
                        FollowButton(
                            isFollowing = isFollowing,
                            onClick = onToggleFollow,
                            isUpdating = isUpdatingFollow,
                        )
                    }
                }
            }
            ProfileIdentityHeader(
                userInfo = userInfo,
                comment = comment,
                onFollowing = onFollowing,
                onCopyId = onCopyId,
                onMoreInfo = onMoreInfo,
                onRelatedUsers = onRelatedUsers,
                onMangaSeries = onMangaSeries,
                modifier = Modifier.padding(
                    start = 16.dp,
                    top = 12.dp,
                    end = 16.dp,
                    bottom = 16.dp,
                ),
            )
        }
    }
}

@Composable
private fun ProfileWideBanner(
    backgroundUrl: String,
    progressiveBlur: Boolean,
    height: Dp,
    modifier: Modifier = Modifier,
) {
    val scrim = MaterialTheme.colorScheme.scrim
    Box(
        modifier = modifier
            .height(height)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        if (backgroundUrl.isNotEmpty()) {
            AsyncImage(
                model = ImageRequest.Builder(LocalPlatformContext.current)
                    .data(backgroundUrl)
                    .allowRgb565(true)
                    .build(),
                contentScale = ContentScale.Crop,
                contentDescription = null,
                modifier = Modifier
                    .matchParentSize()
                    .profileHeaderBlur(progressiveBlur),
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .drawWithCache {
                        val brush = Brush.verticalGradient(listOf(Color.Transparent, scrim))
                        onDrawBehind { drawRect(brush, alpha = 0.22f) }
                    },
            )
        }
    }
}

/** 完整渲染画师主页的 5 个作品与收藏区块，供窄窗格纵向流与宽屏右侧作品区共用。 */
internal fun LazyListScope.profileWorkSections(
    state: ProfileDetailState,
    userInfo: UserDetailResp,
    onOpenIllustsAll: () -> Unit,
    onOpenMangasAll: () -> Unit,
    onOpenNovelsAll: () -> Unit,
    onOpenBookmarksIllustsAll: () -> Unit,
    onOpenBookmarksNovelsAll: () -> Unit,
    navToPictureScreen: NavigateToHorizontalPictureScreen,
    onNovelClick: (Long) -> Unit,
    onSeriesClick: (Long) -> Unit,
) {
    if (state.userIllusts.isNotEmpty()) {
        item(key = KEY_USER_ILLUSTS) {
            IllustWidget(
                title = stringResource(RStrings.illustration_works),
                endText = stringResource(
                    RStrings.illustration_count,
                    userInfo.profile.totalIllusts,
                ),
                navToPictureScreen = navToPictureScreen,
                illusts = state.userIllusts,
                sharedElementGroup = KEY_USER_ILLUSTS,
                modifier = Modifier.fillMaxWidth(),
                onAllClick = onOpenIllustsAll,
            )
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
    if (state.userMangas.isNotEmpty()) {
        item(key = KEY_USER_MANGAS) {
            IllustWidget(
                title = stringResource(RStrings.manga),
                endText = stringResource(RStrings.view_all),
                navToPictureScreen = navToPictureScreen,
                illusts = state.userMangas,
                sharedElementGroup = KEY_USER_MANGAS,
                modifier = Modifier.fillMaxWidth(),
                onAllClick = onOpenMangasAll,
            )
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
    if (shouldShowNovelWorks(state.userNovels)) {
        item(key = KEY_USER_NOVELS) {
            NovelWorksWidget(
                novels = state.userNovels,
                onAllClick = onOpenNovelsAll,
                onNovelClick = onNovelClick,
                onSeriesClick = onSeriesClick,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
    if (state.userBookmarksIllusts.isNotEmpty()) {
        item(key = KEY_USER_BOOKMARKS_ILLUSTS) {
            IllustWidget(
                title = stringResource(RStrings.illust_and_manga_liked),
                endText = stringResource(RStrings.view_all),
                navToPictureScreen = navToPictureScreen,
                illusts = state.userBookmarksIllusts,
                sharedElementGroup = KEY_USER_BOOKMARKS_ILLUSTS,
                modifier = Modifier.fillMaxWidth(),
                onAllClick = onOpenBookmarksIllustsAll,
            )
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
    if (state.userBookmarksNovels.isNotEmpty()) {
        item(key = KEY_USER_BOOKMARKS_NOVELS) {
            NovelBookmarkWidget(
                novels = state.userBookmarksNovels,
                onAllClick = onOpenBookmarksNovelsAll,
                onNovelClick = onNovelClick,
                onSeriesClick = onSeriesClick,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
