package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.data.Tag
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.math.roundToInt
import kotlin.time.Instant

/**
 * 浏览统计的纯内存聚合器。
 *
 * 输入列表约定按 `viewedAtMillis` 降序排列，以便创作者昵称、头像和标签译名优先采用最近一次浏览的新快照。
 */
internal object BrowsingStatisticsAggregator {
    private const val MAX_RANKING_ITEMS = 5
    private const val ALL_TIME_MONTH_BUCKETS = 6
    private const val MAX_DAY_AXIS_TICKS = 5

    private data class DatedDigest(
        val digest: HistoryWorkDigest,
        val localDate: LocalDate?,
    )

    private class CreatorAccumulator(
        val userId: Long,
        var name: String,
        var avatarUrl: String,
        var lastViewedAtMillis: Long,
    ) {
        var illustCount: Int = 0
        var mangaCount: Int = 0
        var ugoiraCount: Int = 0
        var novelCount: Int = 0

        val totalCount: Int
            get() = illustCount + mangaCount + ugoiraCount + novelCount
    }

    private class TagAccumulator(
        val rawName: String,
        var translatedName: String,
        var lastViewedAtMillis: Long,
    ) {
        var illustCount: Int = 0
        var mangaCount: Int = 0
        var ugoiraCount: Int = 0
        var novelCount: Int = 0

        val visualCount: Int
            get() = illustCount + mangaCount + ugoiraCount

        val totalCount: Int
            get() = visualCount + novelCount
    }

    fun aggregateBundle(
        records: List<HistoryWorkDigest>,
        nowMillis: Long,
        timeZone: TimeZone = TimeZone.currentSystemDefault(),
        rankingLimit: Int = MAX_RANKING_ITEMS,
    ): BrowsingStatisticsBundle {
        val today = Instant.fromEpochMilliseconds(nowMillis).toLocalDateTime(timeZone).date
        val datedRecords = records.map { digest ->
            val date = if (digest.viewedAtMillis > 0L) {
                runCatching {
                    Instant.fromEpochMilliseconds(digest.viewedAtMillis)
                        .toLocalDateTime(timeZone)
                        .date
                }.getOrNull()
            } else {
                null
            }
            DatedDigest(digest = digest, localDate = date)
        }
        val allActiveEpochDays = datedRecords
            .mapNotNull { it.localDate?.toEpochDays() }
            .toSet()

        val currentStreak = computeCurrentStreak(allActiveEpochDays, today.toEpochDays())
        val longestStreak = computeLongestStreak(allActiveEpochDays)

        val sevenDaysStart = today.minus(6, DateTimeUnit.DAY)
        val monthStart = LocalDate(today.year, today.month.number, 1)

        val last7Records = datedRecords.filter { item ->
            val d = item.localDate ?: return@filter false
            d in sevenDaysStart..today
        }
        val monthRecords = datedRecords.filter { item ->
            val d = item.localDate ?: return@filter false
            d in monthStart..today
        }

        return BrowsingStatisticsBundle(
            totalAllTimeWorks = datedRecords.size,
            last7Days = buildSnapshot(
                range = StatisticsTimeRange.LAST_7_DAYS,
                filtered = last7Records,
                today = today,
                streakDays = currentStreak,
                isLongestStreak = false,
                rankingLimit = rankingLimit,
            ),
            currentMonth = buildSnapshot(
                range = StatisticsTimeRange.CURRENT_MONTH,
                filtered = monthRecords,
                today = today,
                streakDays = currentStreak,
                isLongestStreak = false,
                rankingLimit = rankingLimit,
            ),
            allTime = buildSnapshot(
                range = StatisticsTimeRange.ALL,
                filtered = datedRecords,
                today = today,
                streakDays = longestStreak,
                isLongestStreak = true,
                rankingLimit = rankingLimit,
            ),
        )
    }

    private fun buildSnapshot(
        range: StatisticsTimeRange,
        filtered: List<DatedDigest>,
        today: LocalDate,
        streakDays: Int,
        isLongestStreak: Boolean,
        rankingLimit: Int,
    ): BrowsingStatisticsSnapshot {
        var illustCount = 0
        var mangaCount = 0
        var ugoiraCount = 0
        var novelCount = 0
        var totalPages = 0L

        val activeDates = HashSet<LocalDate>()
        val creators = HashMap<Long, CreatorAccumulator>()
        val tags = HashMap<String, TagAccumulator>()

        for (entry in filtered) {
            val item = entry.digest
            entry.localDate?.let(activeDates::add)
            totalPages += item.pageCount.coerceAtLeast(1).toLong()

            when (item.kind) {
                StatisticsWorkKind.ILLUST -> illustCount++
                StatisticsWorkKind.MANGA -> mangaCount++
                StatisticsWorkKind.UGOIRA -> ugoiraCount++
                StatisticsWorkKind.NOVEL -> novelCount++
            }

            if (item.creatorId > 0L) {
                val acc = creators.getOrPut(item.creatorId) {
                    CreatorAccumulator(
                        userId = item.creatorId,
                        name = item.creatorName,
                        avatarUrl = item.creatorAvatarUrl,
                        lastViewedAtMillis = item.viewedAtMillis,
                    )
                }
                if (acc.name.isBlank() && item.creatorName.isNotBlank()) {
                    acc.name = item.creatorName
                }
                if (acc.avatarUrl.isBlank() && item.creatorAvatarUrl.isNotBlank()) {
                    acc.avatarUrl = item.creatorAvatarUrl
                }
                if (item.viewedAtMillis > acc.lastViewedAtMillis) {
                    acc.lastViewedAtMillis = item.viewedAtMillis
                }
                when (item.kind) {
                    StatisticsWorkKind.ILLUST -> acc.illustCount++
                    StatisticsWorkKind.MANGA -> acc.mangaCount++
                    StatisticsWorkKind.UGOIRA -> acc.ugoiraCount++
                    StatisticsWorkKind.NOVEL -> acc.novelCount++
                }
            }

            if (item.tags.isNotEmpty()) {
                val seenInWork = HashSet<String>(item.tags.size)
                for (tag in item.tags) {
                    val raw = tag.name.trim()
                    if (raw.isEmpty() || !seenInWork.add(raw)) continue
                    val acc = tags.getOrPut(raw) {
                        TagAccumulator(
                            rawName = raw,
                            translatedName = tag.translatedName.trim(),
                            lastViewedAtMillis = item.viewedAtMillis,
                        )
                    }
                    if (acc.translatedName.isEmpty() && tag.translatedName.isNotBlank()) {
                        acc.translatedName = tag.translatedName.trim()
                    }
                    if (item.viewedAtMillis > acc.lastViewedAtMillis) {
                        acc.lastViewedAtMillis = item.viewedAtMillis
                    }
                    when (item.kind) {
                        StatisticsWorkKind.ILLUST -> acc.illustCount++
                        StatisticsWorkKind.MANGA -> acc.mangaCount++
                        StatisticsWorkKind.UGOIRA -> acc.ugoiraCount++
                        StatisticsWorkKind.NOVEL -> acc.novelCount++
                    }
                }
            }
        }

        val totalWorks = filtered.size
        val percentages = allocatePercentages(
            intArrayOf(illustCount, mangaCount, ugoiraCount, novelCount)
        )

        val overview = StatisticsOverview(
            totalWorks = totalWorks,
            illustCount = illustCount,
            mangaCount = mangaCount,
            ugoiraCount = ugoiraCount,
            novelCount = novelCount,
            illustPercent = percentages[0],
            mangaPercent = percentages[1],
            ugoiraPercent = percentages[2],
            novelPercent = percentages[3],
            streakDays = if (totalWorks > 0) streakDays else 0,
            isLongestStreak = isLongestStreak,
            activeDays = activeDates.size,
            totalPages = totalPages,
            uniqueCreators = creators.size,
        )

        val trend = buildTrendSummary(range = range, filtered = filtered, today = today)

        val topCreators = creators.values
            .sortedWith(
                compareByDescending<CreatorAccumulator> { it.totalCount }
                    .thenByDescending { it.lastViewedAtMillis }
                    .thenBy { it.userId }
            )
            .take(rankingLimit)
            .map { acc ->
                CreatorStatItem(
                    userId = acc.userId,
                    name = acc.name.ifBlank { acc.userId.toString() },
                    avatarUrl = acc.avatarUrl,
                    totalCount = acc.totalCount,
                    illustCount = acc.illustCount,
                    mangaCount = acc.mangaCount,
                    ugoiraCount = acc.ugoiraCount,
                    novelCount = acc.novelCount,
                )
            }

        val topTagsAll = tags.values
            .filter { it.totalCount > 0 }
            .sortedWith(
                compareByDescending<TagAccumulator> { it.totalCount }
                    .thenByDescending { it.lastViewedAtMillis }
                    .thenBy { it.rawName }
            )
            .take(rankingLimit)
            .map { acc ->
                TagStatItem(
                    tag = Tag(name = acc.rawName, translatedName = acc.translatedName),
                    totalCount = acc.totalCount,
                    illustCount = acc.illustCount,
                    mangaCount = acc.mangaCount,
                    ugoiraCount = acc.ugoiraCount,
                    novelCount = acc.novelCount,
                )
            }

        val topTagsVisual = tags.values
            .filter { it.visualCount > 0 }
            .sortedWith(
                compareByDescending<TagAccumulator> { it.visualCount }
                    .thenByDescending { it.lastViewedAtMillis }
                    .thenBy { it.rawName }
            )
            .take(rankingLimit)
            .map { acc ->
                TagStatItem(
                    tag = Tag(name = acc.rawName, translatedName = acc.translatedName),
                    totalCount = acc.visualCount,
                    illustCount = acc.illustCount,
                    mangaCount = acc.mangaCount,
                    ugoiraCount = acc.ugoiraCount,
                    novelCount = 0,
                )
            }

        val topTagsNovel = tags.values
            .filter { it.novelCount > 0 }
            .sortedWith(
                compareByDescending<TagAccumulator> { it.novelCount }
                    .thenByDescending { it.lastViewedAtMillis }
                    .thenBy { it.rawName }
            )
            .take(rankingLimit)
            .map { acc ->
                TagStatItem(
                    tag = Tag(name = acc.rawName, translatedName = acc.translatedName),
                    totalCount = acc.novelCount,
                    illustCount = 0,
                    mangaCount = 0,
                    ugoiraCount = 0,
                    novelCount = acc.novelCount,
                )
            }

        return BrowsingStatisticsSnapshot(
            range = range,
            overview = overview,
            trend = trend,
            topCreators = topCreators,
            topTagsAll = topTagsAll,
            topTagsIllustAndManga = topTagsVisual,
            topTagsNovel = topTagsNovel,
        )
    }

    private fun buildTrendSummary(
        range: StatisticsTimeRange,
        filtered: List<DatedDigest>,
        today: LocalDate,
    ): StatisticsTrendSummary = when (range) {
        StatisticsTimeRange.LAST_7_DAYS -> {
            val startDate = today.minus(6, DateTimeUnit.DAY)
            buildDailyTrend(
                filtered = filtered,
                startDate = startDate,
                dayCount = 7,
                today = today,
                tickIndices = setOf(0, 2, 4, 6),
            )
        }

        StatisticsTimeRange.CURRENT_MONTH -> {
            val startDate = LocalDate(today.year, today.month.number, 1)
            val dayCount = today.day
            buildDailyTrend(
                filtered = filtered,
                startDate = startDate,
                dayCount = dayCount,
                today = today,
                tickIndices = selectEvenTickIndices(dayCount, MAX_DAY_AXIS_TICKS),
            )
        }

        StatisticsTimeRange.ALL -> buildMonthlyTrend(filtered = filtered, today = today)
    }

    private fun buildDailyTrend(
        filtered: List<DatedDigest>,
        startDate: LocalDate,
        dayCount: Int,
        today: LocalDate,
        tickIndices: Set<Int>,
    ): StatisticsTrendSummary {
        val countsByDate = HashMap<LocalDate, Int>(dayCount)
        for (entry in filtered) {
            val date = entry.localDate ?: continue
            countsByDate[date] = (countsByDate[date] ?: 0) + 1
        }

        val points = ArrayList<StatisticsTrendPoint>(dayCount)
        var cursor = startDate
        var totalInWindow = 0
        for (index in 0 until dayCount) {
            val count = countsByDate[cursor] ?: 0
            totalInWindow += count
            points += StatisticsTrendPoint(
                bucketKind = TrendBucketKind.DAY,
                year = cursor.year,
                monthNumber = cursor.month.number,
                dayOfMonth = cursor.day,
                count = count,
                isToday = cursor == today,
                showAxisLabel = index in tickIndices,
            )
            cursor = cursor.plus(1, DateTimeUnit.DAY)
        }

        return summarizePoints(
            bucketKind = TrendBucketKind.DAY,
            points = points,
            totalInBuckets = totalInWindow,
        )
    }

    private fun buildMonthlyTrend(
        filtered: List<DatedDigest>,
        today: LocalDate,
    ): StatisticsTrendSummary {
        val currentMonthStart = LocalDate(today.year, today.month.number, 1)
        val firstMonthStart = currentMonthStart.minus(ALL_TIME_MONTH_BUCKETS - 1, DateTimeUnit.MONTH)

        val countsByYearMonth = HashMap<Int, Int>(ALL_TIME_MONTH_BUCKETS)
        for (entry in filtered) {
            val date = entry.localDate ?: continue
            if (date < firstMonthStart || date > today) continue
            val key = date.year * 12 + (date.month.number - 1)
            countsByYearMonth[key] = (countsByYearMonth[key] ?: 0) + 1
        }

        val points = ArrayList<StatisticsTrendPoint>(ALL_TIME_MONTH_BUCKETS)
        var cursor = firstMonthStart
        var totalInWindow = 0
        for (index in 0 until ALL_TIME_MONTH_BUCKETS) {
            val key = cursor.year * 12 + (cursor.month.number - 1)
            val count = countsByYearMonth[key] ?: 0
            totalInWindow += count
            points += StatisticsTrendPoint(
                bucketKind = TrendBucketKind.MONTH,
                year = cursor.year,
                monthNumber = cursor.month.number,
                dayOfMonth = null,
                count = count,
                isToday = index == ALL_TIME_MONTH_BUCKETS - 1,
                showAxisLabel = true,
            )
            cursor = cursor.plus(1, DateTimeUnit.MONTH)
        }

        return summarizePoints(
            bucketKind = TrendBucketKind.MONTH,
            points = points,
            totalInBuckets = totalInWindow,
        )
    }

    private fun summarizePoints(
        bucketKind: TrendBucketKind,
        points: List<StatisticsTrendPoint>,
        totalInBuckets: Int,
    ): StatisticsTrendSummary {
        if (points.isEmpty()) {
            return StatisticsTrendSummary(bucketKind = bucketKind)
        }
        val peakCount = points.maxOf { it.count }
        val peakIndex = if (peakCount > 0) {
            points.indexOfLast { it.count == peakCount }
        } else {
            points.lastIndex
        }
        return StatisticsTrendSummary(
            bucketKind = bucketKind,
            points = points,
            averageCount = totalInBuckets.toDouble() / points.size.toDouble(),
            peakCount = peakCount,
            peakIndex = peakIndex,
            defaultSelectedIndex = peakIndex,
        )
    }

    /** 按均匀步长选取不超过 [maxTicks] 个刻度索引，避免月末日期与倒数第二刻度重叠。 */
    internal fun selectEvenTickIndices(totalPoints: Int, maxTicks: Int): Set<Int> {
        if (totalPoints <= 0) return emptySet()
        if (totalPoints <= maxTicks) return (0 until totalPoints).toSet()
        val result = LinkedHashSet<Int>(maxTicks)
        for (k in 0 until maxTicks) {
            val idx = (k.toDouble() * (totalPoints - 1).toDouble() / (maxTicks - 1).toDouble())
                .roundToInt()
                .coerceIn(0, totalPoints - 1)
            result.add(idx)
        }
        return result
    }

    /** 最大余额法分配整数百分比，确保总和恒为 100（总数为 0 时全为 0）。 */
    internal fun allocatePercentages(counts: IntArray): IntArray {
        val total = counts.sum()
        val result = IntArray(counts.size)
        if (total <= 0) return result

        val remainders = DoubleArray(counts.size)
        var allocated = 0
        for (i in counts.indices) {
            val exact = counts[i].toDouble() * 100.0 / total.toDouble()
            val floor = exact.toInt()
            result[i] = floor
            remainders[i] = exact - floor.toDouble()
            allocated += floor
        }
        var leftover = 100 - allocated
        if (leftover > 0) {
            val order = counts.indices.sortedWith(
                compareByDescending<Int> { remainders[it] }
                    .thenByDescending { counts[it] }
                    .thenBy { it }
            )
            for (idx in order) {
                if (leftover <= 0) break
                result[idx]++
                leftover--
            }
        }
        return result
    }

    /** 计算截至今天（若今天尚未浏览则截至昨天）的当前连续活跃天数。 */
    internal fun computeCurrentStreak(activeEpochDays: Set<Long>, todayEpochDay: Long): Int {
        if (activeEpochDays.isEmpty()) return 0
        var cursor = when {
            todayEpochDay in activeEpochDays -> todayEpochDay
            (todayEpochDay - 1L) in activeEpochDays -> todayEpochDay - 1L
            else -> return 0
        }
        var streak = 0
        while (cursor in activeEpochDays) {
            streak++
            cursor--
        }
        return streak
    }

    /** 计算全部活跃日期中的历史最长连续活跃天数。 */
    internal fun computeLongestStreak(activeEpochDays: Set<Long>): Int {
        if (activeEpochDays.isEmpty()) return 0
        val sorted = activeEpochDays.toLongArray().apply { sort() }
        var longest = 1
        var current = 1
        for (i in 1 until sorted.size) {
            if (sorted[i] == sorted[i - 1] + 1L) {
                current++
                if (current > longest) longest = current
            } else {
                current = 1
            }
        }
        return longest
    }
}
