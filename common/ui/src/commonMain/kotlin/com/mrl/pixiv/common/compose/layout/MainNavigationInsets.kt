package com.mrl.pixiv.common.compose.layout

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.takeOrElse

/** 浮动底栏提供含系统安全区的实测高度，固定底栏提供零；侧栏和独立页面使用系统导航栏。 */
val LocalMainNavigationBottomInset = compositionLocalOf { Dp.Unspecified }

@Composable
fun effectiveBottomBaseline(): Dp = LocalMainNavigationBottomInset.current.takeOrElse {
    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
}

/** 视口保留顶部与两侧安全区，列表和浮层分别处理底部。 */
@Composable
fun pageContentWindowInsets(): WindowInsets =
    ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)

/** 应用并消费 Scaffold 的顶部与左右留白，底部高度交给滚动内容。 */
@Composable
fun Modifier.pageViewportPadding(innerPadding: PaddingValues): Modifier {
    val direction = LocalLayoutDirection.current
    val viewportPadding = PaddingValues(
        start = innerPadding.calculateStartPadding(direction),
        top = innerPadding.calculateTopPadding(),
        end = innerPadding.calculateEndPadding(direction),
    )
    return padding(viewportPadding).consumeWindowInsets(viewportPadding)
}

val PageFabBottomSpacing = 16.dp
val PageFabSpacing = 12.dp
private val PageFabSize = 56.dp

/** 从同一底部基线计算列表尾距；浮层占位包含其底边距，不含基线。 */
fun Dp.fabContentBottomPadding(fabCount: Int = 0, overlayHeight: Dp = 0.dp): Dp {
    val fabTop = if (fabCount > 0) {
        PageFabBottomSpacing + PageFabSize * fabCount + PageFabSpacing * (fabCount - 1)
    } else {
        0.dp
    }
    return this + maxOf(fabTop, overlayHeight) + 16.dp
}
