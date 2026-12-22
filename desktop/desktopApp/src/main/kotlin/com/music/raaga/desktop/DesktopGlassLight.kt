package com.music.raaga.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Diagonal specular highlight caught along the bevel of a surface: crispest in the top-left and
 * bottom-right corners, soft along the long edges. Pure draw-cache work with zero extra allocations
 * across frames.
 */
internal fun Modifier.specularRim(
    shape: Shape,
    strength: Float = 0.52f,
    width: Dp = 0.85.dp,
): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val light = Brush.linearGradient(
        0f to Color.White,
        0.30f to Color.White.copy(alpha = 0.16f),
        0.70f to Color.White.copy(alpha = 0.08f),
        1f to Color.White.copy(alpha = 0.65f),
        start = Offset.Zero,
        end = Offset(size.width, size.height),
    )
    onDrawWithContent {
        drawContent()
        val lit = strength.coerceIn(0f, 1f)
        if (lit <= 0.005f) return@onDrawWithContent
        drawOutline(
            outline = outline,
            brush = light,
            alpha = lit * 0.52f,
            style = Stroke(width.toPx()),
        )
    }
}

/**
 * Subtle spotlight under the mouse pointer inside [shape], swelling slightly while pressed and
 * drawing nothing at rest so idle screens spend zero GPU work.
 */
@OptIn(ExperimentalComposeUiApi::class)
internal fun Modifier.pointerGlow(
    shape: Shape,
    radius: Dp = 128.dp,
    strength: Float = 0.08f,
    enabled: Boolean = true,
): Modifier = if (!enabled) this else composed {
    val scope = rememberCoroutineScope()
    val presence = remember { Animatable(0f) }
    var at by remember { mutableStateOf(Offset.Zero) }

    fun aim(target: Float) {
        if (presence.targetValue != target) {
            scope.launch { presence.animateTo(target, GLOW_SPRING) }
        }
    }

    onPointerEvent(PointerEventType.Enter, PointerEventPass.Initial) { event ->
        at = event.changes.first().position
        aim(0.6f)
    }
        .onPointerEvent(PointerEventType.Move, PointerEventPass.Initial) { event ->
            at = event.changes.first().position
            aim(if (event.changes.any { it.pressed }) 1f else 0.6f)
        }
        .onPointerEvent(PointerEventType.Press, PointerEventPass.Initial) { event ->
            at = event.changes.first().position
            aim(1f)
        }
        .onPointerEvent(PointerEventType.Release, PointerEventPass.Initial) {
            aim(0.6f)
        }
        .onPointerEvent(PointerEventType.Exit, PointerEventPass.Initial) {
            aim(0f)
        }
        .drawWithCache {
            val pane = shape.createOutline(size, layoutDirection, this)
            onDrawWithContent {
                val shown = presence.value
                if (shown > 0.005f) {
                    drawOutline(
                        outline = pane,
                        brush = Brush.radialGradient(
                            0f to Color.White.copy(alpha = strength * shown),
                            0.35f to Color.White.copy(alpha = strength * 0.60f * shown),
                            1f to Color.Transparent,
                            center = at,
                            radius = radius.toPx(),
                        ),
                        blendMode = BlendMode.Plus,
                    )
                }
                drawContent()
            }
        }
}

private val GLOW_SPRING = spring<Float>(dampingRatio = 0.8f, stiffness = 300f)
