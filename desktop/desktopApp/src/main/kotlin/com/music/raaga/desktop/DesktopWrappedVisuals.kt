package com.music.raaga.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.music.raaga.data.model.Song
import com.music.raaga.sharedui.resources.Res
import com.music.raaga.sharedui.resources.ic_logo
import com.music.raaga.ui.icons.RaagaIcons
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

// ── Spotify Wrapped 2026 Obsidian Matte Palette ─────────────────────────────

internal val WrappedCharcoal = Color(0xFF070709)
internal val WrappedCardDark = Color(0xFF0F1014)
internal val WrappedLavender = Color(0xFF9CA7FF)
internal val WrappedCoral = Color(0xFFFA9185)
internal val WrappedAcidLime = Color(0xFFC7E363)
internal val WrappedAquaCyan = Color(0xFF9DF0F6)
internal val WrappedFoilLight = Color(0xFFE7EFF8)

internal val WrappedRainbowColors = listOf(
    WrappedAcidLime,
    WrappedAquaCyan,
    WrappedLavender,
    WrappedCoral,
)

internal enum class WrappedBackdropStyle {
    AURORA_WAVES,
    TOP_BOTTOM_RIBBON,
    RADIAL_BURST,
    SOFT_SPOTLIGHT,
}

internal object WrappedGrainPattern {
    val tile: ImageBitmap by lazy {
        val size = 192
        val bytes = ByteArray(size * size * 4)
        val rng = Random(2026_12_08)
        for (i in 0 until size * size) {
            if (rng.nextInt(100) < 16) {
                val off = i * 4
                val alpha = rng.nextInt(5, 13).toByte()
                bytes[off] = -1
                bytes[off + 1] = -1
                bytes[off + 2] = -1
                bytes[off + 3] = alpha
            }
        }
        val bmp = Bitmap().apply {
            allocPixels(ImageInfo(size, size, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL))
            installPixels(bytes)
        }
        Image.makeFromBitmap(bmp).toComposeImageBitmap()
    }
}

@Composable
internal fun WrappedBackdrop(
    style: WrappedBackdropStyle,
    accent: Color,
    modifier: Modifier = Modifier,
    animated: Boolean = true,
) {
    val drift = if (animated) {
        val transition = rememberInfiniteTransition(label = "wrapped-halo")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(9_000, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "wrapped-halo-phase",
        )
        value
    } else {
        0.35f
    }

    val grainBrush = remember {
        ShaderBrush(
            org.jetbrains.skia.Image.makeFromBitmap(WrappedGrainPattern.tile.asSkiaBitmap())
                .makeShader(org.jetbrains.skia.FilterTileMode.REPEAT, org.jetbrains.skia.FilterTileMode.REPEAT),
        )
    }

    Canvas(
        modifier
            .fillMaxSize()
            .background(WrappedCharcoal),
    ) {
        val w = size.width
        val h = size.height
        val shift = (drift - 0.5f) * w * 0.08f

        when (style) {
            WrappedBackdropStyle.AURORA_WAVES -> {
                drawHaloGroup(Offset(w * 0.5f + shift, -h * 0.06f), w * 0.48f, accent)
                drawHaloGroup(Offset(w * 0.52f - shift, h * 1.06f), w * 0.50f, WrappedAquaCyan)
            }
            WrappedBackdropStyle.TOP_BOTTOM_RIBBON -> {
                drawHaloGroup(Offset(w * 0.28f + shift, -h * 0.08f), w * 0.44f, accent)
                drawHaloGroup(Offset(w * 0.76f - shift, h * 1.08f), w * 0.44f, WrappedAquaCyan)
            }
            WrappedBackdropStyle.RADIAL_BURST -> {
                val center = Offset(w * 0.5f, h * 0.48f)
                val beams = listOf(0.35f, 1.05f, 1.85f, 2.55f, 3.35f, 4.15f, 5.05f, 5.75f)
                beams.forEachIndexed { idx, angle ->
                    val a = angle + drift * 0.15f
                    val dx = cos(a)
                    val dy = sin(a)
                    val start = Offset(center.x + dx * w * 0.14f, center.y + dy * w * 0.14f)
                    val end = Offset(center.x + dx * h * 0.52f, center.y + dy * h * 0.52f)
                    val c1 = WrappedRainbowColors[idx % WrappedRainbowColors.size]
                    drawLine(
                        brush = Brush.linearGradient(
                            listOf(Color.Transparent, c1.copy(alpha = 0.26f), accent.copy(alpha = 0.40f), Color.Transparent),
                            start = start,
                            end = end,
                        ),
                        start = start,
                        end = end,
                        strokeWidth = if (idx % 2 == 0) 20f else 11f,
                    )
                }
            }
            WrappedBackdropStyle.SOFT_SPOTLIGHT -> {
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to accent.copy(alpha = 0.20f),
                        0.22f to WrappedCharcoal,
                        0.78f to WrappedCharcoal,
                        1f to WrappedLavender.copy(alpha = 0.20f),
                    ),
                )
            }
        }

        drawRect(brush = grainBrush)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawHaloGroup(
    center: Offset,
    baseRadius: Float,
    leadTint: Color,
) {
    for (ring in 1..3) {
        val r = baseRadius * (0.48f + ring * 0.22f)
        val tint = when (ring) {
            1 -> leadTint
            2 -> WrappedAquaCyan
            else -> WrappedLavender
        }
        drawCircle(
            brush = Brush.radialGradient(
                0f to Color.Transparent,
                0.56f to Color.Transparent,
                0.76f to tint.copy(alpha = 0.34f),
                0.88f to WrappedAcidLime.copy(alpha = 0.20f),
                1f to Color.Transparent,
                center = center,
                radius = r,
            ),
            radius = r,
            center = center,
        )
    }
}

// ── Top & Bottom Wrapped Story Chrome ───────────────────────────────────────

@Composable
internal fun WrappedTopChrome(
    playingLabel: String?,
    fallbackLabel: String,
    count: Int,
    current: Int,
    progress: () -> Float,
    muted: Boolean?,
    onMute: (() -> Unit)?,
    onClose: () -> Unit,
    still: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val controlsAlpha = if (still) 0f else 1f
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 12.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .alpha(controlsAlpha),
        ) {
            repeat(count.coerceAtLeast(1)) { i ->
                val frac = when {
                    i == current -> progress().coerceIn(0f, 1f)
                    i < current -> 1f
                    else -> 0f
                }
                Box(
                    Modifier
                        .weight(1f)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.24f)),
                ) {
                    if (frac > 0f) {
                        Box(
                            Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(frac)
                                .background(Color.White),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Box(
                Modifier
                    .size(38.dp)
                    .alpha(controlsAlpha)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                    .clickable(enabled = !still, onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close Wrapped",
                    tint = Color.White,
                    modifier = Modifier.size(19.dp),
                )
            }

            Row(
                Modifier
                    .weight(1f, fill = false)
                    .padding(horizontal = 10.dp)
                    .height(36.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.48f))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(50))
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!playingLabel.isNullOrBlank() && !still) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = WrappedAcidLime,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = playingLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.W700,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Image(
                        painter = painterResource(Res.drawable.ic_logo),
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = fallbackLabel,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.W800,
                        color = Color.White.copy(alpha = 0.9f),
                        maxLines = 1,
                    )
                }
            }

            if (muted != null && onMute != null) {
                Box(
                    Modifier
                        .size(38.dp)
                        .alpha(controlsAlpha)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.45f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                        .clickable(enabled = !still, onClick = onMute),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = if (muted) "Unmute" else "Mute",
                        tint = Color.White,
                        modifier = Modifier.size(19.dp),
                    )
                }
            } else {
                Spacer(Modifier.size(38.dp))
            }
        }
    }
}

@Composable
internal fun WrappedBottomChrome(
    ctaLabel: String,
    ctaIcon: ImageVector? = null,
    onCtaClick: () -> Unit,
    badgeLabel: String? = null,
    onBadgeClick: (() -> Unit)? = null,
    onPrevClick: (() -> Unit)? = null,
    onNextClick: (() -> Unit)? = null,
    showPrev: Boolean = false,
    showNext: Boolean = true,
    still: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (still) return
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 14.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (showPrev && onPrevClick != null) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.48f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                        .clickable(onClick = onPrevClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Previous",
                        tint = Color.White,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
            if (showNext && onNextClick != null) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.48f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                        .clickable(onClick = onNextClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = "Next",
                        tint = Color.White,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
            if (!showPrev && (!showNext || onNextClick == null)) {
                Spacer(Modifier.size(40.dp))
            }
        }

        Row(
            Modifier
                .height(42.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.White)
                .clickable(onClick = onCtaClick)
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (ctaIcon != null) {
                Icon(
                    imageVector = ctaIcon,
                    contentDescription = null,
                    tint = WrappedCharcoal,
                    modifier = Modifier.size(17.dp),
                )
                Spacer(Modifier.width(7.dp))
            }
            Text(
                text = ctaLabel,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.W800,
                color = WrappedCharcoal,
                maxLines = 1,
            )
        }

        if (badgeLabel != null && onBadgeClick != null) {
            Box(
                Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.48f))
                    .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                    .clickable(onClick = onBadgeClick),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = badgeLabel,
                    style = TextStyle(
                        fontSize = 9.5.sp,
                        lineHeight = 10.sp,
                        fontWeight = FontWeight.W900,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                    ),
                )
            }
        } else {
            Spacer(Modifier.size(42.dp))
        }
    }
}

// ── Hub Hero Banner & Bento Rail ────────────────────────────────────────────

@Composable
internal fun WrappedHeroBanner(
    title: String,
    subtitle: String,
    primaryLabel: String,
    onPrimaryClick: () -> Unit,
    secondaryLabel: String? = null,
    onSecondaryClick: (() -> Unit)? = null,
    artworkUrl: String?,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(22.dp)
    val reduceMotion by DesktopAppearanceSettings.reduceAnimation.collectAsState()
    Box(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(WrappedCardDark)
            .border(1.dp, Color.White.copy(alpha = 0.14f), shape),
    ) {
        WrappedBackdrop(
            style = WrappedBackdropStyle.AURORA_WAVES,
            accent = WrappedLavender,
            animated = !reduceMotion,
            modifier = Modifier.matchParentSize(),
        )
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = WrappedAcidLime,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "RAAGA WRAPPED",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.W900,
                        letterSpacing = 1.4.sp,
                        color = WrappedAcidLime,
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.W900,
                    color = Color.White,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.72f),
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.White)
                            .clickable(onClick = onPrimaryClick)
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = WrappedCharcoal,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = primaryLabel,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.W800,
                            color = WrappedCharcoal,
                        )
                    }
                    if (secondaryLabel != null && onSecondaryClick != null) {
                        Row(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color.Black.copy(alpha = 0.55f))
                                .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(50))
                                .clickable(onClick = onSecondaryClick)
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = secondaryLabel,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.W700,
                                color = Color.White,
                            )
                        }
                    }
                }
            }
            if (!artworkUrl.isNullOrBlank()) {
                DesktopArtwork(
                    url = artworkUrl,
                    modifier = Modifier
                        .size(116.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(16.dp)),
                    px = 240,
                )
            }
        }
    }
}

@Composable
internal fun WrappedBentoRail(
    streak: Int,
    personality: DesktopListeningPersonality?,
    peakHourText: String?,
    busiestDayText: String?,
    topGenre: String?,
    onJumpSlide: (DesktopWrappedSlide) -> Unit,
    modifier: Modifier = Modifier,
) {
    val cards = buildList {
        if (streak > 0) {
            add(
                BentoEntry(
                    title = "$streak day${if (streak == 1) "" else "s"}",
                    label = "LISTENING STREAK",
                    detail = "Active daily run",
                    accent = WrappedCoral,
                    icon = Icons.Rounded.LocalFireDepartment,
                    slide = DesktopWrappedSlide.DISCOVERY,
                ),
            )
        }
        personality?.let {
            add(
                BentoEntry(
                    title = it.title,
                    label = "SOUND CLOCK",
                    detail = peakHourText ?: it.detail,
                    accent = WrappedAquaCyan,
                    icon = Icons.Rounded.Schedule,
                    slide = DesktopWrappedSlide.CLOCK,
                ),
            )
        }
        busiestDayText?.let {
            add(
                BentoEntry(
                    title = it,
                    label = "BIGGEST DAY",
                    detail = "Open busiest day story",
                    accent = WrappedLavender,
                    icon = Icons.Rounded.AutoAwesome,
                    slide = DesktopWrappedSlide.BUSIEST_DAY,
                ),
            )
        }
        topGenre?.let {
            add(
                BentoEntry(
                    title = it,
                    label = "TOP GENRE",
                    detail = "Tap to explore genres",
                    accent = WrappedAcidLime,
                    icon = RaagaIcons.Explore,
                    slide = DesktopWrappedSlide.GENRES,
                ),
            )
        }
    }
    if (cards.isEmpty()) return

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        cards.forEach { card ->
            val shape = RoundedCornerShape(18.dp)
            Column(
                Modifier
                    .weight(1f)
                    .clip(shape)
                    .background(Color.White.copy(alpha = 0.06f))
                    .border(1.dp, card.accent.copy(alpha = 0.28f), shape)
                    .desktopHoverWash()
                    .clickable { onJumpSlide(card.slide) }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(card.icon, contentDescription = null, tint = card.accent, modifier = Modifier.size(15.dp))
                    Text(
                        text = card.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.W800,
                        letterSpacing = 0.9.sp,
                        color = card.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = card.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.W800,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = card.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private data class BentoEntry(
    val title: String,
    val label: String,
    val detail: String,
    val accent: Color,
    val icon: ImageVector,
    val slide: DesktopWrappedSlide,
)

// ── Top Genres Table (Wrapped Card style) ───────────────────────────────────

@Composable
internal fun WrappedTopGenresTable(
    rows: List<DesktopReplayRow>,
    activeGenre: String?,
    onSelectGenre: (DesktopReplayRow) -> Unit,
    accent: Color = WrappedCoral,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        rows.take(5).forEachIndexed { idx, row ->
            val isActive = row.title == activeGenre || (activeGenre == null && idx == 0)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .desktopHoverWash()
                    .clickable { onSelectGenre(row) }
                    .padding(horizontal = 8.dp, vertical = 10.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${row.rank}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.W800,
                        color = if (isActive) accent else Color.White.copy(alpha = 0.6f),
                        modifier = Modifier.width(34.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = row.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.W800,
                            color = if (isActive) Color.White else Color.White.copy(alpha = 0.88f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (isActive) {
                            Text(
                                text = "Tap to switch track preview",
                                style = MaterialTheme.typography.labelSmall,
                                color = accent.copy(alpha = 0.9f),
                            )
                        }
                    }
                    Icon(
                        imageVector = if (isActive) Icons.Rounded.GraphicEq else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = if (isActive) accent else Color.White.copy(alpha = 0.45f),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            if (idx < rows.take(5).lastIndex) {
                HorizontalDivider(color = Color.White.copy(alpha = 0.14f), thickness = 1.dp)
            }
        }
    }
}

// ── Top 5 Artists Trading Card Pack & 3D Flippable Deck ─────────────────────

internal data class ArtistTradingCardData(
    val rank: Int,
    val name: String,
    val artworkUrl: String?,
    val ms: Long,
    val plays: Int,
    val tracksPlayed: Int,
    val sharePercent: Int,
    val topSong: Song?,
)

internal fun artistTradingCardsFor(summary: DesktopReplaySummary): List<ArtistTradingCardData> {
    val totalMs = summary.totalMs.coerceAtLeast(1L)
    return summary.artists.take(5).mapIndexed { index, entry ->
        val normArtist = entry.title.trim().lowercase(Locale.ROOT)
        val matchingSongs = summary.songs.filter { ranked ->
            DesktopListeningStats.primaryArtist(ranked.song.artist)
                .trim().lowercase(Locale.ROOT) == normArtist
        }
        val pct = ((entry.ms * 100.0) / totalMs).roundToInt().coerceIn(1, 100)
        ArtistTradingCardData(
            rank = index + 1,
            name = entry.title,
            artworkUrl = entry.artworkUrl ?: matchingSongs.firstOrNull()?.song?.thumbnailUrl,
            ms = entry.ms,
            plays = entry.plays,
            tracksPlayed = matchingSongs.size.coerceAtLeast(if (entry.plays > 0) 1 else 0),
            sharePercent = pct,
            topSong = matchingSongs.firstOrNull()?.song,
        )
    }
}

@Composable
internal fun WrappedTradingCardExperience(
    cards: List<ArtistTradingCardData>,
    yearBadge: String,
    initiallyOpened: Boolean = false,
    accent: Color = WrappedLavender,
    onPackOpened: () -> Unit = {},
    onCardFocused: ((ArtistTradingCardData) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (cards.isEmpty()) return
    var opened by remember(initiallyOpened) { mutableStateOf(initiallyOpened) }
    val deck = remember(cards) { cards.reversed() }
    var currentPos by remember(deck) { mutableIntStateOf(if (initiallyOpened) deck.lastIndex else 0) }
    val flipped = remember { mutableStateMapOf<Int, Boolean>() }

    AnimatedContent(
        targetState = opened,
        transitionSpec = {
            (scaleIn(tween(380), initialScale = 0.86f) + fadeIn(tween(300))) togetherWith fadeOut(tween(220))
        },
        label = "trading-card-pack-open",
        modifier = modifier.fillMaxWidth(),
    ) { isOpened ->
        if (!isOpened) {
            SealedTradingCardPack(
                count = cards.size,
                yearBadge = yearBadge,
                onRipOpen = {
                    opened = true
                    onPackOpened()
                    onCardFocused?.invoke(deck[currentPos])
                },
            )
        } else {
            val active = deck[currentPos.coerceIn(0, deck.lastIndex)]
            val isFlipped = flipped[active.rank] == true
            var dragSum by remember { mutableFloatStateOf(0f) }

            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (deck.size > 1) {
                        Box(
                            Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = if (currentPos > 0) 0.14f else 0.05f))
                                .clickable(enabled = currentPos > 0) {
                                    currentPos--
                                    onCardFocused?.invoke(deck[currentPos])
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Previous artist card",
                                tint = Color.White.copy(alpha = if (currentPos > 0) 1f else 0.35f),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    Text(
                        text = "#${active.rank}",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.W900,
                        color = accent,
                    )
                    if (deck.size > 1) {
                        Box(
                            Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = if (currentPos < deck.lastIndex) 0.14f else 0.05f))
                                .clickable(enabled = currentPos < deck.lastIndex) {
                                    currentPos++
                                    onCardFocused?.invoke(deck[currentPos])
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = "Next artist card",
                                tint = Color.White.copy(alpha = if (currentPos < deck.lastIndex) 1f else 0.35f),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))

                val remaining = deck.drop(currentPos + 1).take(3)
                BoxWithConstraints(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp)
                        .pointerInput(deck.size, currentPos) {
                            detectHorizontalDragGestures(
                                onDragStart = { dragSum = 0f },
                                onHorizontalDrag = { change, amount ->
                                    dragSum += amount
                                    change.consume()
                                },
                                onDragEnd = {
                                    if (abs(dragSum) > 48f) {
                                        val delta = if (dragSum < 0f) 1 else -1
                                        val nextPos = (currentPos + delta).coerceIn(0, deck.lastIndex)
                                        if (nextPos != currentPos) {
                                            currentPos = nextPos
                                            onCardFocused?.invoke(deck[nextPos])
                                        }
                                    }
                                },
                            )
                        },
                ) {
                    val peekingSpace = if (remaining.isEmpty()) 0.dp else (remaining.size * 18).dp + 6.dp
                    val cardWidth = (maxWidth - peekingSpace).coerceAtMost(246.dp).coerceAtLeast(180.dp)
                    val cardHeight = cardWidth / 0.76f
                    val groupWidth = cardWidth + (remaining.size * 18).dp
                    val startPad = ((maxWidth - groupWidth) / 2f).coerceAtLeast(0.dp)

                    Box(
                        Modifier
                            .padding(start = startPad)
                            .width(groupWidth)
                            .height(cardHeight),
                    ) {
                        remaining.withIndex().reversed().forEach { (idx, peek) ->
                            val xOffset = cardWidth - 18.dp + (idx * 18).dp
                            ArtistSpinePeek(
                                yearBadge = yearBadge,
                                tabIndex = peek.rank,
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .offset(x = xOffset)
                                    .height(cardHeight * 0.94f)
                                    .zIndex((remaining.size - idx).toFloat())
                                    .clickable {
                                        val target = deck.indexOfFirst { it.rank == peek.rank }
                                        if (target >= 0) {
                                            currentPos = target
                                            onCardFocused?.invoke(deck[target])
                                        }
                                    },
                            )
                        }

                        FlippableArtistCard(
                            card = active,
                            yearBadge = yearBadge,
                            flipped = isFlipped,
                            onFlip = { flipped[active.rank] = !isFlipped },
                            modifier = Modifier
                                .width(cardWidth)
                                .height(cardHeight)
                                .zIndex(10f)
                                .align(Alignment.CenterStart),
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Text(
                    text = if (deck.size > 1) "Click card to flip · Drag or use arrows for next" else "Click card to flip",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.75f),
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.W600,
                )
            }
        }
    }
}

@Composable
private fun SealedTradingCardPack(
    count: Int,
    yearBadge: String,
    onRipOpen: () -> Unit,
) {
    var dragAccum by remember { mutableFloatStateOf(0f) }
    val pulse by rememberInfiniteTransition(label = "foil-sheen").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2_800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "foil-pos",
    )

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .width(240.dp)
                .aspectRatio(0.74f)
                .clip(RoundedCornerShape(22.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color(0xFFCDE1F9),
                            WrappedFoilLight,
                            Color(0xFFDCD3FA),
                            Color(0xFFC4ECEF),
                        ),
                        start = Offset(0f, pulse * 260f),
                        end = Offset(480f, 680f - pulse * 180f),
                    ),
                )
                .border(1.5.dp, Color.White.copy(alpha = 0.78f), RoundedCornerShape(22.dp))
                .clickable(onClick = onRipOpen)
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragAccum = 0f },
                        onHorizontalDrag = { change, amount ->
                            dragAccum += amount
                            change.consume()
                            if (abs(dragAccum) > 48f) onRipOpen()
                        },
                    )
                }
                .padding(18.dp),
        ) {
            Column(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        text = "#1-$count",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.W900,
                        color = WrappedCharcoal,
                    )
                    Text(
                        text = yearBadge,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.W900,
                        color = WrappedCharcoal.copy(alpha = 0.7f),
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Your\nTop $count\nArtists",
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontSize = 31.sp,
                            lineHeight = 33.sp,
                            letterSpacing = (-0.8).sp,
                        ),
                        fontWeight = FontWeight.W900,
                        color = WrappedCharcoal,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "TRADING CARD PACK",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.W800,
                        letterSpacing = 1.6.sp,
                        color = WrappedCharcoal.copy(alpha = 0.65f),
                    )
                }
                Row(
                    Modifier
                        .clip(RoundedCornerShape(50))
                        .background(WrappedCharcoal)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "Click to rip open",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.W800,
                        color = Color.White,
                    )
                }
            }
        }
    }
}

@Composable
private fun ArtistSpinePeek(
    yearBadge: String,
    tabIndex: Int,
    modifier: Modifier = Modifier,
) {
    val palette = listOf(WrappedCoral, WrappedLavender, WrappedAcidLime, WrappedAquaCyan)
    val band = palette[tabIndex % palette.size]
    Column(
        modifier
            .width(34.dp)
            .clip(RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp))
            .background(Color(0xFF1A1B21))
            .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp)),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(34.dp)
                .background(band),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "#$tabIndex",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.W900,
                color = WrappedCharcoal,
            )
        }
        Text(
            text = yearBadge,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.W800,
            color = Color.White.copy(alpha = 0.55f),
            maxLines = 1,
            modifier = Modifier
                .rotate(-90f)
                .padding(bottom = 14.dp),
        )
    }
}

@Composable
private fun FlippableArtistCard(
    card: ArtistTradingCardData,
    yearBadge: String,
    flipped: Boolean,
    onFlip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val angle by animateFloatAsState(
        targetValue = if (flipped) 180f else 0f,
        animationSpec = tween(480, easing = FastOutSlowInEasing),
        label = "artist-card-flip",
    )

    Box(
        modifier
            .graphicsLayer {
                rotationY = angle
                cameraDistance = 12f * density
            }
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onFlip),
    ) {
        if (angle <= 90f) {
            ArtistCardFront(card, yearBadge)
        } else {
            Box(Modifier.fillMaxSize().graphicsLayer { rotationY = 180f }) {
                ArtistCardBack(card, yearBadge)
            }
        }
    }
}

@Composable
private fun ArtistCardFront(card: ArtistTradingCardData, yearBadge: String) {
    Row(
        Modifier
            .fillMaxSize()
            .background(Color(0xFFF3F4F6))
            .border(1.dp, Color.White, RoundedCornerShape(22.dp)),
    ) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text = card.name,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.W900,
                    color = WrappedCharcoal,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "${card.sharePercent}% of listening · ${formatListening(card.ms)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF475569),
                    fontWeight = FontWeight.W700,
                )
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                WrappedCover(
                    url = card.artworkUrl,
                    fallback = card.name,
                    size = 136.dp,
                    shape = CircleShape,
                    px = 240,
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = ordinalLabel(card.rank) + " TOP ARTIST",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.W900,
                    color = WrappedCharcoal,
                )
                Text(
                    text = "${card.plays} plays",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.W700,
                    color = Color(0xFF475569),
                )
            }
        }
        Box(
            Modifier
                .width(34.dp)
                .fillMaxHeight()
                .background(Brush.verticalGradient(listOf(WrappedLavender, WrappedCoral, WrappedAquaCyan))),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "WRAPPED $yearBadge",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.W900,
                color = WrappedCharcoal,
                maxLines = 1,
                modifier = Modifier.rotate(-90f),
            )
        }
    }
}

@Composable
private fun ArtistCardBack(card: ArtistTradingCardData, yearBadge: String) {
    Column(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF1F2130), Color(0xFF13131A), Color(0xFF0A0A0D)),
                ),
            )
            .border(1.5.dp, WrappedLavender.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "#${card.rank} · ${card.name}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.W900,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = yearBadge,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.W800,
                color = WrappedLavender,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricBox("TIME LISTENED", formatListening(card.ms), WrappedCoral, Modifier.weight(1f))
                MetricBox("TRACKS PLAYED", card.tracksPlayed.toString(), WrappedAcidLime, Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricBox("TOTAL PLAYS", card.plays.toString(), WrappedAquaCyan, Modifier.weight(1f))
                MetricBox("SHARE", "${card.sharePercent}%", WrappedLavender, Modifier.weight(1f))
            }
        }

        card.topSong?.let { top ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WrappedCover(top.thumbnailUrl, top.title, 38.dp, RoundedCornerShape(6.dp), 120)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "TOP SONG",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.W800,
                        color = WrappedAcidLime,
                    )
                    Text(
                        text = top.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.W700,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricBox(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.07f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.55f),
            fontWeight = FontWeight.W700,
            maxLines = 1,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.W900,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ── Top Artists Glass Card & Summary Poster Card ────────────────────────────

@Composable
internal fun WrappedTopArtistsGlassCard(
    rows: List<DesktopReplayRow>,
    accent: Color = WrappedLavender,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF4749B8).copy(alpha = 0.85f),
                        Color(0xFF28275A).copy(alpha = 0.88f),
                        Color(0xFF1A1A26).copy(alpha = 0.94f),
                    ),
                ),
            )
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(24.dp))
            .padding(horizontal = 16.dp, vertical = 18.dp),
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            val r0 = rows.getOrNull(0)
            val r1 = rows.getOrNull(1)
            val r2 = rows.getOrNull(2)
            val r3 = rows.getOrNull(3)
            val r4 = rows.getOrNull(4)

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                r0?.let {
                    WrappedCover(
                        url = it.artworkUrl,
                        fallback = it.title,
                        size = 104.dp,
                        shape = CircleShape,
                        px = 240,
                        modifier = Modifier.border(2.dp, Color.White.copy(alpha = 0.65f), CircleShape),
                    )
                }
                if (r1 != null) {
                    Spacer(Modifier.width(10.dp))
                    WrappedCover(
                        url = r1.artworkUrl,
                        fallback = r1.title,
                        size = 82.dp,
                        shape = CircleShape,
                        px = 240,
                        modifier = Modifier.offset(y = 10.dp).border(1.5.dp, Color.White.copy(alpha = 0.5f), CircleShape),
                    )
                }
            }
            if (r2 != null) {
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    WrappedCover(
                        url = r2.artworkUrl,
                        fallback = r2.title,
                        size = 68.dp,
                        shape = CircleShape,
                        px = 180,
                        modifier = Modifier.border(1.5.dp, Color.White.copy(alpha = 0.45f), CircleShape),
                    )
                    r3?.let {
                        Spacer(Modifier.width(8.dp))
                        WrappedCover(it.artworkUrl, it.title, 56.dp, CircleShape, 140,
                            Modifier.border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape))
                    }
                    r4?.let {
                        Spacer(Modifier.width(8.dp))
                        WrappedCover(it.artworkUrl, it.title, 48.dp, CircleShape, 140,
                            Modifier.border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape))
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            rows.take(5).forEach { row ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${row.rank}",
                        style = MaterialTheme.typography.titleMedium,
                        color = accent.copy(alpha = 0.85f),
                        fontWeight = FontWeight.W700,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = row.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.W900,
                        color = if (row.rank == 1) Color.White else accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun WrappedSummaryPosterCard(
    yearLabel: String,
    heroArtworkUrl: String?,
    heroFallback: String,
    topArtists: List<String>,
    topSongs: List<String>,
    minutesText: String,
    topGenre: String?,
    accent: Color = WrappedCoral,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF191922), Color(0xFF101016), WrappedCharcoal),
                ),
            )
            .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(24.dp))
            .padding(horizontal = 18.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(116.dp)
                    .clip(CircleShape)
                    .background(Brush.radialGradient(listOf(accent.copy(alpha = 0.42f), Color.Transparent))),
            )
            WrappedCover(
                url = heroArtworkUrl,
                fallback = heroFallback,
                size = 92.dp,
                shape = RoundedCornerShape(14.dp),
                px = 240,
                modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(14.dp)),
            )
        }

        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "TOP ARTISTS",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.W800,
                    letterSpacing = 1.sp,
                    color = accent,
                )
                Spacer(Modifier.height(5.dp))
                topArtists.take(5).forEachIndexed { idx, name ->
                    Text(
                        text = "${idx + 1}  $name",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (idx == 0) FontWeight.W800 else FontWeight.W600,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(vertical = 1.5.dp),
                    )
                }
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = "TOP SONGS",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.W800,
                    letterSpacing = 1.sp,
                    color = WrappedAquaCyan,
                )
                Spacer(Modifier.height(5.dp))
                topSongs.take(5).forEachIndexed { idx, name ->
                    Text(
                        text = "${idx + 1}  $name",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (idx == 0) FontWeight.W800 else FontWeight.W600,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(vertical = 1.5.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
        Spacer(Modifier.height(10.dp))

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = "MINUTES LISTENED",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.5f),
                    fontWeight = FontWeight.W700,
                )
                Text(
                    text = minutesText,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.W900,
                    color = Color.White,
                )
            }
            if (!topGenre.isNullOrBlank()) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "TOP GENRE",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.5f),
                        fontWeight = FontWeight.W700,
                    )
                    Text(
                        text = topGenre,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.W900,
                        color = WrappedAcidLime,
                        maxLines = 1,
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(Res.drawable.ic_logo),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "RAAGA WRAPPED · $yearLabel",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.W900,
                    letterSpacing = 1.sp,
                    color = Color.White.copy(alpha = 0.72f),
                )
            }
            Text(
                text = "raaga.me",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.45f),
            )
        }
    }
}

@Composable
internal fun WrappedTop20Dialog(
    title: String,
    rows: List<DesktopReplayRow>,
    onRowClick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(440.dp)
                .heightIn(max = 560.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(WrappedCardDark)
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
                .clickable(enabled = false) {},
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.W900,
                    color = Color.White,
                )
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .desktopHoverWash()
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(rows, key = { it.key }) { row ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .desktopHoverWash()
                            .clickable {
                                onRowClick(row.rank - 1)
                                onDismiss()
                            }
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${row.rank}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.W800,
                            color = if (row.rank <= 3) WrappedAcidLime else Color.White.copy(alpha = 0.45f),
                            modifier = Modifier.width(30.dp),
                        )
                        WrappedCover(row.artworkUrl, row.title, 42.dp, RoundedCornerShape(6.dp), 120)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = row.title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.W700,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = listOfNotNull(row.subtitle, formatListening(row.ms)).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.55f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun WrappedCover(
    url: String?,
    fallback: String,
    size: Dp,
    shape: androidx.compose.ui.graphics.Shape,
    px: Int,
    modifier: Modifier = Modifier,
) {
    if (!url.isNullOrBlank()) {
        DesktopArtwork(url, modifier.size(size).clip(shape), px = px)
    } else {
        val hue = (fallback.hashCode().toFloat() % 360f + 360f) % 360f
        val color = Color.hsl(hue, 0.55f, 0.42f)
        Box(
            modifier
                .size(size)
                .clip(shape)
                .background(Brush.linearGradient(listOf(color, color.copy(alpha = 0.55f)))),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = fallback.take(1).uppercase(Locale.ROOT),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.W800,
                color = Color.White,
            )
        }
    }
}

private fun ordinalLabel(rank: Int): String = when (rank) {
    1 -> "1ST"
    2 -> "2ND"
    3 -> "3RD"
    4 -> "4TH"
    5 -> "5TH"
    else -> "${rank}TH"
}
