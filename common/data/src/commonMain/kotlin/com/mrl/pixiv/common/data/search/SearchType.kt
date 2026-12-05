package com.mrl.pixiv.common.data.search

import com.mrl.pixiv.common.data.AppViewMode
import kotlinx.serialization.Serializable

/** 搜索对象：插画、小说或用户。 */
@Serializable
enum class SearchType {
    ILLUST,
    NOVEL,
    USER;

    /** 插画、小说对应的视图模式；用户搜索没有。 */
    val viewMode: AppViewMode?
        get() = when (this) {
            ILLUST -> AppViewMode.ILLUST
            NOVEL -> AppViewMode.NOVEL
            USER -> null
        }
}

fun AppViewMode.toSearchType(): SearchType = when (this) {
    AppViewMode.ILLUST -> SearchType.ILLUST
    AppViewMode.NOVEL -> SearchType.NOVEL
}
