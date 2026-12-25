package com.music.raaga.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.halilibo.richtext.markdown.Markdown
import com.halilibo.richtext.ui.RichTextStyle
import com.halilibo.richtext.ui.material3.RichText
import com.music.raaga.BuildConfig
import com.music.raaga.R
import com.music.raaga.data.AppUpdateChecker
import com.music.raaga.data.settings.AppSettings
import com.music.raaga.ui.screens.SettingsGreen
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import java.util.Locale

/** UIAlertController metrics shared by sibling alert dialogs (`LyricsSourcesDialog`, `AccountAlerts`). */
internal val ALERT_WIDTH = 270.dp
internal val ALERT_CORNER = 14.dp
internal val ACTION_HEIGHT = 44.dp

/**
 * The dim behind the alert. Flat on purpose — the glass is the card, and
 * blurring the wallpaper *behind* it too leaves nothing for the card to be
 * frosted against, which is what made this read as a grey box before.
 */
internal val SCRIM_COLOR = Color.Black.copy(alpha = 0.34f)

private val UPDATE_MAX_WIDTH = 348.dp
private val UPDATE_CORNER = 22.dp
private val DOWNLOAD_ROW_HEIGHT = 6.dp

/** How much of the card's height the release notes are allowed to fill before scrolling. */
private val NOTES_MAX_HEIGHT = 220.dp

/**
 * In-app OTA update sheet anchored in Liquid Glass over the active [HazeState].
 * Handles idle prompt, live byte-level progress bar, SHA-256 verified ready state,
 * failed retry fallback, and formatted Markdown release notes.
 */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
fun UpdateAvailableDialog(
    version: String,
    notes: String?,
    hazeState: HazeState,
    onDismiss: () -> Unit,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstall: () -> Unit,
    onOpenReleasePage: () -> Unit,
    modifier: Modifier = Modifier,
    apkSize: Long? = null,
) {
    val reduceDynamicBlur by AppSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val state by AppUpdateChecker.download.collectAsStateWithLifecycle()
    val shape = RoundedCornerShape(UPDATE_CORNER)
    val surface = MaterialTheme.colorScheme.surface
    val onSurface = MaterialTheme.colorScheme.onSurface

    BackHandler(onBack = onDismiss)

    val accentTint by animateColorAsState(
        targetValue = when (state) {
            is AppUpdateChecker.DownloadState.Failed -> MaterialTheme.colorScheme.error
            else -> SettingsGreen
        },
        animationSpec = tween(220),
        label = "updateAccentTint",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(SCRIM_COLOR)
            // Tapping the scrim minimizes the sheet cleanly; an active download continues in background.
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .widthIn(min = ALERT_WIDTH, max = UPDATE_MAX_WIDTH)
                .fillMaxWidth()
                .clip(shape)
                .then(
                    if (reduceDynamicBlur) {
                        Modifier.background(surface)
                    } else {
                        Modifier.optimizedHazeEffect(
                            state = hazeState,
                            style = HazeMaterials.regular(surface),
                        )
                    },
                )
                .border(
                    width = 0.85.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.24f),
                            Color.White.copy(alpha = 0.06f),
                        ),
                    ),
                    shape = shape,
                )
                // Swallow taps on the card so they don't bubble to the scrim.
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() },
                    onClick = {},
                ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Hero icon badge
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(accentTint.copy(alpha = 0.16f))
                        .border(0.8.dp, accentTint.copy(alpha = 0.34f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = when (state) {
                            is AppUpdateChecker.DownloadState.Ready -> Icons.Rounded.CheckCircle
                            is AppUpdateChecker.DownloadState.Failed -> Icons.Rounded.ErrorOutline
                            else -> Icons.Rounded.SystemUpdate
                        },
                        contentDescription = null,
                        tint = accentTint,
                        modifier = Modifier.size(24.dp),
                    )
                }

                Spacer(Modifier.height(12.dp))

                Text(
                    text = stringResource(R.string.software_update),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = onSurface,
                    textAlign = TextAlign.Center,
                )

                // Version transition + optional APK size chip
                val versionLabel = remember(version, apkSize) {
                    val transition = if (BuildConfig.VERSION_NAME.equals(version, ignoreCase = true)) {
                        "v$version"
                    } else {
                        "v${BuildConfig.VERSION_NAME} → v$version"
                    }
                    val sizeText = apkSize?.takeIf { it > 0L }?.let { " · ${formatUpdateMb(it)}" }.orEmpty()
                    transition + sizeText
                }
                Box(
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(accentTint.copy(alpha = 0.14f))
                        .border(0.6.dp, accentTint.copy(alpha = 0.28f), RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = versionLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = accentTint,
                    )
                }

                Text(
                    text = when (state) {
                        is AppUpdateChecker.DownloadState.Downloading ->
                            stringResource(R.string.update_downloading_body, version)
                        is AppUpdateChecker.DownloadState.Ready ->
                            stringResource(R.string.update_ready_body, version)
                        is AppUpdateChecker.DownloadState.Failed ->
                            stringResource(R.string.update_failed_body, version)
                        else ->
                            stringResource(R.string.update_available_body, version)
                    },
                    modifier = Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.5.sp,
                        lineHeight = 18.sp,
                    ),
                    color = onSurface.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center,
                )

                // Download progress bar + live MB counter
                when (val current = state) {
                    is AppUpdateChecker.DownloadState.Downloading -> {
                        val hasKnownTotal = current.totalBytes > 0L
                        val animatedFraction by animateFloatAsState(
                            targetValue = current.fraction.coerceIn(0f, 1f),
                            animationSpec = tween(120),
                            label = "updateProgressFraction",
                        )
                        Column(
                            modifier = Modifier
                                .padding(top = 14.dp)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(onSurface.copy(alpha = 0.055f))
                                .border(0.6.dp, onSurface.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (hasKnownTotal) {
                                LinearProgressIndicator(
                                    progress = { animatedFraction },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(DOWNLOAD_ROW_HEIGHT)
                                        .clip(RoundedCornerShape(DOWNLOAD_ROW_HEIGHT / 2)),
                                    color = SettingsGreen,
                                    trackColor = onSurface.copy(alpha = 0.14f),
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(DOWNLOAD_ROW_HEIGHT)
                                        .clip(RoundedCornerShape(DOWNLOAD_ROW_HEIGHT / 2)),
                                    color = SettingsGreen,
                                    trackColor = onSurface.copy(alpha = 0.14f),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val bytesText = if (hasKnownTotal) {
                                    "${formatUpdateMb(current.downloadedBytes)} / ${formatUpdateMb(current.totalBytes)}"
                                } else if (current.downloadedBytes > 0L) {
                                    formatUpdateMb(current.downloadedBytes)
                                } else {
                                    "…"
                                }
                                Text(
                                    text = bytesText,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                                    color = onSurface.copy(alpha = 0.68f),
                                )
                                if (hasKnownTotal) {
                                    Text(
                                        text = "${(animatedFraction * 100f).toInt()}%",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = SettingsGreen,
                                    )
                                }
                            }
                        }
                    }

                    is AppUpdateChecker.DownloadState.Failed -> {
                        Box(
                            modifier = Modifier
                                .padding(top = 12.dp)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.error.copy(alpha = 0.10f))
                                .border(0.6.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = current.message,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    else -> Unit
                }

                // Formatted release notes inside a soft frosted container
                if (!notes.isNullOrBlank()) {
                    Text(
                        text = stringResource(R.string.whats_new),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 14.dp, bottom = 6.dp),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = onSurface.copy(alpha = 0.62f),
                        textAlign = TextAlign.Start,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(onSurface.copy(alpha = 0.055f))
                            .border(0.6.dp, onSurface.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
                            .heightIn(max = NOTES_MAX_HEIGHT)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        CompositionLocalProvider(LocalContentColor provides onSurface.copy(alpha = 0.90f)) {
                            RichText(style = RichTextStyle.Default) {
                                Markdown(notes)
                            }
                        }
                    }
                }

                // Subtle community & site footer links
                val linkStyles = TextLinkStyles(
                    style = SpanStyle(
                        color = accentTint,
                        fontWeight = FontWeight.SemiBold,
                        textDecoration = TextDecoration.Underline,
                    ),
                )
                Text(
                    text = buildAnnotatedString {
                        withLink(LinkAnnotation.Url("https://discord.gg/yGV2HqhSk", linkStyles)) {
                            append("Discord")
                        }
                        append("  ·  ")
                        withLink(LinkAnnotation.Url("https://raaga.me", linkStyles)) {
                            append("raaga.me")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                    color = onSurface.copy(alpha = 0.56f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }

            AlertRule()
            when (state) {
                is AppUpdateChecker.DownloadState.Downloading -> {
                    AlertAction(
                        label = stringResource(R.string.later),
                        emphasised = false,
                        onClick = onDismiss,
                    )
                    AlertRule()
                    AlertAction(
                        label = stringResource(R.string.cancel),
                        emphasised = false,
                        destructive = true,
                        onClick = onCancelDownload,
                    )
                }
                is AppUpdateChecker.DownloadState.Ready -> {
                    AlertAction(label = stringResource(R.string.install_now), emphasised = true, onClick = onInstall)
                    AlertRule()
                    AlertAction(label = stringResource(R.string.later), emphasised = false, onClick = onDismiss)
                }
                is AppUpdateChecker.DownloadState.Failed -> {
                    AlertAction(label = stringResource(R.string.try_again), emphasised = true, onClick = onDownload)
                    AlertRule()
                    AlertAction(label = stringResource(R.string.open_releases_page), emphasised = false, onClick = onOpenReleasePage)
                    AlertRule()
                    AlertAction(label = stringResource(R.string.later), emphasised = false, onClick = onDismiss)
                }
                else -> {
                    AlertAction(label = stringResource(R.string.download_now), emphasised = true, onClick = onDownload)
                    AlertRule()
                    AlertAction(label = stringResource(R.string.remind_me_later), emphasised = false, onClick = onDismiss)
                }
            }
        }
    }
}

private fun formatUpdateMb(bytes: Long): String =
    String.format(Locale.US, "%.1f MB", bytes.toDouble() / (1024.0 * 1024.0))

/**
 * Full-bleed action row. Tinted rather than filled, so the two read as equals
 * in weight and only the font differentiates the default action — the alert's
 * whole point is that neither choice is a trap.
 *
 * [destructive] is the one exception to that: an action that deletes something
 * is red in this lineage, because the point there *is* to break the symmetry.
 * It stays a plain row rather than a filled button, so it reads as a warning
 * and not as the thing to press.
 */
@Composable
internal fun AlertAction(
    label: String,
    emphasised: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    destructive: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(ACTION_HEIGHT)
            // iOS washes the whole row instead of drawing a ripple inside it.
            .background(
                if (pressed) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f) else Color.Transparent,
            )
            .clickable(
                enabled = enabled,
                indication = null,
                interactionSource = interactionSource,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 17.sp,
                fontWeight = if (emphasised) FontWeight.W600 else FontWeight.W400,
            ),
            color = (if (destructive) MaterialTheme.colorScheme.error else SettingsGreen)
                .copy(alpha = if (enabled) 1f else 0.4f),
        )
    }
}

/** Hairline separator — [HorizontalDivider][androidx.compose.material3.HorizontalDivider]'s 1dp reads as a bar at this scale. */
@Composable
internal fun AlertRule(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(0.5.dp)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)),
    )
}
