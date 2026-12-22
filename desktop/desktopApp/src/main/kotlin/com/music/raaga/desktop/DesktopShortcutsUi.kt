package com.music.raaga.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

@Composable
internal fun DesktopKeycap(label: String) {
    val shape = RoundedCornerShape(7.dp)
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = Color.White.copy(alpha = 0.92f),
        maxLines = 1,
        modifier = Modifier
            .clip(shape)
            .background(Color.White.copy(alpha = 0.09f))
            .border(
                width = 0.75.dp,
                brush = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.25f), Color.White.copy(alpha = 0.07f))),
                shape = shape,
            )
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
internal fun DesktopShortcutsDialog(
    onDismiss: () -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    val haze = LocalDesktopHaze.current
    val glassEnabled = !DesktopAppearanceSettings.reduceDynamicBlur.collectAsState().value

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.58f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .padding(24.dp)
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .heightIn(max = 600.dp)
                .clip(shape)
                .then(
                    if (glassEnabled && haze != null) {
                        Modifier.hazeEffect(
                            state = haze,
                            style = HazeStyle(
                                backgroundColor = Color(0xFF151519),
                                tint = HazeTint(Color(0xFF151519).copy(alpha = 0.84f)),
                                blurRadius = 28.dp,
                            ),
                        )
                    } else {
                        Modifier.background(Color(0xFF17171C))
                    },
                )
                .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
                .specularRim(shape, strength = 0.5f)
                .clickable(enabled = false) {},
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("Keyboard shortcuts", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Click any keycap to rebind it. Single-letter shortcuts pause while typing.",
                        color = Color.White.copy(alpha = 0.55f),
                        fontSize = 12.5.sp,
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White.copy(alpha = 0.72f))
                }
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                DesktopShortcutsEditor(filterQuery = "")
            }
        }
    }
}

@Composable
internal fun DesktopShortcutsEditor(
    filterQuery: String,
    modifier: Modifier = Modifier,
) {
    val keyRev by DesktopKeyMap.revision.collectAsState()
    var listening by remember { mutableStateOf<DesktopCommand?>(null) }
    var statusNotice by remember { mutableStateOf<String?>(null) }
    val recorderFocus = remember { FocusRequester() }

    DisposableEffect(Unit) {
        onDispose {
            if (listening != null) DesktopTypingFocus.modalInputOpen = false
        }
    }

    LaunchedEffect(listening) {
        DesktopTypingFocus.modalInputOpen = listening != null
        if (listening != null) {
            runCatching { recorderFocus.requestFocus() }
        }
    }

    val normalized = filterQuery.trim().lowercase()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (listening != null) {
                    Modifier
                        .focusRequester(recorderFocus)
                        .focusTarget()
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            val target = listening ?: return@onPreviewKeyEvent false
                            if (event.key == Key.Escape) {
                                listening = null
                                statusNotice = null
                                return@onPreviewKeyEvent true
                            }
                            if (!DesktopKeyMap.usable(event)) return@onPreviewKeyEvent true
                            val chord = DesktopChord.of(event)
                            val displaced = DesktopKeyMap.assign(target, chord, add = false)
                            statusNotice = if (displaced != null) {
                                "Assigned ${chord.format()} to ${target.label} (moved from ${displaced.label})"
                            } else {
                                "Assigned ${chord.format()} to ${target.label}"
                            }
                            listening = null
                            true
                        }
                } else {
                    Modifier
                },
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = statusNotice ?: "Click a binding to record a new key combination",
                color = if (statusNotice != null) Color(0xFF1DB954) else Color.White.copy(alpha = 0.56f),
                fontSize = 12.5.sp,
                modifier = Modifier.weight(1f),
            )
            if (keyRev >= 0 && DesktopKeyMap.hasAnyChanges()) {
                TextButton(
                    onClick = {
                        listening = null
                        DesktopKeyMap.resetAll()
                        statusNotice = "Restored default shortcuts"
                    },
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reset all defaults", color = Color.White)
                }
            }
        }

        DesktopKeyScope.entries.forEach { scope ->
            val items = remember(keyRev, normalized) {
                DesktopCommand.entries.filter {
                    it.scope == scope && (
                        normalized.isEmpty() ||
                            it.label.lowercase().contains(normalized) ||
                            it.scope.title.lowercase().contains(normalized)
                        )
                }
            }
            if (items.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.04f))
                        .border(0.75.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = scope.title,
                        color = Color.White.copy(alpha = 0.55f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                    items.forEachIndexed { idx, command ->
                        if (idx > 0) HorizontalDivider(color = Color.White.copy(alpha = 0.05f))
                        val isListening = listening == command
                        val currentChords = remember(keyRev, command) { DesktopKeyMap.keys(command) }
                        val modified = remember(keyRev, command) { DesktopKeyMap.changed(command) }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = command.label,
                                color = Color.White.copy(alpha = 0.90f),
                                fontSize = 13.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (isListening) Color(0xFF1DB954).copy(alpha = 0.22f) else Color.Transparent)
                                        .then(
                                            if (isListening) Modifier.border(1.dp, Color(0xFF1DB954), RoundedCornerShape(8.dp))
                                            else Modifier,
                                        )
                                        .clickable {
                                            listening = if (isListening) null else command
                                            statusNotice = null
                                        }
                                        .padding(horizontal = 6.dp, vertical = 3.dp),
                                ) {
                                    when {
                                        isListening -> Text(
                                            text = "Press key…",
                                            color = Color(0xFF1DB954),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        currentChords.isEmpty() -> Text(
                                            text = "Unbound",
                                            color = Color.White.copy(alpha = 0.35f),
                                            fontSize = 12.sp,
                                        )
                                        else -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            currentChords.first().caps.forEach { DesktopKeycap(it) }
                                        }
                                    }
                                }
                                if (modified) {
                                    IconButton(
                                        onClick = {
                                            DesktopKeyMap.reset(command)
                                            statusNotice = "Reset ${command.label}"
                                        },
                                        modifier = Modifier.size(26.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.Refresh,
                                            contentDescription = "Reset",
                                            tint = Color.White.copy(alpha = 0.6f),
                                            modifier = Modifier.size(15.dp),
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
