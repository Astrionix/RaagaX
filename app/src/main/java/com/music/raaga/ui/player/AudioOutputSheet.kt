package com.music.raaga.ui.player

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.music.raaga.R
import com.music.raaga.data.connect.AndroidConnect
import com.music.raaga.data.connect.ConnectDeviceType
import com.music.raaga.data.connect.ConnectPeer
import com.music.raaga.data.connect.ConnectProtocol
import com.music.raaga.data.connect.LanConnect
import com.music.raaga.data.connect.OutgoingPairingStatus
import com.music.raaga.data.connect.PairedDevice
import com.music.raaga.data.connect.formatCloudPairQr
import com.music.raaga.data.connect.parseCloudPairCodeInput
import com.music.raaga.ui.components.QrCode
import com.music.raaga.playback.AudioRouting
import com.music.raaga.playback.cast.CastController
import com.music.raaga.ui.components.CastDialog
import com.music.raaga.ui.haptics.Haptic
import com.music.raaga.ui.haptics.rememberHaptics
import dev.chrisbanes.haze.HazeState
import java.util.Locale

/**
 * Where the music is coming out, and how loud.
 *
 * Replaces two things that did not work. On Android 14 and up the headphones
 * glyph opened the *system* output switcher — a panel this app does not control,
 * styled like nothing else here, and one that routes the whole phone rather than
 * this player. Below that it opened a stock [android.app.AlertDialog] driven by
 * [android.media.MediaRouter], whose `selectRoute` is a request the framework is
 * free to ignore, and usually did.
 *
 * This one switches by telling our own player which sink to render into, which
 * is the only routing decision the app owns and the one that actually takes
 * effect — see [AudioRouting].
 *
 * A [PlayerDrawer] off the bottom edge, as the rest of the app's sheets are.
 * Every available output device stays visible: on a phone there are usually two,
 * so a disclosure would cost a tap merely to reveal a single row.
 */
@Composable
internal fun AudioOutputSheet(
    hazeState: HazeState,
    accountName: String?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val outputs = rememberAudioOutputs()
    val castState by CastController.state.collectAsStateWithLifecycle()
    var showCastDialog by remember { mutableStateOf(false) }

    PlayerDrawer(
        hazeState = hazeState,
        title = stringResource(R.string.connect_to_device),
        onDismiss = onDismiss,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            RaagaConnectSection(
                connectManager = AndroidConnect.manager,
                activeRemote = AndroidConnect.manager.activeRemoteDevice.collectAsStateWithLifecycle().value,
            )

            // Local phone audio routing & Google Cast
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.audio_output).uppercase(Locale.ROOT),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White.copy(alpha = 0.5f),
                    letterSpacing = 1.2.sp,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )

                outputs.forEach { device ->
                    OutputRow(
                        device = device,
                        accountName = accountName,
                        onSelect = { AudioRouting.select(device.id) },
                    )
                }

                if (castState.supported) {
                    CastRow(
                        cast = castState,
                        onClick = { showCastDialog = true },
                    )
                }
            }
        }
    }

    if (showCastDialog) {
        CastDialog(
            hazeState = hazeState,
            onDismiss = { showCastDialog = false },
        )
    }
}

/**
 * One output. The playing one is lit and says so; the rest are there to be
 * tapped.
 */
@Composable
private fun OutputRow(
    device: AudioRouting.Device,
    accountName: String?,
    onSelect: () -> Unit,
) {
    val haptics = rememberHaptics()
    val active = device.isActive
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && !active) 0.97f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "outputRowScale",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .liquidGlassCard(active = active)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = !active,
            ) {
                haptics.play(Haptic.Select)
                onSelect()
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(
                    if (active) {
                        Brush.radialGradient(
                            listOf(Color.White.copy(alpha = 0.35f), Color(0xFF1DB954).copy(alpha = 0.30f))
                        )
                    } else {
                        Brush.radialGradient(
                            listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.04f))
                        )
                    }
                )
                .border(
                    1.dp,
                    if (active) Color.White.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.18f),
                    CircleShape
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = iconFor(device.kind),
                contentDescription = null,
                tint = if (active) Color.White else Color.White.copy(alpha = 0.75f),
                modifier = Modifier.size(21.dp),
            )
        }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = outputLabel(device, accountName),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = if (active) Color.White else Color.White.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (active) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.audio_output_playing),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF4ADE80),
                )
            }
        }
        if (active) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1DB954).copy(alpha = 0.25f))
                    .border(1.dp, Color(0xFF1DB954).copy(alpha = 0.6f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

/**
 * Opens the Google Cast receiver picker dialog. Lit like the playing output while music
 * is streaming to a Cast speaker or display.
 */
@Composable
private fun CastRow(
    cast: CastController.State,
    onClick: () -> Unit,
) {
    val haptics = rememberHaptics()
    val casting = cast.casting
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.97f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "castRowScale",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .liquidGlassCard(active = casting)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
            ) {
                haptics.play(Haptic.Select)
                onClick()
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(
                    if (casting) {
                        Brush.radialGradient(
                            listOf(Color.White.copy(alpha = 0.35f), Color(0xFF1DB954).copy(alpha = 0.30f))
                        )
                    } else {
                        Brush.radialGradient(
                            listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.04f))
                        )
                    }
                )
                .border(
                    1.dp,
                    if (casting) Color.White.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.18f),
                    CircleShape
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (casting) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                contentDescription = null,
                tint = if (casting) Color.White else Color.White.copy(alpha = 0.75f),
                modifier = Modifier.size(21.dp),
            )
        }
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = cast.connectedName ?: stringResource(R.string.cast),
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontWeight = if (casting) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = if (casting) Color.White else Color.White.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = stringResource(
                    when {
                        cast.connecting -> R.string.cast_connecting
                        casting -> R.string.cast_casting
                        else -> R.string.cast_row_subtitle
                    }
                ),
                style = MaterialTheme.typography.labelMedium,
                color = if (casting) Color(0xFF4ADE80) else Color.White.copy(alpha = 0.55f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (casting) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1DB954).copy(alpha = 0.25f))
                    .border(1.dp, Color(0xFF1DB954).copy(alpha = 0.6f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
            }
        } else {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.35f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private fun iconFor(kind: AudioRouting.Kind): ImageVector = when (kind) {
    AudioRouting.Kind.PHONE -> Icons.Rounded.PhoneAndroid
    AudioRouting.Kind.WIRED -> Icons.Rounded.Headphones
    AudioRouting.Kind.USB -> Icons.Rounded.Usb
    AudioRouting.Kind.BLUETOOTH -> Icons.Rounded.Bluetooth
    AudioRouting.Kind.HDMI -> Icons.Rounded.Tv
    AudioRouting.Kind.OTHER -> Icons.Rounded.Speaker
}

private val ConnectGreen = Color(0xFF1DB954)

@Composable
private fun RaagaConnectSection(
    connectManager: LanConnect,
    activeRemote: ConnectPeer?,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val enabled by connectManager.enabled.collectAsStateWithLifecycle()
    val peers by connectManager.peers.collectAsStateWithLifecycle()
    val paired by connectManager.paired.collectAsStateWithLifecycle()
    val remoteStatus by connectManager.remoteStatus.collectAsStateWithLifecycle()
    val speakerVolume by connectManager.speakerVolume.collectAsStateWithLifecycle()
    val localDeviceName by connectManager.name.collectAsStateWithLifecycle()
    val boundPort by connectManager.boundPort.collectAsStateWithLifecycle()
    val cloudConnected by connectManager.cloudConnected.collectAsStateWithLifecycle()
    val cloudEnabled by connectManager.cloudEnabled.collectAsStateWithLifecycle()
    val cloudServerUrl by connectManager.cloudServerUrl.collectAsStateWithLifecycle()
    val cloudPairCode by connectManager.cloudPairCode.collectAsStateWithLifecycle()
    val outgoingPairing by connectManager.outgoingPairing.collectAsStateWithLifecycle()
    val addressHint by androidx.compose.runtime.produceState<String?>(null, enabled, boundPort) {
        value = if (!enabled || boundPort <= 0) {
            null
        } else {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                connectManager.localAddressHint()
            }
        }
    }
    // Observe configs so installing an addon from a peer flips it to "Added" immediately.
    @Suppress("UNUSED_VARIABLE")
    val sources by com.music.raaga.data.sources.SourceRegistry.configs.collectAsStateWithLifecycle()

    var isEditingName by remember { mutableStateOf(false) }
    var editedName by remember(localDeviceName) { mutableStateOf(localDeviceName) }
    var cloudCodeInput by remember { mutableStateOf("") }
    var showCloudSettings by remember { mutableStateOf(false) }
    var serverInput by remember(cloudServerUrl) { mutableStateOf(cloudServerUrl) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "CONNECT TO DEVICES",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = Color.White.copy(alpha = 0.5f),
                letterSpacing = 1.2.sp,
            )
            if (enabled) {
                Text(
                    text = when {
                        !cloudEnabled -> "LAN only"
                        cloudConnected -> "LAN + Cloud"
                        else -> "LAN • Cloud connecting"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (cloudConnected) ConnectGreen else Color.White.copy(alpha = 0.45f),
                )
            }
        }

        // Active remote PC banner or local phone card
        if (activeRemote != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(ROW_SHAPE)
                    .background(ConnectGreen.copy(alpha = 0.14f))
                    .border(1.dp, ConnectGreen.copy(alpha = 0.35f), ROW_SHAPE)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(ConnectGreen),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = when (activeRemote.type) {
                                ConnectDeviceType.PHONE -> Icons.Rounded.PhoneAndroid
                                ConnectDeviceType.DESKTOP -> Icons.Rounded.Tv
                                ConnectDeviceType.SPEAKER -> Icons.Rounded.Speaker
                            },
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = activeRemote.name,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val trackInfo = remoteStatus?.track
                        Text(
                            text = if (trackInfo != null) "${trackInfo.title} • ${trackInfo.artist}" else "Encrypted LAN session",
                            style = MaterialTheme.typography.labelMedium,
                            color = ConnectGreen,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val isPlaying = remoteStatus?.playing ?: true
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.1f))
                                .clickable {
                                    haptics.play(Haptic.Select)
                                    connectManager.sendPrevious()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = "Previous",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.15f))
                                .clickable {
                                    haptics.play(Haptic.Select)
                                    connectManager.sendToggle()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.1f))
                                .clickable {
                                    haptics.play(Haptic.Select)
                                    connectManager.sendNext()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "Next",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                val remoteVol = (remoteStatus?.volume ?: speakerVolume ?: 1f).coerceIn(0f, 1f)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = if (remoteVol > 0f) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.65f),
                        modifier = Modifier.size(18.dp),
                    )
                    ThinSlider(
                        value = remoteVol,
                        onValueChange = { connectManager.sendVolume(it) },
                        onValueChangeFinished = {},
                        idleHeight = 5.dp,
                        activeHeight = 8.dp,
                        modifier = Modifier.weight(1f),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .clickable {
                            haptics.play(Haptic.Select)
                            connectManager.leavePeer(resumeHere = true)
                        }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Play on this phone instead",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlassCard()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(if (enabled) ConnectGreen.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.08f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhoneAndroid,
                        contentDescription = null,
                        tint = if (enabled) ConnectGreen else Color.White.copy(alpha = 0.5f),
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    if (isEditingName) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            BasicTextField(
                                value = editedName,
                                onValueChange = { editedName = it.take(60) },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.White.copy(alpha = 0.12f))
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(ConnectGreen)
                                    .clickable {
                                        connectManager.rename(editedName.takeIf { it.isNotBlank() })
                                        isEditingName = false
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Check, contentDescription = "Save", tint = Color.Black, modifier = Modifier.size(14.dp))
                            }
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.1f))
                                    .clickable {
                                        editedName = localDeviceName
                                        isEditingName = false
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Cancel", tint = Color.White, modifier = Modifier.size(14.dp))
                            }
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = localDeviceName.ifBlank { "This phone" },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Rename device",
                                tint = Color.White.copy(alpha = 0.45f),
                                modifier = Modifier
                                    .size(14.dp)
                                    .clickable {
                                        editedName = localDeviceName
                                        isEditingName = true
                                    },
                            )
                        }
                    }
                    val hint = addressHint
                    if (!enabled || hint == null) {
                        Text(
                            text = when {
                                !enabled -> "Connect is turned off"
                                cloudConnected -> "LAN + Cloud online"
                                else -> "Listening on LAN (E2EE WebSocket)"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (enabled) ConnectGreen else Color.White.copy(alpha = 0.5f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = hint,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = ConnectGreen,
                                modifier = Modifier.weight(1f, fill = false),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(ConnectGreen.copy(alpha = 0.18f))
                                    .clickable {
                                        haptics.play(Haptic.Select)
                                        clipboard.setText(AnnotatedString(hint))
                                        Toast.makeText(context, "Copied $hint", Toast.LENGTH_SHORT).show()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = "Copy address",
                                    tint = ConnectGreen,
                                    modifier = Modifier.size(11.dp),
                                )
                                Text(
                                    text = "Copy",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = ConnectGreen,
                                )
                            }
                        }
                    }
                }
                androidx.compose.material3.Switch(
                    checked = enabled,
                    onCheckedChange = connectManager::setEnabled,
                )
            }
        }

        if (enabled && activeRemote == null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .liquidGlassCard()
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (cloudPairCode != null) {
                    val c = cloudPairCode!!
                    val formatted = if (c.length == 6) "${c.substring(0, 3)} ${c.substring(3)}" else c
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        QrCode(
                            content = formatCloudPairQr(c),
                            size = 76.dp,
                            quietZone = 6.dp,
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = formatted,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = ConnectGreen,
                                letterSpacing = 3.sp,
                            )
                            Text(
                                text = "Scan QR or enter 6-digit code",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.6f),
                            )
                            Text(
                                text = "Hide",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.75f),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.1f))
                                    .clickable { connectManager.dismissCloudPairCode() }
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        BasicTextField(
                            value = cloudCodeInput,
                            onValueChange = { raw ->
                                cloudCodeInput = parseCloudPairCodeInput(raw) ?: raw.filter { it.isDigit() }.take(6)
                            },
                            textStyle = TextStyle(
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 2.sp,
                            ),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            decorationBox = { inner ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.White.copy(alpha = 0.08f))
                                        .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(8.dp))
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                ) {
                                    if (cloudCodeInput.isEmpty()) {
                                        Text(
                                            text = "6-digit Cloud code",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.45f),
                                        )
                                    }
                                    inner()
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                        val canPair = cloudCodeInput.length == 6
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (canPair) ConnectGreen else Color.White.copy(alpha = 0.1f))
                                .clickable(enabled = canPair) {
                                    haptics.play(Haptic.Select)
                                    val code = cloudCodeInput
                                    cloudCodeInput = ""
                                    connectManager.pairViaCloudCode(code)
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Pair",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (canPair) Color.Black else Color.White.copy(alpha = 0.5f),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(ConnectGreen.copy(alpha = 0.18f))
                                .clickable {
                                    haptics.play(Haptic.Select)
                                    connectManager.requestCloudPairCode()
                                }
                                .padding(horizontal = 11.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Get code",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = ConnectGreen,
                            )
                        }
                    }
                }

                outgoingPairing?.let { p ->
                    val sasFormatted = p.code?.let { if (it.length == 6) "${it.substring(0, 3)} ${it.substring(3)}" else it }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = 0.05f))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = when (p.status) {
                                    OutgoingPairingStatus.CONNECTING -> "Connecting to ${p.name}..."
                                    OutgoingPairingStatus.WAITING -> "Confirm $sasFormatted on ${p.name}"
                                    OutgoingPairingStatus.PAIRED -> "Paired with ${p.name}"
                                    OutgoingPairingStatus.DECLINED -> "Declined by ${p.name}"
                                    OutgoingPairingStatus.FAILED -> p.message ?: "Cloud pairing failed"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (p.status == OutgoingPairingStatus.FAILED || p.status == OutgoingPairingStatus.DECLINED) {
                                    Color(0xFFFF6B6B)
                                } else {
                                    ConnectGreen
                                },
                            )
                        }
                        Text(
                            text = if (p.status == OutgoingPairingStatus.CONNECTING || p.status == OutgoingPairingStatus.WAITING) "Cancel" else "Dismiss",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.1f))
                                .clickable { connectManager.cancelOutgoingPairing() }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showCloudSettings = !showCloudSettings }
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (showCloudSettings) "Hide Cloud settings" else "Cloud relay settings",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.55f),
                    )
                    Text(
                        text = if (cloudEnabled) "Relay On" else "LAN Only",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (cloudEnabled) ConnectGreen else Color.White.copy(alpha = 0.45f),
                    )
                }

                AnimatedVisibility(
                    visible = showCloudSettings,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "Cloud Relay (cross-network)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                )
                                Text(
                                    text = "Disable to restrict Connect to local Wi-Fi/hotspot",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.55f),
                                )
                            }
                            androidx.compose.material3.Switch(
                                checked = cloudEnabled,
                                onCheckedChange = connectManager::setCloudEnabled,
                            )
                        }
                        if (cloudEnabled) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                BasicTextField(
                                    value = serverInput,
                                    onValueChange = { serverInput = it },
                                    singleLine = true,
                                    textStyle = TextStyle(color = Color.White, fontSize = 12.sp),
                                    decorationBox = { inner ->
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(Color.White.copy(alpha = 0.08f))
                                                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(8.dp))
                                                .padding(horizontal = 10.dp, vertical = 7.dp),
                                        ) {
                                            if (serverInput.isEmpty()) {
                                                Text(
                                                    text = ConnectProtocol.CLOUD_DEFAULT_SERVER,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color.White.copy(alpha = 0.45f),
                                                )
                                            }
                                            inner()
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "Save",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.Black,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(ConnectGreen)
                                        .clickable {
                                            connectManager.setCloudServerUrl(serverInput)
                                            Toast.makeText(context, "Cloud relay updated", Toast.LENGTH_SHORT).show()
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                                if (cloudServerUrl != ConnectProtocol.CLOUD_DEFAULT_SERVER) {
                                    Text(
                                        text = "Reset",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.7f),
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.1f))
                                            .clickable {
                                                serverInput = ConnectProtocol.CLOUD_DEFAULT_SERVER
                                                connectManager.setCloudServerUrl(null)
                                            }
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        val onlineDevices = remember(paired, peers) {
            paired.mapNotNull { device: PairedDevice ->
                peers.firstOrNull { it.id == device.id }?.let { peer -> device to peer }
            }
        }
        if (onlineDevices.isEmpty()) {
            if (paired.isEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(ROW_SHAPE)
                        .background(Color.White.copy(alpha = 0.04f))
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Cast,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.4f),
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Pair on the same Wi-Fi/hotspot or enter a 6-digit Cloud code above to connect any Android, Desktop, TV, or Web device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.6f),
                    )
                }
            }
        } else {
            onlineDevices.forEach { (device, peer) ->
                val isActive = activeRemote?.id == device.id
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlassCard(
                            active = isActive,
                            accentBorder = if (isActive) ConnectGreen else null,
                        )
                        .clickable(enabled = !isActive) {
                            haptics.play(Haptic.Select)
                            connectManager.selectPeer(device.id)
                        }
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(ConnectGreen.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (device.form == "phone" || device.form == "tablet") {
                                    Icons.Rounded.PhoneAndroid
                                } else {
                                    Icons.Rounded.Tv
                                },
                                contentDescription = null,
                                tint = ConnectGreen,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = peer.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (isActive) {
                                    "Playing here (remote active)"
                                } else {
                                    peer.state?.track?.takeIf { peer.state.active }
                                        ?.let { "Playing ${it.title} • Tap to control" }
                                        ?: if (peer.viaCloud) {
                                            "Online via Cloud • Tap to play here"
                                        } else {
                                            "Connected on LAN • Tap to play here"
                                        }
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = ConnectGreen,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .clickable {
                                    haptics.play(Haptic.Select)
                                    connectManager.forget(device.id)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Forget device",
                                tint = Color.White.copy(alpha = 0.4f),
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }

                    val addons = peer.addons.orEmpty()
                    if (addons.isNotEmpty()) {
                        addons.forEach { addon ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(start = 48.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = addon.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.8f),
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (connectManager.hasAddon(addon.url)) {
                                    Text(
                                        text = "Added",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.45f),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(ConnectGreen.copy(alpha = 0.2f))
                                            .clickable { connectManager.installAddon(addon) }
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                    ) {
                                        Text(
                                            text = "Add",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = ConnectGreen,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

