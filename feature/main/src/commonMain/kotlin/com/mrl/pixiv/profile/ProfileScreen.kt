package com.mrl.pixiv.profile

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlexAlignItems
import androidx.compose.foundation.layout.FlexBox
import androidx.compose.foundation.layout.FlexDirection
import androidx.compose.foundation.layout.FlexJustifyContent
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.HowToReg
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.common.compose.layout.PaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.currentPaneLayoutInfo
import com.mrl.pixiv.common.compose.layout.effectiveBottomBaseline
import com.mrl.pixiv.common.compose.layout.isWidthAtLeastMedium
import com.mrl.pixiv.common.compose.layout.pageContentWindowInsets
import com.mrl.pixiv.common.compose.rememberThrottleClick
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.ui.image.UserAvatar
import com.mrl.pixiv.common.data.AppViewMode
import com.mrl.pixiv.common.data.User
import com.mrl.pixiv.common.data.setting.SettingTheme
import com.mrl.pixiv.common.repository.SettingRepository
import com.mrl.pixiv.common.repository.VersionManager
import com.mrl.pixiv.common.repository.requireUserInfoFlow
import com.mrl.pixiv.common.repository.requireUserPreferenceValue
import com.mrl.pixiv.common.router.Destination
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.currentNavigationManager
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.community.NotificationUnreadBadge
import com.mrl.pixiv.strings.about
import com.mrl.pixiv.strings.collection
import com.mrl.pixiv.strings.community_followers
import com.mrl.pixiv.strings.community_notifications
import com.mrl.pixiv.strings.download_manager
import com.mrl.pixiv.strings.followed
import com.mrl.pixiv.strings.history
import com.mrl.pixiv.strings.my
import com.mrl.pixiv.strings.new_version_available
import com.mrl.pixiv.strings.profile_view_homepage
import com.mrl.pixiv.strings.reading_title
import com.mrl.pixiv.strings.setting
import com.mrl.pixiv.strings.statistics_title
import com.mrl.pixiv.strings.theme_dark
import com.mrl.pixiv.strings.theme_light
import com.mrl.pixiv.strings.theme_system
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

private val ProfileColumnMaxWidth = 420.dp
private val ProfileSectionGap = 24.dp

/** 双栏模式下「我的」页左侧对应右侧活跃详情的高亮目标。 */
internal enum class ProfileActiveDetail {
    None,
    SelfProfile,
    About,
}

/** 根据当前窗格右侧活跃详情分支的根路由，判定「我的」页是否应高亮个人资料卡或「关于」行。 */
internal fun resolveProfileActiveDetail(
    paneInfo: PaneLayoutInfo,
    currentUserId: Long,
): ProfileActiveDetail = when (val root = paneInfo.activeDetailRoot) {
    is Destination.ProfileDetail -> if (currentUserId > 0L && root.userId == currentUserId) {
        ProfileActiveDetail.SelfProfile
    } else {
        ProfileActiveDetail.None
    }

    Destination.About,
    Destination.AppLog,
    Destination.ComponentGallery -> ProfileActiveDetail.About

    else -> ProfileActiveDetail.None
}

private val themeOptions = mapOf(
    SettingTheme.SYSTEM to RStrings.theme_system,
    SettingTheme.LIGHT to RStrings.theme_light,
    SettingTheme.DARK to RStrings.theme_dark,
)

@Composable
fun ProfileScreen(
    modifier: Modifier = Modifier,
    viewModel: ProfileViewModel = koinViewModel(),
    navigationManager: NavigationManager = currentNavigationManager(),
) {
    val userInfo by requireUserInfoFlow.collectAsStateWithLifecycle()
    val userPreference by SettingRepository.userPreferenceFlow.collectAsStateWithLifecycle()
    val hasNewVersion by VersionManager.hasNewVersion.collectAsStateWithLifecycle()
    val activeDetail = resolveProfileActiveDetail(currentPaneLayoutInfo(), userInfo.user.id)
    LifecycleResumeEffect(Unit) {
        viewModel.dispatch(ProfileAction.GetUserInfo)
        onPauseOrDispose {}
    }
    ProfileContent(
        user = userInfo.user,
        currentTheme = userPreference.theme,
        hasNewVersion = hasNewVersion,
        onProfile = { navigationManager.navigateToProfileDetailScreen(userInfo.user.id) },
        onFollowing = { navigationManager.navigateToFollowingScreen(userInfo.user.id) },
        onFollowers = navigationManager::navigateToFollowers,
        onCollection = {
            navigationManager.navigateToCollectionScreen(
                userInfo.user.id,
                isNovel = requireUserPreferenceValue.collectionViewMode == AppViewMode.NOVEL,
            )
        },
        onReading = navigationManager::navigateToReadingScreen,
        onHistory = navigationManager::navigateToHistoryScreen,
        onDownloads = navigationManager::navigateToDownloadScreen,
        onStatistics = navigationManager::navigateToStatisticsScreen,
        onNotifications = { navigationManager.navigateToNotifications() },
        onSettings = navigationManager::navigateToSettingScreen,
        onAbout = navigationManager::navigateToAboutScreen,
        onChangeTheme = viewModel::changeAppTheme,
        modifier = modifier,
        activeDetail = activeDetail,
        notificationBadge = { NotificationUnreadBadge() },
    )
}

@Composable
internal fun ProfileContent(
    user: User,
    currentTheme: String,
    hasNewVersion: Boolean,
    onProfile: () -> Unit,
    onFollowing: () -> Unit,
    onFollowers: () -> Unit,
    onCollection: () -> Unit,
    onReading: () -> Unit,
    onHistory: () -> Unit,
    onDownloads: () -> Unit,
    onStatistics: () -> Unit,
    onNotifications: () -> Unit,
    onSettings: () -> Unit,
    onAbout: () -> Unit,
    onChangeTheme: (SettingTheme) -> Unit,
    modifier: Modifier = Modifier,
    activeDetail: ProfileActiveDetail = resolveProfileActiveDetail(currentPaneLayoutInfo(), user.id),
    notificationBadge: @Composable () -> Unit = {},
) {
    // 框架调整时同步 feature/setting/.../appearance/MainPageSkeletons.kt 中的 ProfileSkeleton。
    Scaffold(
        modifier = modifier,
        topBar = { ProfileAppBar(currentTheme, onChangeTheme) },
        contentWindowInsets = pageContentWindowInsets(),
    ) { padding ->
        ProfileLayout(
            modifier = Modifier.padding(padding),
            identity = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ProfileIdentityCard(
                        user = user,
                        onProfile = onProfile,
                        selected = activeDetail == ProfileActiveDetail.SelfProfile,
                    )
                    ProfileConnections(onFollowing, onFollowers)
                }
            },
            menus = {
                Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
                    ProfileMenuGroup(
                        listOf(
                            ProfileMenuEntry(RStrings.collection, Icons.Rounded.Bookmarks, onCollection),
                            ProfileMenuEntry(RStrings.reading_title, Icons.AutoMirrored.Rounded.MenuBook, onReading),
                            ProfileMenuEntry(RStrings.history, Icons.Rounded.History, onHistory),
                            ProfileMenuEntry(RStrings.download_manager, Icons.Rounded.Download, onDownloads),
                        )
                    )
                    ProfileMenuGroup(
                        listOf(
                            ProfileMenuEntry(
                                RStrings.statistics_title,
                                Icons.AutoMirrored.Rounded.TrendingUp,
                                onStatistics,
                            ),
                            ProfileMenuEntry(
                                RStrings.community_notifications,
                                Icons.Rounded.Notifications,
                                onNotifications,
                                trailingContent = notificationBadge,
                            ),
                            ProfileMenuEntry(RStrings.setting, Icons.Rounded.Settings, onSettings),
                            ProfileMenuEntry(
                                RStrings.about,
                                Icons.Rounded.Info,
                                onAbout,
                                selected = activeDetail == ProfileActiveDetail.About,
                                supportingText = if (hasNewVersion) RStrings.new_version_available else null,
                            ),
                        )
                    )
                }
            },
        )
    }
}

/**
 * 根据实际内容窗格宽度自适应切换单列与居中双列布局：
 * - 内容区宽 >= 600dp 时，使用 FlexBox 排布等宽双列（每列上限 420dp，整体水平居中）；
 * - 内容区宽 < 600dp 时（包括双栏左栏收窄），自动回退为单列纵向布局，避免挤压。
 */
@Composable
private fun ProfileLayout(
    identity: @Composable () -> Unit,
    menus: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val wide = currentPaneLayoutInfo().sizeClass.isWidthAtLeastMedium
    val edgePadding = if (wide) 24.dp else 16.dp
    val contentPadding = PaddingValues(
        start = edgePadding,
        end = edgePadding,
        bottom = effectiveBottomBaseline() + 24.dp,
    )
    Box(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding),
        contentAlignment = Alignment.TopCenter,
    ) {
        FlexBox(
            modifier = Modifier
                .widthIn(max = if (wide) ProfileColumnMaxWidth * 2 + ProfileSectionGap else Dp.Unspecified)
                .fillMaxWidth(),
            config = {
                direction(if (wide) FlexDirection.Row else FlexDirection.Column)
                justifyContent(if (wide) FlexJustifyContent.Center else FlexJustifyContent.Start)
                alignItems(if (wide) FlexAlignItems.Start else FlexAlignItems.Stretch)
                gap(ProfileSectionGap)
            },
        ) {
            val columnModifier = if (wide) {
                Modifier
                    .flex {
                        basis(0.5f)
                        grow(1f)
                        shrink(1f)
                    }
                    .widthIn(max = ProfileColumnMaxWidth)
            } else {
                Modifier.fillMaxWidth()
            }
            Column(modifier = columnModifier.testTag("profile_identity_column")) {
                identity()
            }
            Column(modifier = columnModifier.testTag("profile_menus_column")) {
                menus()
            }
        }
    }
}

@Composable
private fun ProfileIdentityCard(
    user: User,
    onProfile: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
) {
    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "profile_identity_container",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "profile_identity_content",
    )
    val idColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        onClick = rememberThrottleClick(onClick = onProfile),
        modifier = modifier
            .testTag("profile_identity_card")
            .semantics { this.selected = selected },
        shape = MaterialTheme.shapes.extraLarge,
        // 与设置分段卡片一致；双栏打开本人主页时切换为 M3 Expressive 选中容器角色。
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            UserAvatar(
                url = user.profileImageUrls.medium,
                modifier = Modifier.size(64.dp),
                onClick = onProfile,
                contentDescription = stringResource(RStrings.profile_view_homepage),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = user.name,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "ID: ${user.id}",
                    style = MaterialTheme.typography.labelMedium.tabularNumbers,
                    color = idColor,
                )
                Text(
                    text = stringResource(RStrings.profile_view_homepage),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

private data class ProfileMenuEntry(
    val label: StringResource,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val selected: Boolean = false,
    val supportingText: StringResource? = null,
    val trailingContent: (@Composable () -> Unit)? = null,
)

@Composable
private fun ProfileMenuGroup(entries: List<ProfileMenuEntry>) {
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        entries.forEachIndexed { index, entry ->
            val leadingTint = if (entry.selected) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
            SegmentedListItem(
                selected = entry.selected,
                onClick = rememberThrottleClick(onClick = entry.onClick),
                shapes = ListItemDefaults.segmentedShapes(index, entries.size),
                // 与设置分段卡片一致；双栏选中行使用 secondaryContainer / onSecondaryContainer。
                colors = ListItemDefaults.segmentedColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    selectedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    selectedLeadingContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    selectedSupportingContentColor = MaterialTheme.colorScheme.primary,
                    selectedTrailingContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
                modifier = Modifier.fillMaxWidth(),
                leadingContent = {
                    Icon(
                        imageVector = entry.icon,
                        contentDescription = null,
                        tint = leadingTint,
                    )
                },
                supportingContent = entry.supportingText?.let { text ->
                    { Text(stringResource(text), color = MaterialTheme.colorScheme.primary) }
                },
                trailingContent = entry.trailingContent,
            ) {
                Text(stringResource(entry.label))
            }
        }
    }
}

@Composable
private fun ProfileAppBar(currentTheme: String, onChangeTheme: (SettingTheme) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    TopAppBar(
        title = { Text(stringResource(RStrings.my)) },
        actions = {
            Box {
                IconButton(onClick = { expanded = true }, shapes = IconButtonDefaults.shapes()) {
                    Icon(
                        Icons.Rounded.Palette, contentDescription = stringResource(
                            themeOptions.entries.firstOrNull { it.key.name == currentTheme }?.value
                                ?: RStrings.theme_system
                        )
                    )
                }
                DropdownMenuPopup(expanded = expanded, onDismissRequest = { expanded = false }) {
                    DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                        themeOptions.entries.forEachIndexed { index, [theme, label] ->
                            val selected = currentTheme == theme.name
                            SelectableDropdownMenuItem(
                                selected = selected,
                                text = { Text(stringResource(label)) },
                                shapes = MenuDefaults.itemShape(index, themeOptions.size),
                                trailingContent = if (selected) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null) }
                                } else null,
                                onClick = {
                                    onChangeTheme(theme)
                                    expanded = false
                                },
                            )
                        }
                    }
                }
            }
        },
    )
}

@Composable
internal fun ProfileConnections(onFollowingClick: () -> Unit, onFollowersClick: () -> Unit) {
    Row(
        modifier = Modifier.height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ProfileConnectionButton(
            label = stringResource(RStrings.followed),
            icon = Icons.Rounded.HowToReg,
            onClick = onFollowingClick,
            modifier = Modifier.weight(1f),
        )
        ProfileConnectionButton(
            label = stringResource(RStrings.community_followers),
            icon = Icons.Rounded.People,
            onClick = onFollowersClick,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ProfileConnectionButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier
) {
    FilledTonalButton(
        onClick = rememberThrottleClick(onClick = onClick),
        modifier = modifier.fillMaxHeight().heightIn(min = 64.dp),
        shapes = ButtonDefaults.shapes(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(label, textAlign = TextAlign.Center)
        }
    }
}
