package com.music.raaga.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.music.raaga.R
import com.music.raaga.data.spotify.SPOTIFY_PAGE_PREFIX

/** Which service a playlist lives on, read off its page id. Null for device folders. */
@DrawableRes
fun playlistSourceLogo(browseId: String?): Int? = when {
    browseId == null -> null
    browseId.startsWith(SPOTIFY_PAGE_PREFIX) -> R.drawable.ic_spotify_logo
    browseId.startsWith("local:playlist:") || browseId.startsWith("desktop-playlist:") -> R.drawable.ic_logo
    browseId.startsWith("local:") -> null
    else -> R.drawable.ic_youtube_music
}

/** The service's mark, small and in the text's secondary colour, beside a playlist's title. */
@Composable
fun SourceBadge(
    @DrawableRes logo: Int,
    modifier: Modifier = Modifier,
    size: Dp = 14.dp,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) = Icon(
    painter = painterResource(logo),
    contentDescription = null,
    tint = tint,
    modifier = modifier.size(size),
)
