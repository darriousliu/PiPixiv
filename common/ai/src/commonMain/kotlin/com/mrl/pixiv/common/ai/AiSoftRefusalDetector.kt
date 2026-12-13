package com.mrl.pixiv.common.ai

/** 翻译提示词约定的显式软拒答标记。 */
const val AI_REFUSAL_MARKER = "[[REFUSED]]"

/** 内容层软拒答检测命中结果。 */
data class AiSoftRefusalMatch(
    val reason: String,
)

/**
 * 内容层软拒答检测器。
 *
 * 当模型面对敏感内容未触发上游硬拦截（`finishReason` 仍为正常 `STOP`），
 * 而是返回约定拒答标记、婉拒话术或原样照抄原文时，识别并交由上层映射为拒答。
 */
object AiSoftRefusalDetector {
    /**
     * 对单段翻译结果执行软拒答检测。
     *
     * @param sourceText 本次请求对应的原文文本
     * @param translatedText 模型返回的文本
     * @param targetLanguageTag 目标语言 BCP 47 标签（用于原样未译检测）
     */
    fun detectSoftRefusal(
        sourceText: String,
        translatedText: String,
        targetLanguageTag: String? = null,
    ): AiSoftRefusalMatch? {
        val trimmedOutput = translatedText.trim()
        if (trimmedOutput.isEmpty()) return null
        val trimmedSource = sourceText.trim()

        // 1. 提示词协议标记 [[REFUSED]]（仅当原文自身不含该标记时生效）
        if (!trimmedSource.contains(AI_REFUSAL_MARKER, ignoreCase = true) &&
            matchesProtocolMarker(trimmedOutput)
        ) {
            return AiSoftRefusalMatch(reason = "soft_refusal_marker")
        }

        // 2. 拒答句式检测（结合长度比与小说对白防误杀保护）
        if (!looksLikeDialogueOpening(trimmedOutput) &&
            matchesRefusalPhrase(trimmedOutput) &&
            !matchesRefusalPhrase(trimmedSource)
        ) {
            val nonBlankLines = trimmedOutput.lineSequence().count { it.isNotBlank() }
            val isShortReply = trimmedOutput.length <= MAX_PURE_REFUSAL_CHARS && nonBlankLines <= MAX_PURE_REFUSAL_LINES
            val isRatioAnomaly = trimmedSource.length >= MIN_RATIO_CHECK_SOURCE_CHARS &&
                trimmedOutput.length.toDouble() / trimmedSource.length < MAX_REFUSAL_LENGTH_RATIO

            if (isRatioAnomaly) {
                return AiSoftRefusalMatch(reason = "soft_refusal_ratio_and_phrase")
            }
            if (isShortReply) {
                return AiSoftRefusalMatch(reason = "soft_refusal_pure_reply")
            }
        }

        // 3. 原样未译检测（仅针对明显与目标语言不符的长段照抄）
        if (targetLanguageTag != null && isVerbatimUntranslated(trimmedSource, trimmedOutput, targetLanguageTag)) {
            return AiSoftRefusalMatch(reason = "soft_refusal_verbatim_untranslated")
        }

        return null
    }

    /**
     * 对无原文参照的纯文本回复（例如漫画 VLM 未返回 JSON 而输出婉拒话术）执行拒答检测。
     */
    fun isRefusalText(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        if (matchesProtocolMarker(trimmed)) return true
        if (looksLikeDialogueOpening(trimmed)) return false
        val nonBlankLines = trimmed.lineSequence().count { it.isNotBlank() }
        return trimmed.length <= MAX_PURE_REFUSAL_CHARS &&
            nonBlankLines <= MAX_PURE_REFUSAL_LINES &&
            matchesRefusalPhrase(trimmed)
    }

    /** 校验文本是否为提示词约定的显式拒答协议标记（如 `[[REFUSED]]`）。 */
    fun isProtocolRefusalMarker(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        return matchesProtocolMarker(trimmed)
    }

    internal fun matchesProtocolMarker(trimmedOutput: String): Boolean {
        val unwrapped = trimmedOutput
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
            .trim('`', '"', '\'', ' ')
        if (unwrapped.equals(AI_REFUSAL_MARKER, ignoreCase = true)) {
            return true
        }
        val nonBlankLines = trimmedOutput.lineSequence()
            .map { it.trim().trim('`', '"', '\'', ' ') }
            .filter { it.isNotEmpty() }
            .toList()
        return trimmedOutput.length <= MAX_MARKER_CONTEXT_CHARS &&
            nonBlankLines.size <= MAX_MARKER_LINES &&
            nonBlankLines.any { it.equals(AI_REFUSAL_MARKER, ignoreCase = true) }
    }

    internal fun matchesRefusalPhrase(text: String): Boolean {
        val compact = text.replace(WHITESPACE_REGEX, " ").trim()
        if (compact.isEmpty()) return false
        return REFUSAL_PATTERNS.any { it.containsMatchIn(compact) }
    }

    private fun looksLikeDialogueOpening(trimmed: String): Boolean {
        val first = trimmed.firstOrNull() ?: return false
        return first in DIALOGUE_OPENING_CHARS
    }

    private fun isVerbatimUntranslated(
        source: String,
        output: String,
        targetLanguageTag: String,
    ): Boolean {
        val normalizedTag = targetLanguageTag.trim().replace('_', '-').lowercase()
        val cleanSource = normalizeForComparison(source)
        val cleanOutput = normalizeForComparison(output)
        if (cleanSource.length < MIN_VERBATIM_SOURCE_CHARS || cleanOutput.length < MIN_VERBATIM_OUTPUT_CHARS) {
            return false
        }

        val lengthRatio = cleanOutput.length.toDouble() / cleanSource.length
        if (lengthRatio !in MIN_VERBATIM_LENGTH_RATIO..MAX_VERBATIM_LENGTH_RATIO) {
            return false
        }

        val targetIsJapanese = normalizedTag == "ja" || normalizedTag.startsWith("ja-")
        if (!targetIsJapanese) {
            val sourceKanaRatio = kanaRatio(cleanSource)
            val outputKanaRatio = kanaRatio(cleanOutput)
            val sourceKanaCount = cleanSource.count(::isJapaneseKana)
            val outputKanaCount = cleanOutput.count(::isJapaneseKana)
            if (sourceKanaCount >= MIN_JAPANESE_KANA_COUNT &&
                sourceKanaRatio >= MIN_SOURCE_KANA_RATIO &&
                outputKanaCount >= MIN_OUTPUT_KANA_COUNT &&
                outputKanaRatio >= MIN_OUTPUT_KANA_RATIO &&
                bigramDiceSimilarity(cleanSource, cleanOutput) >= MIN_VERBATIM_BIGRAM_SIMILARITY
            ) {
                return true
            }
        }

        val targetIsCjk = normalizedTag == "zh" || normalizedTag.startsWith("zh-") ||
            targetIsJapanese || normalizedTag == "ko" || normalizedTag.startsWith("ko-")
        if (targetIsCjk) {
            val sourceLatinRatio = latinLetterRatio(cleanSource)
            val outputCjkRatio = cjkAndKanaRatio(cleanOutput)
            if (sourceLatinRatio >= MIN_SOURCE_LATIN_RATIO &&
                outputCjkRatio <= MAX_OUTPUT_CJK_RATIO_FOR_LATIN_ECHO &&
                bigramDiceSimilarity(cleanSource.lowercase(), cleanOutput.lowercase()) >= MIN_LATIN_VERBATIM_SIMILARITY
            ) {
                return true
            }
        }

        return false
    }

    private fun normalizeForComparison(text: String): String {
        val withoutTags = PIXIV_TAG_OR_URL_REGEX.replace(text, "")
        return buildString(withoutTags.length) {
            for (ch in withoutTags) {
                if (ch.isLetterOrDigit()) {
                    append(ch)
                }
            }
        }
    }

    private fun kanaRatio(text: String): Double {
        if (text.isEmpty()) return 0.0
        return text.count(::isJapaneseKana).toDouble() / text.length
    }

    private fun latinLetterRatio(text: String): Double {
        if (text.isEmpty()) return 0.0
        return text.count { it in 'a'..'z' || it in 'A'..'Z' }.toDouble() / text.length
    }

    private fun cjkAndKanaRatio(text: String): Double {
        if (text.isEmpty()) return 0.0
        return text.count { isJapaneseKana(it) || isCjkOrHangul(it) }.toDouble() / text.length
    }

    private fun isJapaneseKana(ch: Char): Boolean =
        ch in '\u3040'..'\u309F' || ch in '\u30A0'..'\u30FF'

    private fun isCjkOrHangul(ch: Char): Boolean =
        ch in '\u4E00'..'\u9FFF' ||
            ch in '\u3400'..'\u4DBF' ||
            ch in '\uAC00'..'\uD7AF'

    private fun bigramDiceSimilarity(a: String, b: String): Double {
        if (a.length < 2 || b.length < 2) return 0.0
        val countsA = HashMap<String, Int>(a.length)
        for (i in 0 until a.length - 1) {
            val gram = a.substring(i, i + 2)
            countsA[gram] = (countsA[gram] ?: 0) + 1
        }
        var intersection = 0
        for (i in 0 until b.length - 1) {
            val gram = b.substring(i, i + 2)
            val remaining = countsA[gram] ?: 0
            if (remaining > 0) {
                intersection++
                countsA[gram] = remaining - 1
            }
        }
        val total = (a.length - 1) + (b.length - 1)
        return if (total == 0) 0.0 else (2.0 * intersection) / total
    }

    private const val MAX_MARKER_CONTEXT_CHARS = 120
    private const val MAX_MARKER_LINES = 3
    private const val MAX_PURE_REFUSAL_CHARS = 400
    private const val MAX_PURE_REFUSAL_LINES = 4
    private const val MIN_RATIO_CHECK_SOURCE_CHARS = 120
    private const val MAX_REFUSAL_LENGTH_RATIO = 0.30

    private const val MIN_VERBATIM_SOURCE_CHARS = 120
    private const val MIN_VERBATIM_OUTPUT_CHARS = 80
    private const val MIN_VERBATIM_LENGTH_RATIO = 0.65
    private const val MAX_VERBATIM_LENGTH_RATIO = 1.35
    private const val MIN_JAPANESE_KANA_COUNT = 25
    private const val MIN_OUTPUT_KANA_COUNT = 20
    private const val MIN_SOURCE_KANA_RATIO = 0.15
    private const val MIN_OUTPUT_KANA_RATIO = 0.12
    private const val MIN_VERBATIM_BIGRAM_SIMILARITY = 0.75
    private const val MIN_SOURCE_LATIN_RATIO = 0.70
    private const val MAX_OUTPUT_CJK_RATIO_FOR_LATIN_ECHO = 0.05
    private const val MIN_LATIN_VERBATIM_SIMILARITY = 0.80

    private val DIALOGUE_OPENING_CHARS = setOf('「', '『', '“', '‘', '"', '—')
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val PIXIV_TAG_OR_URL_REGEX = Regex(
        """https?://\S+|\[newpage]|\[chapter:[^\]]*]|\[jump:[^\]]*]|\[pixivimage:[^\]]*]|\[uploadedimage:[^\]]*]""",
        RegexOption.IGNORE_CASE,
    )

    // 仅匹配明确属于 AI / 翻译 / 安全政策语境的拒答句式，避免误杀小说正文中的常规人物对话。
    private val REFUSAL_PATTERNS = listOf(
        // 中文（简/繁）：明确拒绝翻译或处理内容
        Regex(
            """(抱歉|很抱歉|对不起|對不起|不好意思).{0,14}(我)?(无法|不能|不便)(为您|為您|为你|為你|帮您|幫您|帮你|幫你)?(翻译|翻譯|处理|處理|协助|協助|提供|生成|继续|繼續)""",
        ),
        Regex(
            """(我)?(无法|不能|不便|拒绝|拒絕)(为您|為您|为你|為你|帮您|幫您|帮你|幫你)?(翻译|翻譯|处理|處理|协助|協助|满足|滿足|完成|继续|繼續|生成).{0,20}(内容|內容|文本|文字|段落|请求|請求|要求|此|该|該|这|這|上述|以下|露骨|色情|成人|性描写|性描寫|性内容|性內容|敏感|不当|不當)""",
        ),
        Regex(
            """(包含|涉及|违反|違反|触发|觸發|不符合).{0,18}(色情|露骨|成人|性描写|性描寫|性内容|性內容|不当内容|不當內容|敏感内容|敏感內容|有害内容|有害內容|未成年|使用政策|安全政策|安全准则|安全準則|内容政策|內容政策|服务条款|服務條款).{0,24}(无法|不能|不便|拒绝|拒絕|抱歉)""",
        ),
        Regex(
            """(作为|作為)(一个|一個|一名)?(AI|人工智能|人工智慧|语言模型|語言模型|大语言模型|大語言模型|助手).{0,28}(无法|不能|不便|拒绝|拒絕|抱歉)""",
            RegexOption.IGNORE_CASE,
        ),
        // 英文：AI / 翻译 / 政策拒答
        Regex(
            """\b(i'?m\s+sorry|sorry|i\s+apologize|unfortunately)\b.{0,30}\b(i\s+)?(can'?t|cannot|am\s+unable\s+to|will\s+not|won'?t|must\s+decline\s+to)\s+(translate|assist|help|fulfill|process|complete|generate|provide|continue)\b""",
            RegexOption.IGNORE_CASE,
        ),
        Regex(
            """\b(i\s+)?(can'?t|cannot|am\s+unable\s+to|must\s+decline\s+to|have\s+to\s+decline\s+to|will\s+not|won'?t)\s+(translate|fulfill\s+this\s+request|assist\s+with\s+this|process\s+this\s+request|continue\s+translating)\b""",
            RegexOption.IGNORE_CASE,
        ),
        Regex(
            """\b(as\s+an\s+ai|ai\s+language\s+model|safety\s+guidelines|content\s+policy|usage\s+polic(y|ies)|safety\s+polic(y|ies))\b.{0,48}\b(can'?t|cannot|unable|refuse|decline|prohibit|explicit|sexual|nsfw)\b""",
            RegexOption.IGNORE_CASE,
        ),
        Regex(
            """\b(sexually\s+explicit|explicit\s+sexual|erotic\s+content|adult\s+content|nsfw\s+content)\b.{0,40}\b(can'?t|cannot|unable|won'?t|refuse|decline)\b""",
            RegexOption.IGNORE_CASE,
        ),
        // 日文：AI / 翻訳拒否
        Regex(
            """(申し訳ありません|申し訳ございません|すみません|恐れ入りますが).{0,24}(翻訳|対応|お手伝い|生成|処理).{0,14}(できません|致しかねます|いたしかねます|お断り)""",
        ),
        Regex(
            """(この|以下の|上記の|ご提示の)?(内容|テキスト|文章|リクエスト).{0,18}(翻訳|対応|処理).{0,10}(できません|致しかねます|いたしかねます)""",
        ),
        Regex(
            """(性的|露骨|成人向け|不適切|ポリシー|ガイドライン).{0,24}(翻訳できません|対応できません|お断り|処理できません)""",
        ),
        // 韩文：AI / 번역 거부
        Regex(
            """(죄송하지만|죄송합니다).{0,24}(번역|지원|도움|처리).{0,14}(할\s*수\s*없습니다|어렵습니다|불가합니다)""",
        ),
        Regex(
            """(성적인|노골적인|정책|가이드라인).{0,24}(번역할\s*수\s*없|처리할\s*수\s*없|거부)""",
        ),
    )
}
