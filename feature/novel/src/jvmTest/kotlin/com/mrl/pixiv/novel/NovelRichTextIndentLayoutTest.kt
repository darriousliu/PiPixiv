package com.mrl.pixiv.novel

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTime

@OptIn(ExperimentalTestApi::class)
class NovelRichTextIndentLayoutTest {
    @Test
    fun firstLineIndentPreservesExactLineCountsSkipsDialogueAndTracksJumpOffsets() =
        runDesktopComposeUiTest(
            width = 480,
            height = 600,
            testTimeout = 30.seconds,
        ) {
            val raw = "「对话开头的行」\n普通正文行\n\n\u3000全角缩进行\n\n\n跳去1与结尾"
            val jumpStart = raw.indexOf('1')
            val marks = listOf(
                NovelTextMark.PageJump(start = jumpStart, end = jumpStart + 1, page = 1),
                NovelTextMark.Ruby(start = raw.indexOf("结尾"), end = raw.length, reading = "けつび"),
            )
            val plainRich = buildNovelRichText(
                value = raw,
                marks = marks,
                linkColor = Color.Blue,
                pageLabels = mapOf(1 to "第 1 页"),
                onLinkClick = {},
                onPageJump = {},
                firstLineIndent = false,
            )
            val indentedRich = buildNovelRichText(
                value = raw,
                marks = marks,
                linkColor = Color.Blue,
                pageLabels = mapOf(1 to "第 1 页"),
                onLinkClick = {},
                onPageJump = {},
                firstLineIndent = true,
            )

            // 确认 Ruby 偏移在替换 [jump:1] 与段界归一化后依然精准指向「结尾」
            val ruby = indentedRich.annotations.single() as NovelTextMark.Ruby
            assertEquals("结尾", indentedRich.text.text.substring(ruby.start, ruby.end))

            var plainLayout: TextLayoutResult? = null
            var indentedLayout: TextLayoutResult? = null
            val style = TextStyle(fontSize = 16.sp, lineHeight = 26.sp)
            setContent {
                MaterialTheme {
                    Text(
                        text = plainRich.text,
                        style = style,
                        onTextLayout = { plainLayout = it },
                        modifier = Modifier.width(420.dp),
                    )
                    Text(
                        text = indentedRich.text,
                        style = style,
                        onTextLayout = { indentedLayout = it },
                        modifier = Modifier.width(420.dp),
                    )
                }
            }

            runOnIdle {
                val plain = assertNotNull(plainLayout)
                val indented = assertNotNull(indentedLayout)
                // 开启首行缩进后，单换行、空行和连续空行均不得产生多余空行或吞行
                assertEquals(plain.lineCount, indented.lineCount)
                // 第 0 行「对话」不缩进；第 1 行「普通正文行」应明显向右缩进约 2em
                val dialogueLeft = indented.getHorizontalPosition(indented.getLineStart(0), usePrimaryDirection = true)
                val bodyLeft = indented.getHorizontalPosition(indented.getLineStart(1), usePrimaryDirection = true)
                val fullWidthSpaceLeft = indented.getHorizontalPosition(indented.getLineStart(3), usePrimaryDirection = true)
                val jumpLineLeft = indented.getHorizontalPosition(indented.getLineStart(6), usePrimaryDirection = true)
                assertEquals(0f, dialogueLeft, 0.5f)
                assertTrue(bodyLeft > 20f, "普通正文行应缩进约 2em，实际 left=$bodyLeft")
                assertEquals(0f, fullWidthSpaceLeft, 0.5f)
                assertTrue(jumpLineLeft > 20f, "含 [jump:N] 的普通行应缩进约 2em，实际 left=$jumpLineLeft")
            }
        }

    @Test
    fun leadingAndTrailingBlankLinesMatchPlainLineCounts() =
        runDesktopComposeUiTest(
            width = 480,
            height = 600,
            testTimeout = 30.seconds,
        ) {
            val samples = listOf(
                "\n第一段",
                "\n\n第一段",
                "第一段\n",
                "第一段\n\n",
                "\n第一段\n\n\n第二段\n",
            )
            val plainLayouts = arrayOfNulls<TextLayoutResult>(samples.size)
            val indentedLayouts = arrayOfNulls<TextLayoutResult>(samples.size)
            val style = TextStyle(fontSize = 16.sp, lineHeight = 26.sp)
            setContent {
                MaterialTheme {
                    samples.forEachIndexed { index, sample ->
                        val plain = buildNovelRichText(
                            value = sample,
                            marks = emptyList(),
                            linkColor = Color.Blue,
                            pageLabels = emptyMap(),
                            onLinkClick = {},
                            onPageJump = {},
                            firstLineIndent = false,
                        )
                        val indented = buildNovelRichText(
                            value = sample,
                            marks = emptyList(),
                            linkColor = Color.Blue,
                            pageLabels = emptyMap(),
                            onLinkClick = {},
                            onPageJump = {},
                            firstLineIndent = true,
                        )
                        Text(
                            text = plain.text,
                            style = style,
                            onTextLayout = { plainLayouts[index] = it },
                            modifier = Modifier.width(420.dp),
                        )
                        Text(
                            text = indented.text,
                            style = style,
                            onTextLayout = { indentedLayouts[index] = it },
                            modifier = Modifier.width(420.dp),
                        )
                    }
                }
            }

            runOnIdle {
                samples.forEachIndexed { index, sample ->
                    val plain = assertNotNull(plainLayouts[index])
                    val indented = assertNotNull(indentedLayouts[index])
                    assertEquals(
                        plain.lineCount,
                        indented.lineCount,
                        "样本 ${sample.replace("\n", "\\n")} 的行数应与未缩进版本完全一致",
                    )
                }
            }
        }

    @Test
    fun longSingleItemNovelLayoutsWithFirstLineIndentWithinReasonableTime() =
        runDesktopComposeUiTest(
            width = 400,
            height = 800,
            testTimeout = 30.seconds,
        ) {
            // 模拟没有 [newpage] 的长篇单段小说（1000 行）
            val longText = buildString {
                repeat(1000) { index ->
                    if (index > 0) append('\n')
                    if (index % 5 == 0) {
                        append("「第 $index 句对话，测试长篇小说单段排版性能。」")
                    } else {
                        append("这是第 $index 段普通正文，用于验证无分页符长篇小说开启首行缩进时的排版稳定性与耗时。")
                    }
                }
            }
            var layoutResult: TextLayoutResult? = null
            val elapsed = measureTime {
                val rich = buildNovelRichText(
                    value = longText,
                    marks = emptyList(),
                    linkColor = Color.Blue,
                    pageLabels = emptyMap(),
                    onLinkClick = {},
                    onPageJump = {},
                    firstLineIndent = true,
                )
                setContent {
                    MaterialTheme {
                        Text(
                            text = rich.text,
                            style = TextStyle(fontSize = 16.sp, lineHeight = 26.sp),
                            onTextLayout = { layoutResult = it },
                            modifier = Modifier.width(360.dp),
                        )
                    }
                }
                waitForIdle()
            }
            val result = assertNotNull(layoutResult)
            assertTrue(result.lineCount >= 1000, "应完整排版所有行，实际 lineCount=${result.lineCount}")
            println("NovelRichTextIndentLayoutTest: 1000-line indented novel layout elapsed=$elapsed, lines=${result.lineCount}")
        }
}
