package com.mrl.pixiv.common.compose.ui.manga

import androidx.compose.ui.graphics.ImageBitmap

internal actual fun ImageBitmap.markImmutableForOverlay() {
    prepareToDraw()
}
