package com.mrl.pixiv.common.compose.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridScope
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.theme.groupContainer

private val workCardAspectRatios = listOf(0.75f, 1.1f, 0.85f, 1.3f, 0.7f)

/** 在瀑布流作品网格初次加载时发出占位项，沿用当前网格的列宽和间距。 */
fun LazyStaggeredGridScope.workCardPlaceholders(count: Int = 12) {
    items(count, key = { "placeholder_work_$it" }, contentType = { "placeholder_work" }) { index ->
        WorkCardPlaceholder(Modifier.aspectRatio(workCardAspectRatios[index % workCardAspectRatios.size]))
    }
}

/** 在方形作品网格初次加载时发出方形占位项，沿用当前网格的列宽和间距。 */
fun LazyGridScope.workCardPlaceholders(count: Int = 12) {
    items(count, key = { "placeholder_work_$it" }, contentType = { "placeholder_work" }) {
        WorkCardPlaceholder(Modifier.aspectRatio(1f))
    }
}

/** 列表初次加载时发出整行作品卡占位项，适用于小说卡、漫画追更卡等，沿用当前列表的边距和间距。 */
fun LazyListScope.novelCardPlaceholders(count: Int = 6) {
    items(count, key = { "placeholder_novel_$it" }, contentType = { "placeholder_novel" }) {
        WorkCardPlaceholder(Modifier.height(112.dp))
    }
}

/** 在分组列表初次加载时发出一组分段占位项，使用内置段间距。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun LazyListScope.segmentedPlaceholders(count: Int) {
    if (count <= 0) return
    item(key = "placeholder_segmented_group", contentType = "placeholder_segmented_group") {
        Column(
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            repeat(count) { index ->
                Spacer(
                    Modifier.fillMaxWidth()
                        .height(56.dp)
                        .clip(ListItemDefaults.segmentedShapes(index, count).shape)
                        .background(MaterialTheme.colorScheme.groupContainer),
                )
            }
        }
    }
}

@Composable
private fun WorkCardPlaceholder(modifier: Modifier = Modifier) {
    Spacer(
        Modifier.fillMaxWidth()
            .then(modifier)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    )
}
