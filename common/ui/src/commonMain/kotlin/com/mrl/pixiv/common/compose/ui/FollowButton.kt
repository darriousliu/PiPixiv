@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.mrl.pixiv.common.compose.ui

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.follow
import com.mrl.pixiv.strings.followed
import org.jetbrains.compose.resources.stringResource

/**
 * 全站统一的关注按钮。
 *
 * 未关注用实心 [Button]（默认 primary），已关注用 [OutlinedButton]（默认透明底加描边），
 * 两态都用组件默认的高度、内边距、字阶和颜色。文字区按较长的一种文案占位，切换时按钮不跳宽；
 * 请求中图标换成同尺寸的加载指示器并禁用点击，防止连点。
 */
@Composable
fun FollowButton(
    isFollowing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isUpdating: Boolean = false,
    enabled: Boolean = true,
) {
    Crossfade(
        targetState = isFollowing,
        modifier = modifier,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "FollowButton",
    ) { following ->
        if (following) {
            OutlinedButton(
                onClick = onClick,
                enabled = enabled && !isUpdating,
                shapes = ButtonDefaults.shapes(),
            ) {
                FollowButtonContent(isFollowing = true, isUpdating = isUpdating)
            }
        } else {
            Button(
                onClick = onClick,
                enabled = enabled && !isUpdating,
                shapes = ButtonDefaults.shapes(),
            ) {
                FollowButtonContent(isFollowing = false, isUpdating = isUpdating)
            }
        }
    }
}

@Composable
private fun FollowButtonContent(isFollowing: Boolean, isUpdating: Boolean) {
    if (isUpdating) {
        LoadingIndicator(modifier = Modifier.size(18.dp))
    } else {
        Icon(
            imageVector = if (isFollowing) Icons.Rounded.Check else Icons.Rounded.PersonAdd,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
    }
    Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
    Box(contentAlignment = Alignment.Center) {
        val follow = stringResource(RStrings.follow)
        val followed = stringResource(RStrings.followed)
        Text(text = follow, modifier = if (isFollowing) Modifier.measureOnly() else Modifier)
        Text(text = followed, modifier = if (isFollowing) Modifier else Modifier.measureOnly())
    }
}

/** 只参与测量，不绘制也不朗读，用来按较长的文案给按钮占位。 */
private fun Modifier.measureOnly(): Modifier = drawWithContent { }.clearAndSetSemantics { }
