package com.mrl.pixiv.novel

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import com.mrl.pixiv.common.util.Platform
import com.mrl.pixiv.common.util.platform

@Composable
internal expect fun novelReaderContentInsets(): WindowInsets

@Composable
internal fun novelReaderScaffoldInsets(): WindowInsets {
    val insets = when (platform) {
        is Platform.Android -> novelReaderContentInsets().only(WindowInsetsSides.Horizontal)
        // 适配 iPhone 横屏的灵动岛。
        Platform.Apple.IPhoneOS -> ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Horizontal)
        else -> ScaffoldDefaults.contentWindowInsets.exclude(novelReaderContentInsets())
    }
    return insets.union(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
}

@Composable
internal fun Modifier.novelReaderViewportPadding(innerPadding: PaddingValues): Modifier {
    val direction = LocalLayoutDirection.current
    // 正文滚动时延伸到手势条下方，底部安全区单独留给浮层和列表文末。
    val viewportPadding = PaddingValues(
        start = innerPadding.calculateStartPadding(direction),
        top = innerPadding.calculateTopPadding(),
        end = innerPadding.calculateEndPadding(direction),
    )
    return padding(viewportPadding).consumeWindowInsets(viewportPadding)
}

internal fun PaddingValues.novelReaderToolbarBottomPadding(): Dp =
    calculateBottomPadding() + FloatingToolbarDefaults.ScreenOffset
