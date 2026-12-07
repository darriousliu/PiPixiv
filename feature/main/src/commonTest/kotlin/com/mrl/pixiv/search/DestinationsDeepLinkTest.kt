package com.mrl.pixiv.search

import com.mrl.pixiv.common.router.Destination
import com.mrl.pixiv.common.router.DestinationsDeepLink
import com.mrl.pixiv.common.router.PixivLinkTarget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DestinationsDeepLinkTest {
    @Test
    fun findsPixivLinksInsideSharedTextInSourceOrder() {
        val text = """
            Artwork https://www.pixiv.net/en/artworks/12345,
            novel https://www.pixiv.net/novel/show.php?id=67890
            user https://pixiv.net/users/24680.
        """.trimIndent()

        assertEquals(
            listOf(
                PixivLinkTarget.Illust(12345),
                PixivLinkTarget.Novel(67890),
                PixivLinkTarget.User(24680),
            ),
            DestinationsDeepLink.findLinks(text),
        )
    }

    @Test
    fun ignoresInvalidHostsAndIds() {
        val text = """
            https://www.pixiv.net.evil.example/artworks/123
            https://www.pixiv.net/artworks/0
            https://example.com/users/456
        """.trimIndent()

        assertEquals(emptyList(), DestinationsDeepLink.findLinks(text))
    }

    @Test
    fun removesDuplicateTargets() {
        val text = """
            https://www.pixiv.net/artworks/123
            https://pixiv.me/artworks/123
        """.trimIndent()

        assertEquals(
            listOf(PixivLinkTarget.Illust(123)),
            DestinationsDeepLink.findLinks(text),
        )
    }

    @Test
    fun resolvesSingleAppAndWebLinks() {
        assertEquals(PixivLinkTarget.Illust(123), DestinationsDeepLink.resolve("pixiv://illusts/123"))
        assertEquals(PixivLinkTarget.Novel(456), DestinationsDeepLink.resolve("PIXIV://NOVELS/456/"))
        assertEquals(PixivLinkTarget.User(789), DestinationsDeepLink.resolve("pixiv://users/789"))
        assertEquals(PixivLinkTarget.Illust(7), DestinationsDeepLink.resolve("https://www.pixiv.net/en/artworks/7"))
        assertEquals(
            PixivLinkTarget.Illust(7),
            DestinationsDeepLink.resolve("http://www.pixiv.net/member_illust.php?mode=medium&illust_id=7"),
        )
        assertEquals(PixivLinkTarget.Novel(9), DestinationsDeepLink.resolve("https://pixiv.net/novel/show.php?id=9"))

        assertNull(DestinationsDeepLink.resolve("https://www.pixiv.net/info.php?id=100"))
        assertNull(DestinationsDeepLink.resolve("https://example.com/artworks/7"))
        assertNull(DestinationsDeepLink.resolve("pixiv://novels/1/extra"))
    }

    @Test
    fun resolvesNovelAppLinkTranslationLanguage() {
        val target = DestinationsDeepLink.resolve("pixiv://novels/123?translation=zh-CN")

        assertEquals(PixivLinkTarget.Novel(123, "zh-CN"), target)
        assertEquals(Destination.NovelDetail(123, translationTargetLanguage = "zh-CN"), target?.toDestination())
        assertEquals(
            target,
            DestinationsDeepLink.resolve("pixiv://novel/123?translation=%20zh-CN%20"),
        )
        assertEquals(
            Destination.NovelDetail(123),
            DestinationsDeepLink.resolve("pixiv://novels/123")?.toDestination(),
        )
        assertEquals(
            PixivLinkTarget.Novel(123),
            DestinationsDeepLink.resolve("pixiv://novels/123?translation=%20"),
        )
    }
}
