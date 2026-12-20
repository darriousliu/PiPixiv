// Adapted from Google Material Icons (Rounded, trending_up).
// Source: https://fonts.google.com/icons
// SPDX-License-Identifier: Apache-2.0

package androidx.compose.material.icons.automirrored.rounded

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.materialSymbol
import androidx.compose.ui.graphics.vector.ImageVector

val Icons.AutoMirrored.Rounded.TrendingUp: ImageVector
    get() = trendingUp

private val trendingUp by lazy {
    materialSymbol("Rounded.TrendingUp", autoMirror = true) {
        moveTo(16.85f, 6.85f)
        lineToRelative(1.44f, 1.44f)
        lineToRelative(-4.88f, 4.88f)
        lineToRelative(-3.29f, -3.29f)
        curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0f)
        lineToRelative(-6f, 6.01f)
        curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0f, 1.41f)
        curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f)
        lineTo(9.41f, 12f)
        lineToRelative(3.29f, 3.29f)
        curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f)
        lineToRelative(5.59f, -5.58f)
        lineToRelative(1.44f, 1.44f)
        curveToRelative(0.31f, 0.31f, 0.85f, 0.09f, 0.85f, -0.35f)
        verticalLineTo(6.5f)
        curveTo(22f, 6.22f, 21.78f, 6f, 21.5f, 6f)
        horizontalLineToRelative(-4.29f)
        curveToRelative(-0.45f, 0f, -0.67f, 0.54f, -0.36f, 0.85f)
        close()
    }
}
