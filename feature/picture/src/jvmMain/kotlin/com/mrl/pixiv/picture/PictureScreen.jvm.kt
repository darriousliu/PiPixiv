package com.mrl.pixiv.picture

import androidx.compose.runtime.Composable
import com.mrl.pixiv.common.util.throttleClick

@Composable
internal actual fun rememberClickWithPermission(onClick: () -> Unit): () -> Unit =
    throttleClick(onClick = onClick)
