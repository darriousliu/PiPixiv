package com.mrl.pixiv.common.compose.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.follow
import com.mrl.pixiv.strings.followed
import org.jetbrains.compose.resources.stringResource

/** 全站统一的关注按钮，基于 [BinaryActionButton]，默认按内容自适应宽度。 */
@Composable
fun FollowButton(
    isFollowing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isUpdating: Boolean = false,
    enabled: Boolean = true,
) {
    BinaryActionButton(
        active = isFollowing,
        onClick = onClick,
        inactiveText = stringResource(RStrings.follow),
        activeText = stringResource(RStrings.followed),
        inactiveIcon = Icons.Rounded.PersonAdd,
        modifier = modifier,
        isUpdating = isUpdating,
        enabled = enabled,
    )
}
