package androidx.compose.material3

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Interpolatable
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection

@Stable
internal fun IconButtonColors.containerColor(enabled: Boolean): Color =
    if (enabled) containerColor else disabledContainerColor

@Stable
internal fun IconButtonColors.contentColor(enabled: Boolean): Color =
    if (enabled) contentColor else disabledContentColor

/** 支持长按、双击与 M3 Expressive 按压形变的图标按钮。 */
@Composable
fun IconButton(
    onClick: () -> Unit,
    shapes: IconButtonShapes,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onDoubleClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    colors: IconButtonColors = IconButtonDefaults.iconButtonColors(),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) {
    @Suppress("NAME_SHADOWING")
    val interactionSource = interactionSource ?: remember { MutableInteractionSource() }
    val shape = rememberMorphingIconButtonShape(
        shapes = shapes,
        interactionSource = interactionSource,
    )
    IconButtonImpl(
        onClick = onClick,
        modifier = modifier,
        onLongClick = onLongClick,
        onDoubleClick = onDoubleClick,
        enabled = enabled,
        colors = colors,
        interactionSource = interactionSource,
        shape = shape,
        content = content,
    )
}

@Composable
private fun rememberMorphingIconButtonShape(
    shapes: IconButtonShapes,
    interactionSource: MutableInteractionSource,
): Shape {
    if (shapes.shape == shapes.pressedShape) {
        return shapes.shape
    }
    val pressed by interactionSource.collectIsPressedAsState()
    if (shapes.shape is CornerBasedShape && shapes.pressedShape is CornerBasedShape) {
        // 与官方 M3 Expressive IconButton 一致，使用 defaultEffectsSpec 避免按压形变回弹。
        val progress = animateFloatAsState(
            targetValue = if (pressed) 1f else 0f,
            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
            label = "IconButtonMorphProgress",
        )
        return remember(shapes, progress) {
            object : Shape {
                override fun createOutline(
                    size: Size,
                    layoutDirection: LayoutDirection,
                    density: Density,
                ): Outline {
                    val value = progress.value
                    val morphed = when (value) {
                        0f -> shapes.shape
                        1f -> shapes.pressedShape
                        else -> (Interpolatable.lerp(shapes.shape, shapes.pressedShape, value) as? Shape)
                            ?: if (value >= 0.5f) shapes.pressedShape else shapes.shape
                    }
                    return morphed.createOutline(size, layoutDirection, density)
                }
            }
        }
    }
    return if (pressed) shapes.pressedShape else shapes.shape
}

@Composable
private fun IconButtonImpl(
    modifier: Modifier,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    onDoubleClick: (() -> Unit)?,
    enabled: Boolean,
    shape: Shape,
    colors: IconButtonColors,
    interactionSource: MutableInteractionSource?,
    content: @Composable () -> Unit,
) {
    @Suppress("NAME_SHADOWING")
    val interactionSource = interactionSource ?: remember { MutableInteractionSource() }
    Box(
        modifier =
            modifier
                .minimumInteractiveComponentSize()
                .size(IconButtonDefaults.smallContainerSize())
                .clip(shape)
                .background(color = colors.containerColor(enabled), shape = shape)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick,
                    onDoubleClick = onDoubleClick,
                    enabled = enabled,
                    role = Role.Button,
                    interactionSource = interactionSource,
                    indication = ripple(),
                )
                .childSemantics(),
        contentAlignment = Alignment.Center,
    ) {
        val contentColor = colors.contentColor(enabled)
        CompositionLocalProvider(LocalContentColor provides contentColor, content = content)
    }
}

private fun Modifier.childSemantics() = this
