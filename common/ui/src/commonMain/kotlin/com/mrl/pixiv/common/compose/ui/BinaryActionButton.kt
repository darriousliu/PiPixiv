@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.mrl.pixiv.common.compose.ui

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.novel_watchlist_add
import com.mrl.pixiv.strings.novel_watchlist_added
import org.jetbrains.compose.resources.stringResource

/**
 * 二态动作按钮：未激活时用实心 [Button]（默认 primary），已激活时用 [OutlinedButton]（默认透明底加描边），
 * 两态都用组件默认的高度、内边距、字阶和颜色，切换时淡入淡出。
 *
 * 外层按固有宽度（`IntrinsicSize.Max`）测量、按钮本身 `fillMaxWidth`：默认时宽度等于较长文案撑出的宽度，
 * 调用方传入 [Modifier.fillMaxWidth] 时外层被撑满，两态按钮随之整宽。
 * 更新中以同尺寸的加载指示器替换图标，并禁用点击以防连点。
 */
@Composable
fun BinaryActionButton(
    active: Boolean,
    onClick: () -> Unit,
    inactiveText: String,
    activeText: String,
    inactiveIcon: ImageVector,
    modifier: Modifier = Modifier,
    activeIcon: ImageVector = Icons.Rounded.Check,
    isUpdating: Boolean = false,
    enabled: Boolean = true,
) {
    Crossfade(
        targetState = active,
        modifier = modifier.width(IntrinsicSize.Max),
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "BinaryActionButton",
    ) { isActive ->
        val content: @Composable RowScope.() -> Unit = {
            BinaryActionButtonContent(
                active = isActive,
                inactiveText = inactiveText,
                activeText = activeText,
                icon = if (isActive) activeIcon else inactiveIcon,
                isUpdating = isUpdating,
            )
        }
        if (isActive) {
            OutlinedButton(
                onClick = onClick,
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled && !isUpdating,
                shapes = ButtonDefaults.shapes(),
                content = content,
            )
        } else {
            Button(
                onClick = onClick,
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled && !isUpdating,
                shapes = ButtonDefaults.shapes(),
                content = content,
            )
        }
    }
}

/** 小说系列页和漫画系列页共用的追更按钮，系列页传入 [Modifier.fillMaxWidth] 整宽显示。 */
@Composable
fun SeriesWatchButton(
    isWatching: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isUpdating: Boolean = false,
    enabled: Boolean = true,
) {
    BinaryActionButton(
        active = isWatching,
        onClick = onClick,
        inactiveText = stringResource(RStrings.novel_watchlist_add),
        activeText = stringResource(RStrings.novel_watchlist_added),
        inactiveIcon = Icons.Rounded.Add,
        modifier = modifier,
        activeIcon = Icons.Rounded.Check,
        isUpdating = isUpdating,
        enabled = enabled,
    )
}

@Composable
private fun BinaryActionButtonContent(
    active: Boolean,
    inactiveText: String,
    activeText: String,
    icon: ImageVector,
    isUpdating: Boolean,
) {
    if (isUpdating) {
        LoadingIndicator(modifier = Modifier.size(18.dp))
    } else {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
    }
    Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
    Box(contentAlignment = Alignment.Center) {
        Text(text = inactiveText, modifier = if (active) Modifier.measureOnly() else Modifier)
        Text(text = activeText, modifier = if (active) Modifier else Modifier.measureOnly())
    }
}

/** 只参与测量，不绘制也不朗读，用来按较长的文案给按钮占位。 */
private fun Modifier.measureOnly(): Modifier = drawWithContent { }.clearAndSetSemantics { }
