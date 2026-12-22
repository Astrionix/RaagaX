package com.music.raaga.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.raaga.R
import com.music.raaga.data.AppUpdateChecker
import java.time.LocalTime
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
 * Exhale-inspired Android Software Update hero screen:
 * radial emerald glow + embossed Raaga emblem + status card + pill CTAs + links.
 */
@Composable
internal fun AndroidSoftwareUpdateHero(
    version: String,
    checkingForUpdate: Boolean,
    updateAvailable: AppUpdateChecker.UpdateInfo?,
    onCheckForUpdate: () -> Unit,
    onForceCheckForUpdate: () -> Unit,
) {
    val context = LocalContext.current
    var showChangelog by remember { mutableStateOf(false) }
    var lastCheckedLabel by remember { mutableStateOf<String?>(null) }

    val cardShape = RoundedCornerShape(22.dp)
    val heroShape = RoundedCornerShape(26.dp)
    val formatter = remember { DateTimeFormatter.ofPattern("HH:mm") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = GROUP_INSET, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Ambient radial hero matching Exhale's Software Update page
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(heroShape)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF0E1D13),
                            Color(0xFF0B0E0D),
                            Color(0xFF101214),
                        ),
                    ),
                )
                .border(
                    width = 0.8.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            SettingsGreen.copy(alpha = 0.38f),
                            Color.White.copy(alpha = 0.08f),
                        ),
                    ),
                    shape = heroShape,
                )
                .padding(vertical = 32.dp, horizontal = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Raaga",
                    color = Color.White,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.W300,
                    letterSpacing = 1.5.sp,
                )
                Text(
                    text = version,
                    color = Color.White.copy(alpha = 0.72f),
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .size(124.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    SettingsGreen.copy(alpha = 0.34f),
                                    SettingsGreen.copy(alpha = 0.08f),
                                    Color.Transparent,
                                ),
                            ),
                        )
                        .border(
                            width = 1.6.dp,
                            brush = Brush.verticalGradient(
                                listOf(
                                    SettingsGreen.copy(alpha = 0.90f),
                                    SettingsGreen.copy(alpha = 0.25f),
                                ),
                            ),
                            shape = CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_logo),
                        contentDescription = "Raaga",
                        colorFilter = ColorFilter.tint(Color.White),
                        modifier = Modifier.size(56.dp),
                    )
                }
            }
        }

        // Bottom glass status & action card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), cardShape)
                .padding(20.dp),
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
                    color = MaterialTheme.colorScheme.onBackground,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                if (checkingForUpdate) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = SettingsGreen,
                    )
                } else {
                    Icon(
                        imageVector = if (updateAvailable != null) Icons.Rounded.SystemUpdate else Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = SettingsGreen,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Text(
                text = buildString {
                    append("Raaga_").append(updateAvailable?.version ?: version).append("_android")
                    append('\n')
                    append(
                        if (lastCheckedLabel != null) {
                            stringResource(R.string.settings_last_checked, lastCheckedLabel!!)
                        } else {
                            stringResource(R.string.settings_not_checked_yet)
                        },
                    )
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                lineHeight = 20.sp,
            )

            Spacer(Modifier.height(4.dp))

            // Primary high-contrast green pill button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (checkingForUpdate) SettingsGreen.copy(alpha = 0.55f) else SettingsGreen)
                    .clickable(enabled = !checkingForUpdate) {
                        lastCheckedLabel = LocalTime.now().format(formatter)
                        onCheckForUpdate()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (updateAvailable != null) {
                        stringResource(R.string.settings_update_now)
                    } else {
                        stringResource(R.string.check_for_updates)
                    },
                    color = Color.Black,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            // Secondary glass pill button: changelog or reinstall
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                        .border(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(50))
                        .clickable { showChangelog = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.settings_view_changelog),
                        color = MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                        .border(0.7.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(50))
                        .clickable(enabled = !checkingForUpdate) {
                            lastCheckedLabel = LocalTime.now().format(formatter)
                            onForceCheckForUpdate()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.reinstall_latest_release),
                        color = MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                    )
                }
            }
        }
    }

    // Links group (moved cleanly from Advanced Options & root duplicate)
    SettingsGroup {
        SettingsRow(
            icon = Icons.Rounded.Public,
            badgeColor = Color(0xFF0EA5E9),
            title = stringResource(R.string.settings_website),
            subtitle = "raaga.me",
            onClick = {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://raaga.me")))
                }
            },
        )
        RowDivider()
        SettingsRow(
            icon = Icons.Rounded.Forum,
            badgeColor = Color(0xFF5865F2),
            title = stringResource(R.string.settings_discord),
            subtitle = "discord.gg/yGV2HqhSk",
            onClick = {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://discord.gg/yGV2HqhSk")))
                }
            },
        )
    }

    if (showChangelog) {
        AlertDialog(
            onDismissRequest = { showChangelog = false },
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
                        text = updateAvailable?.notes?.takeIf { it.isNotBlank() }
                            ?: stringResource(R.string.settings_no_changelog),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                    Text(stringResource(R.string.done))
                }
            },
        )
    }
}
