package com.mrl.pixiv.common.compose.listener

import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import com.mrl.pixiv.common.util.Platform
import com.mrl.pixiv.common.util.platform

/** 判断当前平台是否使用 Command（Meta）作为主命令修饰键（macOS 与 Apple 平台外接键盘）。 */
fun Platform.usesMetaAsPrimaryModifier(): Boolean =
    this == Platform.Desktop.MacOS || this is Platform.Apple

/** 判断键盘事件是否不带命令修饰键（`Ctrl` / `Meta` / `Alt`），可选放行 `Shift`（用于 `+` 等符号键）。 */
fun KeyEvent.hasNoCommandModifiers(allowShift: Boolean = false): Boolean =
    !isCtrlPressed && !isMetaPressed && !isAltPressed && (allowShift || !isShiftPressed)

/** 判断指针事件是否不带命令修饰键（`Ctrl` / `Meta` / `Alt` / `Shift`）。 */
fun PointerKeyboardModifiers.hasNoCommandModifiers(allowShift: Boolean = false): Boolean =
    !isCtrlPressed && !isMetaPressed && !isAltPressed && (allowShift || !isShiftPressed)

/** 判断键盘事件是否仅按下当前平台的主命令修饰键（macOS/Apple 为 `Meta`，其余平台为 `Ctrl`）。 */
fun KeyEvent.isPrimaryModifierOnly(
    useMetaPrimary: Boolean = platform.usesMetaAsPrimaryModifier(),
    allowShift: Boolean = false,
): Boolean = isPrimaryModifierMatch(
    isCtrlPressed = isCtrlPressed,
    isMetaPressed = isMetaPressed,
    isAltPressed = isAltPressed,
    isShiftPressed = isShiftPressed,
    useMetaPrimary = useMetaPrimary,
    allowShift = allowShift,
)

/** 判断指针事件是否仅按下当前平台的主命令修饰键（用于 `Cmd/Ctrl + 滚轮` 缩放与主修饰键点击等手势）。 */
fun PointerKeyboardModifiers.isPrimaryModifierOnly(
    useMetaPrimary: Boolean = platform.usesMetaAsPrimaryModifier(),
    allowShift: Boolean = false,
): Boolean = isPrimaryModifierMatch(
    isCtrlPressed = isCtrlPressed,
    isMetaPressed = isMetaPressed,
    isAltPressed = isAltPressed,
    isShiftPressed = isShiftPressed,
    useMetaPrimary = useMetaPrimary,
    allowShift = allowShift,
)

internal fun isPrimaryModifierMatch(
    isCtrlPressed: Boolean,
    isMetaPressed: Boolean,
    isAltPressed: Boolean,
    isShiftPressed: Boolean,
    useMetaPrimary: Boolean,
    allowShift: Boolean,
): Boolean {
    val primaryPressed = if (useMetaPrimary) isMetaPressed else isCtrlPressed
    val oppositePrimaryPressed = if (useMetaPrimary) isCtrlPressed else isMetaPressed
    return primaryPressed && !oppositePrimaryPressed && !isAltPressed && (allowShift || !isShiftPressed)
}
