// Adapted from Google Material Symbols (Rounded, chevron_left, FILL=1).
// Source: https://fonts.google.com/icons
// SPDX-License-Identifier: Apache-2.0

package androidx.compose.material.icons.rounded

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.materialSymbol
import androidx.compose.ui.graphics.vector.ImageVector

val Icons.Rounded.ChevronLeft: ImageVector
    get() = chevronLeft

private val chevronLeft by lazy {
    materialSymbol("Rounded.ChevronLeft") {
        moveTo(11.4f, 12f)
        lineTo(15.3f, 8.1f)
        quadTo(15.57f, 7.82f, 15.57f, 7.4f)
        reflectiveQuadTo(15.3f, 6.7f)
        reflectiveQuadTo(14.6f, 6.43f)
        reflectiveQuadTo(13.9f, 6.7f)
        lineToRelative(-4.6f, 4.6f)
        quadToRelative(-0.15f, 0.15f, -0.21f, 0.33f)
        reflectiveQuadTo(9.02f, 12f)
        reflectiveQuadToRelative(0.06f, 0.38f)
        reflectiveQuadTo(9.3f, 12.7f)
        lineToRelative(4.6f, 4.6f)
        quadTo(14.17f, 17.58f, 14.6f, 17.58f)
        reflectiveQuadTo(15.3f, 17.3f)
        quadTo(15.57f, 17.02f, 15.57f, 16.6f)
        reflectiveQuadTo(15.3f, 15.9f)
        lineTo(11.4f, 12f)
        close()
    }
}
