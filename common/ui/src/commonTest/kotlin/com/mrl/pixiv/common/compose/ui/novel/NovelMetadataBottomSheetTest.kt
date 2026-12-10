package com.mrl.pixiv.common.compose.ui.novel

import com.mrl.pixiv.common.compose.ui.extractExternalLinkHost
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NovelMetadataBottomSheetTest {
    @Test
    fun validSeriesIdAcceptsOnlyPositiveValues() {
        assertEquals(42L, validNovelSeriesId(42L))
        assertNull(validNovelSeriesId(0L))
        assertNull(validNovelSeriesId(-1L))
        assertNull(validNovelSeriesId(null))
    }

    @Test
    fun bookmarkCountIncreasesAfterLocallyBookmarkingNovel() {
        assertEquals(
            11L,
            adjustedNovelBookmarkCount(
                totalBookmarks = 10L,
                initiallyBookmarked = false,
                currentlyBookmarked = true,
            ),
        )
    }

    @Test
    fun bookmarkCountDecreasesAfterLocallyRemovingBookmark() {
        assertEquals(
            9L,
            adjustedNovelBookmarkCount(
                totalBookmarks = 10L,
                initiallyBookmarked = true,
                currentlyBookmarked = false,
            ),
        )
    }

    @Test
    fun bookmarkCountIsUnchangedWhenBookmarkStateMatchesResponse() {
        assertEquals(
            10L,
            adjustedNovelBookmarkCount(
                totalBookmarks = 10L,
                initiallyBookmarked = true,
                currentlyBookmarked = true,
            ),
        )
        assertEquals(
            10L,
            adjustedNovelBookmarkCount(
                totalBookmarks = 10L,
                initiallyBookmarked = false,
                currentlyBookmarked = false,
            ),
        )
    }

    @Test
    fun bookmarkCountNeverBecomesNegative() {
        assertEquals(
            0L,
            adjustedNovelBookmarkCount(
                totalBookmarks = 0L,
                initiallyBookmarked = true,
                currentlyBookmarked = false,
            ),
        )
    }

    @Test
    fun externalLinkHostExtractionHandlesPortsPathsAndIpv6() {
        assertEquals("example.com", extractExternalLinkHost("https://example.com/path?q=1"))
        assertEquals("sub.example.org", extractExternalLinkHost("http://user@sub.example.org:8080/a#b"))
        assertEquals("[2001:db8::1]", extractExternalLinkHost("https://[2001:db8::1]:443/test"))
    }
}
