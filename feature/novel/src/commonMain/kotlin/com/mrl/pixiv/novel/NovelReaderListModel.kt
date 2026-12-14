package com.mrl.pixiv.novel

/**
 * 统一封装小说阅读页 LazyColumn 的项索引映射与滚动权重，消除散落的硬编码偏移。
 *
 * 卷首头固定为独立的字符串键项（[KEY_TITLE_HEADER]），保证：
 * 1. 字符级进度定位不受卷首头高度干扰，也兼容第 0 段是插图或章节标题的情况；
 * 2. 停留在卷首头时首项不是正文，沿用「滑回顶部清空本篇进度」语义，避免打开即误记系列 0% 进度。
 */
internal data class NovelReaderListModel(
    val paragraphCount: Int,
    val hasChapterFooter: Boolean,
) {
    val headerItemCount: Int = 1

    val paragraphStartIndex: Int = headerItemCount

    val paragraphEndExclusiveIndex: Int = paragraphStartIndex + paragraphCount.coerceAtLeast(0)

    val paragraphRange: IntRange = paragraphStartIndex until paragraphEndExclusiveIndex

    val footerItemCount: Int = (if (hasChapterFooter) 1 else 0) + 1 // 连载尾卡（可选）+ 底部留白

    val totalItemCount: Int = headerItemCount + paragraphCount.coerceAtLeast(0) + footerItemCount

    fun paragraphToListIndex(paragraphIndex: Int): Int =
        paragraphStartIndex + paragraphIndex.coerceIn(0, (paragraphCount - 1).coerceAtLeast(0))

    fun listIndexToParagraph(listIndex: Int): Int? =
        if (listIndex in paragraphRange) listIndex - paragraphStartIndex else null

    fun isParagraphListIndex(listIndex: Int): Boolean = listIndex in paragraphRange

    /** 构建与 LazyColumn 项一一对应的固定权重表，供滚动条和进度滑块统一映射。 */
    fun buildScrollWeights(spans: List<NovelSpanData>): List<Int> = buildList(totalItemCount) {
        add(TITLE_HEADER_WEIGHT)
        spans.forEach { span ->
            add(
                when (span) {
                    is NovelSpanData.Text -> span.value.length.coerceAtLeast(1)
                    is NovelSpanData.Chapter -> span.value.length.coerceAtLeast(1)
                    is NovelSpanData.PixivImage,
                    is NovelSpanData.UploadedImage -> IMAGE_ITEM_WEIGHT
                    NovelSpanData.NewPage -> 1
                }
            )
        }
        if (hasChapterFooter) {
            add(CHAPTER_FOOTER_WEIGHT)
        }
        add(1)
    }

    companion object {
        const val KEY_TITLE_HEADER = "title_header"
        const val KEY_CHAPTER_FOOTER = "chapter_footer"
        const val KEY_TRANSLATION_WAITING = "translation_waiting"
        const val KEY_TRANSLATION_STREAMING_STATUS = "translation_streaming_status"
        const val KEY_SPACER_END = "spacer_end"

        private const val TITLE_HEADER_WEIGHT = 48
        private const val IMAGE_ITEM_WEIGHT = 128
        private const val CHAPTER_FOOTER_WEIGHT = 64
    }
}
