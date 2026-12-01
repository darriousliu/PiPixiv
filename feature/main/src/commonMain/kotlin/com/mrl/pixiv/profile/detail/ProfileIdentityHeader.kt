package com.mrl.pixiv.profile.detail

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.PeopleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.theme.groupContainer
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.data.user.UserDetailResp
import com.mrl.pixiv.common.icons.Icons as ProjectIcons
import com.mrl.pixiv.common.icons.rounded.unfilled.Info
import com.mrl.pixiv.common.util.RDrawables
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.community_related_users
import com.mrl.pixiv.strings.copy_to_clipboard
import com.mrl.pixiv.strings.followed
import com.mrl.pixiv.strings.ic_profile_premium
import com.mrl.pixiv.strings.profile_more_info
import com.mrl.pixiv.strings.reading_manga_user_series
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

@Composable
internal fun ProfileIdentityHeader(
    userInfo: UserDetailResp,
    onFollowing: () -> Unit,
    onCopyId: () -> Unit,
    onMoreInfo: () -> Unit,
    onRelatedUsers: () -> Unit,
    onMangaSeries: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val hasDetails = remember(userInfo) { hasProfileDetails(userInfo) }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                SelectionContainer(Modifier.weight(1f, fill = false)) {
                    Text(userInfo.user.name, style = typography.titleLargeEmphasized)
                }
                if (userInfo.profile.isPremium) {
                    Image(vectorResource(RDrawables.ic_profile_premium), null, Modifier.size(20.dp))
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button, onClick = onFollowing),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = "${userInfo.profile.totalFollowUsers} ${stringResource(RStrings.followed)}",
                        style = typography.labelLarge.tabularNumbers,
                        color = colors.primary,
                    )
                }
                Row(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = stringResource(RStrings.copy_to_clipboard),
                            onClick = onCopyId,
                        ),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "ID: ${userInfo.user.id}",
                        style = typography.labelLarge.tabularNumbers,
                        color = colors.onSurfaceVariant,
                    )
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = colors.onSurfaceVariant,
                    )
                }
            }
        }
        val comment = remember(userInfo.user.comment) {
            profileCommentPreview(userInfo.user.comment)
        }
        if (comment.isNotEmpty()) {
            Text(
                text = comment,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        role = Role.Button,
                        onClickLabel = stringResource(RStrings.profile_more_info),
                        onClick = onMoreInfo,
                    ),
                style = typography.bodyMedium,
                color = colors.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ProfileDiscoveryActions(
            showMoreInfo = hasDetails,
            enabled = userInfo.user.id > 0,
            onMoreInfo = onMoreInfo,
            onRelatedUsers = onRelatedUsers,
            onMangaSeries = onMangaSeries,
        )
    }
}

@Composable
private fun ProfileDiscoveryActions(
    showMoreInfo: Boolean,
    enabled: Boolean,
    onMoreInfo: () -> Unit,
    onRelatedUsers: () -> Unit,
    onMangaSeries: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val count = if (showMoreInfo) 3 else 2
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        if (showMoreInfo) {
            ProfileDiscoveryRow(
                icon = ProjectIcons.Rounded.Info,
                label = stringResource(RStrings.profile_more_info),
                index = 0,
                count = count,
                enabled = true,
                onClick = onMoreInfo,
            )
        }
        ProfileDiscoveryRow(
            icon = Icons.AutoMirrored.Rounded.MenuBook,
            label = stringResource(RStrings.reading_manga_user_series),
            index = count - 2,
            count = count,
            enabled = enabled,
            onClick = onMangaSeries,
        )
        ProfileDiscoveryRow(
            icon = Icons.Rounded.PeopleOutline,
            label = stringResource(RStrings.community_related_users),
            index = count - 1,
            count = count,
            enabled = enabled,
            onClick = onRelatedUsers,
        )
    }
}

@Composable
private fun ProfileDiscoveryRow(
    icon: ImageVector,
    label: String,
    index: Int,
    count: Int,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index, count),
        modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
        enabled = enabled,
        leadingContent = { Icon(icon, contentDescription = null) },
        colors = ListItemDefaults.segmentedColors(
            containerColor = colors.groupContainer,
            leadingContentColor = colors.onSurfaceVariant,
        ),
    ) {
        Text(label)
    }
}
