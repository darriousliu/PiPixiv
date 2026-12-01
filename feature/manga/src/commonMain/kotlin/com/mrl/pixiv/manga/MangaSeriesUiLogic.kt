package com.mrl.pixiv.manga

internal const val MANGA_SERIES_HEADER_KEY = "series_header"

/** 判断头部标题是否仍在视口内，标题未测量时沿用头部的可见状态。 */
internal fun isMangaSeriesHeaderTitleVisible(
    headerItemOffset: Int?,
    titleBottomInItem: Int?,
    viewportStartOffset: Int,
): Boolean {
    if (headerItemOffset == null) return false
    return titleBottomInItem == null || headerItemOffset + titleBottomInItem > viewportStartOffset
}

/** 详情已加载且头部标题离开视口时显示顶栏标题。 */
internal fun shouldShowMangaSeriesTopBarTitle(hasDetail: Boolean, headerTitleVisible: Boolean): Boolean =
    hasDetail && !headerTitleVisible
