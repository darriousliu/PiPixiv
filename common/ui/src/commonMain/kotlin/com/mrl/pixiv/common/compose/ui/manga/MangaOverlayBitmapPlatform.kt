package com.mrl.pixiv.common.compose.ui.manga

import androidx.compose.ui.graphics.ImageBitmap

/**
 * 将已绘制完成的离屏气泡缩放快照标记为不可变：
 * - 在 Skiko 平台（iOS / Desktop）标记 `SkBitmap.setImmutable()`，使 `drawImage` 零拷贝共享像素；
 * - 在 Android 平台调用 `prepareToDraw()` 预热纹理上传。
 */
internal expect fun ImageBitmap.markImmutableForOverlay()
