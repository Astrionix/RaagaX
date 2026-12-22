package com.music.raaga.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.raaga.sharedui.resources.Res
import com.music.raaga.sharedui.resources.ic_logo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/**
 * Browser-style back/forward history for the Desktop Settings detail pane,
 * supporting header arrows and `Alt+Left` / `Alt+Right`.
 */
@Stable
internal class SettingsPaneHistory<T>(initial: T) {
    private val visited = mutableStateListOf(initial)
    private var at by mutableIntStateOf(0)

    val current: T get() = visited[at]
    val canBack: Boolean get() = at > 0
    val canForward: Boolean get() = at < visited.lastIndex

    fun open(item: T) {
        if (item == current) return
        while (visited.lastIndex > at) visited.removeAt(visited.lastIndex)
        visited += item
        at++
    }

    fun back(): T {
        if (canBack) at--
        return current
    }

    fun forward(): T {
        if (canForward) at++
        return current
    }
}

/**
 * Tracks a cross-pane search result jump so the target row glows softly
 * once its section opens.
 */
@Stable
internal class SettingsRowTarget {
    var title by mutableStateOf<String?>(null)
        private set

    var onJump: ((sectionKey: String, rowTitle: String) -> Unit)? = null

    fun triggerJump(sectionKey: String, rowTitle: String) {
        title = rowTitle
        onJump?.invoke(sectionKey, rowTitle)
    }

    fun clearIfMatches(rowTitle: String) {
        if (title == rowTitle) title = null
    }
}

internal val LocalSettingsRowTarget = compositionLocalOf<SettingsRowTarget?> { null }
internal val LocalSettingsSectionKey = compositionLocalOf<String?> { null }

/** Maps any localized/default [SettingsGroup] title back to its `DesktopSettingsSection` enum name. */
internal fun sectionKeyForGroupTitle(title: String): String? {
    val t = title.trim().lowercase()
    return when {
        "playback" in t -> "PLAYBACK"
        "lyric" in t -> "LYRICS"
        "language" in t -> "LANGUAGE"
        "storage" in t -> "STORAGE"
        "local music" in t -> "LOCAL_MUSIC"
        "appearance" in t -> "APPEARANCE"
        "miscellaneous" in t || "community" in t || "about" in t -> "MISCELLANEOUS"
        "audio quality" in t -> "AUDIO_QUALITY"
        "listen together" in t -> "LISTEN_TOGETHER"
        "audio output" in t -> "AUDIO_OUTPUT"
        "download" in t -> "DOWNLOADS"
        "source" in t -> "SOURCES"
        "discord" in t || "account" in t -> "ACCOUNT"
        "shortcut" in t -> "SHORTCUTS"
        else -> null
    }
}

/** Apple/Raaga switch & Settings green (`desktopSwitchColors()` uses the same hue). */
internal val DesktopSettingsGreen = Color(0xFF34C759)

/** Highlights a row smoothly once when navigated to via Settings search. */
internal fun Modifier.settingsRowGlow(rowTitle: String): Modifier = composed {
    val target = LocalSettingsRowTarget.current
    val hit = target?.title == rowTitle
    val glow = remember { Animatable(0f) }

    LaunchedEffect(hit) {
        if (hit) {
            glow.snapTo(1f)
            delay(650L)
            glow.animateTo(0f, tween(900, easing = FastOutSlowInEasing))
            target.clearIfMatches(rowTitle)
        }
    }

    this.drawBehind {
        if (glow.value > 0.01f) {
            drawRoundRect(
                color = DesktopSettingsGreen.copy(alpha = 0.22f * glow.value),
                cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
            )
            drawRoundRect(
                color = DesktopSettingsGreen.copy(alpha = 0.55f * glow.value),
                cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.25.dp.toPx()),
            )
        }
    }
}

/** Exhale/ColorOS-inspired sleek pill toggle switch without extra offscreen blur layers. */
@Composable
internal fun SettingsGlassSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    accent: Color = DesktopSettingsGreen,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val trackColor by animateColorAsState(
        targetValue = when {
            checked -> accent.copy(alpha = if (enabled) 0.96f else 0.45f)
            hovered && enabled -> Color.White.copy(alpha = 0.26f)
            else -> Color.White.copy(alpha = 0.16f)
        },
        animationSpec = tween(170),
        label = "glassSwitchTrack",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 20.dp else 2.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
        label = "glassSwitchThumb",
    )
    val thumbWidth by animateDpAsState(
        targetValue = if (hovered && enabled) 21.dp else 19.dp,
        animationSpec = spring(dampingRatio = 0.75f, stiffness = 500f),
        label = "glassSwitchWidth",
    )
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .width(42.dp)
            .height(23.dp)
            .clip(shape)
            .background(trackColor)
            .border(
                width = 0.7.dp,
                brush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = if (checked) 0.45f else 0.22f), Color.White.copy(alpha = 0.06f)),
                ),
                shape = shape,
            )
            .hoverable(interaction, enabled = enabled)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = { onCheckedChange(!checked) },
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .width(thumbWidth)
                .height(19.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = if (enabled) 0.98f else 0.55f))
                .border(0.5.dp, Color.Black.copy(alpha = 0.12f), CircleShape),
        )
    }
}

/**
 * Exhale/ColorOS-inspired thick pill slider: lifts smoothly on hover/drag,
 * renders a luminous filled pill brightest at the head, and supports mouse wheel
 * steps while actively dragged.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun SettingsPillSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    accent: Color = DesktopSettingsGreen,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val current by rememberUpdatedState(value)
    val change by rememberUpdatedState(onValueChange)
    val finished by rememberUpdatedState(onValueChangeFinished)
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var held by remember { mutableStateOf(false) }

    val lift by animateFloatAsState(
        targetValue = if (held) 1f else if (hovered) 0.45f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "pillSliderLift",
    )
    val shown by animateFloatAsState(
        targetValue = value,
        animationSpec = if (held) spring(1f, 3_000f) else spring(0.9f, 520f),
        label = "pillSliderValue",
    )

    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-5f)
    fun snap(raw: Float): Float {
        val clamped = raw.coerceIn(valueRange)
        if (steps <= 0) return clamped
        val step = span / (steps + 1)
        return (valueRange.start + ((clamped - valueRange.start) / step).roundToInt() * step).coerceIn(valueRange)
    }

    Canvas(
        modifier
            .fillMaxWidth()
            .height(28.dp)
            .hoverable(interaction)
            .onPointerEvent(PointerEventType.Scroll) { event ->
                val delta = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                if (!held || delta == 0f) return@onPointerEvent
                event.changes.forEach { it.consume() }
                val step = if (steps > 0) span / (steps + 1) else span * 0.04f
                change(snap(current - delta * step))
            }
            .pointerInput(valueRange, steps) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    held = true
                    fun updateAt(x: Float) {
                        val frac = (x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        change(snap(valueRange.start + frac * span))
                    }
                    updateAt(down.position.x)
                    val drag = horizontalDrag(down.id) { change ->
                        updateAt(change.position.x)
                        change.consume()
                    }
                    held = false
                    if (drag) finished?.invoke() else finished?.invoke()
                }
            },
    ) {
        val trackHeight = (10f + 5f * lift).dp.toPx()
        val top = (size.height - trackHeight) / 2f
        val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)

        // Recessed glass channel
        drawRoundRect(
            color = Color.White.copy(alpha = 0.14f + 0.06f * lift),
            topLeft = Offset(0f, top),
            size = Size(size.width, trackHeight),
            cornerRadius = corner,
        )

        val frac = ((shown - valueRange.start) / span).coerceIn(0f, 1f)
        val fillW = (size.width * frac).coerceAtLeast(if (frac > 0f) trackHeight else 0f)
        if (fillW > 0f) {
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(accent.copy(alpha = 0.85f), lerp(accent, Color.White, 0.35f + 0.25f * lift)),
                    startX = 0f,
                    endX = fillW,
                ),
                topLeft = Offset(0f, top),
                size = Size(fillW, trackHeight),
                cornerRadius = corner,
            )
            // Soft luminous cap dot inside the head of the pill
            drawCircle(
                color = Color.White.copy(alpha = 0.72f + 0.24f * lift),
                radius = (trackHeight * 0.28f),
                center = Offset((fillW - trackHeight / 2f).coerceAtLeast(trackHeight / 2f), size.height / 2f),
            )
        }
    }
}

/** Small inline reset-to-default pill button shown when a setting differs from its default. */
@Composable
internal fun SettingsResetChip(
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.08f))
            .clickable(onClick = onReset)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Refresh,
            contentDescription = "Reset to default",
            tint = Color.White.copy(alpha = 0.75f),
            modifier = Modifier.size(12.dp),
        )
        Text(
            text = "Reset",
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White.copy(alpha = 0.75f),
        )
    }
}

/**
 * Exhale-style inset grouped card container for the left Settings category rail.
 */
@Composable
internal fun SettingsRailCard(
    highlighted: Boolean = false,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (highlighted) DesktopSettingsGreen.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.055f))
            .border(
                width = 0.8.dp,
                color = if (highlighted) DesktopSettingsGreen.copy(alpha = 0.48f) else Color.White.copy(alpha = 0.08f),
                shape = shape,
            )
            .padding(vertical = 3.dp),
    ) {
        content()
    }
}

/**
 * Account hero card sitting at the top of the grouped Settings rail,
 * mirroring Exhale's `Sign in / Account` card.
 */
@Composable
internal fun SettingsRailAccountCard(
    accountName: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) DesktopSettingsGreen.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.06f))
            .border(
                width = 0.8.dp,
                color = if (selected) DesktopSettingsGreen.copy(alpha = 0.52f) else Color.White.copy(alpha = 0.10f),
                shape = shape,
            )
            .desktopHoverWash(cornerRadius = 14.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(if (selected) DesktopSettingsGreen.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(19.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = accountName,
                color = Color.White,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = Color.White.copy(alpha = 0.56f),
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.42f),
            modifier = Modifier.size(17.dp),
        )
    }
}

/**
 * Exhale-style hero Software Update card inside `About & System`.
 */
@Composable
internal fun DesktopSettingsUpdatesHero(
    onCheckNow: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    var lastCheckedLabel by remember { mutableStateOf("Tap Check now") }
    var latestInfo by remember { mutableStateOf<DesktopUpdateChecker.UpdateInfo?>(null) }
    val version = DesktopUpdateChecker.currentVersion
    val cardShape = RoundedCornerShape(16.dp)
    val rowShape = RoundedCornerShape(12.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 22.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Hero Banner Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(
                    Brush.horizontalGradient(
                        listOf(Color(0xFF102017), Color(0xFF15191B), Color(0xFF121216)),
                    ),
                )
                .border(0.9.dp, DesktopSettingsGreen.copy(alpha = 0.32f), cardShape)
                .padding(horizontal = 22.dp, vertical = 20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.10f))
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = "Version $version",
                            color = Color.White.copy(alpha = 0.90f),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = "Software Update",
                        color = Color.White,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.W800,
                    )
                    Text(
                        text = when {
                            checking -> "Checking GitHub releases…"
                            latestInfo != null -> "Update v${latestInfo!!.version} is ready to install"
                            else -> "Raaga Desktop is up to date"
                        },
                        color = Color.White.copy(alpha = 0.68f),
                        fontSize = 13.sp,
                    )
                }

                Box(
                    modifier = Modifier
                        .size(74.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(DesktopSettingsGreen.copy(alpha = 0.32f), Color.Transparent),
                            ),
                        )
                        .border(2.dp, DesktopSettingsGreen.copy(alpha = 0.85f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = org.jetbrains.compose.resources.painterResource(Res.drawable.ic_logo),
                        contentDescription = "Raaga",
                        modifier = Modifier.size(34.dp),
                    )
                }
            }
        }

        // Status & Action Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(rowShape)
                .background(Color(0xFF1B1B1E))
                .border(0.6.dp, Color.White.copy(alpha = 0.08f), rowShape)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(
                        imageVector = if (latestInfo != null) Icons.Rounded.SystemUpdate else Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = DesktopSettingsGreen,
                        modifier = Modifier.size(20.dp),
                    )
                    Column {
                        Text(
                            text = if (latestInfo != null) "Raaga ${latestInfo!!.version} available" else "Installed: Raaga $version",
                            color = Color.White,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "Channel: Stable • Last checked: $lastCheckedLabel",
                            color = DesktopSecondary,
                            fontSize = 11.5.sp,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (checking) Color.White.copy(alpha = 0.14f) else DesktopSettingsGreen)
                        .clickable(enabled = !checking) {
                            checking = true
                            scope.launch {
                                val result = DesktopUpdateChecker.check()
                                latestInfo = result
                                lastCheckedLabel = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
                                checking = false
                                onCheckNow()
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                ) {
                    if (checking) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(14.dp),
                        )
                    } else {
                        Text(
                            text = if (latestInfo != null) "Update" else "Check now",
                            color = Color.Black,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.06f))
            Text(
                text = "Checks github.com/Astrionix/RaagaX for Windows updates. Installs directly to your user folder while preserving your library and settings.",
                color = DesktopSecondary,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
            )
        }
    }
}
