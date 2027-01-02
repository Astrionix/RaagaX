package com.music.raaga.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.raaga.data.connect.ConnectDeviceType
import com.music.raaga.data.connect.ConnectProtocol
import com.music.raaga.data.connect.OutgoingPairingStatus
import com.music.raaga.data.connect.formatCloudPairQr
import com.music.raaga.data.connect.parseCloudPairCodeInput

private val ConnectGreen = Color(0xFF1DB954)
private val RowShape = RoundedCornerShape(12.dp)

@Composable
internal fun DesktopConnectDialog(onDismiss: () -> Unit) {
    DesktopDialogPanel(onDismiss = onDismiss, maxWidth = 480) {
        ConnectDeviceContent(
            modifier = Modifier
                .padding(horizontal = panelInset(22.dp))
                .padding(top = 18.dp, bottom = 12.dp)
                .heightIn(max = 560.dp),
            showHeader = true,
            onDismiss = onDismiss,
        )
    }
}

@Composable
internal fun ConnectSidePanel(modifier: Modifier = Modifier) {
    ConnectDeviceContent(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(top = 4.dp, bottom = 8.dp),
        showHeader = false,
        onDismiss = null,
    )
}

@Composable
internal fun ConnectDeviceContent(
    modifier: Modifier = Modifier,
    showHeader: Boolean = true,
    onDismiss: (() -> Unit)? = null,
) {
    val connectManager = DesktopConnect.manager
    val enabled by connectManager.enabled.collectAsState()
    val devices by connectManager.devices.collectAsState()
    val activeRemote by connectManager.activeRemoteDevice.collectAsState()
    val remoteStatus by connectManager.remoteStatus.collectAsState()
    val pairing by connectManager.pairing.collectAsState()
    val isScanning by connectManager.isScanning.collectAsState()
    val lastError by connectManager.lastError.collectAsState()
    val cloudConnected by connectManager.cloudConnected.collectAsState()
    val cloudEnabled by connectManager.cloudEnabled.collectAsState()
    val cloudServerUrl by connectManager.cloudServerUrl.collectAsState()
    val cloudPairCode by connectManager.cloudPairCode.collectAsState()
    val controlledByDevice by DesktopConnect.controlledByDeviceName.collectAsState()
    val localDeviceName by connectManager.currentDeviceName.collectAsState()

    var isEditingName by remember { mutableStateOf(false) }
    var editedName by remember(localDeviceName) { mutableStateOf(localDeviceName) }
    var manualAddress by remember { mutableStateOf("") }
    var cloudCodeInput by remember { mutableStateOf("") }
    var showCloudSettings by remember { mutableStateOf(false) }
    var serverInput by remember(cloudServerUrl) { mutableStateOf(cloudServerUrl) }

    val selectedAudio by DesktopAudioDevices.selected.collectAsState()
    val audioChanges by DesktopAudioDevices.changes.collectAsState()
    val audioDevices = remember(audioChanges) { DesktopAudioDevices.available() }

    val pairedDevices = remember(devices) { devices.filter { it.paired } }
    val discoveredUnpaired = remember(devices) { devices.filter { !it.paired } }

    DisposableEffect(Unit) {
        connectManager.setPanelOpen(true)
        onDispose { connectManager.setPanelOpen(false) }
    }

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (showHeader) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(ConnectGreen.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Devices,
                            contentDescription = null,
                            tint = ConnectGreen,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column {
                        Text(
                            text = DesktopStrings["connect_to_device", "Connect to a device"],
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                        Text(
                            text = if (activeRemote != null) {
                                "Playing on ${activeRemote?.name}"
                            } else if (cloudConnected) {
                                "LAN WebSocket + Cloud Relay"
                            } else {
                                "Encrypted LAN WebSocket (mDNS + Hotspot)"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = DesktopSecondary,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = { connectManager.refreshDiscovery() },
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Rescan", tint = DesktopSecondary, modifier = Modifier.size(18.dp))
                    }
                    if (onDismiss != null) {
                        IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = DesktopSecondary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        // Active remote banner OR local device card
        if (activeRemote != null) {
            val remote = activeRemote!!
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RowShape)
                    .background(ConnectGreen.copy(alpha = 0.15f))
                    .border(1.dp, ConnectGreen.copy(alpha = 0.4f), RowShape)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.size(38.dp).clip(CircleShape).background(ConnectGreen),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = when (remote.type) {
                                ConnectDeviceType.PHONE -> Icons.Rounded.PhoneAndroid
                                ConnectDeviceType.DESKTOP -> Icons.Rounded.Tv
                                ConnectDeviceType.SPEAKER -> Icons.Rounded.Speaker
                            },
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(remote.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val track = remoteStatus?.track
                        Text(
                            text = if (track != null) "${track.title} • ${track.artist}" else "Encrypted remote session",
                            style = MaterialTheme.typography.bodySmall,
                            color = ConnectGreen,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = { connectManager.sendToggle() },
                        modifier = Modifier.size(34.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.15f)),
                    ) {
                        val isPlaying = remoteStatus?.playing ?: false
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(
                        onClick = { connectManager.sendPrevious() },
                        modifier = Modifier.size(30.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)),
                    ) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { connectManager.sendNext() },
                        modifier = Modifier.size(30.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)),
                    ) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    Slider(
                        value = (remoteStatus?.volume ?: 1f).coerceIn(0f, 1f),
                        onValueChange = { connectManager.sendVolume(it) },
                        colors = SliderDefaults.colors(
                            thumbColor = ConnectGreen,
                            activeTrackColor = ConnectGreen,
                            inactiveTrackColor = Color.White.copy(alpha = 0.18f),
                        ),
                        modifier = Modifier.weight(1f),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .clickable { connectManager.takeBack() }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Play on this computer instead", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RowShape)
                    .background(Color.White.copy(alpha = 0.05f))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.size(38.dp).clip(CircleShape).background(ConnectGreen.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Tv, contentDescription = null, tint = ConnectGreen, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    if (isEditingName) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            BasicTextField(
                                value = editedName,
                                onValueChange = { editedName = it.take(60) },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White, fontWeight = FontWeight.SemiBold),
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.White.copy(alpha = 0.12f))
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                            Box(
                                modifier = Modifier.size(24.dp).clip(CircleShape).background(ConnectGreen).clickable {
                                    connectManager.updateDeviceName(editedName)
                                    isEditingName = false
                                },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Check, contentDescription = "Save", tint = Color.Black, modifier = Modifier.size(14.dp))
                            }
                            Box(
                                modifier = Modifier.size(24.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.1f)).clickable {
                                    editedName = localDeviceName
                                    isEditingName = false
                                },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Cancel", tint = Color.White, modifier = Modifier.size(14.dp))
                            }
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(localDeviceName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            Icon(
                                Icons.Rounded.Edit,
                                contentDescription = "Edit device name",
                                tint = Color.White.copy(alpha = 0.45f),
                                modifier = Modifier.size(14.dp).clickable {
                                    editedName = localDeviceName
                                    isEditingName = true
                                },
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = if (enabled) ConnectGreen else DesktopSecondary, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(5.dp))
                        val desc = when {
                            !enabled -> "Raaga Connect turned off"
                            controlledByDevice != null -> "Controlled by $controlledByDevice"
                            cloudConnected -> "Scanning Wi-Fi • Cloud online"
                            else -> "Scanning local Wi-Fi & hotspot"
                        }
                        Text(desc, style = MaterialTheme.typography.bodySmall, color = if (enabled) ConnectGreen else DesktopSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Switch(checked = enabled, onCheckedChange = connectManager::setEnabled)
            }
        }

        // Active outgoing ECDH pairing card
        if (pairing != null) {
            val p = pairing!!
            val formattedCode = p.code?.let { if (it.length == 6) "${it.substring(0, 3)} - ${it.substring(3)}" else it }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RowShape)
                    .background(Color(0xFF18181A))
                    .border(1.dp, ConnectGreen.copy(alpha = 0.35f), RowShape)
                    .padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = when (p.status) {
                        OutgoingPairingStatus.CONNECTING -> "Connecting to ${p.name}..."
                        OutgoingPairingStatus.WAITING -> "Confirm this code on ${p.name}"
                        OutgoingPairingStatus.PAIRED -> "Paired with ${p.name}"
                        OutgoingPairingStatus.DECLINED -> "Pairing declined on ${p.name}"
                        OutgoingPairingStatus.FAILED -> p.message ?: "Pairing failed"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (p.status == OutgoingPairingStatus.FAILED || p.status == OutgoingPairingStatus.DECLINED) Color(0xFFFF6B6B) else Color.White,
                    textAlign = TextAlign.Center,
                )
                if (formattedCode != null && (p.status == OutgoingPairingStatus.WAITING || p.status == OutgoingPairingStatus.PAIRED)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black.copy(alpha = 0.5f))
                            .border(1.dp, ConnectGreen.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = formattedCode,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = ConnectGreen,
                            letterSpacing = 4.sp,
                        )
                    }
                }
                if (p.status == OutgoingPairingStatus.CONNECTING || p.status == OutgoingPairingStatus.WAITING) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), color = ConnectGreen, strokeWidth = 2.dp)
                        Text(
                            text = "Cancel",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.1f))
                                .clickable { connectManager.cancelPairing() }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                } else {
                    Text(
                        text = "Dismiss",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.1f))
                            .clickable { connectManager.cancelPairing() }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }

        // CLOUD 6-DIGIT PAIRING (cross-network: Android, Desktop, TV, Web)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "CLOUD PAIRING (ANY DEVICE)",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = DesktopSecondary,
                    letterSpacing = 1.2.sp,
                )
                Text(
                    text = if (!cloudEnabled) "LAN only" else if (cloudConnected) "Online" else "Connecting...",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (cloudEnabled && cloudConnected) ConnectGreen else DesktopSecondary,
                )
            }
            if (cloudPairCode != null) {
                val c = cloudPairCode!!
                val formatted = if (c.length == 6) "${c.substring(0, 3)} - ${c.substring(3)}" else c
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RowShape)
                        .background(Color(0xFF18181A))
                        .border(1.dp, ConnectGreen.copy(alpha = 0.4f), RowShape)
                        .padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DesktopQrCode(content = formatCloudPairQr(c), size = 96.dp)
                    Text(
                        text = formatted,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = ConnectGreen,
                        letterSpacing = 4.sp,
                    )
                    Text(
                        text = "Scan QR or enter this code on phone, PC, TV, or Web",
                        style = MaterialTheme.typography.bodySmall,
                        color = DesktopSecondary,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "Dismiss",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.1f))
                            .clickable { connectManager.dismissCloudPairCode() }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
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
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 2.sp,
                        ),
                        singleLine = true,
                        decorationBox = { inner ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White.copy(alpha = 0.06f))
                                    .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp, vertical = 9.dp),
                            ) {
                                if (cloudCodeInput.isEmpty()) {
                                    Text(
                                        text = "6-digit code",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = DesktopSecondary.copy(alpha = 0.6f),
                                    )
                                }
                                inner()
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                    val canClaim = cloudCodeInput.length == 6
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (canClaim) ConnectGreen else Color.White.copy(alpha = 0.1f))
                            .clickable(enabled = canClaim) {
                                val c = cloudCodeInput
                                cloudCodeInput = ""
                                connectManager.pairViaCloudCode(c)
                            }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Pair",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (canClaim) Color.Black else DesktopSecondary,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(ConnectGreen.copy(alpha = 0.18f))
                            .clickable { connectManager.requestCloudPairCode() }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Get code",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = ConnectGreen,
                        )
                    }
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
                    color = DesktopSecondary,
                )
                Text(
                    text = if (cloudEnabled) "Relay On" else "LAN Only",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (cloudEnabled) ConnectGreen else DesktopSecondary,
                )
            }
            if (showCloudSettings) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Cloud Relay (cross-network)", style = MaterialTheme.typography.bodySmall, color = Color.White)
                            Text("Disable for local Wi-Fi / LAN Connect only", style = MaterialTheme.typography.labelSmall, color = DesktopSecondary)
                        }
                        Switch(checked = cloudEnabled, onCheckedChange = connectManager::setCloudEnabled)
                    }
                    if (cloudEnabled) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            BasicTextField(
                                value = serverInput,
                                onValueChange = { serverInput = it },
                                textStyle = MaterialTheme.typography.bodySmall.copy(color = Color.White),
                                singleLine = true,
                                decorationBox = { inner ->
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color.White.copy(alpha = 0.06f))
                                            .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(10.dp))
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                    ) {
                                        if (serverInput.isEmpty()) {
                                            Text(ConnectProtocol.CLOUD_DEFAULT_SERVER, style = MaterialTheme.typography.bodySmall, color = DesktopSecondary.copy(alpha = 0.6f))
                                        }
                                        inner()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(ConnectGreen)
                                    .clickable { connectManager.setCloudServerUrl(serverInput) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                            ) {
                                Text("Save", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = Color.Black)
                            }
                            if (cloudServerUrl != ConnectProtocol.CLOUD_DEFAULT_SERVER) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.White.copy(alpha = 0.1f))
                                        .clickable {
                                            serverInput = ConnectProtocol.CLOUD_DEFAULT_SERVER
                                            connectManager.setCloudServerUrl(null)
                                        }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                ) {
                                    Text("Reset", style = MaterialTheme.typography.labelSmall, color = Color.White)
                                }
                            }
                        }
                    }
                }
            }
        }

        // PAIRED DEVICES
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "PAIRED DEVICES (${pairedDevices.size})",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = DesktopSecondary,
                    letterSpacing = 1.2.sp,
                )
                if (!showHeader) {
                    IconButton(
                        onClick = { connectManager.refreshDiscovery() },
                        enabled = !isScanning,
                        modifier = Modifier.size(22.dp),
                    ) {
                        if (isScanning) {
                            CircularProgressIndicator(modifier = Modifier.size(13.dp), color = ConnectGreen, strokeWidth = 1.8.dp)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Rescan", tint = DesktopSecondary, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }

            if (pairedDevices.isEmpty()) {
                Text(
                    text = "No paired devices yet. Pair on the same Wi-Fi/hotspot or enter a 6-digit Cloud code above.",
                    style = MaterialTheme.typography.bodySmall,
                    color = DesktopSecondary.copy(alpha = 0.75f),
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            } else {
                pairedDevices.forEach { device ->
                    val isOnline = device.connected
                    val isCurrent = activeRemote?.id == device.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RowShape)
                            .background(if (isCurrent) ConnectGreen.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.04f))
                            .clickable(enabled = isOnline && !isCurrent) {
                                connectManager.transferTo(device.id)
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = when (device.type) {
                                ConnectDeviceType.PHONE -> Icons.Rounded.PhoneAndroid
                                ConnectDeviceType.DESKTOP -> Icons.Rounded.Tv
                                ConnectDeviceType.SPEAKER -> Icons.Rounded.Speaker
                            },
                            contentDescription = null,
                            tint = if (isOnline) ConnectGreen else DesktopSecondary,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = device.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isOnline) Color.White else Color.White.copy(alpha = 0.6f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = when {
                                    isCurrent -> "Playing on ${device.name}"
                                    isOnline && device.viaCloud -> "Online via Cloud • Click to transfer"
                                    isOnline -> "Connected on LAN • Click to transfer"
                                    else -> "Offline / away"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isCurrent || isOnline) ConnectGreen else DesktopSecondary,
                            )
                        }
                        IconButton(onClick = { connectManager.forget(device.id) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Forget", tint = DesktopSecondary.copy(alpha = 0.6f), modifier = Modifier.size(16.dp))
                        }
                    }
                    val addons = device.addons.orEmpty()
                    if (addons.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 34.dp, top = 2.dp, bottom = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            addons.forEach { addon ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color.White.copy(alpha = 0.04f))
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = addon.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.85f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = if (addon.kind == "module") "Android only" else "Add",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (addon.kind == "module") DesktopSecondary else ConnectGreen,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable { connectManager.installAddon(addon) }
                                            .padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // DISCOVERED NEARBY PHONES (UNPAIRED)
        if (discoveredUnpaired.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "NEARBY PHONES (${discoveredUnpaired.size})",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = DesktopSecondary,
                    letterSpacing = 1.2.sp,
                )
                discoveredUnpaired.forEach { device ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RowShape)
                            .background(Color.White.copy(alpha = 0.04f))
                            .clickable { connectManager.pair(device.id) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, tint = ConnectGreen, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(device.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Found on LAN (${device.host ?: "mDNS"})", style = MaterialTheme.typography.bodySmall, color = DesktopSecondary)
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(ConnectGreen.copy(alpha = 0.2f))
                                .clickable { connectManager.pair(device.id) }
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                        ) {
                            Text("Pair", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = ConnectGreen)
                        }
                    }
                }
            }
        }

        // Manual LAN connect fallback (for networks blocking mDNS multicast)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "CONNECT BY IP ADDRESS",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = DesktopSecondary,
                letterSpacing = 1.2.sp,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BasicTextField(
                    value = manualAddress,
                    onValueChange = {
                        manualAddress = it
                        if (lastError != null) connectManager.clearError()
                    },
                    textStyle = MaterialTheme.typography.bodySmall.copy(color = Color.White),
                    singleLine = true,
                    decorationBox = { inner ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White.copy(alpha = 0.06f))
                                .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                        ) {
                            if (manualAddress.isEmpty()) {
                                Text(
                                    text = "192.168.1.42:47232",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DesktopSecondary.copy(alpha = 0.6f),
                                )
                            }
                            inner()
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (manualAddress.isNotBlank() && !isScanning) ConnectGreen else Color.White.copy(alpha = 0.1f))
                        .clickable(enabled = manualAddress.isNotBlank() && !isScanning) {
                            connectManager.connectManual(manualAddress)
                        }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Connect",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (manualAddress.isNotBlank() && !isScanning) Color.Black else DesktopSecondary,
                    )
                }
            }
            if (lastError != null) {
                Text(
                    text = lastError!!,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFFF6B6B),
                )
            }
        }

        if (showHeader) {
            HorizontalDivider(thickness = 1.dp, color = Color.White.copy(alpha = 0.08f))

            // Hardware audio outputs (shown in modal dialog only; side panel has dedicated Audio output tab)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = DesktopStrings["audio_output", "AUDIO OUTPUT HARDWARE"],
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = DesktopSecondary,
                    letterSpacing = 1.2.sp,
                )
                AudioRow(
                    name = DesktopStrings["d_system_default", "System default"],
                    description = "Operating system default audio route",
                    chosen = selectedAudio == DesktopAudioDevices.SYSTEM_DEFAULT,
                ) {
                    DesktopAudioDevices.select(DesktopAudioDevices.SYSTEM_DEFAULT)
                }
                audioDevices.forEach { dev ->
                    AudioRow(
                        name = dev.name,
                        description = dev.description,
                        chosen = selectedAudio == dev.id,
                    ) {
                        DesktopAudioDevices.select(dev.id)
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun AudioRow(
    name: String,
    description: String,
    chosen: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RowShape)
            .background(if (chosen) ConnectGreen.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.04f))
            .border(1.dp, if (chosen) ConnectGreen.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.07f), RowShape)
            .desktopRowClickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(
                    if (chosen) {
                        Brush.radialGradient(listOf(ConnectGreen.copy(alpha = 0.35f), ConnectGreen.copy(alpha = 0.15f)))
                    } else {
                        Brush.radialGradient(listOf(Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.03f)))
                    },
                )
                .border(1.dp, if (chosen) ConnectGreen.copy(alpha = 0.60f) else Color.White.copy(alpha = 0.15f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Headphones, contentDescription = null, tint = if (chosen) ConnectGreen else Color.White.copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Medium, color = if (chosen) Color.White else Color.White.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (description.isNotBlank()) {
                Spacer(Modifier.height(1.dp))
                Text(description, style = MaterialTheme.typography.bodySmall, color = if (chosen) ConnectGreen.copy(alpha = 0.85f) else DesktopSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (chosen) {
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier.size(22.dp).clip(CircleShape).background(ConnectGreen).border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = Color.Black, modifier = Modifier.size(14.dp))
            }
        }
    }
}
