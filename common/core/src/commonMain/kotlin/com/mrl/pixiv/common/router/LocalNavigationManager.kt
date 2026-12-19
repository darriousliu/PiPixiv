package com.mrl.pixiv.common.router

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.staticCompositionLocalOf
import org.koin.compose.koinInject

/** 由各个 NavEntry 提供，使页面事件始终保留发起该操作的导航条目身份。 */
val LocalNavigationManager = staticCompositionLocalOf<NavigationManager?> { null }

@Composable
fun currentNavigationManager(): NavigationManager =
    LocalNavigationManager.current ?: koinInject()

/** 将实时导航状态注册到宿主 SavedState，同时保持共享的 Koin 单例不被替换。 */
@Composable
fun rememberNavigationState(navigationManager: NavigationManager): NavigationManager {
    val saver = remember(navigationManager) {
        Saver<NavigationManager, String>(
            save = { encodeNavigationStateForPersistence(it.saveState()) },
            restore = { saved ->
                runCatching {
                    val snapshot = decodeNavigationStateSnapshot(saved) ?: return@runCatching null
                    navigationManager.restoreState(snapshot)
                    navigationManager
                }.getOrNull()
            },
        )
    }
    return rememberSaveable(navigationManager, saver = saver) { navigationManager }
}
