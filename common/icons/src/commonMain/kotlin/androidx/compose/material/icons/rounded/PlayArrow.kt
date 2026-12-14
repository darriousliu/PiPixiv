// Adapted from Google Material Symbols (Rounded, play_arrow, FILL=1).
// Source: https://fonts.google.com/icons
// SPDX-License-Identifier: Apache-2.0

package androidx.compose.material.icons.rounded

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.materialSymbol
import androidx.compose.ui.graphics.vector.ImageVector

val Icons.Rounded.PlayArrow: ImageVector
    get() = playArrow

private val playArrow by lazy {
    materialSymbol("Rounded.PlayArrow") {
        moveTo(8f, 17.18f)
        verticalLineToRelative(-10.35f)
        quadToRelative(0f, -0.43f, 0.3f, -0.71f)
        reflectiveQuadToRelative(0.7f, -0.29f)
        quadToRelative(0.13f, 0f, 0.26f, 0.04f)
        reflectiveQuadTo(9.53f, 5.98f)
        lineToRelative(8.15f, 5.18f)
        quadToRelative(0.23f, 0.15f, 0.34f, 0.38f)
        reflectiveQuadToRelative(0.11f, 0.48f)
        quadToRelative(0f, 0.25f, -0.11f, 0.48f)
        reflectiveQuadTo(17.68f, 12.85f)
        lineTo(9.53f, 18.03f)
        quadToRelative(-0.13f, 0.08f, -0.26f, 0.11f)
        reflectiveQuadTo(9f, 18.18f)
        quadToRelative(-0.4f, 0f, -0.7f, -0.29f)
        reflectiveQuadTo(8f, 17.18f)
        close()
    }
}
