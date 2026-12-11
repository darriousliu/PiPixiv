package com.mrl.pixiv.common.repository.offline

import com.mrl.pixiv.common.data.translation.OfflineTranslatorIdentity
import com.mrl.pixiv.common.repository.StoryBibleTerm
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.koin.core.annotation.Single

/** 小说离线翻译结果（含正文、标题与简介）。 */
data class NovelOfflineTranslationResult(
    val identity: OfflineTranslatorIdentity,
    val translatedText: String,
    val translatedTitle: String,
    val translatedCaption: String,
)

/**
 * 小说离线翻译执行器：
 * - 抽离并保护 Pixiv 小说结构标记（`[newpage]`、`[pixivimage:...]`、`[uploadedimage:...]`、`[chapter:...]` 等）；
 * - 若离线引擎声明支持 Story Bible 占位符保护，则送翻前替换为占位符并在译后还原为 AI 既定译名，
 *   一旦检测到占位符被引擎破坏即对单段自动退回直译避免泄漏原始占位串；
 * - 按段分批调用 [OfflineTextTranslator.translateBatch] 并逐批回报流式进度。
 */
class NovelOfflineTranslationRunner internal constructor(
    private val translator: OfflineTextTranslator,
) {
    val isAvailable: Boolean
        get() = translator.isAvailable

    val identity: OfflineTranslatorIdentity
        get() = translator.identity

    suspend fun translateNovel(
        sourceText: String,
        title: String,
        caption: String,
        targetLanguage: String,
        sourceLanguage: String? = null,
        storyBibleTerms: List<StoryBibleTerm> = emptyList(),
        onProgress: suspend (completedUnits: Int, totalUnits: Int, partialText: String) -> Unit = { _, _, _ -> },
    ): NovelOfflineTranslationResult {
        val translatedBody = translateBodyText(
            sourceText = sourceText,
            targetLanguage = targetLanguage,
            sourceLanguage = sourceLanguage,
            storyBibleTerms = storyBibleTerms,
            onProgress = onProgress,
        )

        // 标题与简介合并成一次小批次调用，降低跨桥接开销。
        val metaInputs = mutableListOf<String>()
        val hasTitle = title.isNotBlank()
        val hasCaption = caption.isNotBlank()
        if (hasTitle) metaInputs += title.trim()
        if (hasCaption) metaInputs += caption.trim()
        val metaOutputs = if (metaInputs.isNotEmpty()) {
            translateProtectedBatch(
                inputs = metaInputs,
                sourceLanguage = sourceLanguage,
                targetLanguage = targetLanguage,
                storyBibleTerms = storyBibleTerms,
            )
        } else {
            emptyList()
        }
        val translatedTitle = if (hasTitle) metaOutputs.getOrNull(0).orEmpty() else ""
        val translatedCaption = when {
            hasTitle && hasCaption -> metaOutputs.getOrNull(1).orEmpty()
            !hasTitle && hasCaption -> metaOutputs.getOrNull(0).orEmpty()
            else -> ""
        }

        return NovelOfflineTranslationResult(
            identity = translator.identity,
            translatedText = translatedBody,
            translatedTitle = translatedTitle,
            translatedCaption = translatedCaption,
        )
    }

    /** 仅离线翻译正文片段（用于在线中途遇拒答后补齐剩余分片 `k..N-1`）。 */
    suspend fun translateBodyText(
        sourceText: String,
        targetLanguage: String,
        sourceLanguage: String? = null,
        storyBibleTerms: List<StoryBibleTerm> = emptyList(),
        onProgress: suspend (completedUnits: Int, totalUnits: Int, partialText: String) -> Unit = { _, _, _ -> },
    ): String {
        val segments = parseNovelOfflineSegments(sourceText)
        if (segments.isEmpty()) return ""

        val translatableIndices = segments.indices.filter { segments[it] !is OfflineSegment.Literal }
        val totalUnits = translatableIndices.size.coerceAtLeast(1)
        val outputLines = Array(segments.size) { idx ->
            when (val seg = segments[idx]) {
                is OfflineSegment.Literal -> seg.raw
                is OfflineSegment.ChapterTitle -> "[chapter:${seg.title}]"
                is OfflineSegment.PlainLine -> seg.text
            }
        }

        var completed = 0
        var cursor = 0
        while (cursor < translatableIndices.size) {
            currentCoroutineContext().ensureActive()
            val batchIndices = mutableListOf<Int>()
            var batchChars = 0
            while (cursor < translatableIndices.size && batchIndices.size < MAX_BATCH_LINES) {
                val segIdx = translatableIndices[cursor]
                val rawText = segments[segIdx].translatableText()
                if (batchIndices.isNotEmpty() && batchChars + rawText.length > MAX_BATCH_CHARS) break
                batchIndices += segIdx
                batchChars += rawText.length
                cursor++
            }

            val batchInputs = batchIndices.map { segments[it].translatableText() }
            val batchTranslated = translateProtectedBatch(
                inputs = batchInputs,
                sourceLanguage = sourceLanguage,
                targetLanguage = targetLanguage,
                storyBibleTerms = storyBibleTerms,
            )

            batchIndices.forEachIndexed { offset, segIdx ->
                val translated = batchTranslated.getOrElse(offset) { batchInputs[offset] }
                outputLines[segIdx] = when (segments[segIdx]) {
                    is OfflineSegment.ChapterTitle -> "[chapter:${translated.trim()}]"
                    is OfflineSegment.PlainLine -> translated
                    is OfflineSegment.Literal -> outputLines[segIdx]
                }
            }
            completed += batchIndices.size
            val lastWrittenIdx = batchIndices.lastOrNull() ?: (segments.lastIndex)
            val partial = outputLines.slice(0..lastWrittenIdx).joinToString("\n")
            onProgress(completed, totalUnits, partial)
        }

        return outputLines.joinToString("\n")
    }

    private suspend fun translateProtectedBatch(
        inputs: List<String>,
        sourceLanguage: String?,
        targetLanguage: String,
        storyBibleTerms: List<StoryBibleTerm>,
    ): List<String> {
        if (inputs.isEmpty()) return emptyList()
        val useGlossaryPlaceholders = translator.supportsStoryBiblePlaceholders && storyBibleTerms.isNotEmpty()
        if (!useGlossaryPlaceholders) {
            return translator.translateBatch(
                texts = inputs,
                sourceLang = sourceLanguage,
                targetLang = targetLanguage,
            )
        }

        val prepared = inputs.map { applyStoryBiblePlaceholders(it, storyBibleTerms) }
        val rawTranslated = translator.translateBatch(
            texts = prepared.map { it.maskedText },
            sourceLang = sourceLanguage,
            targetLang = targetLanguage,
        )

        val result = MutableList(inputs.size) { "" }
        val fallbackIndices = mutableListOf<Int>()
        for (i in inputs.indices) {
            val item = prepared[i]
            val translated = rawTranslated.getOrElse(i) { inputs[i] }
            if (item.tokens.isEmpty()) {
                result[i] = translated
            } else {
                val restored = restoreStoryBiblePlaceholders(translated, item.tokens)
                if (restored != null) {
                    result[i] = restored
                } else {
                    // 占位符遭引擎改写或丢失：对该段自动退回无占位符直译，避免向读者暴露原始占位符。
                    fallbackIndices += i
                }
            }
        }
        if (fallbackIndices.isNotEmpty()) {
            val retried = translator.translateBatch(
                texts = fallbackIndices.map { inputs[it] },
                sourceLang = sourceLanguage,
                targetLang = targetLanguage,
            )
            fallbackIndices.forEachIndexed { idx, originalIndex ->
                result[originalIndex] = retried.getOrElse(idx) { inputs[originalIndex] }
            }
        }
        return result
    }

    companion object {
        private const val MAX_BATCH_LINES = 10
        private const val MAX_BATCH_CHARS = 1_800
    }
}

@Single
fun provideNovelOfflineTranslationRunner(
    translator: OfflineTextTranslator,
): NovelOfflineTranslationRunner = NovelOfflineTranslationRunner(translator = translator)

private sealed interface OfflineSegment {
    data class Literal(val raw: String) : OfflineSegment
    data class ChapterTitle(val title: String) : OfflineSegment
    data class PlainLine(val text: String) : OfflineSegment

    fun translatableText(): String = when (this) {
        is Literal -> ""
        is ChapterTitle -> title
        is PlainLine -> text
    }
}

private val PIXIV_CHAPTER_LINE_REGEX = Regex("""^\s*\[chapter:(.+)]\s*$""")
private val PIXIV_STANDALONE_TAG_REGEX =
    Regex("""^\s*(\[newpage]|\[pixivimage:[^\]]+]|\[uploadedimage:[^\]]+]|\[jump:\d+])\s*$""")

private fun parseNovelOfflineSegments(sourceText: String): List<OfflineSegment> {
    if (sourceText.isEmpty()) return emptyList()
    return sourceText.split('\n').map { line ->
        when {
            line.isBlank() || PIXIV_STANDALONE_TAG_REGEX.matches(line) ->
                OfflineSegment.Literal(line)

            else -> {
                val chapterMatch = PIXIV_CHAPTER_LINE_REGEX.matchEntire(line)
                if (chapterMatch != null) {
                    OfflineSegment.ChapterTitle(chapterMatch.groupValues[1].trim())
                } else {
                    OfflineSegment.PlainLine(line)
                }
            }
        }
    }
}

internal data class StoryBiblePlaceholderMask(
    val maskedText: String,
    val tokens: List<Pair<String, String>>,
)

/** 将命中的 Story Bible 原文专有名词替换为紧凑占位符（按原文长度倒序避免子串遮蔽）。 */
internal fun applyStoryBiblePlaceholders(
    text: String,
    terms: List<StoryBibleTerm>,
): StoryBiblePlaceholderMask {
    val activeTerms = terms
        .filter { it.source.isNotBlank() && it.target.isNotBlank() && text.contains(it.source) }
        .sortedByDescending { it.source.length }
    if (activeTerms.isEmpty()) return StoryBiblePlaceholderMask(text, emptyList())

    var masked = text
    val tokens = mutableListOf<Pair<String, String>>()
    activeTerms.forEachIndexed { idx, term ->
        if (masked.contains(term.source)) {
            val token = "ZZSB${idx}ZZ"
            masked = masked.replace(term.source, token)
            tokens += token to term.target
        }
    }
    return StoryBiblePlaceholderMask(masked, tokens)
}

/** 还原 Story Bible 占位符；若任一占位符丢失或被引擎改写则返回 null 触发单段无占位直译。 */
internal fun restoreStoryBiblePlaceholders(
    translated: String,
    tokens: List<Pair<String, String>>,
): String? {
    var restored = translated
    for ((token, target) in tokens) {
        if (!restored.contains(token)) return null
        restored = restored.replace(token, target)
    }
    return restored
}

/**
 * 计算 AI 前缀占用的自然段（行）数，作为 `MIXED` 译文的 `mixedBoundaryParagraphIndex`。
 * 阅读页按该行号切分前缀与离线尾部，确保即使小说正文不含 `[newpage]` 块标记也能精确展示分隔提示。
 */
internal fun countMixedBoundaryParagraphs(prefixText: String): Int {
    if (prefixText.isEmpty()) return 0
    return prefixText.split('\n').size
}
