package com.music.raaga.ui.replay

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.music.raaga.R
import com.music.raaga.data.model.CARD_ART_PX
import com.music.raaga.data.model.ROW_ART_PX
import com.music.raaga.data.model.Song
import com.music.raaga.data.stats.ListeningStats
import com.music.raaga.data.stats.ReplaySummary
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

// ── Spotify Wrapped 2026 Palette ────────────────────────────────────────────

internal val WrappedCharcoal = Color(0xFF000000)
internal val WrappedCardDark = Color(0xFF0B0B0E)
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

// ── Cached Fine Film-Grain Texture ──────────────────────────────────────────

private object WrappedGrainTile {
    val shaderPaint: android.graphics.Paint by lazy {
        val size = 192
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(size * size)
        val rng = Random(2026_12_08)
        for (i in pixels.indices) {
            val roll = rng.nextInt(100)
            pixels[i] = when {
                roll < 16 -> android.graphics.Color.argb(rng.nextInt(5, 13), 255, 255, 255)
                else -> android.graphics.Color.TRANSPARENT
            }
        }
        bmp.setPixels(pixels, 0, size, 0, 0, size, size)
        android.graphics.Paint().apply {
            shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            isAntiAlias = false
        }
    }
}

/**
 * Dark charcoal film-grain background with chromatic iridescent aura ribbons,
 * matching Spotify Wrapped 2026's matte surface and halo language.
 */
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
                // Edge-hugging chromatic aurora waves over pure Obsidian Black interior.
                drawHaloGroup(Offset(w * 0.5f + shift, -h * 0.06f), w * 0.48f, accent)
                drawHaloGroup(Offset(w * 0.52f - shift, h * 1.06f), w * 0.50f, WrappedAquaCyan)
            }
            WrappedBackdropStyle.TOP_BOTTOM_RIBBON -> {
                // Compact smeared neon edge halos hugging top crown and foot only.
                drawHaloGroup(Offset(w * 0.28f + shift, -h * 0.08f), w * 0.44f, accent)
                drawHaloGroup(Offset(w * 0.76f - shift, h * 1.08f), w * 0.44f, WrappedAquaCyan)
            }
            WrappedBackdropStyle.RADIAL_BURST -> {
                // Radial chromatic light streaks over pure Obsidian Black.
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
                            listOf(Color.Transparent, c1.copy(alpha = 0.28f), accent.copy(alpha = 0.42f), Color.Transparent),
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
                // Crisp Obsidian Black core with soft deep top and bottom glow.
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

        // Subtle fine charcoal grain pass across entire viewport.
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRect(0f, 0f, w, h, WrappedGrainTile.shaderPaint)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawHaloGroup(
    center: Offset,
    baseRadius: Float,
    leadTint: Color,
) {
    // Crisp obsidian black inside; vibrant localized chromatic waves rather than muddy fog.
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
            .padding(top = 8.dp),
    ) {
        // Slim segment indicator across the top edge.
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .alpha(controlsAlpha),
        ) {
            repeat(count.coerceAtLeast(1)) { i ->
                when {
                    i == current -> Segment(fraction = progress(), modifier = Modifier.weight(1f))
                    else -> Segment(fraction = if (i < current) 1f else 0f, modifier = Modifier.weight(1f))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            // Left circular back button
            Box(
                Modifier
                    .size(40.dp)
                    .alpha(controlsAlpha)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.42f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                    .clickable(enabled = !still, onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.close_replay),
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }

            // Center frosted now-playing track pill or Wrapped badge
            Row(
                Modifier
                    .weight(1f, fill = false)
                    .padding(horizontal = 10.dp)
                    .height(38.dp)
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
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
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
                    ReplayWordmark(height = 18.dp)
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

            // Right circular mute/unmute button (or spacer for centering)
            if (muted != null && onMute != null) {
                Box(
                    Modifier
                        .size(40.dp)
                        .alpha(controlsAlpha)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.42f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                        .clickable(enabled = !still, onClick = onMute),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (muted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = stringResource(
                            if (muted) R.string.replay_year_unmute else R.string.replay_year_mute,
                        ),
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            } else {
                Spacer(Modifier.size(40.dp))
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
    onNextClick: (() -> Unit)? = null,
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
        // Bottom-left Next ↓ button
        if (showNext && onNextClick != null) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(R.string.wrapped_next),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.72f),
                    fontWeight = FontWeight.W600,
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.46f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                        .clickable(onClick = onNextClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDownward,
                        contentDescription = stringResource(R.string.wrapped_next),
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        } else {
            Spacer(Modifier.size(44.dp))
        }

        // Bottom-center crisp White Pill CTA ("Share this story" / "Add to Your Library" / "Share")
        Row(
            Modifier
                .height(46.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.White)
                .clickable(onClick = onCtaClick)
                .padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (ctaIcon != null) {
                Icon(
                    imageVector = ctaIcon,
                    contentDescription = null,
                    tint = WrappedCharcoal,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = ctaLabel,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.W800,
                color = WrappedCharcoal,
                maxLines = 1,
            )
        }

        // Bottom-right TOP 20 badge trigger
        if (badgeLabel != null && onBadgeClick != null) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.48f))
                    .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                    .clickable(onClick = onBadgeClick),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = badgeLabel,
                    style = TextStyle(
                        fontSize = 10.sp,
                        lineHeight = 10.5.sp,
                        fontWeight = FontWeight.W900,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                    ),
                )
            }
        } else {
            Spacer(Modifier.size(44.dp))
        }
    }
}

// ── Top Genres Hairline Interactive Table ───────────────────────────────────

@Composable
internal fun WrappedTopGenresTable(
    title: String,
    rows: List<ReplayRow>,
    activeTitle: String?,
    accent: Color,
    onSelectRow: (ReplayRow) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selected = activeTitle ?: rows.firstOrNull()?.title
    Column(modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.W800,
            color = accent,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
        HorizontalDivider(color = accent.copy(alpha = 0.5f), thickness = 1.dp)
        rows.take(5).forEach { row ->
            val isSelected = row.title == selected
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onSelectRow(row) }
                    .padding(vertical = 11.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${row.rank}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.W500,
                    color = if (isSelected) Color.White else accent,
                    modifier = Modifier.width(30.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(
                        text = row.title.replaceFirstChar { it.titlecase(Locale.getDefault()) },
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 24.sp,
                            lineHeight = 28.sp,
                            letterSpacing = (-0.6).sp,
                        ),
                        fontWeight = FontWeight.W900,
                        color = if (isSelected) Color.White else accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isSelected) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = stringResource(R.string.wrapped_tap_to_play),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.72f),
                            fontWeight = FontWeight.W500,
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = if (isSelected) Icons.Rounded.GraphicEq else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = if (isSelected) Color.White else accent,
                    modifier = Modifier.size(22.dp),
                )
            }
            HorizontalDivider(color = accent.copy(alpha = 0.5f), thickness = 1.dp)
        }
    }
}

// ── Top Songs Playlist Cover Card ("Your Top Songs 2026") ───────────────────

@Composable
internal fun WrappedTopSongsPlaylistCover(
    yearOrTag: String,
    accent: Color = WrappedCoral,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .size(236.dp)
            .shadow(22.dp, RoundedCornerShape(14.dp), clip = false)
            .clip(RoundedCornerShape(14.dp))
            .background(WrappedCharcoal),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            drawHaloGroup(
                center = Offset(size.width * 0.52f, size.height * 0.85f),
                baseRadius = size.width * 0.82f,
                leadTint = WrappedAquaCyan,
            )
            drawHaloGroup(
                center = Offset(size.width * 0.25f, size.height * 0.14f),
                baseRadius = size.width * 0.45f,
                leadTint = accent,
            )
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, WrappedGrainTile.shaderPaint)
            }
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_logo),
                contentDescription = null,
                modifier = Modifier.size(24.dp),
            )
            Text(
                text = stringResource(R.string.wrapped_playlist_title),
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontSize = 31.sp,
                    lineHeight = 31.sp,
                    letterSpacing = (-1).sp,
                ),
                fontWeight = FontWeight.W900,
                color = accent,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = yearOrTag,
                style = TextStyle(
                    fontSize = 54.sp,
                    lineHeight = 52.sp,
                    fontWeight = FontWeight.W900,
                    fontStyle = FontStyle.Italic,
                    letterSpacing = (-3).sp,
                    color = WrappedCharcoal.copy(alpha = 0.92f),
                ),
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

// ── Top 5 Artists Trading Card Pack + 3D Flippable Collector Cards ──────────

internal data class ArtistTradingCardData(
    val rank: Int,
    val name: String,
    val artworkUrl: String?,
    val ms: Long,
    val plays: Int,
    val tracksPlayed: Int,
    val sharePercent: Int,
    val topSong: Song?,
    val peakLabel: String?,
)

internal fun artistTradingCardsFor(
    summary: ReplaySummary,
    peakLabelByArtist: Map<String, String> = emptyMap(),
): List<ArtistTradingCardData> {
    val totalMs = summary.totalMs.coerceAtLeast(1L)
    return summary.artists.take(5).mapIndexed { index, entry ->
        val normArtist = entry.title.trim().lowercase(Locale.ROOT)
        val matchingSongs = summary.songs.filter { ranked ->
            (ListeningStats.primaryArtist(ranked.song.artist) ?: ranked.song.artist)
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
            peakLabel = peakLabelByArtist[normArtist],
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
    val haptics = LocalHapticFeedback.current
    var opened by remember(initiallyOpened) { androidx.compose.runtime.mutableStateOf(initiallyOpened) }
    // Order inside deck: #5 -> #4 -> #3 -> #2 -> #1 so user swipes through to #1 reveal!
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
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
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
                Text(
                    text = "#${active.rank}",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.W900,
                    color = accent,
                )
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
                                    if (abs(dragSum) > 54f) {
                                        val delta = if (dragSum < 0f) 1 else -1
                                        val nextPos = (currentPos + delta).coerceIn(0, deck.lastIndex)
                                        if (nextPos != currentPos) {
                                            currentPos = nextPos
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onCardFocused?.invoke(deck[nextPos])
                                        }
                                    }
                                },
                            )
                        },
                ) {
                    val peekingSpace = if (remaining.isEmpty()) 0.dp else (remaining.size * 18).dp + 6.dp
                    val cardWidth = (maxWidth - peekingSpace).coerceAtMost(maxWidth * 0.80f).coerceAtLeast(180.dp)
                    val cardHeight = cardWidth / 0.76f
                    val groupWidth = cardWidth + (remaining.size * 18).dp
                    val startPad = ((maxWidth - groupWidth) / 2f).coerceAtLeast(0.dp)

                    Box(
                        Modifier
                            .padding(start = startPad)
                            .width(groupWidth)
                            .height(cardHeight),
                    ) {
                        // Draw furthest peeking spine tab first so closer tabs & main card overlap cleanly.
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
                            onFlip = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                flipped[active.rank] = !isFlipped
                            },
                            modifier = Modifier
                                .width(cardWidth)
                                .height(cardHeight)
                                .zIndex(10f)
                                .align(Alignment.CenterStart),
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.wrapped_card_tap_to_flip) +
                        if (deck.size > 1) "\n" + stringResource(R.string.wrapped_card_swipe_next) else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.78f),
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

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .fillMaxWidth(0.78f)
                .aspectRatio(0.73f)
                .shadow(24.dp, RoundedCornerShape(14.dp), clip = false)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    Brush.linearGradient(
                        0f to Color(0xFFD7E6F5),
                        (0.28f + 0.12f * pulse).coerceIn(0.1f, 0.5f) to Color(0xFFF4E4FA),
                        0.62f to Color(0xFFC7F3EA),
                        0.85f to Color(0xFFE3DCFA),
                        1f to Color(0xFFCADBF0),
                    ),
                )
                .clickable(onClick = onRipOpen)
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragAccum = 0f },
                        onHorizontalDrag = { change, amount ->
                            dragAccum += amount
                            change.consume()
                        },
                        onDragEnd = {
                            if (abs(dragAccum) > 48f) onRipOpen()
                        },
                    )
                }
                .padding(horizontal = 18.dp, vertical = 20.dp),
        ) {
            // Subtle foil horizontal crimp lines at top and bottom.
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                HorizontalDivider(color = Color.White.copy(alpha = 0.7f), thickness = 1.5.dp)
                Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.Center) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.wrapped_pack_headline, count),
                            style = TextStyle(
                                fontSize = 40.sp,
                                lineHeight = 39.sp,
                                fontWeight = FontWeight.W900,
                                letterSpacing = (-1.6).sp,
                                color = WrappedCharcoal,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF141416)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "R",
                                    style = TextStyle(
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.W900,
                                        color = Color.White,
                                    ),
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Box(
                                Modifier
                                    .width(24.dp)
                                    .height(140.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "$yearBadge WRAPPED",
                                    style = TextStyle(
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.W900,
                                        letterSpacing = 0.8.sp,
                                        color = WrappedCharcoal,
                                    ),
                                    modifier = Modifier
                                        .requiredWidth(140.dp)
                                        .rotate(-90f),
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.wrapped_pack_label),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.W900,
                        letterSpacing = 0.8.sp,
                        color = WrappedCharcoal,
                    )
                    Text(
                        text = "#1-$count",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.W800,
                        color = WrappedCharcoal,
                    )
                }
                Spacer(Modifier.height(6.dp))
                HorizontalDivider(color = Color.White.copy(alpha = 0.7f), thickness = 1.5.dp)
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.wrapped_pack_open_hint),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.W600,
            color = Color.White.copy(alpha = 0.82f),
            textAlign = TextAlign.Center,
        )
    }
}

private fun spineColorForRank(rank: Int): Color = when (rank) {
    1 -> WrappedAcidLime
    2 -> WrappedAquaCyan
    3 -> WrappedCoral
    4 -> WrappedLavender
    else -> Color(0xFFB3B6FA)
}

@Composable
private fun ArtistSpinePeek(
    yearBadge: String,
    tabIndex: Int,
    modifier: Modifier = Modifier,
) {
    val tabColor = spineColorForRank(tabIndex)
    val compactBadge = if (yearBadge.length == 4 && yearBadge.all { it.isDigit() }) {
        "'${yearBadge.takeLast(2)}"
    } else {
        yearBadge.take(4)
    }
    Box(
        modifier
            .width(34.dp)
            .clip(RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp))
            .background(
                Brush.verticalGradient(listOf(tabColor, WrappedAquaCyan.copy(alpha = 0.85f))),
            )
            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp))
            .padding(top = 12.dp, bottom = 12.dp, end = 4.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Column(
            Modifier.fillMaxHeight(),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.End,
        ) {
            Text(
                text = compactBadge,
                style = TextStyle(fontSize = 8.sp, fontWeight = FontWeight.W900, color = WrappedCharcoal),
                maxLines = 1,
            )
            Text(
                text = "#$tabIndex",
                style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.W900, color = WrappedCharcoal),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun cardOrdinalShort(rank: Int): String = when (rank) {
    1 -> stringResource(R.string.wrapped_ordinal_1)
    2 -> stringResource(R.string.wrapped_ordinal_2)
    3 -> stringResource(R.string.wrapped_ordinal_3)
    4 -> stringResource(R.string.wrapped_ordinal_4)
    else -> stringResource(R.string.wrapped_ordinal_5)
}

@Composable
private fun FlippableArtistCard(
    card: ArtistTradingCardData,
    yearBadge: String,
    flipped: Boolean,
    onFlip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rotation by animateFloatAsState(
        targetValue = if (flipped) 180f else 0f,
        animationSpec = tween(480, easing = FastOutSlowInEasing),
        label = "artist-card-3d-flip",
    )
    val context = LocalContext.current
    val spine = spineColorForRank(card.rank)

    Box(
        modifier
            .graphicsLayer {
                rotationY = rotation
                cameraDistance = 14f * density
            }
            .shadow(22.dp, RoundedCornerShape(22.dp), clip = false)
            .clip(RoundedCornerShape(22.dp))
            .background(WrappedCardDark)
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
            .clickable(onClick = onFlip),
    ) {
        if (rotation <= 90f) {
            // ── Card Front ──
            Row(Modifier.fillMaxSize()) {
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Cover(
                        url = card.artworkUrl,
                        fallbackText = card.name,
                        size = 138.dp,
                        shape = CircleShape,
                        px = CARD_ART_PX,
                        elevated = true,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                    Text(
                        text = card.name,
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontSize = 30.sp,
                            lineHeight = 32.sp,
                            letterSpacing = (-1).sp,
                        ),
                        fontWeight = FontWeight.W900,
                        color = spine,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Column {
                        HorizontalDivider(color = spine.copy(alpha = 0.45f), thickness = 1.dp)
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text(
                                    text = stringResource(R.string.wrapped_card_share_of_year),
                                    style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.W700, color = Color.White.copy(alpha = 0.65f)),
                                )
                                Text(
                                    text = "${card.sharePercent}%",
                                    style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.W900, color = spine),
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = stringResource(R.string.wrapped_card_days_or_time),
                                    style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.W700, color = Color.White.copy(alpha = 0.65f)),
                                )
                                Text(
                                    text = formatListening(context, card.ms),
                                    style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.W900, color = Color.White),
                                )
                            }
                        }
                    }
                }
                // Right vertical colorful spine tab
                ArtistSpineBand(spine, yearBadge, stringResource(R.string.wrapped_card_top_artist_tab, cardOrdinalShort(card.rank)), "${card.plays}")
            }
        } else {
            // ── Card Back (rotated back 180° so content is left-to-right readable) ──
            Row(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { rotationY = 180f },
            ) {
                ArtistSpineBand(spine, yearBadge, stringResource(R.string.wrapped_card_top_artist_tab, cardOrdinalShort(card.rank)), "${card.plays}")
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = card.name,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 28.sp,
                            lineHeight = 30.sp,
                            letterSpacing = (-0.8).sp,
                        ),
                        fontWeight = FontWeight.W900,
                        color = spine,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    HorizontalDivider(color = spine.copy(alpha = 0.45f), thickness = 1.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(Modifier.fillMaxWidth()) {
                            CardBackMetric(
                                label = stringResource(R.string.wrapped_card_days_or_time),
                                value = formatListening(context, card.ms),
                                accent = spine,
                                modifier = Modifier.weight(1f),
                            )
                            CardBackMetric(
                                label = stringResource(R.string.wrapped_card_tracks_played),
                                value = card.tracksPlayed.toString(),
                                accent = spine,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(Modifier.fillMaxWidth()) {
                            CardBackMetric(
                                label = stringResource(R.string.wrapped_card_plays_count),
                                value = grouped(card.plays.toLong()),
                                accent = spine,
                                modifier = Modifier.weight(1f),
                            )
                            CardBackMetric(
                                label = stringResource(R.string.wrapped_card_share_of_year),
                                value = "${card.sharePercent}%",
                                accent = spine,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    // Bottom Top Song sleeve row
                    card.topSong?.let { top ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White.copy(alpha = 0.06f))
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Cover(
                                url = top.thumbnailUrl,
                                fallbackText = top.title,
                                size = 44.dp,
                                shape = RoundedCornerShape(6.dp),
                                px = ROW_ART_PX,
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.wrapped_card_top_song),
                                    style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.W800, color = Color.White.copy(alpha = 0.65f)),
                                )
                                Text(
                                    text = top.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.W800,
                                    color = spine,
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
}

@Composable
private fun ArtistSpineBand(
    spine: Color,
    yearBadge: String,
    tabTitle: String,
    countBadge: String,
) {
    Column(
        Modifier
            .width(34.dp)
            .fillMaxHeight()
            .background(
                Brush.verticalGradient(listOf(spine, WrappedAquaCyan.copy(alpha = 0.85f))),
            )
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = yearBadge,
            style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.W900, color = WrappedCharcoal),
        )
        Box(
            Modifier
                .width(34.dp)
                .weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = tabTitle,
                style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.W900, letterSpacing = 0.5.sp, color = WrappedCharcoal),
                modifier = Modifier
                    .requiredWidth(160.dp)
                    .rotate(90f),
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
            )
        }
        Text(
            text = countBadge,
            style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.W800, color = WrappedCharcoal),
        )
    }
}

@Composable
private fun CardBackMetric(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Text(
            text = label,
            style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.W800, color = Color.White.copy(alpha = 0.65f)),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.W900, color = accent),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ── Top Artists Glass Collage Card (Spotify Wrapped Card 22 style) ───────────

@Composable
internal fun WrappedTopArtistsGlassCard(
    rows: List<ReplayRow>,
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
            .padding(horizontal = 18.dp, vertical = 20.dp),
    ) {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Rank-sized portrait bubbles arranged organically in two rows
            val r0 = rows.getOrNull(0)
            val r1 = rows.getOrNull(1)
            val r2 = rows.getOrNull(2)
            val r3 = rows.getOrNull(3)
            val r4 = rows.getOrNull(4)

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                r0?.let {
                    Cover(
                        url = it.artworkUrl,
                        fallbackText = it.title,
                        size = 122.dp,
                        shape = CircleShape,
                        px = CARD_ART_PX,
                        elevated = true,
                        modifier = Modifier.border(2.dp, Color.White.copy(alpha = 0.65f), CircleShape),
                    )
                }
                if (r1 != null) {
                    Spacer(Modifier.width(10.dp))
                    Cover(
                        url = r1.artworkUrl,
                        fallbackText = r1.title,
                        size = 96.dp,
                        shape = CircleShape,
                        px = CARD_ART_PX,
                        elevated = true,
                        modifier = Modifier
                            .offset(y = 14.dp)
                            .border(1.5.dp, Color.White.copy(alpha = 0.5f), CircleShape),
                    )
                }
            }
            if (r2 != null) {
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Cover(
                        url = r2.artworkUrl,
                        fallbackText = r2.title,
                        size = 80.dp,
                        shape = CircleShape,
                        px = CARD_ART_PX,
                        elevated = true,
                        modifier = Modifier.border(1.5.dp, Color.White.copy(alpha = 0.45f), CircleShape),
                    )
                    r3?.let {
                        Spacer(Modifier.width(8.dp))
                        Cover(
                            url = it.artworkUrl,
                            fallbackText = it.title,
                            size = 66.dp,
                            shape = CircleShape,
                            px = ROW_ART_PX,
                            elevated = true,
                            modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape),
                        )
                    }
                    r4?.let {
                        Spacer(Modifier.width(8.dp))
                        Cover(
                            url = it.artworkUrl,
                            fallbackText = it.title,
                            size = 56.dp,
                            shape = CircleShape,
                            px = ROW_ART_PX,
                            elevated = true,
                            modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                        )
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            rows.take(5).forEach { row ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp),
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
                        style = MaterialTheme.typography.titleLarge,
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

// ── Wrapped Summary Poster Card ("Your Year in Music") ──────────────────────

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
            .shadow(20.dp, RoundedCornerShape(22.dp), clip = false)
            .clip(RoundedCornerShape(22.dp))
            .background(WrappedCardDark)
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
            .padding(16.dp),
    ) {
        // Chromatic halo frame around #1 artist/album cover
        Box(
            Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(WrappedCharcoal),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawHaloGroup(Offset(size.width * 0.5f, size.height * 0.5f), size.width * 0.65f, accent)
            }
            Cover(
                url = heroArtworkUrl,
                fallbackText = heroFallback,
                size = 126.dp,
                shape = RoundedCornerShape(10.dp),
                px = CARD_ART_PX,
                elevated = true,
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth()) {
            SummaryPosterList(
                title = stringResource(R.string.replay_year_summary_artists),
                items = topArtists,
                accent = accent,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            SummaryPosterList(
                title = stringResource(R.string.replay_year_summary_songs),
                items = topSongs,
                accent = accent,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.replay_year_summary_minutes),
                    style = MaterialTheme.typography.labelSmall,
                    color = accent.copy(alpha = 0.85f),
                )
                Text(
                    text = minutesText,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.W900,
                    color = accent,
                )
            }
            if (!topGenre.isNullOrBlank()) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.top_genre),
                        style = MaterialTheme.typography.labelSmall,
                        color = accent.copy(alpha = 0.85f),
                    )
                    Text(
                        text = topGenre.replaceFirstChar { it.titlecase(Locale.getDefault()) },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.W900,
                        color = accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_logo),
                contentDescription = null,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = stringResource(R.string.wrapped_brand_footer) + " · $yearLabel",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.W900,
                letterSpacing = 1.sp,
                color = accent,
            )
        }
    }
}

@Composable
private fun SummaryPosterList(
    title: String,
    items: List<String>,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = accent.copy(alpha = 0.85f),
        )
        Spacer(Modifier.height(4.dp))
        items.take(5).forEachIndexed { i, name ->
            Text(
                text = "${i + 1} $name",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.W800,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ── Top 20 Receipt Bottom Sheet Content ─────────────────────────────────────

@Composable
internal fun WrappedTop20SheetContent(
    title: String,
    rows: List<ReplayRow>,
    circular: Boolean,
    accent: Color,
    onRowClick: ((Int) -> Unit)? = null,
) {
    val context = LocalContext.current
    val shape = if (circular) CircleShape else RoundedCornerShape(8.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 18.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.W900,
            color = accent,
        )
        Spacer(Modifier.height(12.dp))
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 440.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(rows.take(20), key = { "${it.rank}-${it.key}" }) { row ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .then(
                            if (onRowClick != null) Modifier.clickable { onRowClick(row.rank - 1) } else Modifier,
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = row.rank.toString(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.W900,
                        color = if (row.rank <= 3) accent else Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.width(28.dp),
                    )
                    Cover(
                        url = row.artworkUrl,
                        fallbackText = row.title,
                        size = 44.dp,
                        shape = shape,
                        px = ROW_ART_PX,
                    )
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
                            text = listOfNotNull(row.subtitle, formatListening(context, row.ms)).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.62f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (row.plays > 0) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = context.replayCount(row.plays, R.plurals.replay_play_count),
                            style = MaterialTheme.typography.labelMedium,
                            color = accent.copy(alpha = 0.85f),
                            fontWeight = FontWeight.W700,
                        )
                    }
                }
            }
        }
    }
}
