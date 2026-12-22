package com.music.raaga.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.music.raaga.ui.components.optimizedHazeEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.raaga.ui.icons.RaagaIcons
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

// The look every modal card in the app shares.

/** The card fill. */
internal val DesktopCardFill = Color(0xFA1A1A1D)

/** A block inside a card — a settings group — lifted just off the fill. */
internal val DesktopCardInsetFill = Color(0x14FFFFFF)

/** The hairline that bounds a card, and separates one row from the next. */
internal val DesktopCardEdge = Color(0x1FFFFFFF)

/** What a row reads at while the pointer is on it. */
internal val DesktopRowHover = Color(0x1AFFFFFF)

/** The scrim a modal card sits on. */
internal val DesktopScrim = Color(0x2E000000)

/** Card, hairline and all. */
internal fun Modifier.desktopCard(shape: Shape): Modifier =
    clip(shape).background(DesktopCardFill).border(0.5.dp, DesktopCardEdge, shape)

/** A block of rows inside a card. */
internal fun Modifier.desktopCardInset(shape: Shape): Modifier =
    clip(shape).background(DesktopCardInsetFill).border(0.5.dp, DesktopCardEdge, shape)

/** The rule between two rows of a card. A page of Settings has none: its rows are spaced, not ruled. */
@Composable
internal fun DesktopCardRule(modifier: Modifier = Modifier) {
    if (LocalDesktopPanelIsPage.current) return
    HorizontalDivider(modifier, thickness = 0.5.dp, color = DesktopCardEdge)
}

/**
 * Whether the panels drawn here are pages of Settings rather than cards over the page. Provided by
 * the Settings host, so the same screen is a card from the player and a page from Settings.
 */
internal val LocalDesktopPanelIsPage = staticCompositionLocalOf { false }

/** The margin either side of a page of Settings: every title, heading and row starts on it. */
internal val DesktopSettingsPageGutter = 28.dp

/**
 * How wide Settings and its pages run: the width the Settings card had, so a page in a wide window
 * reads as a column of rows rather than rows stretched to the window's edges.
 */
internal val DesktopSettingsPageWidth = 680.dp

/** A page of Settings: a column down the middle of the page area, as tall as the area. */
@Composable
internal fun DesktopSettingsPageFrame(
    maxWidth: Dp = DesktopSettingsPageWidth,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = maxWidth)
                .fillMaxWidth()
                .fillMaxHeight()
                .padding(horizontal = DesktopSettingsPageGutter),
            content = content,
        )
    }
}

/**
 * The part of a panel that scrolls. On a card it stops at [cardMax] so the card stays a card; on a
 * page it takes whatever the page has left below the heading and above the actions, which stay
 * where they are rather than scrolling away with the rows. [fill] gives a page the whole of it even
 * while its rows are few.
 */
@Composable
internal fun ColumnScope.desktopPanelBody(
    cardMax: Dp,
    cardMin: Dp = 0.dp,
    fill: Boolean = false,
): Modifier = if (LocalDesktopPanelIsPage.current) {
    Modifier.weight(1f, fill = fill)
} else {
    Modifier.heightIn(min = cardMin, max = cardMax)
}

/**
 * A panel's own side inset: [card] on a card, none on a page, where the page's gutter is the inset
 * and the rows line up under the title.
 */
@Composable
internal fun panelInset(card: Dp): Dp = if (LocalDesktopPanelIsPage.current) 0.dp else card

/**
 * A row's tap. On a page the row does not light up under the pointer — only its switch, slider or
 * chip does; on a card it keeps the usual wash.
 */
@Composable
internal fun Modifier.desktopRowClickable(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    return if (LocalDesktopPanelIsPage.current) {
        clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
    } else {
        clickable(enabled = enabled, onClick = onClick)
    }
}

/**
 * The dialog shell: the same card the song menu is drawn on — or, inside Settings, a page of it.
 *
 * [popup] keeps it a card even there, for a prompt a page opens over itself.
 */
@Composable
internal fun DesktopDialogPanel(
    onDismiss: () -> Unit,
    maxWidth: Int,
    popup: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!popup && LocalDesktopPanelIsPage.current) {
        DesktopSettingsPageFrame(
            maxWidth = maxOf(maxWidth.dp, DesktopSettingsPageWidth),
            content = content,
        )
        return
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .fillMaxSize()
                .background(DesktopScrim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )
        val haze = LocalDesktopHaze.current
        val reduceDynamicBlur by DesktopAppearanceSettings.reduceDynamicBlur.collectAsState()
        val shape = RoundedCornerShape(24.dp)
        Box(
            Modifier
                .widthIn(max = maxWidth.dp)
                .fillMaxWidth()
                .shadow(
                    elevation = 20.dp,
                    shape = shape,
                    spotColor = Color.Black.copy(alpha = 0.35f),
                    ambientColor = Color.Transparent,
                )
                .clip(shape)
                .then(
                    if (haze != null && !reduceDynamicBlur) {
                        Modifier
                            .optimizedHazeEffect(
                                state = haze,
                                style = HazeStyle(
                                    backgroundColor = Color.Transparent,
                                    tints = listOf(
                                        HazeTint(Color.White.copy(alpha = 0.04f)),
                                    ),
                                    blurRadius = 36.dp,
                                    noiseFactor = 0f,
                                ),
                            )
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.White.copy(alpha = 0.16f),
                                        Color.White.copy(alpha = 0.04f),
                                        Color.White.copy(alpha = 0.01f),
                                        Color.White.copy(alpha = 0.05f),
                                    )
                                )
                            )
                            .border(
                                1.dp,
                                Brush.verticalGradient(
                                    listOf(
                                        Color.White.copy(alpha = 0.88f),
                                        Color.White.copy(alpha = 0.28f),
                                        Color.White.copy(alpha = 0.06f),
                                        Color.White.copy(alpha = 0.22f),
                                    )
                                ),
                                shape,
                            )
                    } else {
                        Modifier
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.White.copy(alpha = 0.14f),
                                        Color.White.copy(alpha = 0.04f),
                                        Color.White.copy(alpha = 0.02f),
                                        Color.White.copy(alpha = 0.06f),
                                    )
                                )
                            )
                            .border(1.dp, Color.White.copy(alpha = 0.35f), shape)
                    }
                ),
        ) {
            // Behind the content rather than around it, so it swallows clicks on the panel's own
            // background without eating the rows' own.
            Box(
                Modifier
                    .matchParentSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            )
            Column(
                Modifier.padding(bottom = 4.dp),
                verticalArrangement = Arrangement.Top,
            ) {
                // A prompt opened from a page is a card, and so is anything it opens in turn.
                CompositionLocalProvider(LocalDesktopPanelIsPage provides false) {
                    content()
                }
            }
        }
    }
}

/**
 * Clean search field for playlists and collections, matching the web app styling.
 * Displays a search icon, inline text input, clear button, and optional "X of Y" count.
 */
@Composable
internal fun DesktopPlaylistSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    totalCount: Int,
    filteredCount: Int,
    modifier: Modifier = Modifier,
    placeholder: String = "Search in playlist…",
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        val searchShape = RoundedCornerShape(8.dp)
        Box(
            modifier = Modifier
                .widthIn(max = 320.dp)
                .fillMaxWidth(0.45f)
                .height(34.dp)
                .clip(searchShape)
                .background(Color(0xFF1F1F1F))
                .border(0.75.dp, Color.White.copy(alpha = 0.12f), searchShape)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White, fontSize = 13.sp),
                cursorBrush = SolidColor(Color.White),
                decorationBox = { innerTextField ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = RaagaIcons.Search,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.60f),
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.weight(1f)) {
                            if (query.isEmpty()) {
                                Text(
                                    text = placeholder,
                                    color = Color.White.copy(alpha = 0.40f),
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                )
                            }
                            innerTextField()
                        }
                        if (query.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .clickable { onQueryChange("") },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear",
                                    tint = Color.White.copy(alpha = 0.70f),
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                },
            )
        }

        if (query.isNotBlank()) {
            Text(
                text = "$filteredCount of $totalCount",
                color = Color.White.copy(alpha = 0.60f),
                style = MaterialTheme.typography.bodySmall,
                fontSize = 12.sp,
            )
        }
    }
}

/**
 * Empty search state when in-playlist query returns no matches.
 */
@Composable
internal fun DesktopPlaylistEmptySearch(
    query: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxWidth().padding(vertical = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "No matching songs",
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "No songs in this playlist match “$query”.",
                color = Color.White.copy(alpha = 0.60f),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
