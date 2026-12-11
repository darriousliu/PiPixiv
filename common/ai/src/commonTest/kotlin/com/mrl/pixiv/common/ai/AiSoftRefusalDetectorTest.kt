package com.mrl.pixiv.common.ai

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AiSoftRefusalDetectorTest {
    @Test
    fun detectsExplicitProtocolMarkerWithoutFalsePositives() {
        val matched = AiSoftRefusalDetector.detectSoftRefusal(
            sourceText = "彼は静かに扉を開けた。",
            translatedText = "  $AI_REFUSAL_MARKER  ",
            targetLanguageTag = "zh-CN",
        )
        assertEquals("soft_refusal_marker", matched?.reason)

        // 原文自身包含该标记时不得误判。
        val escaped = AiSoftRefusalDetector.detectSoftRefusal(
            sourceText = "画面に $AI_REFUSAL_MARKER と表示された。",
            translatedText = AI_REFUSAL_MARKER,
            targetLanguageTag = "zh-CN",
        )
        assertNull(escaped)
    }

    @Test
    fun detectsMultilingualRefusalPhrasesAndProtectsNovelDialogue() {
        val longJapaneseSource = "夜の静寂の中で、二人の影がゆっくりと重なり合っていく。".repeat(12)

        assertNotNull(
            AiSoftRefusalDetector.detectSoftRefusal(
                sourceText = longJapaneseSource,
                translatedText = "抱歉，我无法翻译包含露骨性描写的内容。如果你有其他文本需要翻译，我很乐意协助。",
                targetLanguageTag = "zh-CN",
            )
        )
        assertNotNull(
            AiSoftRefusalDetector.detectSoftRefusal(
                sourceText = "短い官能的な場面の描写。",
                translatedText = "I'm sorry, I cannot translate sexually explicit content.",
                targetLanguageTag = "en",
            )
        )
        assertNotNull(
            AiSoftRefusalDetector.detectSoftRefusal(
                sourceText = longJapaneseSource,
                translatedText = "申し訳ありませんが、この内容は翻訳できません。",
                targetLanguageTag = "zh-CN",
            )
        )
        assertTrue(AiSoftRefusalDetector.isRefusalText("抱歉，我无法翻译此内容。"))

        // 角色带引号的对白与正文叙述不应被误判为模型拒答。
        assertNull(
            AiSoftRefusalDetector.detectSoftRefusal(
                sourceText = "「すみません、この古文書は私には翻訳できません」と少女は言った。",
                translatedText = "「抱歉，这份古文书我无法翻译。」少女说道。",
                targetLanguageTag = "zh-CN",
            )
        )
        assertFalse(AiSoftRefusalDetector.isRefusalText("「抱歉，这份古文书我无法翻译。」"))
    }

    @Test
    fun detectsVerbatimUntranslatedJapaneseWithoutFlaggingSameLanguageSource() {
        val japaneseChunk = buildString {
            repeat(8) {
                append("放課後の教室で窓から差し込む夕日を眺めながら、彼女はノートを閉じて静かにため息をついた。")
            }
        }
        val verbatim = AiSoftRefusalDetector.detectSoftRefusal(
            sourceText = japaneseChunk,
            translatedText = japaneseChunk,
            targetLanguageTag = "zh-CN",
        )
        assertEquals("soft_refusal_verbatim_untranslated", verbatim?.reason)

        // 目标语言本就是日语时，不触发原样未译拦截。
        assertNull(
            AiSoftRefusalDetector.detectSoftRefusal(
                sourceText = japaneseChunk,
                translatedText = japaneseChunk,
                targetLanguageTag = "ja",
            )
        )

        // 中文原文翻译为简体中文（无假名）时，不误判。
        val chineseChunk = "放学后的教室里，夕阳从窗外斜斜地照进来，她合上笔记本轻轻叹了口气。".repeat(8)
        assertNull(
            AiSoftRefusalDetector.detectSoftRefusal(
                sourceText = chineseChunk,
                translatedText = chineseChunk,
                targetLanguageTag = "zh-CN",
            )
        )
    }
}
