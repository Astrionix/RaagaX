package com.music.raaga.ui.tv.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Laptop
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.raaga.data.connect.LanConnect
import com.music.raaga.data.connect.OutgoingPairingStatus
import com.music.raaga.data.connect.PairedDevice
import com.music.raaga.data.connect.formatCloudPairQr
import com.music.raaga.ui.tv.auth.TvQrCodeView
import com.music.raaga.ui.tv.components.TvButton
import com.music.raaga.ui.tv.components.TvDialog
import com.music.raaga.ui.tv.components.TvDialogButton
import com.music.raaga.ui.tv.components.TvListHeader
import com.music.raaga.ui.tv.components.TvListRow
import com.music.raaga.ui.tv.components.tvInitialFocus
import com.music.raaga.ui.tv.theme.TvGlass
import com.music.raaga.ui.tv.theme.TvType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val TvConnectGreen = Color(0xFF1DB954)

/**
 * TV D-pad Connect dialog supporting LAN + Cloud cross-device playback handoff
 * and 6-digit Cloud pairing (show code or enter code via TV remote keypad).
 */
@Composable
fun TvConnectDialog(onDismiss: () -> Unit) {
    val enabled by LanConnect.enabled.collectAsState()
    val name by LanConnect.name.collectAsState()
    val boundPort by LanConnect.boundPort.collectAsState()
    val cloudConnected by LanConnect.cloudConnected.collectAsState()
    val cloudEnabled by LanConnect.cloudEnabled.collectAsState()
    val cloudPairCode by LanConnect.cloudPairCode.collectAsState()
    val outgoingPairing by LanConnect.outgoingPairing.collectAsState()
    val peers by LanConnect.peers.collectAsState()
    val paired by LanConnect.paired.collectAsState()
    val activeRemote by LanConnect.activeRemoteDevice.collectAsState()

    var addressHint by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(enabled, boundPort) {
        addressHint = if (!enabled || boundPort <= 0) {
            null
        } else {
            withContext(Dispatchers.IO) { LanConnect.localAddressHint() }
        }
    }

    var enteringCode by remember { mutableStateOf(false) }
    var codeDigits by remember { mutableStateOf("") }

    val onlineDevices = remember(paired, peers) {
        paired.mapNotNull { dev: PairedDevice ->
            peers.firstOrNull { it.id == dev.id }?.let { peer -> dev to peer }
        }
    }

    val statusSubtitle = when {
        !enabled -> "Connect is off"
        activeRemote != null -> "Playing remotely on ${activeRemote?.name}"
        addressHint != null && cloudConnected -> "$addressHint • Cloud online"
        cloudConnected -> "Cloud online"
        addressHint != null -> "LAN $addressHint"
        else -> "Starting LAN & Cloud..."
    }

    TvDialog(
        title = "Connect to Devices",
        message = "${name.ifBlank { "Raaga TV" }} • $statusSubtitle",
        width = 560.dp,
        onDismissRequest = onDismiss,
    ) {
        if (enteringCode) {
            val padded = codeDigits.padEnd(6, '•')
            val formatted = "${padded.substring(0, 3)} ${padded.substring(3, 6)}"
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = formatted,
                    style = TvType.Title.copy(fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 4.sp),
                    color = if (codeDigits.length == 6) TvConnectGreen else TvGlass.TextPrimary,
                )
            }
            Spacer(Modifier.height(12.dp))

            val rows = listOf(
                listOf("1", "2", "3", "4", "5"),
                listOf("6", "7", "8", "9", "0"),
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                rows.forEachIndexed { rowIdx, keys ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        keys.forEachIndexed { colIdx, digit ->
                            TvButton(
                                text = digit,
                                onClick = {
                                    if (codeDigits.length < 6) codeDigits += digit
                                },
                                modifier = Modifier
                                    .width(74.dp)
                                    .then(if (rowIdx == 0 && colIdx == 0) Modifier.tvInitialFocus() else Modifier),
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TvButton(
                        text = "Backspace",
                        onClick = { if (codeDigits.isNotEmpty()) codeDigits = codeDigits.dropLast(1) },
                    )
                    TvButton(
                        text = "Pair",
                        isPrimary = true,
                        enabled = codeDigits.length == 6,
                        onClick = {
                            val code = codeDigits
                            codeDigits = ""
                            enteringCode = false
                            LanConnect.pairViaCloudCode(code)
                        },
                    )
                    TvButton(
                        text = "Back",
                        onClick = {
                            codeDigits = ""
                            enteringCode = false
                        },
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 350.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item {
                    TvListRow(
                        title = "Enable Connect (LAN + Cloud)",
                        value = if (enabled) "On" else "Off",
                        leadingIcon = Icons.Rounded.Devices,
                        modifier = Modifier.tvInitialFocus(),
                        onClick = { LanConnect.setEnabled(!enabled) },
                    )
                }

                if (enabled) {
                    item {
                        TvListRow(
                            title = "Cloud Relay (Cross-Network)",
                            subtitle = if (cloudEnabled) {
                                if (cloudConnected) "Online via raaga.astrionix.online" else "Connecting to Cloud relay..."
                            } else {
                                "Disabled (local Wi-Fi / LAN only)"
                            },
                            value = if (cloudEnabled) "On" else "Off",
                            onClick = { LanConnect.setCloudEnabled(!cloudEnabled) },
                        )
                    }
                    if (cloudPairCode != null) {
                        val c = cloudPairCode.orEmpty()
                        val display = if (c.length == 6) "${c.substring(0, 3)} ${c.substring(3)}" else c
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(TvConnectGreen.copy(alpha = 0.14f))
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                TvQrCodeView(content = formatCloudPairQr(c), size = 108.dp)
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = display,
                                        style = TvType.Title.copy(fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 4.sp),
                                        color = TvConnectGreen,
                                    )
                                    Text(
                                        text = "Scan QR with your phone or enter this code on Phone, PC, or Web",
                                        style = TvType.Caption,
                                        color = TvGlass.TextSecondary,
                                    )
                                }
                            }
                        }
                        item {
                            TvListRow(
                                title = "Hide 6-Digit Code",
                                onClick = { LanConnect.dismissCloudPairCode() },
                            )
                        }
                    } else {
                        item {
                            TvListRow(
                                title = "Show 6-Digit Cloud Pair Code",
                                subtitle = "Generate a code so another device can pair to this TV",
                                onClick = { LanConnect.requestCloudPairCode() },
                            )
                        }
                    }

                    item {
                        TvListRow(
                            title = "Enter 6-Digit Code",
                            subtitle = "Pair this TV to a Phone, PC, or another TV",
                            onClick = {
                                codeDigits = ""
                                enteringCode = true
                            },
                        )
                    }

                    outgoingPairing?.let { p ->
                        val sas = p.code?.let { if (it.length == 6) "${it.substring(0, 3)} ${it.substring(3)}" else it }
                        val statusText = when (p.status) {
                            OutgoingPairingStatus.CONNECTING -> "Connecting to ${p.name}..."
                            OutgoingPairingStatus.WAITING -> "Confirm $sas on ${p.name}"
                            OutgoingPairingStatus.PAIRED -> "Paired with ${p.name}"
                            OutgoingPairingStatus.DECLINED -> "Declined by ${p.name}"
                            OutgoingPairingStatus.FAILED -> p.message ?: "Pairing failed"
                        }
                        item {
                            TvListRow(
                                title = statusText,
                                value = if (p.status == OutgoingPairingStatus.CONNECTING || p.status == OutgoingPairingStatus.WAITING) "Cancel" else "Dismiss",
                                onClick = { LanConnect.cancelOutgoingPairing() },
                            )
                        }
                    }

                    if (activeRemote != null) {
                        item {
                            TvListRow(
                                title = "Play on This TV Instead",
                                subtitle = "Resume playback locally from ${activeRemote?.name}",
                                leadingIcon = Icons.Rounded.Tv,
                                onClick = { LanConnect.leavePeer(resumeHere = true) },
                            )
                        }
                    }

                    if (onlineDevices.isNotEmpty()) {
                        item { TvListHeader("Online Devices") }
                        items(onlineDevices, key = { it.first.id }) { (device, peer) ->
                            val isActive = activeRemote?.id == device.id
                            val icon = when (device.form) {
                                "phone", "tablet" -> Icons.Rounded.PhoneAndroid
                                "tv" -> Icons.Rounded.Tv
                                "speaker" -> Icons.Rounded.Speaker
                                else -> Icons.Rounded.Laptop
                            }
                            val activeTrack = peer.state?.takeIf { it.active }?.track
                            val subtitle = when {
                                isActive -> "Currently playing remotely"
                                activeTrack != null ->
                                    "Playing ${activeTrack.title} • Select to switch"
                                peer.viaCloud -> "Online via Cloud • Select to play here"
                                else -> "Connected on LAN • Select to play here"
                            }
                            TvListRow(
                                title = peer.name,
                                subtitle = subtitle,
                                leadingIcon = icon,
                                value = if (isActive) "Active" else null,
                                onClick = {
                                    if (!isActive) LanConnect.selectPeer(device.id)
                                },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            TvDialogButton(text = "Done", onClick = onDismiss)
        }
    }
}
