package com.music.raaga.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.raaga.data.connect.ConnectDeviceType
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Anchored frosted sound-output & device handoff popover sitting above the player bar's output icon.
 */
@Composable
internal fun DesktopSoundOutputPopup(
    anchorInRoot: Offset?,
    volume: Float,
    onVolumeChange: (Float) -> Unit,
    onOpenPipeline: () -> Unit,
    onOpenConnectDialog: () -> Unit,
    onDismiss: () -> Unit,
) {
    val selectedId by DesktopAudioDevices.selected.collectAsState()
    val changes by DesktopAudioDevices.changes.collectAsState()
    val devices = remember(changes) { DesktopAudioDevices.available() }
    val pipelineState by DesktopPlayerHost.pipeline.collectAsState()

    val connectManager = DesktopConnect.manager
    val peerDevices by connectManager.devices.collectAsState()
    val activeRemote by connectManager.activeRemoteDevice.collectAsState()
    val pairedPeers = remember(peerDevices) { peerDevices.filter { it.paired } }

    DisposableEffect(Unit) {
        connectManager.setPanelOpen(true)
        onDispose { connectManager.setPanelOpen(false) }
    }

    val haze = LocalDesktopHaze.current
    val glassEnabled = !DesktopAppearanceSettings.reduceDynamicBlur.collectAsState().value
    val popupWidth = 316.dp
    val density = LocalDensity.current
    var lastUnmuted by remember { mutableFloatStateOf(0.75f) }
    if (volume > 0.01f) lastUnmuted = volume

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
    ) {
        val maxW = with(density) { maxWidth.toPx() }
        val maxH = with(density) { maxHeight.toPx() }
        val popW = with(density) { popupWidth.toPx() }
        val marginPx = with(density) { 16.dp.toPx() }
        val anchor = anchorInRoot ?: Offset(maxW - popW / 2f - marginPx, maxH - with(density) { 96.dp.toPx() })
        val xPx = (anchor.x - popW + with(density) { 28.dp.toPx() }).coerceIn(marginPx, (maxW - popW - marginPx).coerceAtLeast(marginPx))
        val bottomPadPx = (maxH - anchor.y + with(density) { 18.dp.toPx() }).coerceAtLeast(with(density) { 96.dp.toPx() })

        val cardShape = RoundedCornerShape(18.dp)
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(bottom = with(density) { bottomPadPx.toDp() })
                .offset { IntOffset(xPx.roundToInt(), 0) }
                .width(popupWidth)
                .heightIn(max = 460.dp)
                .clip(cardShape)
                .then(
                    if (glassEnabled && haze != null) {
                        Modifier.hazeEffect(
                            state = haze,
                            style = HazeStyle(
                                backgroundColor = Color(0xFF16161B),
                                tint = HazeTint(Color(0xFF16161B).copy(alpha = 0.84f)),
                                blurRadius = 28.dp,
                            ),
                        )
                    } else {
                        Modifier.background(Color(0xFF17171D))
                    },
                )
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.06f)),
                    ),
                    shape = cardShape,
                )
                .specularRim(cardShape, strength = 0.5f)
                .pointerGlow(cardShape, radius = 200.dp, strength = 0.14f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = DesktopStrings["d_audio_output", "Audio output"],
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.08f))
                            .clickable {
                                onDismiss()
                                onOpenPipeline()
                            }
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = Color(0xFF1DB954),
                            modifier = Modifier.size(13.dp),
                        )
                        val bitLabel = pipelineState.outputSampleRateHz
                            ?.takeIf { it > 0 }
                            ?.let { "${"%.1f".format(Locale.ROOT, it / 1000f).removeSuffix(".0")} kHz" }
                            ?: "Pipeline"
                        Text(
                            text = bitLabel,
                            color = Color.White.copy(alpha = 0.86f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                // Inline volume bar directly over active output
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val volIcon = when {
                        volume <= 0.005f -> Icons.AutoMirrored.Rounded.VolumeOff
                        volume < 0.5f -> Icons.AutoMirrored.Rounded.VolumeDown
                        else -> Icons.AutoMirrored.Rounded.VolumeUp
                    }
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .clickable {
                                if (volume > 0.005f) {
                                    lastUnmuted = volume
                                    onVolumeChange(0f)
                                } else {
                                    onVolumeChange(if (lastUnmuted > 0.02f) lastUnmuted else 0.75f)
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(volIcon, contentDescription = "Toggle mute", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
                    }
                    DesktopThinSlider(
                        value = volume.coerceIn(0f, 1f),
                        onValueChange = onVolumeChange,
                        activeColor = Color(0xFF1DB954),
                        inactiveColor = Color.White.copy(alpha = 0.18f),
                        idleHeight = 5.dp,
                        activeHeight = 7.dp,
                        drawThumb = true,
                        thumbRadius = 6.dp,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${(volume * 100f).roundToInt()}%",
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PopupOutputRow(
                        icon = Icons.Rounded.Speaker,
                        title = DesktopStrings["d_system_default", "System default"],
                        subtitle = "Follow operating system default",
                        selected = activeRemote == null && selectedId == DesktopAudioDevices.SYSTEM_DEFAULT,
                        onClick = {
                            if (activeRemote != null) connectManager.takeBack()
                            DesktopAudioDevices.select(DesktopAudioDevices.SYSTEM_DEFAULT)
                        },
                    )
                    devices.forEach { device ->
                        PopupOutputRow(
                            icon = outputIconForName(device.name),
                            title = device.name,
                            subtitle = device.description.ifBlank { "Local audio device" },
                            selected = activeRemote == null && selectedId == device.id,
                            onClick = {
                                if (activeRemote != null) connectManager.takeBack()
                                DesktopAudioDevices.select(device.id)
                            },
                        )
                    }
                }

                if (pairedPeers.isNotEmpty() || activeRemote != null) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                    Text(
                        text = "RAAGA CONNECT (LAN)",
                        color = Color.White.copy(alpha = 0.45f),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.9.sp,
                    )
                    pairedPeers.forEach { peer ->
                        val isRemote = activeRemote?.id == peer.id
                        val peerIcon = when (peer.type) {
                            ConnectDeviceType.PHONE -> Icons.Rounded.PhoneAndroid
                            ConnectDeviceType.DESKTOP -> Icons.Rounded.Tv
                            ConnectDeviceType.SPEAKER -> Icons.Rounded.Speaker
                        }
                        PopupOutputRow(
                            icon = peerIcon,
                            title = peer.name,
                            subtitle = when {
                                isRemote -> "Playing now • Tap System default to take back"
                                peer.connected -> "Ready on LAN • Click to hand off"
                                else -> "Offline"
                            },
                            selected = isRemote,
                            enabled = peer.connected || isRemote,
                            onClick = {
                                if (isRemote) {
                                    connectManager.takeBack()
                                } else if (peer.connected) {
                                    connectManager.transferTo(peer.id)
                                    onDismiss()
                                }
                            },
                        )
                    }
                }

                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            onDismiss()
                            onOpenConnectDialog()
                        }
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Devices,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "Pair phone or manage Connect devices…",
                        color = Color.White.copy(alpha = 0.80f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@Composable
private fun PopupOutputRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(11.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) Color(0xFF1DB954).copy(alpha = 0.16f) else Color.White.copy(alpha = 0.03f))
            .then(
                if (selected) Modifier.border(0.75.dp, Color(0xFF1DB954).copy(alpha = 0.45f), shape)
                else Modifier,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = when {
                selected -> Color(0xFF1DB954)
                enabled -> Color.White.copy(alpha = 0.78f)
                else -> Color.White.copy(alpha = 0.30f)
            },
            modifier = Modifier.size(18.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (enabled) Color.White else Color.White.copy(alpha = 0.40f),
                fontSize = 12.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = if (enabled) Color.White.copy(alpha = 0.52f) else Color.White.copy(alpha = 0.30f),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Active",
                tint = Color(0xFF1DB954),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

private fun outputIconForName(name: String): ImageVector {
    val n = name.lowercase(Locale.ROOT)
    return when {
        "bluetooth" in n || "airpods" in n || "buds" in n -> Icons.Rounded.BluetoothAudio
        "usb" in n || "dac" in n -> Icons.Rounded.Usb
        "headphone" in n || "headset" in n -> Icons.Rounded.Headphones
        "hdmi" in n || "display" in n || "monitor" in n -> Icons.Rounded.Tv
        else -> Icons.Rounded.Speaker
    }
}
