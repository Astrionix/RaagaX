package com.music.raaga.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import raaga.desktopapp.generated.resources.Res
import raaga.desktopapp.generated.resources.ic_logo

/**
 * Brief obsidian curtain over the opening window that lets Skia and the initial Home composition
 * settle behind a subtle mark reveal, then unmounts completely so 0 MB remains in RAM.
 */
@Composable
internal fun DesktopLaunchSplash() {
    var dismissed by remember { mutableStateOf(false) }
    if (dismissed) return

    val emblemScale = remember { Animatable(0.92f) }
    val emblemAlpha = remember { Animatable(0f) }
    val curtainAlpha = remember { Animatable(1f) }
    val sweep = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        launch { emblemAlpha.animateTo(1f, tween(220, easing = FastOutSlowInEasing)) }
        launch { emblemScale.animateTo(1f, tween(340, easing = FastOutSlowInEasing)) }
        launch { sweep.animateTo(1f, tween(520, easing = FastOutSlowInEasing)) }
        delay(420L)
        curtainAlpha.animateTo(0f, tween(260, easing = FastOutSlowInEasing))
        dismissed = true
    }

    val splashCurtain = Color(0xFF060608)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = curtainAlpha.value }
            .background(splashCurtain),
        contentAlignment = Alignment.Center,
    ) {
        val glow = sweep.value
        Canvas(Modifier.fillMaxSize()) {
            val radius = minOf(size.width, size.height) * 0.42f
            drawCircle(
                brush = Brush.radialGradient(
                    0f to Color(0xFF1DB954).copy(alpha = 0.14f * (1f - glow * 0.35f)),
                    0.55f to Color(0xFF123626).copy(alpha = 0.08f),
                    1f to Color.Transparent,
                    center = Offset(size.width / 2f, size.height / 2f),
                    radius = radius,
                ),
                radius = radius,
                center = Offset(size.width / 2f, size.height / 2f),
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.graphicsLayer {
                alpha = emblemAlpha.value
                scaleX = emblemScale.value
                scaleY = emblemScale.value
            },
        ) {
            val emblemShape = RoundedCornerShape(20.dp)
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(emblemShape)
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF1E2823), Color(0xFF111317)),
                        ),
                    )
                    .border(
                        width = 1.dp,
                        brush = Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.28f), Color(0xFF1DB954).copy(alpha = 0.35f)),
                        ),
                        shape = emblemShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(Res.drawable.ic_logo),
                    contentDescription = "Raaga",
                    tint = Color.White,
                    modifier = Modifier.size(38.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "RAAGA",
                color = Color.White.copy(alpha = 0.86f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 4.sp,
            )
        }
    }
}
