package com.mrl.pixiv.profile.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PersonOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.blur.BlurRadiusSpec
import androidx.compose.ui.graphics.blur.BlurStop
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.mrl.pixiv.common.compose.IllustGridSpacing
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastExpanded
import com.mrl.pixiv.common.compose.layout.pageViewportPadding
import com.mrl.pixiv.common.compose.ui.BlockSurface
import com.mrl.pixiv.common.compose.ui.FollowButton
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import com.mrl.pixiv.common.compose.ui.desktopTopAppBarScroll
import com.mrl.pixiv.common.compose.ui.image.UserAvatar
import com.mrl.pixiv.common.data.Restrict
import com.mrl.pixiv.common.data.Type
import com.mrl.pixiv.common.data.user.UserDetailResp
import com.mrl.pixiv.common.repository.BlockingRepositoryV2
import com.mrl.pixiv.common.repository.isSelf
import com.mrl.pixiv.common.repository.viewmodel.follow.FollowState
import com.mrl.pixiv.common.repository.viewmodel.follow.isFollowing
import com.mrl.pixiv.common.router.NavigateToHorizontalPictureScreen
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.ReportType
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.Platform
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.allowRgb565
import com.mrl.pixiv.common.util.copyToClipboard
import com.mrl.pixiv.common.util.platform
import com.mrl.pixiv.common.util.throttleClick
import com.mrl.pixiv.common.viewmodel.asState
import com.mrl.pixiv.strings.back
import com.mrl.pixiv.strings.cancel_user_blocked
import com.mrl.pixiv.strings.more
import com.mrl.pixiv.strings.user_blocked
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.math.pow

private const val KEY_USER_INFO = "user_info"
private const val KEY_SPACE = "space"

@Composable
fun ProfileDetailScreen(
    uid: Long,
    modifier: Modifier = Modifier,
    viewModel: ProfileDetailViewModel = koinViewModel { parametersOf(uid) },
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val state = viewModel.asState()
    val coroutineScope = rememberCoroutineScope()
    val userInfo = state.userInfo
    val isUpdatingFollow = state.isUpdatingFollow || FollowState.isUpdating(userInfo.user.id)
    val isBlocked = BlockingRepositoryV2.collectUserBlockAsState(uid)
    val isSelf = userInfo.user.isSelf
    val isFollowing = userInfo.user.isFollowing

    ProfileDetailContent(
        state = state,
        isBlocked = isBlocked,
        isSelf = isSelf,
        isFollowing = isFollowing,
        isUpdatingFollow = isUpdatingFollow,
        onBack = navigationManager::popBackStack,
        onOpenImage = { url ->
            navigationManager.navigateToImagePreviewScreen(
                imageUrls = listOf(url),
                initialIndex = 0,
            )
        },
        onToggleFollow = {
            if (isFollowing) {
                viewModel.unFollowUser(userInfo.user.id)
            } else {
                viewModel.followUser(userInfo.user.id)
            }
        },
        onPrivateFollow = { userId ->
            viewModel.followUser(userId, Restrict.PRIVATE)
        },
        onBlockUser = { userId ->
            viewModel.blockUser(userId)
        },
        onRemoveBlockUser = {
            viewModel.removeBlockUser(uid)
        },
        onFollowing = { navigationManager.navigateToFollowingScreen(userInfo.user.id) },
        onCopy = { text ->
            coroutineScope.launch { copyToClipboard(text) }
        },
        onLoadWebProfile = { lang ->
            viewModel.dispatch(ProfileDetailAction.LoadWebProfile(lang))
        },
        onReportUser = { navigationManager.navigateToReportScreen(userInfo.user.id, ReportType.USER) },
        onRelatedUsers = { navigationManager.navigateToRelatedUsers(userInfo.user.id) },
        onMangaSeries = { navigationManager.navigateToUserMangaSeriesScreen(userInfo.user.id) },
        onOpenIllustsAll = { navigationManager.navigateToUserIllustScreen(uid) },
        onOpenMangasAll = { navigationManager.navigateToUserIllustScreen(uid, Type.Manga) },
        onOpenNovelsAll = { navigationManager.navigateToUserNovelsScreen(uid) },
        onOpenBookmarksIllustsAll = { navigationManager.navigateToCollectionScreen(uid) },
        onOpenBookmarksNovelsAll = { navigationManager.navigateToCollectionScreen(uid, true) },
        navToPictureScreen = navigationManager::navigateToPictureScreen,
        onNovelClick = navigationManager::navigateToNovelDetailScreen,
        onSeriesClick = navigationManager::navigateToNovelSeriesScreen,
        modifier = modifier,
    )
}

@Composable
internal fun ProfileDetailContent(
    state: ProfileDetailState,
    isBlocked: Boolean,
    isSelf: Boolean,
    isFollowing: Boolean,
    isUpdatingFollow: Boolean,
    onBack: () -> Unit,
    onOpenImage: (String) -> Unit,
    onToggleFollow: () -> Unit,
    onPrivateFollow: (Long) -> Unit,
    onBlockUser: (Long) -> Unit,
    onRemoveBlockUser: () -> Unit,
    onFollowing: () -> Unit,
    onCopy: (String) -> Unit,
    onLoadWebProfile: (String) -> Unit,
    onReportUser: () -> Unit,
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
    scrollBehavior: TopAppBarScrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(),
) {
    val userInfo = state.userInfo
    val paneInfo = currentPaneLayoutInfo()
    // 窗格宽度 >= 840dp 时启用左资料栏 + 右作品区横向双区布局；窄窗格及双栏右栏挂载态保持纵向流。
    val useWideTwoZoneLayout = paneInfo.sizeClass.isWidthAtLeastExpanded
    val lazyListState = rememberLazyListState()
    var showProfileSheet by rememberSaveable { mutableStateOf(false) }
    val profileDetails = remember(userInfo, state.webProfile) { profileDetails(userInfo, state.webProfile) }
    val webLanguage = pixivWebLanguage(LocalLocale.current.toLanguageTag())
    // 打开或恢复弹窗时补充网页资料，ViewModel 对同一语言只请求一次。
    LaunchedEffect(showProfileSheet, isBlocked, webLanguage) {
        if (showProfileSheet && !isBlocked) onLoadWebProfile(webLanguage)
    }

    Scaffold(
        modifier = if (!isBlocked && !useWideTwoZoneLayout) {
            modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection)
        } else {
            modifier.fillMaxSize()
        },
        topBar = {
            when {
                isBlocked -> TopAppBar(
                    title = {},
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
                )

                useWideTwoZoneLayout -> ProfileWideTopAppBar(
                    userId = userInfo.user.id,
                    isSelf = isSelf,
                    isFollowing = isFollowing,
                    isUpdatingFollow = isUpdatingFollow,
                    onBack = onBack,
                    onPrivateFollow = onPrivateFollow,
                    onBlockUser = onBlockUser,
                    onReportUser = onReportUser,
                )

                else -> ProfileDetailAppBar(
                    userInfo = userInfo,
                    scrollBehavior = scrollBehavior,
                    isSelf = isSelf,
                    isFollowing = isFollowing,
                    isUpdatingFollow = isUpdatingFollow,
                    onBack = onBack,
                    onAvatarClick = onOpenImage,
                    onToggleFollow = onToggleFollow,
                    onReportUser = onReportUser,
                    onPrivateFollow = onPrivateFollow,
                    onBlockUser = onBlockUser,
                )
            }
        },
    ) { innerPadding ->
        when {
            isBlocked -> BlockSurface(
                modifier = Modifier.fillMaxSize(),
                icon = {
                    Icon(
                        imageVector = Icons.Rounded.PersonOff,
                        contentDescription = null,
                        modifier = Modifier.size(100.dp),
                    )
                },
                title = {
                    Text(
                        text = stringResource(RStrings.user_blocked),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                },
                button = {
                    Button(
                        onClick = onRemoveBlockUser,
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(text = stringResource(RStrings.cancel_user_blocked))
                    }
                },
            )

            useWideTwoZoneLayout -> ProfileWideTwoZoneBody(
                state = state,
                comment = profileDetails.comment,
                isSelf = isSelf,
                isFollowing = isFollowing,
                isUpdatingFollow = isUpdatingFollow,
                innerPadding = innerPadding,
                lazyListState = lazyListState,
                onOpenImage = onOpenImage,
                onToggleFollow = onToggleFollow,
                onFollowing = onFollowing,
                onCopyId = { onCopy(userInfo.user.id.toString()) },
                onMoreInfo = { showProfileSheet = true },
                onRelatedUsers = onRelatedUsers,
                onMangaSeries = onMangaSeries,
                onOpenIllustsAll = onOpenIllustsAll,
                onOpenMangasAll = onOpenMangasAll,
                onOpenNovelsAll = onOpenNovelsAll,
                onOpenBookmarksIllustsAll = onOpenBookmarksIllustsAll,
                onOpenBookmarksNovelsAll = onOpenBookmarksNovelsAll,
                navToPictureScreen = navToPictureScreen,
                onNovelClick = onNovelClick,
                onSeriesClick = onSeriesClick,
            )

            else -> ProfileNarrowBody(
                state = state,
                comment = profileDetails.comment,
                innerPadding = innerPadding,
                scrollBehavior = scrollBehavior,
                lazyListState = lazyListState,
                onFollowing = onFollowing,
                onCopyId = { onCopy(userInfo.user.id.toString()) },
                onMoreInfo = { showProfileSheet = true },
                onRelatedUsers = onRelatedUsers,
                onMangaSeries = onMangaSeries,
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
    }

    if (showProfileSheet && !isBlocked && hasProfileDetails(userInfo)) {
        ProfileDetailSheet(
            userId = userInfo.user.id,
            details = profileDetails,
            isLoading = state.isLoadingWebProfile,
            onDismissRequest = { showProfileSheet = false },
            onCopy = onCopy,
            onOpenImage = { url ->
                showProfileSheet = false
                onOpenImage(url)
            },
        )
    }
}

@Composable
private fun ProfileNarrowBody(
    state: ProfileDetailState,
    comment: String,
    innerPadding: PaddingValues,
    scrollBehavior: TopAppBarScrollBehavior,
    lazyListState: LazyListState,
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
    val edgePadding = IllustGridSpacing.edgePadding(currentPaneLayoutInfo())
    Box(
        modifier = modifier
            .pageViewportPadding(innerPadding)
            .fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .desktopTopAppBarScroll(scrollBehavior, lazyListState)
                .testTag(PROFILE_NARROW_LIST_TAG),
            state = lazyListState,
            contentPadding = PaddingValues(
                start = edgePadding,
                end = edgePadding,
                bottom = innerPadding.calculateBottomPadding(),
            ),
        ) {
            item(key = KEY_USER_INFO) {
                ProfileIdentityHeader(
                    userInfo = state.userInfo,
                    comment = comment,
                    onFollowing = onFollowing,
                    onCopyId = onCopyId,
                    onMoreInfo = onMoreInfo,
                    onRelatedUsers = onRelatedUsers,
                    onMangaSeries = onMangaSeries,
                )
                Spacer(modifier = Modifier.height(24.dp))
            }
            profileWorkSections(
                state = state,
                userInfo = state.userInfo,
                onOpenIllustsAll = onOpenIllustsAll,
                onOpenMangasAll = onOpenMangasAll,
                onOpenNovelsAll = onOpenNovelsAll,
                onOpenBookmarksIllustsAll = onOpenBookmarksIllustsAll,
                onOpenBookmarksNovelsAll = onOpenBookmarksNovelsAll,
                navToPictureScreen = navToPictureScreen,
                onNovelClick = onNovelClick,
                onSeriesClick = onSeriesClick,
            )
            // 保留头部折叠所需的滚动距离，与列表的系统底距分开计算。
            item(key = KEY_SPACE) {
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp),
                )
            }
        }
        VerticalScrollbar(
            state = lazyListState,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
}

@Composable
internal fun ProfileDetailAppBar(
    userInfo: UserDetailResp,
    scrollBehavior: TopAppBarScrollBehavior,
    isUpdatingFollow: Boolean,
    onBack: () -> Unit,
    onAvatarClick: (String) -> Unit,
    onToggleFollow: () -> Unit,
    onReportUser: () -> Unit,
    onPrivateFollow: (Long) -> Unit,
    onBlockUser: (Long) -> Unit,
    modifier: Modifier = Modifier,
    isSelf: Boolean = userInfo.user.isSelf,
    isFollowing: Boolean = userInfo.user.isFollowing,
) {
    val avatarUrl = userInfo.user.profileImageUrls.medium
    val avatarSize = 50.dp
    val collapsedFraction = scrollBehavior.state.collapsedFraction
    val avatarDiameter = avatarSize * (2 - collapsedFraction)
    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val collapsedHeight = TopAppBarDefaults.MediumAppBarCollapsedHeight
    val expandedHeight = collapsedHeight + avatarSize * 2 + 4.dp
    val avatarOverhang = avatarSize + 8.dp
    val backgroundHeight = expandedHeight - avatarOverhang + statusBarHeight +
        avatarOverhang * collapsedFraction.pow(2) +
        with(LocalDensity.current) { scrollBehavior.state.heightOffset.toDp() }
    val backgroundUrl = userInfo.profile.backgroundImageURL.ifEmpty {
        userInfo.user.profileImageUrls.medium
    }
    val hasBackground = backgroundUrl.isNotEmpty()
    var showMenu by rememberSaveable { mutableStateOf(false) }
    val progressiveBlur = remember { supportsProgressiveBlur() }
    // 浮在主页背景图上的控件按规范使用中性底色作为例外，避免与背景图配色冲突。
    val buttonColors = IconButtonDefaults.filledTonalIconButtonColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Box(modifier = modifier.fillMaxWidth()) {
        if (hasBackground) {
            val scrim = MaterialTheme.colorScheme.scrim
            val surface = MaterialTheme.colorScheme.surface
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(backgroundHeight)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalPlatformContext.current)
                        .data(backgroundUrl)
                        .allowRgb565(true)
                        .build(),
                    contentScale = ContentScale.FillWidth,
                    contentDescription = null,
                    modifier = Modifier
                        .matchParentSize()
                        .profileHeaderBlur(progressiveBlur),
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer { alpha = scrollBehavior.state.collapsedFraction }
                        .background(Brush.verticalGradient(listOf(Color.Transparent, scrim))),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(statusBarHeight + 20.dp)
                        .drawWithCache {
                            val brush = Brush.verticalGradient(listOf(surface, Color.Transparent))
                            onDrawBehind { drawRect(brush, alpha = 0.7f) }
                        },
                )
            }
        }
        val expandedTitleStyle = LocalTextStyle.current.merge(MaterialTheme.typography.headlineSmall)
        MediumTopAppBar(
            title = {
                // MediumTopAppBar 用 headlineSmall 渲染下行，用 titleLarge 渲染上行。
                val isExpandedRow = LocalTextStyle.current == expandedTitleStyle
                val isCollapsed = collapsedFraction == 1f
                // 头像缩到上行能容纳的尺寸后再参与淡入，避免撑高上行。
                val showAvatar = if (isExpandedRow) !isCollapsed else avatarDiameter <= collapsedHeight
                if (showAvatar) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        ProfileAvatar(
                            url = avatarUrl,
                            size = avatarDiameter,
                            onClick = {
                                if (avatarUrl.isNotBlank()) onAvatarClick(avatarUrl)
                            },
                            contentDescription = userInfo.user.name,
                        )
                        if (isCollapsed) {
                            Text(
                                modifier = Modifier
                                    .align(Alignment.CenterVertically)
                                    .padding(start = 10.dp),
                                text = userInfo.user.name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.titleLarge,
                            )
                        } else if (userInfo.user.id > 0 && !isSelf && collapsedFraction < 0.5f) {
                            Spacer(Modifier.weight(1f))
                            FollowButton(
                                isFollowing = isFollowing,
                                onClick = onToggleFollow,
                                modifier = Modifier
                                    .padding(end = 12.dp)
                                    .graphicsLayer {
                                        alpha = (1f - scrollBehavior.state.collapsedFraction * 2f)
                                            .coerceIn(0f, 1f)
                                    },
                                isUpdating = isUpdatingFollow,
                            )
                        }
                    }
                }
            },
            modifier = Modifier.statusBarsPadding(),
            navigationIcon = {
                FilledTonalIconButton(
                    onClick = throttleClick(onClick = onBack),
                    shapes = IconButtonDefaults.shapes(),
                    colors = buttonColors,
                    modifier = Modifier.padding(start = 4.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(RStrings.back),
                    )
                }
            },
            actions = {
                if (!isSelf) {
                    Box(modifier = Modifier.padding(end = 4.dp)) {
                        FilledTonalIconButton(
                            onClick = throttleClick { showMenu = true },
                            shapes = IconButtonDefaults.shapes(),
                            colors = buttonColors,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = stringResource(RStrings.more),
                            )
                        }
                        ProfileMoreMenu(
                            expanded = showMenu,
                            userId = userInfo.user.id,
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
            expandedHeight = expandedHeight,
            windowInsets = WindowInsets(0),
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
                scrolledContainerColor = Color.Transparent,
                titleContentColor = if (hasBackground) {
                    Color.White
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            ),
            scrollBehavior = scrollBehavior
        )
    }
}

@Composable
internal fun ProfileAvatar(
    url: String,
    size: Dp,
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    ringColor: Color = MaterialTheme.colorScheme.surface,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(ringColor)
            .padding(3.dp),
    ) {
        UserAvatar(
            url = url,
            modifier = Modifier.fillMaxSize(),
            onClick = onClick,
            contentDescription = contentDescription,
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
        )
    }
}

/** 头图模糊：上方保留更多画面细节，向下逐渐加深，让头像所在区域更柔和。 */
private val ProfileHeaderBlurSpec = BlurRadiusSpec.verticalGradient(
    listOf(
        BlurStop(fraction = 0f, radius = 2.dp),
        BlurStop(fraction = 0.5f, radius = 8.dp),
        BlurStop(fraction = 1f, radius = 20.dp),
    )
)

/**
 * 渐变半径模糊目前仅 Android 13 及以上生效；Android 12 及以下会直接忽略，
 * iOS 与桌面端在 CMP 1.13 中仍为空实现，因此这些平台继续使用均匀模糊。
 */
internal fun supportsProgressiveBlur(): Boolean =
    (platform as? Platform.Android)?.version?.let { it >= 33 } == true

internal fun Modifier.profileHeaderBlur(progressive: Boolean): Modifier =
    if (progressive) blur(ProfileHeaderBlurSpec) else blur(10.dp)
