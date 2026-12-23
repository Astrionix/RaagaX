package com.music.raaga.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.raaga.BuildConfig
import com.music.raaga.R
import com.music.raaga.data.AppUpdateChecker
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** Shared active green accent matching Raaga Desktop Settings. */
internal val SettingsGreen = Color(0xFF34C759)

@Composable
internal fun androidSettingsSwitchColors(): SwitchColors = SwitchDefaults.colors(
    checkedThumbColor = Color.White,
    checkedTrackColor = SettingsGreen,
    checkedBorderColor = SettingsGreen,
)

/** iOS / Exhale style rounded-square colored icon badge for Settings rows. */
@Composable
internal fun SettingsIconBadge(
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .size(30.dp)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        lerp(color, Color.White, 0.14f),
                        lerp(color, Color.Black, 0.10f),
                    ),
                ),
            )
            .border(0.6.dp, Color.White.copy(alpha = 0.22f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(18.dp),
        )
    }
}

/**
 * Exhale / ColorOS style thick pill slider with spring lift, green active fill,
 * luminous white head dot, and haptic step feedback.
 */
@Composable
internal fun SettingsPillSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    accent: Color = SettingsGreen,
) {
    val haptics = LocalHapticFeedback.current
    val change by rememberUpdatedState(onValueChange)
    var held by remember { mutableStateOf(false) }
    var lastHapticStep by remember { mutableIntStateOf(-1) }

    val lift by animateFloatAsState(
        targetValue = if (held) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "androidPillSliderLift",
    )
    val shown by animateFloatAsState(
        targetValue = value,
        animationSpec = if (held) spring(1f, 3_000f) else spring(0.9f, 520f),
        label = "androidPillSliderValue",
    )

    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-5f)
    val trackInk = MaterialTheme.colorScheme.onSurface

    fun snap(raw: Float): Float {
        val clamped = raw.coerceIn(valueRange)
        if (steps <= 0) return clamped
        val stepSize = span / (steps + 1)
        val idx = ((clamped - valueRange.start) / stepSize).roundToInt()
        if (idx != lastHapticStep) {
            lastHapticStep = idx
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        return (valueRange.start + idx * stepSize).coerceIn(valueRange)
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
            .pointerInput(valueRange, steps) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    held = true
                    lastHapticStep = -1
                    fun updateAt(x: Float) {
                        val frac = (x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        change(snap(valueRange.start + frac * span))
                    }
                    updateAt(down.position.x)
                    horizontalDrag(down.id) { pointer ->
                        updateAt(pointer.position.x)
                        pointer.consume()
                    }
                    held = false
                }
            },
    ) {
        val trackHeight = (12f + 4f * lift).dp.toPx()
        val top = (size.height - trackHeight) / 2f
        val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)

        drawRoundRect(
            color = trackInk.copy(alpha = 0.14f + 0.06f * lift),
            topLeft = Offset(0f, top),
            size = Size(size.width, trackHeight),
            cornerRadius = corner,
        )

        val frac = ((shown - valueRange.start) / span).coerceIn(0f, 1f)
        val fillW = (size.width * frac).coerceAtLeast(if (frac > 0f) trackHeight else 0f)
        if (fillW > 0f) {
            drawRoundRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.88f),
                        lerp(accent, Color.White, 0.30f + 0.22f * lift),
                    ),
                    startX = 0f,
                    endX = fillW,
                ),
                topLeft = Offset(0f, top),
                size = Size(fillW, trackHeight),
                cornerRadius = corner,
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.80f + 0.20f * lift),
                radius = trackHeight * 0.28f,
                center = Offset(
                    x = (fillW - trackHeight / 2f).coerceAtLeast(trackHeight / 2f),
                    y = size.height / 2f,
                ),
            )
        }
    }
}

/**
 * Exhale-inspired full-bleed Android Software Update screen:
 * floating wordmark + sculpted Raaga emblem over an ambient emerald-tinted canvas,
 * circular frosted overflow menu, bottom glass status card, and full-width pill CTAs.
 */
@Composable
internal fun AndroidSoftwareUpdateHero(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    version: String,
    checkingForUpdate: Boolean,
    updateAvailable: AppUpdateChecker.UpdateInfo?,
    onCheckForUpdate: () -> Unit,
    onForceCheckForUpdate: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember(context) {
        context.applicationContext.getSharedPreferences(UPDATE_UI_PREFS, Context.MODE_PRIVATE)
    }
    var showChangelog by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var lastCheckedAtMs by remember {
        mutableLongStateOf(prefs.getLong(KEY_LAST_CHECKED_AT_MS, 0L))
    }
    var wasChecking by remember { mutableStateOf(checkingForUpdate) }
    LaunchedEffect(checkingForUpdate) {
        if (wasChecking && !checkingForUpdate) {
            val now = System.currentTimeMillis()
            lastCheckedAtMs = now
            prefs.edit().putLong(KEY_LAST_CHECKED_AT_MS, now).apply()
        }
        wasChecking = checkingForUpdate
    }

    val timeFormatter = remember { DateTimeFormatter.ofPattern("HH:mm") }
    val buildLabel = remember(version, updateAvailable?.version) {
        val shownVersion = updateAvailable?.version ?: version
        val abi = Build.SUPPORTED_ABIS.firstOrNull()?.takeIf { it.isNotBlank() } ?: "universal"
        val channel = if (BuildConfig.APPLICATION_ID.contains("dev")) "_dev" else ""
        "Raaga_${shownVersion}_${abi}${channel}(${BuildConfig.VERSION_CODE})"
    }
    val lastCheckedText = remember(lastCheckedAtMs, timeFormatter) {
        if (lastCheckedAtMs <= 0L) {
            context.getString(R.string.settings_not_checked_yet)
        } else {
            val elapsedMinutes = ((System.currentTimeMillis() - lastCheckedAtMs) / 60_000L).coerceAtLeast(0L)
            val stamp = when {
                elapsedMinutes == 0L -> "0 minutes ago"
                elapsedMinutes == 1L -> "1 minute ago"
                elapsedMinutes < 60L -> "$elapsedMinutes minutes ago"
                else -> Instant.ofEpochMilli(lastCheckedAtMs)
                    .atZone(ZoneId.systemDefault())
                    .toLocalTime()
                    .format(timeFormatter)
            }
            context.getString(R.string.settings_last_checked, stamp)
        }
    }

    val cardShape = RoundedCornerShape(28.dp)
    val overflowMenuShape = RoundedCornerShape(18.dp)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF040705)),
    ) {
        // Full-bleed ambient emerald glow + subtle floating bokeh motes (zero heavy blur layers)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF060C08),
                        Color(0xFF050B07),
                        Color(0xFF07080A),
                    ),
                ),
            )
            // Primary emerald atmospheric halo behind the Raaga emblem
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF22C55E).copy(alpha = 0.24f),
                        Color(0xFF15803D).copy(alpha = 0.11f),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.50f, h * 0.42f),
                    radius = w * 0.72f,
                ),
                center = Offset(w * 0.50f, h * 0.42f),
                radius = w * 0.72f,
            )
            // Subtle warm rim echo harmonizing with the sculpted 3D Raaga emblem
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFF5E8A).copy(alpha = 0.08f),
                        Color(0xFFF59E0B).copy(alpha = 0.04f),
                        Color.Transparent,
                    ),
                    center = Offset(w * 0.56f, h * 0.40f),
                    radius = w * 0.44f,
                ),
                center = Offset(w * 0.56f, h * 0.40f),
                radius = w * 0.44f,
            )

            val motes = listOf(
                Triple(0.14f, 0.28f, 4.5f),
                Triple(0.84f, 0.25f, 3.5f),
                Triple(0.22f, 0.50f, 3.0f),
                Triple(0.79f, 0.47f, 5.0f),
                Triple(0.10f, 0.42f, 2.5f),
                Triple(0.88f, 0.56f, 4.0f),
                Triple(0.32f, 0.60f, 3.0f),
                Triple(0.68f, 0.29f, 2.8f),
            )
            for ((fx, fy, rDp) in motes) {
                val r = rDp.dp.toPx()
                val center = Offset(w * fx, h * fy)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFA3E635).copy(alpha = 0.22f),
                            Color.Transparent,
                        ),
                        center = center,
                        radius = r * 2.2f,
                    ),
                    center = center,
                    radius = r * 2.2f,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(contentPadding)
                .padding(horizontal = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Header row matching Exhale: title left + circular frosted glass overflow menu right
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.software_update),
                    color = Color.White,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Box {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.09f))
                            .border(
                                width = 0.85.dp,
                                brush = Brush.verticalGradient(
                                    listOf(
                                        Color.White.copy(alpha = 0.24f),
                                        Color.White.copy(alpha = 0.06f),
                                    ),
                                ),
                                shape = CircleShape,
                            )
                            .clickable { showOverflowMenu = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreHoriz,
                            contentDescription = "More options",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false },
                        shape = overflowMenuShape,
                        containerColor = Color(0xFF191C21),
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.reinstall_latest_release), color = Color.White) },
                            leadingIcon = {
                                Icon(Icons.Rounded.Download, contentDescription = null, tint = SettingsGreen)
                            },
                            enabled = !checkingForUpdate,
                            onClick = {
                                showOverflowMenu = false
                                val now = System.currentTimeMillis()
                                lastCheckedAtMs = now
                                prefs.edit().putLong(KEY_LAST_CHECKED_AT_MS, now).apply()
                                onForceCheckForUpdate()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("GitHub Releases", color = Color.White) },
                            leadingIcon = {
                                Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = Color.White.copy(alpha = 0.82f))
                            },
                            onClick = {
                                showOverflowMenu = false
                                val url = updateAvailable?.releaseUrl ?: "https://github.com/Astrionix/RaagaX/releases"
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                }
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.settings_website), color = Color.White) },
                            leadingIcon = {
                                Icon(Icons.Rounded.Public, contentDescription = null, tint = Color(0xFF38BDF8))
                            },
                            onClick = {
                                showOverflowMenu = false
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://raaga.me")))
                                }
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.settings_discord), color = Color.White) },
                            leadingIcon = {
                                Icon(Icons.Rounded.Forum, contentDescription = null, tint = Color(0xFF818CF8))
                            },
                            onClick = {
                                showOverflowMenu = false
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://discord.gg/yGV2HqhSk")))
                                }
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Open floating hero centerpiece (wordmark + version + sculpted Raaga emblem)
            Text(
                text = "Raaga",
                color = Color.White.copy(alpha = 0.94f),
                fontSize = 42.sp,
                fontWeight = FontWeight.ExtraLight,
                letterSpacing = 2.sp,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = version,
                color = Color.White.copy(alpha = 0.74f),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.4.sp,
            )
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier.size(210.dp),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_foreground),
                    contentDescription = "Raaga",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Spacer(Modifier.weight(1f, fill = true))
            Spacer(Modifier.height(18.dp))

            // Bottom Exhale-style translucent frosted glass status & action card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(Color(0xFF14171C).copy(alpha = 0.88f))
                    .border(
                        width = 0.9.dp,
                        brush = Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.18f),
                                Color.White.copy(alpha = 0.05f),
                            ),
                        ),
                        shape = cardShape,
                    )
                    .padding(horizontal = 22.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = when {
                            checkingForUpdate -> stringResource(R.string.checking_for_updates)
                            updateAvailable != null -> stringResource(R.string.update_available, updateAvailable.version)
                            else -> stringResource(R.string.settings_version_up_to_date)
                        },
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    if (checkingForUpdate) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = SettingsGreen,
                        )
                    } else if (updateAvailable != null) {
                        Icon(
                            imageVector = Icons.Rounded.SystemUpdate,
                            contentDescription = null,
                            tint = SettingsGreen,
                            modifier = Modifier.size(21.dp),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                Text(
                    text = "$buildLabel\n$lastCheckedText",
                    color = Color.White.copy(alpha = 0.62f),
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                )

                Spacer(Modifier.height(6.dp))

                // Primary full-width pill CTA (warm white Exhale pill when up to date; emerald when updating)
                val primaryBg = when {
                    checkingForUpdate -> Color(0xFFEDECF2).copy(alpha = 0.55f)
                    updateAvailable != null -> SettingsGreen
                    else -> Color(0xFFEDECF2)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(50))
                        .background(primaryBg)
                        .clickable(enabled = !checkingForUpdate) {
                            val now = System.currentTimeMillis()
                            lastCheckedAtMs = now
                            prefs.edit().putLong(KEY_LAST_CHECKED_AT_MS, now).apply()
                            onCheckForUpdate()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = when {
                            checkingForUpdate -> stringResource(R.string.checking_for_updates)
                            updateAvailable != null -> stringResource(R.string.settings_update_now)
                            else -> stringResource(R.string.check_for_updates)
                        },
                        color = Color(0xFF111214),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                // Secondary full-width frosted dark pill CTA
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.08f))
                        .border(
                            width = 0.75.dp,
                            color = Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(50),
                        )
                        .clickable { showChangelog = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.settings_view_changelog),
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }

    if (showChangelog) {
        AlertDialog(
            onDismissRequest = { showChangelog = false },
            containerColor = Color(0xFF16191E),
            titleContentColor = Color.White,
            textContentColor = Color.White.copy(alpha = 0.80f),
            title = {
                Text(
                    text = if (updateAvailable != null) {
                        "Raaga ${updateAvailable.version}"
                    } else {
                        "Raaga $version"
                    },
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        text = updateAvailable?.notes
                            ?.takeIf { it.isNotBlank() }
                            ?.let(::formatUpdateNotes)
                            ?: stringResource(R.string.settings_no_changelog),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.76f),
                        lineHeight = 20.sp,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showChangelog = false
                        val url = updateAvailable?.releaseUrl ?: "https://github.com/Astrionix/RaagaX/releases"
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }
                    },
                ) {
                    Text("GitHub", color = SettingsGreen)
                }
            },
            dismissButton = {
                TextButton(onClick = { showChangelog = false }) {
                    Text(stringResource(R.string.done), color = Color.White.copy(alpha = 0.82f))
                }
            },
        )
    }
}

private const val UPDATE_UI_PREFS = "raaga_update_ui"
private const val KEY_LAST_CHECKED_AT_MS = "last_checked_at_ms"

private fun formatUpdateNotes(raw: String): String =
    raw.lineSequence()
        .map { line ->
            var s = line.trim()
            if (s == "---" || s == "***" || s == "___") return@map ""
            s = s.replace(Regex("^#{1,6}\\s+"), "")
            s = s.replace(Regex("^[-*]\\s+"), "• ")
            s = s.replace("**", "").replace("__", "").replace("`", "")
            s = s.replace(Regex("\\[([^\\]]+)]\\(([^)]+)\\)"), "$1")
            s.trim()
        }
        .fold(mutableListOf<String>()) { acc, line ->
            if (line.isEmpty() && (acc.isEmpty() || acc.last().isEmpty())) acc else acc.apply { add(line) }
        }
        .joinToString("\n")
        .trim()
