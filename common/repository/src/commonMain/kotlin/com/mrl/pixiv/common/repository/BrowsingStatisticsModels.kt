package com.mrl.pixiv.common.repository

import androidx.compose.runtime.Immutable
import com.mrl.pixiv.common.data.Tag

/** 统计页顶部的时间窗口选项。 */
enum class StatisticsTimeRange {
    LAST_7_DAYS,
    CURRENT_MONTH,
    ALL,
}

/** 常看标签模块的作品类型筛选选项。 */
enum class StatisticsTagFilter {
    ALL,
    ILLUST_AND_MANGA,
    NOVEL,
}

/** 浏览历史作品的统计形态分类。 */
enum class StatisticsWorkKind {
    ILLUST,
    MANGA,
    UGOIRA,
    NOVEL,
}

/** 趋势图的时间分桶粒度。 */
enum class TrendBucketKind {
    DAY,
    MONTH,
}

/** 从浏览历史 JSON 提取的内存轻量摘要投影，避免重复反序列化完整作品快照。 */
@Immutable
data class HistoryWorkDigest(
    val id: Long,
    val kind: StatisticsWorkKind,
    val viewedAtMillis: Long,
    val pageCount: Int,
    val creatorId: Long,
    val creatorName: String,
    val creatorAvatarUrl: String,
    val tags: List<Tag>,
)

/** 浏览作品总览区的聚合指标与形态占比。 */
@Immutable
data class StatisticsOverview(
    val totalWorks: Int = 0,
    val illustCount: Int = 0,
    val mangaCount: Int = 0,
    val ugoiraCount: Int = 0,
    val novelCount: Int = 0,
    val illustPercent: Int = 0,
    val mangaPercent: Int = 0,
    val ugoiraPercent: Int = 0,
    val novelPercent: Int = 0,
    val streakDays: Int = 0,
    val isLongestStreak: Boolean = false,
    val activeDays: Int = 0,
    val totalPages: Long = 0L,
    val uniqueCreators: Int = 0,
)

/** 平滑浏览趋势图上的单个日期或月份节点。 */
@Immutable
data class StatisticsTrendPoint(
    val bucketKind: TrendBucketKind,
    val year: Int,
    val monthNumber: Int,
    val dayOfMonth: Int? = null,
    val count: Int = 0,
    val isToday: Boolean = false,
    val showAxisLabel: Boolean = false,
)

/** 浏览趋势区的完整序列与汇总指标。 */
@Immutable
data class StatisticsTrendSummary(
    val bucketKind: TrendBucketKind = TrendBucketKind.DAY,
    val points: List<StatisticsTrendPoint> = emptyList(),
    val averageCount: Double = 0.0,
    val peakCount: Int = 0,
    val peakIndex: Int = 0,
    val defaultSelectedIndex: Int = 0,
)

/** 常看画师排行项。 */
@Immutable
data class CreatorStatItem(
    val userId: Long,
    val name: String,
    val avatarUrl: String,
    val totalCount: Int,
    val illustCount: Int = 0,
    val mangaCount: Int = 0,
    val ugoiraCount: Int = 0,
    val novelCount: Int = 0,
)

/** 常看标签排行项。 */
@Immutable
data class TagStatItem(
    val tag: Tag,
    val totalCount: Int,
    val illustCount: Int = 0,
    val mangaCount: Int = 0,
    val ugoiraCount: Int = 0,
    val novelCount: Int = 0,
)

/** 单个时间窗口下的完整统计快照。 */
@Immutable
data class BrowsingStatisticsSnapshot(
    val range: StatisticsTimeRange = StatisticsTimeRange.CURRENT_MONTH,
    val overview: StatisticsOverview = StatisticsOverview(),
    val trend: StatisticsTrendSummary = StatisticsTrendSummary(),
    val topCreators: List<CreatorStatItem> = emptyList(),
    val topTagsAll: List<TagStatItem> = emptyList(),
    val topTagsIllustAndManga: List<TagStatItem> = emptyList(),
    val topTagsNovel: List<TagStatItem> = emptyList(),
) {
    fun tagsFor(filter: StatisticsTagFilter): List<TagStatItem> = when (filter) {
        StatisticsTagFilter.ALL -> topTagsAll
        StatisticsTagFilter.ILLUST_AND_MANGA -> topTagsIllustAndManga
        StatisticsTagFilter.NOVEL -> topTagsNovel
    }
}

/** 当前账号在三个时间窗口下的预聚合统计包。 */
@Immutable
data class BrowsingStatisticsBundle(
    val totalAllTimeWorks: Int = 0,
    val last7Days: BrowsingStatisticsSnapshot = BrowsingStatisticsSnapshot(range = StatisticsTimeRange.LAST_7_DAYS),
    val currentMonth: BrowsingStatisticsSnapshot = BrowsingStatisticsSnapshot(range = StatisticsTimeRange.CURRENT_MONTH),
    val allTime: BrowsingStatisticsSnapshot = BrowsingStatisticsSnapshot(range = StatisticsTimeRange.ALL),
) {
    fun snapshotFor(range: StatisticsTimeRange): BrowsingStatisticsSnapshot = when (range) {
        StatisticsTimeRange.LAST_7_DAYS -> last7Days
        StatisticsTimeRange.CURRENT_MONTH -> currentMonth
        StatisticsTimeRange.ALL -> allTime
    }
}
