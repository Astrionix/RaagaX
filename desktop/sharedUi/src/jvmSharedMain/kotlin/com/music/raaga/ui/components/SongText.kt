package com.music.raaga.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.music.raaga.data.aifilter.AiSongs
import com.music.raaga.data.model.Song
import com.music.raaga.ui.player.ExplicitBadge

fun Modifier.thumbnailBorder(shape: Shape): Modifier = composed {
    this.border(
        width = 1.dp,
        color = if (isSystemInDarkTheme()) Color.White.copy(alpha = 0.15f) else Color.Black.copy(alpha = 0.15f),
        shape = shape
    )
}

/** A song title with the catalogue-standard outlined E for explicit audio. */
@Composable
fun ExplicitSongTitle(
    song: Song,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        if (song.isExplicit == true) {
            Text(
                text = "E",
                style = MaterialTheme.typography.labelSmall,
                color = color,
                modifier = Modifier
                    .border(1.dp, color.copy(alpha = 0.72f), RoundedCornerShape(2.dp))
                    .padding(horizontal = 3.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = song.title,
            style = style,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        val aiFlagged by AiSongs.flagged.collectAsState()
        if (song.videoId in aiFlagged) {
            Spacer(Modifier.width(6.dp))
            AiBadge(color)
        }
    }
}

/**
 * The AI-generated mark: "AI" in a hairline pill, after the title. Only says what
 * [AiSongs] already knows; the queue and the player menu ask it to look songs up.
 */
@Composable
fun AiBadge(color: Color, modifier: Modifier = Modifier) {
    Text(
        text = "AI",
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
        color = color,
        maxLines = 1,
        modifier = modifier
            .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
            .padding(horizontal = 4.dp),
    )
}

/**
 * What goes before a title in the player: the explicit mark, then the "AI" one; null when the
 * song carries neither. Has the playing song looked up, so its badge appears without the queue open.
 */
@Composable
fun titleBadges(song: Song, color: Color): (@Composable () -> Unit)? {
    LaunchedEffect(song.videoId) { AiSongs.request(listOf(song.videoId)) }
    val aiFlagged by AiSongs.flagged.collectAsState()
    val ai = song.videoId in aiFlagged
    val explicit = song.isExplicit == true
    if (!ai && !explicit) return null
    return {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (explicit) ExplicitBadge(color)
            if (explicit && ai) Spacer(Modifier.width(6.dp))
            if (ai) AiBadge(color)
        }
    }
}
