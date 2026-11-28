package com.mrl.pixiv

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.mrl.pixiv.common.compose.layout.LocalMainNavigationBottomInset
import com.mrl.pixiv.common.compose.ui.PageFloatingActions
import com.mrl.pixiv.common.compose.ui.ViewModeToggleButton
import com.mrl.pixiv.common.data.AppViewMode

@Composable
internal fun MainPageFloatingActions(
    currentMode: AppViewMode,
    onModeChange: (AppViewMode) -> Unit,
    modifier: Modifier = Modifier,
    backToTop: @Composable () -> Unit,
) {
    PageFloatingActions(
        modifier = modifier.padding(bottom = LocalMainNavigationBottomInset.current),
    ) {
        backToTop()
        ViewModeToggleButton(currentMode = currentMode, onModeChange = onModeChange)
    }
}
