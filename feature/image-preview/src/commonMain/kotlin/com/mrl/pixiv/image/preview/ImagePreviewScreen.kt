package com.mrl.pixiv.image.preview

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.github.panpf.zoomimage.CoilZoomAsyncImage
import com.mrl.pixiv.common.compose.navigationSharedImage
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import com.mrl.pixiv.common.router.PictureImageKey
import com.mrl.pixiv.common.util.RStrings
import com.mrl.pixiv.strings.back
import kotlin.math.abs
import org.jetbrains.compose.resources.stringResource

private enum class ImageLoadState { Loading, Loaded, Failed }

@Composable
fun ImagePreviewScreen(
    imageUrls: List<String>,
    initialIndex: Int,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    sharedImage: PictureImageKey? = null,
) {
    if (imageUrls.isEmpty()) {
        LaunchedEffect(Unit) {
            onBack()
        }
        return
    }

    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, imageUrls.lastIndex),
        pageCount = { imageUrls.size }
    )
    val pageLoadStates = remember(imageUrls) { mutableStateMapOf<Int, ImageLoadState>() }
    val safeInitialIndex = initialIndex.coerceIn(0, imageUrls.lastIndex)
    val dismissDistance = with(LocalDensity.current) { 120.dp.toPx() }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val backgroundAlpha = (1f - abs(dragOffsetY) / (dismissDistance * 3f))
        .coerceIn(0.45f, 1f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = backgroundAlpha))
            .pointerInput(onBack, dismissDistance) {
                detectDragGestures(
                    onDragCancel = {
                        dragOffsetY = 0f
                    },
                    onDragEnd = {
                        if (abs(dragOffsetY) > dismissDistance) {
                            onBack()
                        }
                        dragOffsetY = 0f
                    },
                    onDrag = { change, dragAmount ->
                        if (abs(dragAmount.y) > abs(dragAmount.x)) {
                            change.consume()
                            dragOffsetY += dragAmount.y
                        }
                    }
                )
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = dragOffsetY
                }
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val loadState = pageLoadStates[page] ?: ImageLoadState.Loading
                val transitionKey = sharedImage?.takeIf {
                    page == safeInitialIndex && page == pagerState.currentPage
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    CoilZoomAsyncImage(
                        model = imageUrls[page],
                        contentDescription = null,
                        modifier = Modifier
                            .navigationSharedImage(transitionKey)
                            .fillMaxSize(),
                        contentScale = ContentScale.Fit,
                        onLoading = {
                            pageLoadStates[page] = ImageLoadState.Loading
                        },
                        onSuccess = {
                            pageLoadStates[page] = ImageLoadState.Loaded
                        },
                        onError = {
                            pageLoadStates[page] = ImageLoadState.Failed
                        },
                    )
                    when (loadState) {
                        ImageLoadState.Loading -> LoadingIndicator(
                            modifier = Modifier.align(Alignment.Center),
                        )
                        ImageLoadState.Failed -> Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            modifier = Modifier.align(Alignment.Center),
                            tint = Color.White,
                        )
                        ImageLoadState.Loaded -> Unit
                    }
                }
            }
            ImagePreviewTopBar(
                currentPage = pagerState.currentPage + 1,
                pageCount = imageUrls.size,
                onBack = onBack,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        }
    }
}

@Composable
private fun ImagePreviewTopBar(
    currentPage: Int,
    pageCount: Int,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 浮在全屏图片上的控件按规范使用中性底色作为例外，避免与作品配色冲突。
        FilledTonalIconButton(
            onClick = onBack,
            shapes = IconButtonDefaults.shapes(),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(RStrings.back),
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        if (pageCount > 1) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Text(
                    text = "$currentPage/$pageCount",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelLarge.tabularNumbers,
                )
            }
        }
    }
}
