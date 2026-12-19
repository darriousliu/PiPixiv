package com.mrl.pixiv.manga

internal const val MANGA_SERIES_HEADER_KEY = "series_header"

/** 判断头部标题是否仍在视口内，标题未测量时沿用头部的可见状态。 */
internal fun isMangaSeriesHeaderTitleVisible(
    headerItemOffset: Int?,
    titleBottomInItem: Int?,
    viewportStartOffset: Int,
): Boolean {
    return headerItemOffset != null &&
        (titleBottomInItem == null || headerItemOffset + titleBottomInItem > viewportStartOffset)
}

/** 详情已加载、处于纵向流且头部标题离开视口时显示顶栏标题；宽屏双区左侧标题常驻，顶栏不重复显示。 */
internal fun shouldShowMangaSeriesTopBarTitle(
    hasDetail: Boolean,
    headerTitleVisible: Boolean,
    isWideLayout: Boolean = false,
): Boolean = !isWideLayout && hasDetail && !headerTitleVisible
