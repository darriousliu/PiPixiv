package com.mrl.pixiv.picture.components

import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateValue
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.mrl.pixiv.common.util.throttleClick
import kotlinx.collections.immutable.ImmutableList

@Composable
fun UgoiraPlayer(
    initialImage: String,
    images: ImmutableList<Pair<ImageBitmap, Long>>,
    loading: Boolean,
    playUgoira: Boolean,
    loadingUgoira: () -> Unit,
    downloadUgoira: () -> Unit,
    onToggleUgoira: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (images.isNotEmpty()) {
        if (playUgoira) {
            val infiniteTransition = rememberInfiniteTransition(label = "ugoiraPlayerTransition")
            val lastIndex = images.lastIndex
            val currentIndex by infiniteTransition.animateValue(
                initialValue = 0,
                targetValue = lastIndex,
                typeConverter = Int.VectorConverter,
                animationSpec = infiniteRepeatable(
                    animation = keyframes {
                        durationMillis = images.sumOf { it.second }.toInt().coerceAtLeast(1)
                        images.forEachIndexed { index, _ ->
                            if (index == 0) {
                                0 at 0
                            } else {
                                index at images.subList(0, index).sumOf { it.second }.toInt()
                            }
                        }
                    }
                ),
                label = "ugoiraPlayerTransition"
            )
            Image(
                bitmap = images[currentIndex].first,
                contentDescription = null,
                contentScale = ContentScale.FillWidth,
                modifier = modifier
                    .fillMaxWidth()
                    .throttleClick(
                        onLongClick = downloadUgoira
                    ) {
                        onToggleUgoira()
                    },
            )
        } else {
            Box(modifier = modifier) {
                Image(
                    bitmap = images[0].first,
                    contentDescription = null,
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier
                        .fillMaxWidth()
                        .throttleClick(
                            onLongClick = downloadUgoira
                        ),
                )
                UgoiraPlayButton(
                    onClick = onToggleUgoira,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
    } else {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .throttleClick(onLongClick = downloadUgoira)
        ) {
            AsyncImage(
                model = initialImage,
                contentDescription = null,
                modifier = Modifier.fillMaxWidth(),
                contentScale = ContentScale.FillWidth
            )
            if (loading) {
                ContainedLoadingIndicator(
                    modifier = Modifier.align(Alignment.Center),
                )
            } else {
                UgoiraPlayButton(
                    onClick = loadingUgoira,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
    }
}

@Composable
private fun UgoiraPlayButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilledTonalIconButton(
        onClick = onClick,
        modifier = modifier.size(IconButtonDefaults.mediumContainerSize()),
        // 浮在作品图片上的控件按规范使用中性底色作为例外，避免与作品配色冲突。
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        shapes = IconButtonDefaults.shapes(),
    ) {
        Icon(imageVector = Icons.Rounded.PlayArrow, contentDescription = null)
    }
}
