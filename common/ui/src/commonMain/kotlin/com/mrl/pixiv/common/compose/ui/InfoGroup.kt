package com.mrl.pixiv.common.compose.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.theme.cardContainer
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.common.util.throttleClick
import com.mrl.pixiv.strings.view_comments
import org.jetbrains.compose.resources.stringResource

/** 信息分组的固定规格。 */
object InfoGroupDefaults {
    /** 分组内容与容器边缘的内边距。 */
    val ContentPadding: Dp = 16.dp

    /** 组内子项之间的垂直间距。 */
    val ItemSpacing: Dp = 14.dp
}

/**
 * 信息分组：28dp 圆角、[cardContainer] 底色、1dp 阴影，内容之间按 [InfoGroupDefaults.ItemSpacing] 分隔。
 *
 * @param onClick 非空时整组可点击（带涟漪），为空时只是静态容器
 */
@Composable
fun InfoGroup(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = MaterialTheme.shapes.extraLarge
    val color = MaterialTheme.colorScheme.cardContainer
    val body: @Composable () -> Unit = {
        Column(
            modifier = Modifier.padding(InfoGroupDefaults.ContentPadding),
            verticalArrangement = Arrangement.spacedBy(InfoGroupDefaults.ItemSpacing),
            content = content,
        )
    }
    if (onClick != null) {
        Surface(
            onClick = throttleClick(onClick = onClick),
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = color,
            shadowElevation = 1.dp,
            content = body,
        )
    } else {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = color,
            shadowElevation = 1.dp,
            content = body,
        )
    }
}

/**
 * 评论入口分组：评论图标、「查看评论」和评论数（为空时不显示），整组可点击，最小高度 56dp。
 */
@Composable
fun CommentEntryGroup(
    count: Long?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = throttleClick(onClick = onClick),
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.cardContainer,
        shadowElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier.heightIn(min = 56.dp).padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.Comment,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(RStrings.view_comments),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
            )
            if (count != null) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelLarge.tabularNumbers,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
