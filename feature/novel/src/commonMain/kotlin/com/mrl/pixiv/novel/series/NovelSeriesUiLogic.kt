package com.mrl.pixiv.novel.series

import com.mrl.pixiv.common.repository.NovelSeriesReadingProgress

internal const val SERIES_HEADER_KEY = "series_header"

/** 头部标题是否仍在列表视口内。偏移量为空表示头部已不在可见项中，头部可见时未测量的标题视为可见。 */
internal fun isSeriesHeaderTitleVisible(
    headerItemOffset: Int?,
    titleBottomInItem: Int?,
    viewportStartOffset: Int,
): Boolean {
    if (headerItemOffset == null) return false
    if (titleBottomInItem == null) return true
    return headerItemOffset + titleBottomInItem > viewportStartOffset
}

/** 详情已加载、处于纵向流且头部标题离开视口时显示顶栏标题；宽屏双区左侧标题常驻，顶栏不重复显示。 */
internal fun shouldShowSeriesTopBarTitle(
    hasDetail: Boolean,
    headerTitleVisible: Boolean,
    isWideLayout: Boolean = false,
): Boolean = !isWideLayout && hasDetail && !headerTitleVisible

/**
 * 头部加载后，只为未被过滤或屏蔽的章节提供继续阅读入口。
 * 在阅读器的目录弹层里，记录的章节就是正在读的这一章时不再提供入口。
 */
internal fun continueReadingTarget(
    lastRead: NovelSeriesReadingProgress?,
    hasDetail: Boolean,
    hiddenNovelIds: Set<Long>,
    isLastReadBlocked: Boolean,
    currentNovelId: Long? = null,
): NovelSeriesReadingProgress? =
    lastRead?.takeIf {
        hasDetail && !isLastReadBlocked && it.novelId !in hiddenNovelIds && it.novelId != currentNovelId
    }

/** 章节行上方的标记：正在读的章节优先，其次是上次阅读的章节。 */
internal enum class NovelSeriesChapterMark { Current, LastRead }

internal fun novelSeriesChapterMark(
    novelId: Long,
    currentNovelId: Long?,
    lastReadNovelId: Long?,
): NovelSeriesChapterMark? = when (novelId) {
    currentNovelId -> NovelSeriesChapterMark.Current
    lastReadNovelId -> NovelSeriesChapterMark.LastRead
    else -> null
}

/**
 * 目录弹层打开时要滚到的列表项，让当前章节上方露出前一章。
 * 当前章节是第一章或还没加载到时不滚动，返回 null。
 */
internal fun novelSeriesInitialScrollIndex(
    chapterIndex: Int,
    firstChapterItemIndex: Int,
): Int? = if (chapterIndex > 0) firstChapterItemIndex + chapterIndex - 1 else null

/** 列表加载完仍为空且有章节被过滤时，说明章节被屏蔽规则或 R18 设置隐藏。 */
internal fun shouldExplainHiddenChapters(refreshDone: Boolean, visibleCount: Int, hiddenCount: Int): Boolean =
    refreshDone && visibleCount == 0 && hiddenCount > 0
