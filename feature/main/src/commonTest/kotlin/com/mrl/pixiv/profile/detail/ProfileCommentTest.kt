package com.mrl.pixiv.profile.detail

import androidx.compose.ui.text.LinkAnnotation
import com.mrl.pixiv.common.data.User
import com.mrl.pixiv.common.data.user.Profile
import com.mrl.pixiv.common.data.user.UserDetailResp
import com.mrl.pixiv.common.data.user.Workspace
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ProfileCommentTest {
    @Test
    fun plainCommentPreservesNewlines() {
        val text = "第一行\n\n第二段\n"
        assertEquals(text, profileCommentText(text, linkStyles = null, onLinkClick = {}).text)
    }

    @Test
    fun windowsNewlinesAreNormalized() {
        val result = profileCommentText("第一行\r\n第二行\r\n", linkStyles = null, onLinkClick = null)
        assertEquals("第一行\n第二行\n", result.text)
    }

    @Test
    fun plainUrlsExcludeTrailingPunctuationAndFullWidthDelimiters() {
        val urls = listOf("https://example.com/a?b=1", "http://example.org/b", "https://example.net/c")
        val text = "${urls[0]}.\n${urls[1]}（详情）「${urls[2]}」"
        val opened = mutableListOf<String>()
        val result = profileCommentText(text, linkStyles = null, onLinkClick = { opened += it })
        val links = result.getLinkAnnotations(0, result.length)

        assertEquals(text, result.text)
        assertEquals(urls.size, links.size)
        urls.zip(links).forEach { (url, range) ->
            val link = assertIs<LinkAnnotation.Url>(range.item)
            assertEquals(url, link.url)
            assertEquals(text.indexOf(url), range.start)
            assertEquals(range.start + url.length, range.end)
            link.linkInteractionListener?.onClick(link)
        }
        assertEquals(urls, opened)
    }

    @Test
    fun htmlCommentKeepsLineBreaksAndAnchorTargets() {
        val url = "https://example.com"
        val result = profileCommentText(
            "<p>简介<br> <a href=\"$url\">主页</a></p>",
            linkStyles = null,
            onLinkClick = {},
        )
        val link = result.getLinkAnnotations(0, result.length).single()

        assertEquals("简介\n主页", result.text)
        assertEquals(url, assertIs<LinkAnnotation.Url>(link.item).url)
        assertEquals("主页", result.text.substring(link.start, link.end).trim())
    }

    @Test
    fun commentPreviewHasNoLinksInEitherFormat() {
        val url = "https://example.com"
        val plain = profileCommentText(url, linkStyles = null, onLinkClick = null)
        val html = profileCommentText("<a href=\"$url\">主页</a>", linkStyles = null, onLinkClick = null)

        assertTrue(plain.getLinkAnnotations(0, plain.length).isEmpty())
        assertTrue(html.getLinkAnnotations(0, html.length).isEmpty())
        assertEquals("主页", html.text)
    }

    @Test
    fun previewJoinsLinesAndEmptyParagraphs() {
        assertEquals("第一行 第二行 第三段", profileCommentPreview("第一行\n第二行\n\n第三段\n"))
    }

    @Test
    fun previewJoinsWindowsNewlinesAndSurroundingWhitespace() {
        assertEquals("第一行 第二行", profileCommentPreview("第一行 \r\n\t第二行\r\n"))
    }

    @Test
    fun previewJoinsHtmlLineBreaksAndParagraphs() {
        assertEquals("简介 主页 第二段", profileCommentPreview("<p>简介<br>主页</p><p>第二段</p>"))
    }

    @Test
    fun previewPreservesConsecutiveSpacesWithinALine() {
        assertEquals("第一行  简介 第二行", profileCommentPreview("第一行  简介\n第二行"))
    }

    @Test
    fun previewIsEmptyWhenHtmlHasOnlyLineBreaks() {
        assertEquals("", profileCommentPreview("<p><br></p>"))
    }

    @Test
    fun detailsRequireAGenuineIdOrVisibleProfileContent() {
        val empty = UserDetailResp()
        val workspace = Workspace(
            pc = "",
            monitor = "",
            tool = "",
            scanner = "",
            tablet = "",
            mouse = "",
            printer = "",
            desktop = "",
            music = "",
            desk = "",
            chair = "",
            comment = "",
        )

        assertFalse(hasProfileDetails(empty))
        assertFalse(hasProfileDetails(empty.copy(workspace = workspace)))
        assertTrue(hasProfileDetails(empty.copy(user = User(id = 11))))
        assertTrue(hasProfileDetails(empty.copy(user = User(comment = "简介"))))
        assertTrue(hasProfileDetails(empty.copy(profile = Profile(job = "画师"))))
        assertTrue(hasProfileDetails(empty.copy(workspace = workspace.copy(tool = "Krita"))))
        assertTrue(
            hasProfileDetails(empty.copy(workspace = workspace.copy(workspaceImageURL = "https://example.com/studio.jpg"))),
        )
    }
}
