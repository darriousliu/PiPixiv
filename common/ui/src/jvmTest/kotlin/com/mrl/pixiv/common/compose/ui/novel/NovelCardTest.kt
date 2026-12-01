package com.mrl.pixiv.common.compose.ui.novel

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.data.Tag
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.view_more
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class NovelCardTest {
    @Test
    fun seriesMetadataAndBookmarkActionsDoNotOpenTheNovel() = runDesktopComposeUiTest {
        val opened = mutableListOf<String>()
        setContent {
            MaterialExpressiveTheme {
                NovelCard(
                    title = "Novel title",
                    coverUrl = "",
                    onClick = { opened += "novel" },
                    seriesTitle = "Series",
                    onSeriesClick = { opened += "series" },
                    onViewMoreClick = { opened += "metadata" },
                    trailingActions = {
                        NovelBookmarkAction(
                            isBookmarked = false,
                            isPrivate = false,
                            count = 877,
                            onClick = { opened += "bookmark" },
                            onLongClick = { opened += "edit" },
                        )
                    },
                )
            }
        }
        // 点击紧靠系列链接的标题上沿，检查平台自动扩展的触区不会截走整卡点击。
        onNodeWithText("Novel title", useUnmergedTree = true).performTouchInput {
            click(Offset(2.dp.toPx(), 1.dp.toPx()))
        }
        runOnIdle { assertEquals(listOf("novel"), opened) }
        val series = onNode(hasText("Series") and hasClickAction())
        val seriesBounds = series.getUnclippedBoundsInRoot()
        val titleBounds = onNodeWithText("Novel title", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue(seriesBounds.bottom - seriesBounds.top < 48.dp)
        assertTrue(titleBounds.top - seriesBounds.bottom in 2.dp..4.dp)
        series.performTouchInput { click() }
        onNodeWithText(getString(RStrings.view_more)).performTouchInput { click() }
        onNodeWithText("877", useUnmergedTree = true).performTouchInput { longClick() }
        onNodeWithText("877", useUnmergedTree = true).performTouchInput { click() }
        runOnIdle { assertEquals(listOf("novel", "series", "metadata", "edit", "bookmark"), opened) }
    }

    @Test
    fun seriesPageAndDuplicateTitlesLeaveOnlyOneNovelTitle() = runDesktopComposeUiTest {
        var showSeries by mutableStateOf(false)
        var series by mutableStateOf("Series")
        setContent {
            MaterialExpressiveTheme {
                NovelCard(
                    title = "Novel title",
                    coverUrl = "",
                    onClick = {},
                    seriesTitle = series,
                    showSeriesTitle = showSeries,
                )
            }
        }
        onNodeWithText("Series").assertDoesNotExist()
        runOnIdle {
            showSeries = true
            series = "Novel title"
        }
        assertEquals(1, onAllNodes(hasText("Novel title"), useUnmergedTree = true).fetchSemanticsNodes().size)
        runOnIdle { series = "Series" }
        onNodeWithText("Series", useUnmergedTree = true).assertHasNoClickAction()
    }

    @Test
    fun collapsedBilingualTagsCountOnlyTheLabelsThatFit() = runDesktopComposeUiTest(width = 1280, height = 900) {
        val oversized = Tag("とても長いタグ".repeat(20), "完整译文")
        val shortTags = List(14) { index -> Tag("タグ$index", "译名$index") }
        val tags = listOf(oversized) + shortTags
        val date = "2024-08-23"
        var width by mutableStateOf(240.dp)
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(2.625f)) {
                MaterialExpressiveTheme {
                    NovelCard(
                        title = "Novel title",
                        coverUrl = "",
                        onClick = {},
                        author = "作者".repeat(14),
                        wordCount = 1933,
                        publicationDate = date,
                        tags = tags,
                        modifier = Modifier.width(width),
                    )
                }
            }
        }

        for (cardWidth in listOf(240.dp, 440.dp)) {
            runOnIdle { width = cardWidth }
            val labels = onAllNodes(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
                useUnmergedTree = true,
            ).fetchSemanticsNodes().flatMap { it.config[SemanticsProperties.Text] }.map { it.text }
            val visibleTags = labels.filter { it.startsWith("#") }
            val hidden = labels.single { it.startsWith("+") }.drop(1).toInt()
            assertTrue(visibleTags.isNotEmpty())
            assertEquals(shortTags.take(visibleTags.size).map { "#${it.name} ${it.translatedName}" }, visibleTags)
            assertEquals(tags.size - visibleTags.size, hidden)
            assertTrue("1933" in labels)
            val dateNode = onNodeWithText(date, useUnmergedTree = true)
            if (cardWidth == 440.dp) {
                val countTop = onNodeWithText("1933", useUnmergedTree = true).getUnclippedBoundsInRoot().top
                assertEquals(countTop, dateNode.getUnclippedBoundsInRoot().top)
            }
            dateNode.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { getLayout ->
                val layouts = mutableListOf<TextLayoutResult>()
                assertTrue(getLayout(layouts))
                val layout = layouts.single()
                assertEquals(1, layout.lineCount)
                assertEquals(date.length, layout.getLineEnd(0, visibleEnd = true))
            }
        }
    }
}
