package com.mrl.pixiv.common.compose.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.mrl.pixiv.common.compose.layout.PageFabSpacing

/**
 * 页面右下角浮动操作按钮列，回到顶部在上、模式切换在下。
 */
@Composable
fun PageFloatingActions(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(PageFabSpacing),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content,
    )
}
