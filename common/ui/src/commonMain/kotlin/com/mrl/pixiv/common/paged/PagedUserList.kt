package com.mrl.pixiv.common.paged

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import com.mrl.pixiv.common.compose.ui.UserPreviewCard
import com.mrl.pixiv.common.compose.ui.illust.SquareIllustItem
import com.mrl.pixiv.common.data.Illust
import com.mrl.pixiv.common.data.user.UserPreview
import com.mrl.pixiv.common.repository.feed.PagedFeedState
import com.mrl.pixiv.common.repository.viewmodel.bookmark.BookmarkState
import com.mrl.pixiv.common.repository.viewmodel.bookmark.isBookmark
import com.mrl.pixiv.common.repository.viewmodel.follow.FollowState
import com.mrl.pixiv.common.repository.viewmodel.follow.isFollowing
import com.mrl.pixiv.common.router.NavigateToHorizontalPictureScreen
import kotlinx.collections.immutable.toImmutableList

private const val USER_PREVIEW_SIZE = 3

fun LazyListScope.PagedUserList(
    state: PagedFeedState<UserPreview>,
    navToPictureScreen: NavigateToHorizontalPictureScreen,
    navToUserProfile: (Long) -> Unit,
    showIllusts: Boolean = true,
    selectedUserId: Long? = null,
) {
    items(
        count = state.items.size,
        key = { index -> "${index}_${state.items[index].user.id}" },
    ) { index ->
        val userPreview = state.items[index]
        PagedUserItem(
            userPreview = userPreview,
            rowIndex = index,
            navToPictureScreen = navToPictureScreen,
            navToUserProfile = { navToUserProfile(userPreview.user.id) },
            isUpdatingFollow = FollowState.isUpdating(userPreview.user.id),
            selected = selectedUserId == userPreview.user.id,
            showIllusts = showIllusts,
        )
    }
}

/** 网格形态的手动分页用户列表，支持按窗格列数排布并在双栏模式下高亮当前打开的画师卡片。 */
fun LazyGridScope.PagedUserGrid(
    state: PagedFeedState<UserPreview>,
    navToPictureScreen: NavigateToHorizontalPictureScreen,
    navToUserProfile: (Long) -> Unit,
    showIllusts: Boolean = true,
    selectedUserId: Long? = null,
) {
    items(
        count = state.items.size,
        key = { index -> "${index}_${state.items[index].user.id}" },
    ) { index ->
        val userPreview = state.items[index]
        PagedUserItem(
            userPreview = userPreview,
            rowIndex = index,
            navToPictureScreen = navToPictureScreen,
            navToUserProfile = { navToUserProfile(userPreview.user.id) },
            isUpdatingFollow = FollowState.isUpdating(userPreview.user.id),
            selected = selectedUserId == userPreview.user.id,
            showIllusts = showIllusts,
        )
    }
}

@Composable
private fun PagedUserItem(
    userPreview: UserPreview,
    rowIndex: Int,
    navToPictureScreen: NavigateToHorizontalPictureScreen,
    navToUserProfile: () -> Unit,
    isUpdatingFollow: Boolean,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    showIllusts: Boolean = true,
) {
    val illusts = userPreview.illusts.toImmutableList()
    val user = userPreview.user

    val preview = if (showIllusts) illusts.take(USER_PREVIEW_SIZE) else emptyList()
    UserPreviewCard(
        userName = user.name,
        userAvatar = user.profileImageUrls.medium,
        isFollowed = user.isFollowing,
        onClick = navToUserProfile,
        onFollowClick = {
            if (user.isFollowing) {
                FollowState.unFollowUser(user.id)
            } else {
                FollowState.followUser(user.id)
            }
        },
        modifier = modifier,
        selected = selected,
        isUpdatingFollow = isUpdatingFollow,
        thumbnailCount = preview.size,
    ) { index, thumbnailModifier ->
        PreviewIllust(
            illust = preview[index],
            allIllusts = illusts,
            index = index,
            navToPictureScreen = navToPictureScreen,
            sharedElementSlot = "paged-user-preview:$rowIndex:${user.id}:$index",
            modifier = thumbnailModifier,
        )
    }
}

@Composable
private fun PreviewIllust(
    illust: Illust,
    allIllusts: List<Illust>,
    index: Int,
    navToPictureScreen: NavigateToHorizontalPictureScreen,
    sharedElementSlot: String,
    modifier: Modifier = Modifier,
) {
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
            navToPictureScreen(allIllusts, index, cover)
        },
        sharedElementSlot = sharedElementSlot,
        modifier = modifier,
        shape = RectangleShape,
    )
}
