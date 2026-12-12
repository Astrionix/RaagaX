package com.music.raaga.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.music.raaga.R
import com.music.raaga.data.model.Song

/**
 * What a source row says it can be streamed at, in the player badge's terms.
 */
enum class SourceQuality { DOLBY_ATMOS, HI_RES_LOSSLESS, LOSSLESS, HIGH_QUALITY }

fun Song.sourceQualityBadge(): SourceQuality? = when (sourceQuality?.uppercase()) {
    "DOLBY", "SPATIAL", "SPATIAL_AUDIO" -> SourceQuality.DOLBY_ATMOS
    "HI-RES", "HIRES" -> SourceQuality.HI_RES_LOSSLESS
    "LOSSLESS", "FLAC", "ALAC", "WAV" ->
        if (sourceHiRes) SourceQuality.HI_RES_LOSSLESS else SourceQuality.LOSSLESS
    "HIGH", "320" -> SourceQuality.HIGH_QUALITY
    else -> null
}

/**
 * The player's quality glyph and label, at row size.
 */
@Composable
fun SourceQualityBadge(
    quality: SourceQuality,
    color: Color,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        when (quality) {
            SourceQuality.DOLBY_ATMOS -> Icon(
                painterResource(R.drawable.ic_dolby_atmos),
                contentDescription = null,
                tint = color,
            )
            SourceQuality.HI_RES_LOSSLESS, SourceQuality.LOSSLESS -> Icon(
                painterResource(R.drawable.ic_lossless),
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(16.dp, 10.dp),
            )
            SourceQuality.HIGH_QUALITY -> Icon(
                rememberVectorPainter(Icons.Rounded.Headphones),
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(12.dp),
            )
        }
        Spacer(Modifier.width(4.dp))
        Text(
            text = when (quality) {
                SourceQuality.DOLBY_ATMOS -> "Dolby Atmos"
                SourceQuality.HI_RES_LOSSLESS -> stringResource(R.string.hi_res_lossless)
                SourceQuality.LOSSLESS -> stringResource(R.string.lossless)
                SourceQuality.HIGH_QUALITY -> stringResource(R.string.high_quality)
            },
            style = style,
            color = color,
            maxLines = 1,
            softWrap = false,
        )
    }
}
