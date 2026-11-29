package com.mrl.pixiv.profile.detail

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.PeopleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.unit.dp
import be.digitalia.compose.htmlconverter.htmlToAnnotatedString
import com.mrl.pixiv.common.compose.theme.groupContainer
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.compose.ui.FollowButton
import com.mrl.pixiv.common.data.user.UserDetailResp
import com.mrl.pixiv.common.util.RDrawables
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.community_related_users
import com.mrl.pixiv.strings.copy_to_clipboard
import com.mrl.pixiv.strings.followed
import com.mrl.pixiv.strings.ic_profile_premium
import com.mrl.pixiv.strings.reading_manga_user_series
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ProfileIdentityHeader(
    userInfo: UserDetailResp,
    isSelf: Boolean,
    isFollowing: Boolean,
    isUpdatingFollow: Boolean,
    onToggleFollow: () -> Unit,
    onFollowing: () -> Unit,
    onCopyId: () -> Unit,
    onRelatedUsers: () -> Unit,
    onMangaSeries: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SelectionContainer(Modifier.weight(1f, fill = false)) {
                Text(
                    userInfo.user.name,
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )
            }
            if (userInfo.profile.isPremium) {
                Image(vectorResource(RDrawables.ic_profile_premium), null, Modifier.size(20.dp))
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "${userInfo.profile.totalFollowUsers} ${stringResource(RStrings.followed)}",
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = onFollowing)
                    .padding(vertical = 14.dp, horizontal = 4.dp),
                style = MaterialTheme.typography.labelLarge.tabularNumbers,
                color = MaterialTheme.colorScheme.primary,
            )
            if (userInfo.user.id > 0 && !isSelf) {
                FollowButton(
                    isFollowing = isFollowing,
                    isUpdating = isUpdatingFollow,
                    onClick = onToggleFollow,
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            SelectionContainer {
                Text(
                    "ID: ${userInfo.user.id}",
                    style = MaterialTheme.typography.labelMedium.tabularNumbers,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onCopyId) {
                Icon(
                    Icons.Rounded.ContentCopy,
                    stringResource(RStrings.copy_to_clipboard),
                    Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (userInfo.user.comment.isNotBlank()) {
            val comment = remember(userInfo.user.comment) {
                htmlToAnnotatedString(userInfo.user.comment, compactMode = true)
            }
            SelectionContainer {
                Text(
                    comment,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        ProfileDiscoveryActions(
            enabled = userInfo.user.id > 0,
            onRelatedUsers = onRelatedUsers,
            onMangaSeries = onMangaSeries,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun ProfileDiscoveryActions(
    enabled: Boolean,
    onRelatedUsers: () -> Unit,
    onMangaSeries: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        ProfileDiscoveryRow(
            icon = Icons.AutoMirrored.Rounded.MenuBook,
            label = stringResource(RStrings.reading_manga_user_series),
            index = 0,
            enabled = enabled,
            onClick = onMangaSeries,
        )
        ProfileDiscoveryRow(
            icon = Icons.Rounded.PeopleOutline,
            label = stringResource(RStrings.community_related_users),
            index = 1,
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
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index, count = 2),
        modifier = Modifier.fillMaxWidth().semantics { role = Role.Button },
        enabled = enabled,
        leadingContent = { Icon(icon, contentDescription = null) },
        trailingContent = {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, Modifier.size(20.dp))
        },
        colors = ListItemDefaults.segmentedColors(
            containerColor = colors.groupContainer,
            leadingContentColor = colors.onSurfaceVariant,
            trailingContentColor = colors.onSurfaceVariant,
        ),
    ) {
        Text(label)
    }
}
