package com.mrl.pixiv.common.compose.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.IllustGridSpacing
import com.mrl.pixiv.common.compose.theme.workCard
import com.mrl.pixiv.common.compose.theme.workCardInset
import com.mrl.pixiv.common.compose.ui.image.UserAvatar

/** 卡片上部最多展示的作品缩略图数量。 */
const val USER_PREVIEW_CARD_MAX_THUMBNAILS = 3

/**
 * 用户预览卡片：标准 ElevatedCard 独立内容卡片，整卡点击打开用户主页。
 *
 * 上部是最多 [USER_PREVIEW_CARD_MAX_THUMBNAILS] 张方形缩略图，贴卡片顶部、等宽、间隔 [IllustGridSpacing.Seamless]，
 * 不单独裁切，由卡片圆角裁切；不足三张时用同尺寸占位方块补齐，[thumbnailCount] 为 0 时不显示这一行。下部是头像、用户名和关注按钮。
 * 双栏模式下当右侧正在展示该用户主页时，通过 [selected] 切换为 M3 Expressive 选中容器与描边高亮。
 *
 * @param selected 是否处于双栏左栏选中态
 * @param thumbnailCount 缩略图数量，超过上限时按上限处理
 * @param thumbnail 第 index 张缩略图的内容，需要使用传入的 modifier（已含等宽与方形约束）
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
    selected: Boolean = false,
    isUpdatingFollow: Boolean = false,
    showFollowButton: Boolean = true,
    subtitle: String? = null,
    thumbnailCount: Int = 0,
    thumbnail: @Composable (index: Int, modifier: Modifier) -> Unit = { _, _ -> },
) {
    val cardShape = MaterialTheme.shapes.large
    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.workCard
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "user_preview_card_container",
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "user_preview_card_content",
    )
    val subtitleColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    ElevatedCard(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .semantics { this.selected = selected },
        shape = cardShape,
        colors = CardDefaults.elevatedCardColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
    ) {
        Column(
            modifier = if (selected) {
                Modifier
                    .fillMaxWidth()
                    .border(
                        width = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                        shape = cardShape,
                    )
            } else {
                Modifier.fillMaxWidth()
            },
        ) {
            val count = thumbnailCount.coerceIn(0, USER_PREVIEW_CARD_MAX_THUMBNAILS)
            if (count > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(IllustGridSpacing.Seamless),
                ) {
                    repeat(count) { index ->
                        thumbnail(
                            index,
                            Modifier
                                .weight(1f)
                                .aspectRatio(1f),
                        )
                    }
                    repeat(USER_PREVIEW_CARD_MAX_THUMBNAILS - count) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .background(MaterialTheme.colorScheme.workCardInset),
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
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
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = subtitleColor,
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
