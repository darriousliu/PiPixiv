package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.data.Novel
import com.mrl.pixiv.common.data.novel.NovelTextResp
import com.mrl.pixiv.common.mmkv.AccountStore
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/** 后台预载的下一话小说详情与正文快照。 */
data class PreloadedNovelChapter(
    val novel: Novel,
    val novelTextResp: NovelTextResp?,
)

/**
 * 系列连载下一话的有界内存预载缓存（G-16）。
 * 按当前登录账号隔离，切账号或超出容量上限时自动清理。
 */
object NovelChapterPreloadCache {
    private const val MAX_ENTRIES = 3

    private val lock = SynchronizedObject()
    private var ownerUserId: Long = 0L
    private val entries = LinkedHashMap<Long, PreloadedNovelChapter>()

    fun get(novelId: Long, userId: Long = AccountStore.activeUserId): PreloadedNovelChapter? =
        synchronized(lock) {
            if (userId != ownerUserId) {
                entries.clear()
                ownerUserId = userId
                return null
            }
            entries.remove(novelId)?.also { entries[novelId] = it }
        }

    fun contains(novelId: Long, userId: Long = AccountStore.activeUserId): Boolean =
        synchronized(lock) {
            userId == ownerUserId && novelId in entries
        }

    fun put(
        novelId: Long,
        chapter: PreloadedNovelChapter,
        userId: Long = AccountStore.activeUserId,
    ) = synchronized(lock) {
        if (userId != ownerUserId) {
            entries.clear()
            ownerUserId = userId
        }
        entries.remove(novelId)
        entries[novelId] = chapter
        while (entries.size > MAX_ENTRIES) {
            entries.remove(entries.keys.first())
        }
    }

    fun clear() = synchronized(lock) {
        entries.clear()
        ownerUserId = 0L
    }
}
