// Adapted from Google Material Symbols (Rounded, warning, FILL=1).
// Source: https://fonts.google.com/icons
// SPDX-License-Identifier: Apache-2.0

package androidx.compose.material.icons.rounded

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.materialSymbol
import androidx.compose.ui.graphics.vector.ImageVector

val Icons.Rounded.Warning: ImageVector
    get() = warning

private val warning by lazy {
    materialSymbol("Rounded.Warning") {
        moveTo(2.73f, 21f)
        quadTo(2.45f, 21f, 2.23f, 20.86f)
        reflectiveQuadTo(1.88f, 20.5f)
        reflectiveQuadTo(1.74f, 20.01f)
        reflectiveQuadTo(1.88f, 19.5f)
        lineToRelative(9.25f, -16f)
        quadTo(11.28f, 3.25f, 11.51f, 3.13f)
        reflectiveQuadTo(12f, 3f)
        reflectiveQuadToRelative(0.49f, 0.13f)
        reflectiveQuadTo(12.88f, 3.5f)
        lineToRelative(9.25f, 16f)
        quadToRelative(0.15f, 0.25f, 0.14f, 0.51f)
        reflectiveQuadTo(22.13f, 20.5f)
        reflectiveQuadToRelative(-0.35f, 0.36f)
        reflectiveQuadTo(21.28f, 21f)
        horizontalLineTo(2.73f)
        close()
        moveToRelative(9.99f, -3.29f)
        quadTo(13f, 17.43f, 13f, 17f)
        reflectiveQuadTo(12.71f, 16.29f)
        reflectiveQuadTo(12f, 16f)
        reflectiveQuadToRelative(-0.71f, 0.29f)
        reflectiveQuadTo(11f, 17f)
        reflectiveQuadToRelative(0.29f, 0.71f)
        reflectiveQuadTo(12f, 18f)
        reflectiveQuadToRelative(0.71f, -0.29f)
        close()
        moveToRelative(0f, -3f)
        quadTo(13f, 14.43f, 13f, 14f)
        verticalLineTo(11f)
        quadToRelative(0f, -0.43f, -0.29f, -0.71f)
        reflectiveQuadTo(12f, 10f)
        reflectiveQuadToRelative(-0.71f, 0.29f)
        reflectiveQuadTo(11f, 11f)
        verticalLineToRelative(3f)
        quadToRelative(0f, 0.42f, 0.29f, 0.71f)
        reflectiveQuadTo(12f, 15f)
        reflectiveQuadToRelative(0.71f, -0.29f)
        close()
    }
}
