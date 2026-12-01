package com.mrl.pixiv.common.compose.layout

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object SingleColumnWidths {
    val Form = 640.dp
    val NovelList = 720.dp
}

/** 在当前视口内水平居中，较窄的分栏仍占满栏宽。 */
fun Modifier.centeredColumnWidth(maxWidth: Dp): Modifier =
    fillMaxWidth().wrapContentWidth().widthIn(max = maxWidth).fillMaxWidth()
