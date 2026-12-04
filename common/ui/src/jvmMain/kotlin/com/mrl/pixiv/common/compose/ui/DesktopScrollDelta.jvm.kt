package com.mrl.pixiv.common.compose.ui

import androidx.compose.ui.awt.awtEventOrNull
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.util.Platform
import com.mrl.pixiv.common.util.platform
import java.awt.event.MouseWheelEvent
import kotlin.math.abs
import kotlin.math.sqrt

internal fun AwaitPointerEventScope.verticalDesktopScrollDelta(event: PointerEvent): Float {
    val offset = when (event.type) {
        PointerEventType.Scroll -> wheelOffset(event)
        PointerEventType.PanMove -> {
            // Tao 的触控板平移已经使用像素，合并这一帧内的采样，与 Foundation 一致。
            val change = event.changes.first()
            -change.historical.fold(change.panOffset) { total, sample -> total + sample.panOffset }
        }
        else -> return 0f
    }
    return if (abs(offset.y) >= abs(offset.x)) offset.y else 0f
}

// 与 Foundation 的 DesktopScrollConfig 一致，将滚轮刻度或页数转换为视口内的像素位移。
private fun AwaitPointerEventScope.wheelOffset(event: PointerEvent): Offset {
    val wheel = event.awtEventOrNull as? MouseWheelEvent
    fun step(viewport: Int) = when {
        wheel?.scrollType == MouseWheelEvent.WHEEL_BLOCK_SCROLL -> viewport.toFloat()
        platform == Platform.Desktop.MacOS -> 10.dp.toPx()
        platform == Platform.Desktop.Linux -> sqrt(viewport.toFloat())
        else -> viewport / 20f
    }
    val ticks = event.changes.fold(Offset.Zero) { total, change -> total + change.scrollDelta }
    val amount = wheel?.scrollAmount?.toFloat() ?: 1f
    return Offset(-ticks.x * step(size.width), -ticks.y * step(size.height)) * amount
}
