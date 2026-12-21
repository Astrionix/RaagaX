package com.music.raaga.ui.components

import com.music.raaga.data.model.UserPlaylist

/** Toggles [playlistId] inside [selectedIds]. */
internal fun togglePlaylistSelection(
    selectedIds: Set<String>,
    playlistId: String,
): Set<String> = if (playlistId in selectedIds) {
    selectedIds - playlistId
} else {
    selectedIds + playlistId
}

/** Resolves selected playlists in [sortedPlaylists] display order. */
internal fun resolveSelectedPlaylists(
    sortedPlaylists: List<UserPlaylist>,
    selectedIds: Set<String>,
): List<UserPlaylist> {
    if (selectedIds.isEmpty()) return emptyList()
    return sortedPlaylists.filter { it.playlistId in selectedIds }
}

/** Builds the primary confirmation button label for the multi-playlist picker. */
internal fun formatAddToPlaylistsButtonLabel(selectedCount: Int): String = when (selectedCount) {
    0 -> "Select playlists"
    1 -> "Add to 1 playlist"
    else -> "Add to $selectedCount playlists"
}

/**
 * Formats the user-visible notice after adding [songCount] track(s) across
 * [playlistCount] playlist(s).
 */
internal fun formatMultiPlaylistAddNotice(
    songCount: Int,
    playlistCount: Int,
    singlePlaylistTitle: String?,
    added: Int,
    alreadyThere: Int,
    failed: Int,
    unmatched: Int,
    singleAddedNotice: String = "Added to playlist",
    singleAlreadyNotice: String = "Already in playlist",
): String {
    if (playlistCount <= 1) {
        val targetName = singlePlaylistTitle ?: "playlist"
        if (songCount <= 1) {
            return when {
                added > 0 -> singleAddedNotice
                alreadyThere > 0 -> singleAlreadyNotice
                unmatched > 0 -> "Track wasn't found on Spotify"
                failed > 0 -> "Couldn't add to $targetName"
                else -> singleAddedNotice
            }
        }
        val details = buildList {
            if (alreadyThere > 0) add("$alreadyThere already in playlist")
            if (unmatched > 0) add("$unmatched not on Spotify")
            if (failed > 0) add("$failed failed")
        }
        return when {
            added > 0 && details.isNotEmpty() ->
                "Added ${pluralCount(added, "song")} to $targetName (${details.joinToString(", ")})"
            added > 0 ->
                "Added ${pluralCount(added, "song")} to $targetName"
            alreadyThere > 0 && unmatched == 0 && failed == 0 ->
                "All selected songs are already in $targetName"
            unmatched > 0 && alreadyThere == 0 && failed == 0 ->
                "Selected songs weren't found on Spotify"
            details.isNotEmpty() ->
                "Couldn't add songs to $targetName (${details.joinToString(", ")})"
            else ->
                "Couldn't add songs to $targetName"
        }
    }

    if (songCount <= 1) {
        val details = buildList {
            if (alreadyThere > 0) add("$alreadyThere already had it")
            if (unmatched > 0) add("$unmatched not on Spotify")
            if (failed > 0) add("$failed failed")
        }
        return when {
            added > 0 && details.isNotEmpty() ->
                "Added to ${pluralCount(added, "playlist")} (${details.joinToString(", ")})"
            added > 0 ->
                "Added to ${pluralCount(added, "playlist")}"
            alreadyThere > 0 && unmatched == 0 && failed == 0 ->
                "Already in all $playlistCount playlists"
            unmatched > 0 && alreadyThere == 0 && failed == 0 ->
                "Track wasn't found on Spotify"
            details.isNotEmpty() ->
                "Couldn't add to playlists (${details.joinToString(", ")})"
            else ->
                "Couldn't add to selected playlists"
        }
    }

    val details = buildList {
        if (alreadyThere > 0) add("$alreadyThere already there")
        if (unmatched > 0) add("$unmatched not on Spotify")
        if (failed > 0) add("$failed failed")
    }
    return when {
        added > 0 && details.isEmpty() ->
            "Added ${pluralCount(songCount, "song")} to $playlistCount playlists"
        added > 0 ->
            "Added ${pluralCount(added, "track")} across $playlistCount playlists (${details.joinToString(", ")})"
        alreadyThere > 0 && unmatched == 0 && failed == 0 ->
            "All selected songs are already in all $playlistCount playlists"
        unmatched > 0 && alreadyThere == 0 && failed == 0 ->
            "Selected songs weren't found on Spotify"
        details.isNotEmpty() ->
            "No tracks added (${details.joinToString(", ")})"
        else ->
            "Couldn't add songs to selected playlists"
    }
}

private fun pluralCount(count: Int, singular: String): String =
    if (count == 1) "1 $singular" else "$count ${singular}s"
