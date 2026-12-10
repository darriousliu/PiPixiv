package com.mrl.pixiv.common.repository

import com.mrl.pixiv.common.data.AiType
import com.mrl.pixiv.common.data.ImageUrls
import com.mrl.pixiv.common.data.Novel
import com.mrl.pixiv.common.data.Series
import com.mrl.pixiv.common.data.User
import com.mrl.pixiv.common.data.XRestrict
import com.mrl.pixiv.common.data.setting.AiTranslationConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NovelStoryBibleAndPreloadTest {
    @Test
    fun mergeStoryBibleTermsProtectsActiveProtagonistsWithLruEviction() {
        val existing = listOf(
            StoryBibleTerm(source = "主角A", target = "Protagonist A", category = "人名", lastUsedMillis = 10L),
            StoryBibleTerm(source = "路人B", target = "Extra B", category = "人名", lastUsedMillis = 50L),
        )
        val merged = mergeStoryBibleTerms(
            existing = existing,
            extracted = listOf(
                StoryBibleTerm(source = "新地名C", target = "Place C", category = "地名"),
            ),
            matchedSourceText = "本章里主角A再次登场。",
            nowMillis = 100L,
            maxTerms = 2,
        )

        assertEquals(listOf("主角A", "新地名C"), merged.map { it.source })
        assertEquals(100L, merged.first().lastUsedMillis)
    }

    @Test
    fun parseExtractedStoryBibleHandlesCodeFencesAndMalformedInput() {
        val parsed = parseExtractedStoryBible(
            """
            ```json
            {"terms":[{"source":"アリス","target":"爱丽丝","category":"人名"},{"source":"","target":"无效"}],"summary":"二人抵达王都。"}
            ```
            """.trimIndent(),
        )
        assertEquals(1, parsed.terms.size)
        assertEquals("アリス", parsed.terms.single().source)
        assertEquals("爱丽丝", parsed.terms.single().target)
        assertEquals("二人抵达王都。", parsed.summaryTail)

        val invalid = parseExtractedStoryBible("not json at all")
        assertTrue(invalid.terms.isEmpty())
        assertEquals("", invalid.summaryTail)
    }

    @Test
    fun storyBibleSwitchesDoNotInvalidateTranslationConfigFingerprint() {
        val base = AiTranslationConfig(
            model = "gpt-4o-mini",
            apiKey = "secret",
            enableStoryBibleExtraction = false,
            sequentialCoherenceMode = false,
        )
        val toggled = base.copy(
            enableStoryBibleExtraction = true,
            sequentialCoherenceMode = true,
        )
        assertEquals(buildNovelAiConfigFingerprint(base), buildNovelAiConfigFingerprint(toggled))
    }

    @Test
    fun chapterPreloadCacheEnforcesLruLimitAndAccountIsolation() {
        NovelChapterPreloadCache.clear()
        try {
            (1L..4L).forEach { id ->
                NovelChapterPreloadCache.put(
                    novelId = id,
                    chapter = PreloadedNovelChapter(novel = sampleNovel(id), novelTextResp = null),
                    userId = 100L,
                )
            }
            // 容量上限为 3，最早放入的 1L 已被淘汰
            assertNull(NovelChapterPreloadCache.get(1L, userId = 100L))
            assertNotNull(NovelChapterPreloadCache.get(2L, userId = 100L))
            assertNotNull(NovelChapterPreloadCache.get(4L, userId = 100L))

            // 切账号时立即隔离并清空旧账号缓存
            assertNull(NovelChapterPreloadCache.get(4L, userId = 200L))
            assertNull(NovelChapterPreloadCache.get(4L, userId = 100L))
        } finally {
            NovelChapterPreloadCache.clear()
        }
    }

    private fun sampleNovel(id: Long) = Novel(
        id = id,
        title = "Novel $id",
        caption = "",
        restrict = 0,
        xRestrict = XRestrict.Normal,
        isOriginal = true,
        imageUrls = ImageUrls(),
        createDate = "",
        tags = emptyList(),
        pageCount = 1,
        textLength = 10,
        user = User(id = 1, name = "Author"),
        series = Series(id = 0, title = ""),
        isBookmarked = false,
        totalBookmarks = 0,
        totalView = 0,
        visible = true,
        isMuted = false,
        isMypixivOnly = false,
        isXRestricted = false,
        novelAiType = AiType.NotAiGeneratedWork,
    )
}
