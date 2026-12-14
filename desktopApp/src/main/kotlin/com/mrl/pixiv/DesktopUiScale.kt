package com.mrl.pixiv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import com.mrl.pixiv.common.data.setting.DESKTOP_UI_SCALE_DEFAULT
import com.mrl.pixiv.common.data.setting.normalizeDesktopUiScale
import com.mrl.pixiv.common.data.setting.stepDownDesktopUiScale
import com.mrl.pixiv.common.data.setting.stepUpDesktopUiScale

/**
 * 为桌面端应用内容子树提供整体 UI 缩放后的 [LocalDensity] 与同步换算的 [LocalWindowInfo]。
 *
 * 始终保持同一层 [CompositionLocalProvider] 结构，避免在 100% 与非 100% 倍率之间切换时
 * 重建整棵应用组合树并丢失导航或滚动状态。
 */
@Composable
internal fun ProvideDesktopUiScale(
    uiScale: Float,
    content: @Composable () -> Unit,
) {
    val scale = normalizeDesktopUiScale(uiScale)
    val baseDensity = LocalDensity.current
    val baseWindowInfo = LocalWindowInfo.current
    val scaledDensity = remember(baseDensity, scale) {
        if (scale == DESKTOP_UI_SCALE_DEFAULT) {
            baseDensity
        } else {
            Density(
                density = baseDensity.density * scale,
                fontScale = baseDensity.fontScale,
            )
        }
    }
    val scaledWindowInfo = remember(baseWindowInfo, scaledDensity, scale) {
        if (scale == DESKTOP_UI_SCALE_DEFAULT) {
            baseWindowInfo
        } else {
            ScaledDesktopWindowInfo(
                delegate = baseWindowInfo,
                density = scaledDensity,
                scale = scale,
            )
        }
    }
    CompositionLocalProvider(
        LocalDensity provides scaledDensity,
        LocalWindowInfo provides scaledWindowInfo,
        content = content,
    )
}

/**
 * 代理底层窗口信息，保留真实物理像素 [containerSize]，并将 [containerDpSize]
 * 按缩放后的 [density] 同步换算，确保与 `currentWindowAdaptiveInfoV2()` 口径一致。
 */
@Stable
internal class ScaledDesktopWindowInfo(
    private val delegate: WindowInfo,
    private val density: Density,
    private val scale: Float,
) : WindowInfo by delegate {
    override val containerDpSize: DpSize
        get() {
            val size = delegate.containerSize
            return when {
                size.width > 0 && size.height > 0 -> with(density) {
                    DpSize(size.width.toDp(), size.height.toDp())
                }

                delegate.containerDpSize != DpSize.Unspecified -> DpSize(
                    width = delegate.containerDpSize.width / scale,
                    height = delegate.containerDpSize.height / scale,
                )

                else -> DpSize.Unspecified
            }
        }
}

/** 处理桌面端全局缩放快捷键：`Ctrl/Cmd + =/+` 放大、`Ctrl/Cmd + -` 缩小、`Ctrl/Cmd + 0` 重置。 */
internal fun handleDesktopUiScaleShortcut(
    event: KeyEvent,
    isMacOs: Boolean,
    currentScale: Float,
    onScaleChange: (Float) -> Unit,
): Boolean {
    val isPrimaryModifierPressed = if (isMacOs) event.isMetaPressed else event.isCtrlPressed
    val isOtherModifierPressed = if (isMacOs) {
        event.isCtrlPressed || event.isAltPressed
    } else {
        event.isMetaPressed || event.isAltPressed
    }
    val targetScale = resolveDesktopUiScaleShortcut(
        key = event.key,
        type = event.type,
        isPrimaryModifierPressed = isPrimaryModifierPressed,
        isOtherModifierPressed = isOtherModifierPressed,
        isShiftPressed = event.isShiftPressed,
        currentScale = currentScale,
    ) ?: return false

    if (targetScale != normalizeDesktopUiScale(currentScale)) {
        onScaleChange(targetScale)
    }
    return true
}

internal fun resolveDesktopUiScaleShortcut(
    key: Key,
    type: KeyEventType,
    isPrimaryModifierPressed: Boolean,
    isOtherModifierPressed: Boolean,
    isShiftPressed: Boolean,
    currentScale: Float,
): Float? {
    if (type != KeyEventType.KeyDown || !isPrimaryModifierPressed || isOtherModifierPressed) {
        return null
    }
    return when (key) {
        Key.Equals,
        Key.Plus,
        Key.NumPadAdd,
        -> stepUpDesktopUiScale(currentScale)

        Key.Minus,
        Key.NumPadSubtract,
        -> if (!isShiftPressed) stepDownDesktopUiScale(currentScale) else null

        Key.Zero,
        Key.NumPad0,
        -> if (!isShiftPressed) DESKTOP_UI_SCALE_DEFAULT else null

        else -> null
    }
}
