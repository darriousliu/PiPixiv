package com.mrl.pixiv.common.compose.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.IllustGridSpacing
import com.mrl.pixiv.common.compose.theme.workCardColors
import com.mrl.pixiv.common.compose.theme.workCardInset
import com.mrl.pixiv.common.compose.ui.image.UserAvatar

/** 卡片上部最多展示的作品缩略图数量。 */
const val USER_PREVIEW_CARD_MAX_THUMBNAILS = 3

/**
 * 用户预览卡片：标准 ElevatedCard 独立内容卡片，整卡点击打开用户主页。
 *
 * 上部是最多 [USER_PREVIEW_CARD_MAX_THUMBNAILS] 张方形缩略图，贴卡片顶部、等宽、间隔 [IllustGridSpacing.Seamless]，
 * 不单独裁切，由卡片圆角裁切；不足三张时用同尺寸占位方块补齐，[thumbnailCount] 为 0 时不显示这一行。下部是头像、用户名和关注按钮。
 *
 * @param thumbnailCount 缩略图数量，超过上限时按上限处理
 * @param thumbnail 第 [index] 张缩略图的内容，需要使用传入的 modifier（已含等宽与方形约束）
 * @param subtitle 用户名下方的次要文字（例如账号），为空时不显示
 * @param showFollowButton 是否显示关注按钮（例如用户本人不显示）
 */
@Composable
fun UserPreviewCard(
    userName: String,
    userAvatar: String,
    isFollowed: Boolean,
    onClick: () -> Unit,
    onFollowClick: () -> Unit,
    modifier: Modifier = Modifier,
    isUpdatingFollow: Boolean = false,
    showFollowButton: Boolean = true,
    subtitle: String? = null,
    thumbnailCount: Int = 0,
    thumbnail: @Composable (index: Int, modifier: Modifier) -> Unit = { _, _ -> },
) {
    ElevatedCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = workCardColors(),
    ) {
        Column {
            val count = thumbnailCount.coerceIn(0, USER_PREVIEW_CARD_MAX_THUMBNAILS)
            if (count > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(IllustGridSpacing.Seamless),
                ) {
                    repeat(count) { index ->
                        thumbnail(index, Modifier.weight(1f).aspectRatio(1f))
                    }
                    repeat(USER_PREVIEW_CARD_MAX_THUMBNAILS - count) {
                        Box(
                            Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .background(MaterialTheme.colorScheme.workCardInset)
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                UserAvatar(
                    url = userAvatar,
                    modifier = Modifier.size(40.dp),
                    onClick = onClick,
                    placeholderColor = MaterialTheme.colorScheme.workCardInset,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = userName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (showFollowButton) {
                    FollowButton(
                        isFollowing = isFollowed,
                        isUpdating = isUpdatingFollow,
                        onClick = onFollowClick,
                    )
                }
            }
        }
    }
}
