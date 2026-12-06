package com.mrl.pixiv.common.compose.ui.novel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.data.Tag

private val TagHorizontalPadding = 6.dp

@Composable
internal fun NovelCardTags(tags: List<Tag>) {
    val labels = remember(tags) {
        tags.map { tag ->
            if (tag.translatedName.isBlank() || tag.name == tag.translatedName) {
                "#${tag.name}"
            } else {
                "#${tag.name} ${tag.translatedName}"
            }
        }
    }
    val measurer = rememberTextMeasurer()
    val textStyle = MaterialTheme.typography.labelSmall
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val availableWidth = constraints.maxWidth
        val visibleIndices = remember(labels, availableWidth, measurer, textStyle, density) {
            val horizontalPadding = with(density) { TagHorizontalPadding.roundToPx() * 2 }
            val spacing = with(density) { 4.dp.roundToPx() }
            fun chipWidth(label: String): Int {
                val textWidth = measurer.measure(
                    label,
                    style = textStyle,
                    maxLines = 1,
                    softWrap = false,
                ).size.width
                return textWidth + horizontalPadding
            }
            visibleNovelTagIndices(
                widths = labels.map(::chipWidth),
                availableWidth = availableWidth,
                spacing = spacing,
                overflowWidth = { chipWidth("+$it") },
            )
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            maxLines = 2,
        ) {
            visibleIndices.forEach { index -> NovelTagChip(labels[index]) }
            if (visibleIndices.size < labels.size) NovelTagChip("+${labels.size - visibleIndices.size}")
        }
    }
}

/** 最多两行，跳过无法完整显示的标签，余量交给后续较短的标签。 */
internal fun visibleNovelTagIndices(
    widths: List<Int>,
    availableWidth: Int,
    spacing: Int,
    overflowWidth: (Int) -> Int,
): List<Int> {
    fun fit(reserveOverflow: Boolean): List<Int> = buildList {
        var line = 1
        var used = 0
        for ([index, width] in widths.withIndex()) {
            if (width > availableWidth) continue
            val nextWidth = if (used == 0) width else used + spacing + width
            val wraps = nextWidth > availableWidth
            val nextLine = if (wraps) line + 1 else line
            if (nextLine > 2) continue
            val occupied = if (wraps) width else nextWidth
            val remaining = widths.size - size - 1
            if (reserveOverflow && nextLine == 2 && remaining > 0 &&
                occupied + spacing + overflowWidth(remaining) > availableWidth
            ) continue
            add(index)
            line = nextLine
            used = occupied
        }
    }

    // 所有标签正好放得下时，最后一行无需为计数占位。
    val allThatFit = fit(reserveOverflow = false)
    return if (allThatFit.size == widths.size) allThatFit else fit(reserveOverflow = true)
}

@Composable
private fun NovelTagChip(label: String) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = TagHorizontalPadding, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            softWrap = false,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
