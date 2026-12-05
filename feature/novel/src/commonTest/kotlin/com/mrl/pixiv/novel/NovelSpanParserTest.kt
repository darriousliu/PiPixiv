package com.mrl.pixiv.novel

import com.mrl.pixiv.common.data.novel.NovelImage
import com.mrl.pixiv.common.data.novel.NovelRating
import com.mrl.pixiv.common.data.novel.NovelTextResp
import com.mrl.pixiv.common.data.novel.NovelUrls
import kotlin.test.Test
import kotlin.test.assertEquals

class NovelSpanParserTest {
    @Test
    fun uploadedImageKeepsThumbnailInReaderAndUsesOriginalInPreview() {
        val original = "https://i.pximg.net/original.png?token=A%2FB"

        assertEquals(
            NovelSpanData.UploadedImage(ThumbnailUrl, original),
            parseUploadedImage(
                NovelUrls(the128X128 = ThumbnailUrl, the1200X1200 = LargeUrl, original = original),
            ),
        )
    }

    @Test
    fun uploadedImageFallsBackToLargeThenThumbnailWhenBetterUrlsAreInvalid() {
        assertEquals(
            NovelSpanData.UploadedImage(LargeUrl),
            parseUploadedImage(
                NovelUrls(
                    the128X128 = " ",
                    the1200X1200 = " HTTPS://i.pximg.net/large.png ",
                    original = "https:///image.png",
                ),
            ),
        )
        assertEquals(
            NovelSpanData.UploadedImage(ThumbnailUrl),
            parseUploadedImage(NovelUrls(the128X128 = ThumbnailUrl, original = "file:///image.png")),
        )
    }

    @Test
    fun uploadedImageWithoutAUsableUrlRemainsPlainText() {
        assertEquals(
            NovelSpanData.Text("42"),
            parseUploadedImage(NovelUrls(the128X128 = " ", original = "//i.pximg.net/image.png")),
        )
    }

    @Test
    fun boldSpansLinesAndKeepsNestedLinksInline() {
        val source = "前[b:\n【参考】[[jumpuri:司法権 > https://www.pixiv.net/novel/show.php?id=1]]" +
            "\n【参考】[[jumpuri:令状 > https://www.pixiv.net/artworks/2]]]\n後"

        assertEquals(
            listOf(
                NovelSpanData.Text(
                    value = "前\n【参考】司法権\n【参考】令状\n後",
                    marks = listOf(
                        NovelTextMark.Link(6, 9, "https://www.pixiv.net/novel/show.php?id=1"),
                        NovelTextMark.Link(14, 16, "https://www.pixiv.net/artworks/2"),
                        NovelTextMark.Bold(1, 16),
                    ),
                ),
            ),
            NovelSpanParser.buildSpans(source, null),
        )
    }

    @Test
    fun inlineTagsBecomeMarksOnTheParagraphText() {
        val source = "[i:斜] [[rb:漢字 > かんじ]][[emphasismark:強調>・]][[emphasismark:傍点]][jump:3]"

        assertEquals(
            listOf(
                NovelSpanData.Text(
                    value = "斜 漢字強調傍点3",
                    marks = listOf(
                        NovelTextMark.Italic(0, 1),
                        NovelTextMark.Ruby(2, 4, "かんじ"),
                        NovelTextMark.Emphasis(4, 6, "・"),
                        NovelTextMark.Emphasis(6, 8, "﹅"),
                        NovelTextMark.PageJump(8, 9, 3),
                    ),
                ),
            ),
            NovelSpanParser.buildSpans(source, null),
        )
    }

    @Test
    fun chapterAndPageBreakSplitParagraphs() {
        assertEquals(
            listOf(
                NovelSpanData.Chapter("第一章", listOf(NovelTextMark.Ruby(1, 2, "いち"))),
                NovelSpanData.Text("\n本文"),
                NovelSpanData.NewPage,
                NovelSpanData.Text("次"),
            ),
            NovelSpanParser.buildSpans("[chapter:第[[rb:一 > いち]]章]\n本文[newpage]次", null),
        )
    }

    @Test
    fun unknownUnclosedAndInvalidTagsStayAsText() {
        assertEquals(
            listOf(
                NovelSpanData.Text("[注]と[b:閉じない\n"),
                NovelSpanData.NewPage,
                NovelSpanData.Text(
                    value = "[jump:x]タイトル注[1]",
                    marks = listOf(NovelTextMark.Bold(12, 16)),
                ),
            ),
            NovelSpanParser.buildSpans(
                "[注]と[b:閉じない\n[newpage][jump:x][[jumpuri:タイトル > javascript:alert(1)]][b:注[1]]",
                null,
            ),
        )
    }

    private fun parseUploadedImage(urls: NovelUrls): NovelSpanData {
        val token = "[uploadedimage:42]"
        val response = NovelTextResp(
            id = "1",
            title = "Novel",
            userId = "2",
            coverUrl = "",
            tags = emptyList(),
            caption = "",
            cdate = "",
            rating = NovelRating(0, 0, 0),
            text = token,
            images = mapOf("42" to NovelImage(sl = "", urls = urls)),
        )
        return NovelSpanParser.buildSpans(token, response).single()
    }

    private companion object {
        const val ThumbnailUrl = "https://i.pximg.net/thumbnail.png"
        const val LargeUrl = "https://i.pximg.net/large.png"
    }
}
