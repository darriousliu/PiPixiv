package com.mrl.pixiv.common.compose.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.theme.groupContainer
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
 * 分段列表中的一段，按位置使用分段圆角，采用 [groupContainer] 底色且无阴影。
 * 内容之间按 [InfoGroupDefaults.ItemSpacing] 分隔。
 *
 * @param onClick 非空时整组可点击（带涟漪），为空时为静态容器
 * @param index 当前段的位置，从 0 开始
 * @param count 列表的总段数
 */
@Composable
fun InfoGroup(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    index: Int = 0,
    count: Int = 1,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = ListItemDefaults.segmentedShapes(index, count).shape
    val color = MaterialTheme.colorScheme.groupContainer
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
            content = body,
        )
    } else {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = color,
            content = body,
        )
    }
}

/**
 * 评论入口分组：评论图标、「查看评论」和评论数（为空时不显示），使用可点击的单段列表项。
 */
@Composable
fun CommentEntryGroup(
    count: Long?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SegmentedListItem(
        onClick = throttleClick(onClick = onClick),
        modifier = modifier.fillMaxWidth(),
        shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
        colors = ListItemDefaults.segmentedColors(
            containerColor = MaterialTheme.colorScheme.groupContainer,
        ),
        leadingContent = {
            Icon(
                Icons.AutoMirrored.Rounded.Comment,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = count?.let { commentCount ->
            {
                Text(
                    text = commentCount.toString(),
                    style = MaterialTheme.typography.labelLarge.tabularNumbers,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    ) {
        Text(stringResource(RStrings.view_comments))
    }
}
