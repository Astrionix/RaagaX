package com.music.raaga.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@Stable
internal class DesktopSidebarPlate {
    internal data class Bounds(val top: Float, val bottom: Float)

    private val slots = mutableStateMapOf<String, Bounds>()
    var activeKey by mutableStateOf<String?>(null)
    val topAnim = Animatable(0f)
    val bottomAnim = Animatable(0f)
    var settledOnce by mutableStateOf(false)

    internal fun record(key: String, top: Float, height: Float) {
        if (height <= 0f) return
        val next = Bounds(top, top + height)
        if (slots[key] != next) {
            slots[key] = next
        }
    }

    internal fun targetBounds(): Bounds? = activeKey?.let { slots[it] }
}

@Composable
internal fun rememberDesktopSidebarPlate(activeKey: String?): DesktopSidebarPlate {
    val plate = remember { DesktopSidebarPlate() }
    val scope = rememberCoroutineScope()
    plate.activeKey = activeKey

    LaunchedEffect(plate) {
        snapshotFlow { plate.targetBounds() }.collectLatest { target ->
            if (target == null) {
                plate.settledOnce = false
                return@collectLatest
            }
            if (!plate.settledOnce) {
                plate.topAnim.snapTo(target.top)
                plate.bottomAnim.snapTo(target.bottom)
                plate.settledOnce = true
                return@collectLatest
            }
            val goingDown = target.top > plate.topAnim.value
            val lead = spring<Float>(dampingRatio = 0.82f, stiffness = 460f)
            val trail = spring<Float>(dampingRatio = 0.88f, stiffness = 310f)
            scope.launch { plate.topAnim.animateTo(target.top, if (goingDown) trail else lead) }
            scope.launch { plate.bottomAnim.animateTo(target.bottom, if (goingDown) lead else trail) }
        }
    }
    return plate
}

internal fun Modifier.markSidebarPlate(plate: DesktopSidebarPlate, key: String): Modifier =
    this.onGloballyPositioned { coords ->
        plate.record(key, coords.positionInParent().y, coords.size.height.toFloat())
    }

internal fun Modifier.drawSidebarPlate(
    plate: DesktopSidebarPlate,
    cornerRadius: Dp = 10.dp,
    accent: Color = Color.White,
): Modifier = composed {
    if (!plate.settledOnce || plate.activeKey == null) return@composed this
    val top = plate.topAnim.value
    val bottom = plate.bottomAnim.value
    val height = (bottom - top).coerceAtLeast(0f)
    if (height <= 1f) return@composed this

    this.drawBehind {
        val radiusPx = cornerRadius.toPx()
        val inset = 2.dp.toPx()
        val pillWidth = (size.width - inset * 2f).coerceAtLeast(0f)
        drawRoundRect(
            brush = Brush.verticalGradient(
                listOf(
                    accent.copy(alpha = 0.14f),
                    accent.copy(alpha = 0.08f),
                ),
            ),
            topLeft = Offset(inset, top),
            size = Size(pillWidth, height),
            cornerRadius = CornerRadius(radiusPx, radiusPx),
        )
        drawRoundRect(
            brush = Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.24f),
                    Color.White.copy(alpha = 0.04f),
                ),
            ),
            topLeft = Offset(inset, top),
            size = Size(pillWidth, height),
            cornerRadius = CornerRadius(radiusPx, radiusPx),
            style = Stroke(width = 0.75.dp.toPx()),
        )
    }
}
