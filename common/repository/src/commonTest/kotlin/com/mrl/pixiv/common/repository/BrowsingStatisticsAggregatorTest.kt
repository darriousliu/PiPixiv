package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.data.Tag
import com.mrl.pixiv.common.datasource.local.AccountDatabaseProvider
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BrowsingStatisticsAggregatorTest {
    private val testTimeZone = TimeZone.of("Asia/Shanghai")

    private fun epochAt(year: Int, month: Int, day: Int, hour: Int = 12): Long =
        LocalDateTime(year, month, day, hour, 0).toInstant(testTimeZone).toEpochMilliseconds()

    @Test
    fun aggregateBundleSplitsRangesAndPreservesCrossMonthCurrentStreak() {
        val now = epochAt(2026, 12, 3, 18)
        val records = listOf(
            // 12 月 3 日（今日）：插画 + 小说
            HistoryWorkDigest(
                id = 105L,
                kind = StatisticsWorkKind.ILLUST,
                viewedAtMillis = epochAt(2026, 12, 3, 15),
                pageCount = 4,
                creatorId = 1L,
                creatorName = "藤原",
                creatorAvatarUrl = "https://img/1_new.png",
                tags = listOf(
                    Tag(name = "風景", translatedName = "风景"),
                    Tag(name = "オリジナル", translatedName = "原创"),
                ),
            ),
            HistoryWorkDigest(
                id = 201L,
                kind = StatisticsWorkKind.NOVEL,
                viewedAtMillis = epochAt(2026, 12, 3, 10),
                pageCount = 12,
                creatorId = 2L,
                creatorName = "司夏",
                creatorAvatarUrl = "https://img/2.png",
                tags = listOf(
                    Tag(name = "オリジナル", translatedName = ""),
                    Tag(name = "SF", translatedName = "科幻"),
                ),
            ),
            // 12 月 2 日：漫画
            HistoryWorkDigest(
                id = 104L,
                kind = StatisticsWorkKind.MANGA,
                viewedAtMillis = epochAt(2026, 12, 2, 21),
                pageCount = 18,
                creatorId = 1L,
                creatorName = "",
                creatorAvatarUrl = "",
                tags = listOf(Tag(name = "風景", translatedName = "")),
            ),
            // 12 月 1 日：动图
            HistoryWorkDigest(
                id = 103L,
                kind = StatisticsWorkKind.UGOIRA,
                viewedAtMillis = epochAt(2026, 12, 1, 20),
                pageCount = 1,
                creatorId = 3L,
                creatorName = "望月",
                creatorAvatarUrl = "https://img/3.png",
                tags = listOf(Tag(name = "風景", translatedName = "")),
            ),
            // 11 月 30 日（跨月连续活跃，不在当月，但在近 7 天内）
            HistoryWorkDigest(
                id = 102L,
                kind = StatisticsWorkKind.ILLUST,
                viewedAtMillis = epochAt(2026, 11, 30, 22),
                pageCount = 2,
                creatorId = 1L,
                creatorName = "藤原旧名",
                creatorAvatarUrl = "https://img/1_old.png",
                tags = listOf(Tag(name = "風景", translatedName = "旧译名")),
            ),
            // 10 月早期连续 5 天记录（验证历史最长连续天数 > 当前连续天数）
            *(10..14).map { day ->
                HistoryWorkDigest(
                    id = 500L + day,
                    kind = StatisticsWorkKind.ILLUST,
                    viewedAtMillis = epochAt(2026, 10, day),
                    pageCount = 1,
                    creatorId = 9L,
                    creatorName = "早期画师",
                    creatorAvatarUrl = "",
                    tags = listOf(Tag(name = "背景", translatedName = "背景")),
                )
            }.toTypedArray(),
        )

        val bundle = BrowsingStatisticsAggregator.aggregateBundle(
            records = records,
            nowMillis = now,
            timeZone = testTimeZone,
        )

        assertEquals(10, bundle.totalAllTimeWorks)

        // 当月（12 月 1..3 日共 4 件作品，但跨月当前连续活跃应保持 4 天：11/30..12/03）
        val month = bundle.currentMonth
        assertEquals(4, month.overview.totalWorks)
        assertEquals(3, month.overview.activeDays)
        assertEquals(4, month.overview.streakDays)
        assertEquals(35L, month.overview.totalPages)
        assertEquals(3, month.trend.points.size)
        assertEquals(listOf(1, 1, 2), month.trend.points.map { it.count })
        assertEquals(
            100,
            month.overview.illustPercent +
                month.overview.mangaPercent +
                month.overview.ugoiraPercent +
                month.overview.novelPercent,
        )

        // 近 7 天包含 11 月 30 日记录，共 5 件作品
        assertEquals(5, bundle.last7Days.overview.totalWorks)
        assertEquals(7, bundle.last7Days.trend.points.size)

        // 全部历史的最长连续活跃应取 10 月的 5 天
        assertEquals(5, bundle.allTime.overview.streakDays)
        assertTrue(bundle.allTime.overview.isLongestStreak)
        assertEquals(6, bundle.allTime.trend.points.size)

        // 常看画师与标签：优先保留最新快照昵称/译名，并按作品类型准确拆分标签筛选
        val topCreator = month.topCreators.first()
        assertEquals(1L, topCreator.userId)
        assertEquals("藤原", topCreator.name)
        assertEquals(2, topCreator.totalCount)
        assertEquals(1, topCreator.illustCount)
        assertEquals(1, topCreator.mangaCount)

        val topTagAll = month.tagsFor(StatisticsTagFilter.ALL).first()
        assertEquals("風景", topTagAll.tag.name)
        assertEquals("风景", topTagAll.tag.translatedName)
        assertEquals(3, topTagAll.totalCount)

        val novelOnlyTags = month.tagsFor(StatisticsTagFilter.NOVEL)
        assertEquals(listOf("SF", "オリジナル"), novelOnlyTags.map { it.tag.name }.sorted())
        assertEquals("原创", novelOnlyTags.first { it.tag.name == "オリジナル" }.tag.translatedName)
    }

    @Test
    fun decodeDigestDropsBrokenIdentityAndDegradesMissingFields() {
        val repo = BrowsingStatisticsRepository(AccountDatabaseProvider())

        // 实体主键与 JSON id 均无效时才丢弃记录
        assertNull(repo.decodeIllustDigest(0L, 1000L, """{"id":0,"title":"broken"}"""))
        assertNull(repo.decodeIllustDigest(10L, 1000L, """not-json"""))

        // 非标识字段缺失或异常时保留记录并安全降级
        val illust = repo.decodeIllustDigest(
            entityIllustId = 42L,
            viewedAtMillis = 2000L,
            illustJson = """{"type":"manga","page_count":0,"tags":[{"name":"  風景  "},{"name":" "}]}""",
        )
        assertEquals(42L, illust?.id)
        assertEquals(StatisticsWorkKind.MANGA, illust?.kind)
        assertEquals(1, illust?.pageCount)
        assertEquals(listOf("風景"), illust?.tags?.map { it.name })
    }
}
