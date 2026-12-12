package com.music.raaga.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.raaga.data.spotify.SPOTIFY_PAGE_PREFIX
import com.music.raaga.sharedui.resources.Res
import com.music.raaga.sharedui.resources.ic_logo
import com.music.raaga.sharedui.resources.ic_youtube_music
import com.music.raaga.sharedui.resources.spotify_logo
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/**
 * Which service a playlist lives on, read off its page id: Spotify's, one kept on this device,
 * or YouTube Music's. Null for device folders, which aren't playlists.
 */
fun playlistSourceLogo(browseId: String?): DrawableResource? = when {
    browseId == null -> null
    browseId.startsWith(SPOTIFY_PAGE_PREFIX) -> Res.drawable.spotify_logo
    browseId.startsWith("local:playlist:") || browseId.startsWith("desktop-playlist:") -> Res.drawable.ic_logo
    browseId.startsWith("local:") -> null
    else -> Res.drawable.ic_youtube_music
}

/** The service's mark, small and in the text's secondary colour, beside a playlist's title. */
@Composable
fun SourceBadge(
    logo: DrawableResource,
    modifier: Modifier = Modifier,
    size: Dp = 14.dp,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) = Icon(
    painter = painterResource(logo),
    contentDescription = null,
    tint = tint,
    modifier = modifier.size(size),
)
