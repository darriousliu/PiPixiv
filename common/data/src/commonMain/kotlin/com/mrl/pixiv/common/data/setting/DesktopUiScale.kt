package com.mrl.pixiv.common.data.setting

import kotlin.math.roundToInt

const val DESKTOP_UI_SCALE_MIN = 0.75f
const val DESKTOP_UI_SCALE_MAX = 2.0f
const val DESKTOP_UI_SCALE_DEFAULT = 1.0f
const val DESKTOP_UI_SCALE_STEP = 0.05f

/** 设置弹窗中的常用缩放预设。 */
val DESKTOP_UI_SCALE_PRESETS = listOf(0.75f, 0.90f, 1.00f, 1.10f, 1.25f, 1.50f, 1.75f, 2.00f)

/** 桌面端快捷键递增/递减时使用的档位序列。 */
private val DESKTOP_UI_SCALE_SHORTCUT_STOPS =
    listOf(0.75f, 0.80f, 0.90f, 1.00f, 1.10f, 1.25f, 1.50f, 1.75f, 2.00f)

private const val SCALE_EPSILON = 0.001f

/** 将桌面端界面缩放倍率约束在合法范围内并归一到两位小数，避免浮点精度误差。 */
fun normalizeDesktopUiScale(scale: Float): Float {
    if (!scale.isFinite()) return DESKTOP_UI_SCALE_DEFAULT
    val clamped = scale.coerceIn(DESKTOP_UI_SCALE_MIN, DESKTOP_UI_SCALE_MAX)
    return (clamped * 100f).roundToInt() / 100f
}

/** 将缩放倍率吸附到 5% 步进刻度。 */
fun snapDesktopUiScaleToStep(scale: Float): Float {
    val normalized = normalizeDesktopUiScale(scale)
    val stepIndex = ((normalized - DESKTOP_UI_SCALE_MIN) / DESKTOP_UI_SCALE_STEP).roundToInt()
    val snapped = DESKTOP_UI_SCALE_MIN + stepIndex * DESKTOP_UI_SCALE_STEP
    return normalizeDesktopUiScale(snapped)
}

/** 返回当前倍率之上的下一个快捷键缩放档位。 */
fun stepUpDesktopUiScale(current: Float): Float {
    val normalized = normalizeDesktopUiScale(current)
    return DESKTOP_UI_SCALE_SHORTCUT_STOPS.firstOrNull { it > normalized + SCALE_EPSILON }
        ?: DESKTOP_UI_SCALE_MAX
}

/** 返回当前倍率之下的上一个快捷键缩放档位。 */
fun stepDownDesktopUiScale(current: Float): Float {
    val normalized = normalizeDesktopUiScale(current)
    return DESKTOP_UI_SCALE_SHORTCUT_STOPS.lastOrNull { it < normalized - SCALE_EPSILON }
        ?: DESKTOP_UI_SCALE_MIN
}

/** 将缩放倍率格式化为百分比文本，例如 `100%`、`125%`。 */
fun formatDesktopUiScalePercent(scale: Float): String =
    "${(normalizeDesktopUiScale(scale) * 100f).roundToInt()}%"
