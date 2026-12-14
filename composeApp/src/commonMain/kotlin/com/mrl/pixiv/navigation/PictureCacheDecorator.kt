package com.mrl.pixiv.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.navigation3.runtime.NavEntryDecorator
import com.mrl.pixiv.common.repository.IllustCacheRepo
import com.mrl.pixiv.common.router.Destination
import com.mrl.pixiv.common.router.NavigationManager
import com.mrl.pixiv.common.router.NavigationRecord

/** 仅在被移除的作品详情条目彻底完成退场动画后释放对应的内存图片列表缓存。 */
@Composable
internal fun rememberPictureCacheDecorator(
    navigationManager: NavigationManager,
): NavEntryDecorator<NavigationRecord> {
    return remember(navigationManager) {
        val cacheKeys = mutableMapOf<Any, String>()
        NavEntryDecorator(
            onPop = { key ->
                // 刚打开尚未完成首帧组合即被弹出的作品条目同样可通过 contentKey 回收缓存。
                val cacheKey = cacheKeys.remove(key) ?: key as? String
                if (cacheKey != null) {
                    val stillUsed = navigationManager.backStack.any {
                        (it.destination as? Destination.Picture)?.cacheKey == cacheKey
                    } || cacheKey in cacheKeys.values
                    if (!stillUsed) IllustCacheRepo.removeList(cacheKey)
                }
            },
        ) { entry ->
            val cacheKey = (entry.record.destination as? Destination.Picture)?.cacheKey
            if (cacheKey != null) {
                val contentKey = entry.contentKey
                SideEffect {
                    cacheKeys[contentKey] = cacheKey
                }
            }
            entry.Content()
        }
    }
}
