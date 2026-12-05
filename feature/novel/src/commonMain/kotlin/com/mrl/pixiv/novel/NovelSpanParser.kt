package com.mrl.pixiv.novel

import androidx.compose.runtime.Immutable
import com.mrl.pixiv.common.compose.ui.novel.hasValidNovelHttpAuthority
import com.mrl.pixiv.common.data.novel.NovelIllusts
import com.mrl.pixiv.common.data.novel.NovelTextResp
import com.mrl.pixiv.common.data.novel.NovelUrls

/** 正文里的一个段落，阅读列表中每个段落占一项。 */
@Immutable
sealed interface NovelSpanData {
    /** 两个块级标记之间的文字，[marks] 是粗体、链接、注音等行内标记。 */
    data class Text(
        val value: String,
        val marks: List<NovelTextMark> = emptyList(),
    ) : NovelSpanData

    /** `[chapter:标题]`，标题里也可以有行内标记。 */
    data class Chapter(
        val value: String,
        val marks: List<NovelTextMark> = emptyList(),
    ) : NovelSpanData

    data object NewPage : NovelSpanData

    data class PixivImage(
        val illustId: Long,
        val targetIndex: Int,
        val token: String,
        val imageUrl: String?,
    ) : NovelSpanData

    data class UploadedImage(
        val url: String,
        val previewUrl: String = url,
    ) : NovelSpanData
}

/** 行内标记，作用于段落文字中 [start] 到 [end]（不含）的部分。 */
@Immutable
sealed interface NovelTextMark {
    val start: Int
    val end: Int

    /** `[b:文字]` */
    data class Bold(override val start: Int, override val end: Int) : NovelTextMark

    /** `[i:文字]` */
    data class Italic(override val start: Int, override val end: Int) : NovelTextMark

    /** `[[jumpuri:标题 > URL]]` */
    data class Link(
        override val start: Int,
        override val end: Int,
        val url: String,
    ) : NovelTextMark

    /** `[jump:页码]`，段落文字里只放页码，显示时换成「第 N 页」。 */
    data class PageJump(
        override val start: Int,
        override val end: Int,
        val page: Int,
    ) : NovelTextMark

    /** `[[rb:正文 > 注音]]` */
    data class Ruby(
        override val start: Int,
        override val end: Int,
        val reading: String,
    ) : NovelTextMark

    /** `[[emphasismark:文字>﹅]]`，在每个字上方加 [mark]。 */
    data class Emphasis(
        override val start: Int,
        override val end: Int,
        val mark: String,
    ) : NovelTextMark
}

/**
 * 解析 pixiv 小说记法。章节标题、分页、插图单独成段，其余标记留在段落文字里。
 * 认不出或没有闭合的标记按原文显示。
 */
internal object NovelSpanParser {
    fun buildSpans(source: String, webResponse: NovelTextResp?): List<NovelSpanData> {
        if (source.isEmpty()) return emptyList()
        return try {
            NovelMarkupReader(source, webResponse).read()
        } catch (_: Exception) {
            listOf(NovelSpanData.Text(source))
        }
    }
}

private const val DEFAULT_EMPHASIS_MARK = "﹅"

private class NovelMarkupReader(
    private val source: String,
    private val webResponse: NovelTextResp?,
) {
    private val spans = mutableListOf<NovelSpanData>()

    fun read(): List<NovelSpanData> {
        val paragraph = NovelTextBuffer()
        var index = 0
        while (index < source.length) {
            val char = source[index]
            if (char != '[') {
                paragraph.append(char)
                index++
                continue
            }
            val block = readBlockTag(index)
            if (block != null) {
                paragraph.flushTo(spans)
                spans += block.first
                index = block.second
                continue
            }
            index = readInlineTag(index, paragraph) ?: run {
                paragraph.append(char)
                index + 1
            }
        }
        paragraph.flushTo(spans)
        return spans
    }

    /** 读取块级标记，返回段落和标记之后的位置。 */
    private fun readBlockTag(start: Int): Pair<NovelSpanData, Int>? = when {
        source.startsWith(NEW_PAGE, start) -> NovelSpanData.NewPage to start + NEW_PAGE.length
        source.startsWith(CHAPTER, start) -> {
            val title = NovelTextBuffer()
            readEnclosed(start + CHAPTER.length, title)?.let { end ->
                NovelSpanData.Chapter(title.text(), title.marks()) to end
            }
        }

        source.startsWith(PIXIV_IMAGE, start) -> readSingleLineTag(start, PIXIV_IMAGE)?.let { (key, end) ->
            parsePixivImage(key = key, token = source.substring(start, end)) to end
        }

        source.startsWith(UPLOADED_IMAGE, start) -> readSingleLineTag(start, UPLOADED_IMAGE)?.let { (key, end) ->
            val image = webResponse?.images?.get(key)?.urls?.toUploadedImage()
            (image ?: NovelSpanData.Text(key)) to end
        }

        else -> null
    }

    /** 读取行内标记并写入 [buffer]，返回标记之后的位置；不是行内标记时返回 null 且不改动 [buffer]。 */
    private fun readInlineTag(start: Int, buffer: NovelTextBuffer): Int? = when {
        source.startsWith(BOLD, start) ->
            readStyled(start + BOLD.length, buffer) { from, to -> NovelTextMark.Bold(from, to) }

        source.startsWith(ITALIC, start) ->
            readStyled(start + ITALIC.length, buffer) { from, to -> NovelTextMark.Italic(from, to) }

        source.startsWith(JUMP, start) -> readSingleLineTag(start, JUMP)?.let { (value, end) ->
            val page = value.trim().toIntOrNull()?.takeIf { it > 0 } ?: return@let null
            buffer.appendMarked(page.toString()) { from, to -> NovelTextMark.PageJump(from, to, page) }
            end
        }

        source.startsWith(RUBY, start) -> readDoubleTag(start, RUBY)?.let { (value, end) ->
            val (base, reading) = value.splitAtSeparator(last = false)
            if (reading.isNullOrEmpty()) {
                buffer.append(base)
            } else {
                buffer.appendMarked(base) { from, to -> NovelTextMark.Ruby(from, to, reading) }
            }
            end
        }

        source.startsWith(JUMP_URI, start) -> readDoubleTag(start, JUMP_URI)?.let { (value, end) ->
            val (title, target) = value.splitAtSeparator(last = true)
            val url = (target ?: title).takeIf { it.isHttpUrl() }
            val label = title.ifEmpty { target.orEmpty() }
            if (url == null) {
                buffer.append(label)
            } else {
                buffer.appendMarked(label) { from, to -> NovelTextMark.Link(from, to, url) }
            }
            end
        }

        source.startsWith(EMPHASIS, start) -> readDoubleTag(start, EMPHASIS)?.let { (value, end) ->
            val (text, mark) = value.splitAtSeparator(last = true)
            val emphasisMark = mark?.firstCodePoint() ?: DEFAULT_EMPHASIS_MARK
            buffer.appendMarked(text) { from, to -> NovelTextMark.Emphasis(from, to, emphasisMark) }
            end
        }

        else -> null
    }

    /** `[b:` 这类可以跨行、可以嵌套其他行内标记的标记。 */
    private inline fun readStyled(
        contentStart: Int,
        buffer: NovelTextBuffer,
        mark: (Int, Int) -> NovelTextMark,
    ): Int? {
        val checkpoint = buffer.checkpoint()
        val end = readEnclosed(contentStart, buffer) ?: run {
            buffer.restore(checkpoint)
            return null
        }
        buffer.addMark(checkpoint.length, mark)
        return end
    }

    /**
     * 读到与开头配对的 `]`，返回它之后的位置。
     * 没有配对，或者先遇到分页、章节、插图这类块级标记时返回 null。
     */
    private fun readEnclosed(contentStart: Int, buffer: NovelTextBuffer): Int? {
        var index = contentStart
        // 内容里不是标记的 `[` 要和后面的 `]` 配对，不能把它当成结尾。
        var literalDepth = 0
        while (index < source.length) {
            val char = source[index]
            when {
                char == ']' && literalDepth == 0 -> return index + 1
                char == '[' && BLOCK_TAGS.any { source.startsWith(it, index) } -> return null
                char == '[' -> {
                    val next = readInlineTag(index, buffer)
                    if (next != null) {
                        index = next
                        continue
                    }
                    literalDepth++
                    buffer.append(char)
                }

                char == ']' -> {
                    literalDepth--
                    buffer.append(char)
                }

                else -> buffer.append(char)
            }
            index++
        }
        return null
    }

    /** `[name:内容]`，内容不跨行。返回内容和标记之后的位置。 */
    private fun readSingleLineTag(start: Int, prefix: String): Pair<String, Int>? {
        val contentStart = start + prefix.length
        val close = source.indexOf(']', contentStart)
        if (close < 0) return null
        val content = source.substring(contentStart, close)
        if ('\n' in content || '[' in content) return null
        return content to close + 1
    }

    /** `[[name:内容]]`，内容不跨行、不嵌套。返回内容和标记之后的位置。 */
    private fun readDoubleTag(start: Int, prefix: String): Pair<String, Int>? {
        val contentStart = start + prefix.length
        val close = source.indexOf("]]", contentStart)
        if (close < 0) return null
        val content = source.substring(contentStart, close)
        if ('\n' in content || '[' in content) return null
        return content to close + 2
    }

    private fun parsePixivImage(key: String, token: String): NovelSpanData {
        var illustId = key.toLongOrNull() ?: 0L
        var targetIndex = 0
        if (key.contains('-')) {
            val parts = key.split('-')
            illustId = parts.firstOrNull()?.toLongOrNull() ?: illustId
            targetIndex = parts.lastOrNull()?.toIntOrNull() ?: 0
        }
        if (illustId <= 0L) return NovelSpanData.Text(key)

        val illust = resolveIllustRef(key = key, illustId = illustId, targetIndex = targetIndex)
        return NovelSpanData.PixivImage(
            illustId = illustId,
            targetIndex = targetIndex,
            token = token,
            imageUrl = resolvePixivImageUrl(illust),
        )
    }

    private fun resolveIllustRef(key: String, illustId: Long, targetIndex: Int): NovelIllusts? {
        val illusts = webResponse?.illusts ?: return null
        return illusts[key]
            ?: illusts["$illustId-$targetIndex"]
            ?: illusts[illustId.toString()]
    }

    private fun resolvePixivImageUrl(illust: NovelIllusts?): String? {
        val inlineIllust = illust?.illust ?: return null
        return inlineIllust.images.medium.takeIf { !it.isNullOrBlank() }
            ?: inlineIllust.images.original.takeIf { !it.isNullOrBlank() }
            ?: inlineIllust.images.small.takeIf { !it.isNullOrBlank() }
    }

    private fun NovelUrls.toUploadedImage(): NovelSpanData.UploadedImage? {
        val thumbnail = the128X128?.validUploadedImageUrl()
        val large = the1200X1200?.validUploadedImageUrl()
        val fullSize = original?.validUploadedImageUrl()
        val smaller = the480Mw?.validUploadedImageUrl() ?: the240Mw?.validUploadedImageUrl()
        val inlineUrl = thumbnail ?: large ?: fullSize ?: smaller ?: return null
        return NovelSpanData.UploadedImage(
            url = inlineUrl,
            previewUrl = fullSize ?: large ?: smaller ?: inlineUrl,
        )
    }

    private fun String.validUploadedImageUrl(): String? {
        val url = trim()
        if (url.any { it.isWhitespace() || it.code < 0x20 || it == '\\' }) return null
        val scheme = url.substringBefore("://", missingDelimiterValue = "").lowercase()
        if (scheme != "http" && scheme != "https") return null
        if (!hasValidNovelHttpAuthority(url.substringAfter("://"))) return null
        return url.replaceRange(0, scheme.length, scheme)
    }

    private companion object {
        const val NEW_PAGE = "[newpage]"
        const val CHAPTER = "[chapter:"
        const val PIXIV_IMAGE = "[pixivimage:"
        const val UPLOADED_IMAGE = "[uploadedimage:"
        const val BOLD = "[b:"
        const val ITALIC = "[i:"
        const val JUMP = "[jump:"
        const val RUBY = "[[rb:"
        const val JUMP_URI = "[[jumpuri:"
        const val EMPHASIS = "[[emphasismark:"
        val BLOCK_TAGS = listOf(NEW_PAGE, CHAPTER, PIXIV_IMAGE, UPLOADED_IMAGE)
    }
}

/** 按 `>`（或全角 `＞`）拆成前后两段并去掉两侧空白；没有分隔符时第二段为 null。 */
private fun String.splitAtSeparator(last: Boolean): Pair<String, String?> {
    val index = if (last) indexOfLast { it == '>' || it == '＞' } else indexOfFirst { it == '>' || it == '＞' }
    if (index < 0) return trim() to null
    return substring(0, index).trim() to substring(index + 1).trim()
}

private fun String.isHttpUrl(): Boolean {
    val scheme = substringBefore("://", missingDelimiterValue = "").lowercase()
    return scheme == "http" || scheme == "https"
}

private fun String.firstCodePoint(): String? {
    if (isEmpty()) return null
    val length = if (length >= 2 && this[0].isHighSurrogate() && this[1].isLowSurrogate()) 2 else 1
    return substring(0, length)
}

private class NovelTextBuffer {
    private val text = StringBuilder()
    private val marks = mutableListOf<NovelTextMark>()

    class Checkpoint(val length: Int, val markCount: Int)

    fun append(char: Char) {
        text.append(char)
    }

    fun append(value: String) {
        text.append(value)
    }

    inline fun appendMarked(value: String, mark: (Int, Int) -> NovelTextMark) {
        val start = text.length
        text.append(value)
        if (text.length > start) marks += mark(start, text.length)
    }

    inline fun addMark(start: Int, mark: (Int, Int) -> NovelTextMark) {
        if (text.length > start) marks += mark(start, text.length)
    }

    fun checkpoint() = Checkpoint(text.length, marks.size)

    fun restore(checkpoint: Checkpoint) {
        text.setLength(checkpoint.length)
        while (marks.size > checkpoint.markCount) marks.removeAt(marks.lastIndex)
    }

    fun text(): String = text.toString()

    fun marks(): List<NovelTextMark> = marks.toList()

    fun flushTo(spans: MutableList<NovelSpanData>) {
        if (text.isEmpty()) return
        spans += NovelSpanData.Text(text.toString(), marks.toList())
        text.setLength(0)
        marks.clear()
    }
}
