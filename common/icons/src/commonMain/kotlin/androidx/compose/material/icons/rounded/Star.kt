// 改编自 Google Material Symbols（Rounded，star，FILL=1）。
// 来源：https://fonts.google.com/icons
// SPDX-License-Identifier: Apache-2.0

package androidx.compose.material.icons.rounded

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.materialSymbol
import androidx.compose.ui.graphics.vector.ImageVector

val Icons.Rounded.Star: ImageVector
    get() = star

private val star by lazy {
    materialSymbol("Rounded.Star") {
        moveTo(12f, 17.275f)
        lineTo(7.85f, 19.775f)
        quadToRelative(-0.275f, 0.175f, -0.575f, 0.15f)
        reflectiveQuadToRelative(-0.525f, -0.2f)
        quadToRelative(-0.225f, -0.175f, -0.35f, -0.4375f)
        reflectiveQuadToRelative(-0.05f, -0.5875f)
        lineToRelative(1.1f, -4.725f)
        lineToRelative(-3.675f, -3.175f)
        quadToRelative(-0.25f, -0.225f, -0.3125f, -0.5125f)
        reflectiveQuadTo(3.5f, 9.725f)
        quadToRelative(0.1f, -0.275f, 0.3f, -0.45f)
        reflectiveQuadToRelative(0.55f, -0.225f)
        lineToRelative(4.85f, -0.425f)
        lineToRelative(1.875f, -4.45f)
        quadToRelative(0.125f, -0.3f, 0.3875f, -0.45f)
        reflectiveQuadToRelative(0.5375f, -0.15f)
        quadToRelative(0.275f, 0f, 0.5375f, 0.15f)
        reflectiveQuadToRelative(0.3875f, 0.45f)
        lineToRelative(1.875f, 4.45f)
        lineToRelative(4.85f, 0.425f)
        quadToRelative(0.35f, 0.05f, 0.55f, 0.225f)
        reflectiveQuadToRelative(0.3f, 0.45f)
        quadToRelative(0.1f, 0.275f, 0.0375f, 0.5625f)
        reflectiveQuadTo(20.225f, 10.8f)
        lineTo(16.55f, 13.975f)
        lineToRelative(1.1f, 4.725f)
        quadToRelative(0.075f, 0.325f, -0.05f, 0.5875f)
        reflectiveQuadTo(17.25f, 19.725f)
        quadToRelative(-0.225f, 0.175f, -0.525f, 0.2f)
        reflectiveQuadToRelative(-0.575f, -0.15f)
        lineTo(12f, 17.275f)
        close()
    }
}
