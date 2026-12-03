package com.mrl.pixiv.common.compose.ui.image

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.mrl.pixiv.common.compose.theme.groupInset
import com.mrl.pixiv.common.util.allowRgb565
import com.mrl.pixiv.common.util.throttleClick

/**
 * 圆形用户头像。地址为空时显示占位底色和人物图标；加载中显示同形状的占位色块。
 */
@Composable
fun UserAvatar(
    url: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentDescription: String = "",
    contentScale: ContentScale = ContentScale.Crop,
    placeholderColor: Color = MaterialTheme.colorScheme.groupInset,
) {
    if (url.isEmpty()) {
        Box(
            modifier = modifier
                .clip(CircleShape)
                .background(placeholderColor),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = contentDescription.ifEmpty { null },
                modifier = Modifier.fillMaxSize(0.6f),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    } else {
        LoadingImage(
            model = ImageRequest.Builder(LocalPlatformContext.current)
                .data(url)
                .allowRgb565(true)
                .build(),
            contentDescription = contentDescription,
            contentScale = contentScale,
            loadingContent = { Box(Modifier.matchParentSize().background(placeholderColor)) },
            modifier = (onClick?.let { modifier.throttleClick(onClick = it) } ?: modifier)
                .clip(CircleShape),
        )
    }
}
