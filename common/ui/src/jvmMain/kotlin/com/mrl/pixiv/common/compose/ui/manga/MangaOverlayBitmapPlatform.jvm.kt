package com.mrl.pixiv.common.compose.ui.manga

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap

internal actual fun ImageBitmap.markImmutableForOverlay() {
    asSkiaBitmap().setImmutable()
}
