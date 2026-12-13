// Adapted from Google Material Symbols (Rounded, folder, FILL=1).
// Source: https://fonts.google.com/icons
// SPDX-License-Identifier: Apache-2.0

package androidx.compose.material.icons.rounded

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.materialSymbol
import androidx.compose.ui.graphics.vector.ImageVector

val Icons.Rounded.Folder: ImageVector
    get() = folder

private val folder by lazy {
    materialSymbol("Rounded.Folder") {
        moveTo(4f, 20f)
        quadTo(3.18f, 20f, 2.59f, 19.41f)
        reflectiveQuadTo(2f, 18f)
        verticalLineTo(6f)
        quadTo(2f, 5.18f, 2.59f, 4.59f)
        reflectiveQuadTo(4f, 4f)
        horizontalLineTo(9.18f)
        quadToRelative(0.4f, 0f, 0.76f, 0.15f)
        reflectiveQuadToRelative(0.64f, 0.43f)
        lineTo(12f, 6f)
        horizontalLineToRelative(8f)
        quadToRelative(0.83f, 0f, 1.41f, 0.59f)
        quadTo(22f, 7.18f, 22f, 8f)
        verticalLineTo(18f)
        quadToRelative(0f, 0.82f, -0.59f, 1.41f)
        reflectiveQuadTo(20f, 20f)
        horizontalLineTo(4f)
        close()
    }
}
