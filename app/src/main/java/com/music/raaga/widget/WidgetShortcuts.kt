package com.music.raaga.widget

import android.content.Context
import com.music.raaga.RaagaApplication
import com.music.raaga.data.FeedCache
import com.music.raaga.data.PlaylistCache
import com.music.raaga.data.YtMusicRepository
import com.music.raaga.data.model.HomeShelf
import com.music.raaga.data.model.ShelfItem
import com.music.raaga.data.model.UserPlaylist
import com.music.raaga.data.settings.AppSettings
import com.music.raaga.data.spotify.LocalPlaylist
import com.music.raaga.data.spotify.LocalPlaylistStore
import com.music.raaga.data.spotify.SpotifyPlaylist
import com.music.raaga.ui.listenerCacheKey
import java.util.Locale

internal data class WidgetShortcutItem(
    val browseId: String,
    val title: String,
    val thumbnailUrl: String?,
)

/**
 * Pure priority resolver choosing up to five quick playlist/album shortcuts
 * for [MediaWidgetDashboard], kept independent of Android APIs for unit tests.
 *
 * Order:
 * 1. User-pinned playlists ([pinnedIds], in pinned order).
 * 2. Recently played / quick-picks collection cards from cached Home shelves.
 * 3. Remaining cached library playlists, local playlists, and Spotify playlists.
 */
internal object WidgetShortcutResolver {

    const val MAX_SHORTCUTS = 5

    fun resolve(
        pinnedIds: List<String>,
        homeShelves: List<HomeShelf>,
        libraryShelves: List<HomeShelf>,
        userPlaylists: List<UserPlaylist>,
        localPlaylists: List<LocalPlaylist>,
        spotifyPlaylists: List<SpotifyPlaylist>,
        detailArtworkLookup: (String) -> String? = { null },
        detailTitleLookup: (String) -> String? = { null },
        likedArtworkUrl: String? = null,
        maxItems: Int = MAX_SHORTCUTS,
    ): List<WidgetShortcutItem> {
        val index = LinkedHashMap<String, WidgetShortcutItem>()

        fun register(browseId: String?, title: String, artworkUrl: String?) {
            val clean = browseId?.trim()?.takeIf { it.isNotEmpty() } ?: return
            val existing = index[canonicalId(clean)]
            val resolvedArt = artworkUrl?.takeIf { it.isNotBlank() }
                ?: existing?.thumbnailUrl
                ?: detailArtworkLookup(clean)
            if (existing == null || existing.thumbnailUrl.isNullOrBlank()) {
                index[canonicalId(clean)] = WidgetShortcutItem(
                    browseId = clean,
                    title = title.ifBlank { existing?.title.orEmpty() },
                    thumbnailUrl = resolvedArt,
                )
            }
        }

        // Index every known playlist/collection from cached stores.
        libraryShelves.forEach { shelf ->
            shelf.items.forEach { item ->
                register(item.browseId, item.title, item.thumbnailUrl)
            }
        }
        userPlaylists.forEach { p ->
            val id = if (p.playlistId.startsWith("VL") || p.playlistId.startsWith("local:") || p.playlistId.startsWith("spotify:")) {
                p.playlistId
            } else {
                "VL${p.playlistId}"
            }
            register(id, p.title, p.thumbnailUrl)
        }
        localPlaylists.forEach { p ->
            register(p.browseId, p.title, p.songs.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl)
        }
        spotifyPlaylists.forEach { p ->
            register("spotify:playlist:${p.id}", p.name, p.imageUrl)
        }

        val out = ArrayList<WidgetShortcutItem>(maxItems)
        val seen = HashSet<String>()

        fun push(item: WidgetShortcutItem?) {
            if (item == null || out.size >= maxItems) return
            val key = canonicalId(item.browseId)
            if (seen.add(key)) out.add(item)
        }

        // 1. User-pinned playlists first, in pinned order.
        pinnedIds.forEach { rawId ->
            val trimmed = rawId.trim()
            if (trimmed.isEmpty()) return@forEach
            val found = index[canonicalId(trimmed)]
            if (found != null) {
                push(found)
            } else {
                val art = detailArtworkLookup(trimmed)
                val title = detailTitleLookup(trimmed)?.takeIf { it.isNotBlank() } ?: "Playlist"
                push(WidgetShortcutItem(browseId = trimmed, title = title, thumbnailUrl = art))
            }
        }

        // 2. Recently played / Listen Again / Quick Picks playlists from cached Home shelves.
        val recentShelves = homeShelves.filter { shelf ->
            val label = shelf.title.lowercase(Locale.ROOT)
            "recent" in label || "listen again" in label || "replay" in label || "mixed for" in label
        }
        val otherHomeShelves = homeShelves.filterNot { it in recentShelves }
        (recentShelves + otherHomeShelves).forEach { shelf ->
            shelf.items
                .asSequence()
                .filter(::isCollectionShortcut)
                .forEach { item ->
                    val id = item.browseId?.trim() ?: return@forEach
                    val known = index[canonicalId(id)]
                    push(
                        WidgetShortcutItem(
                            browseId = known?.browseId ?: id,
                            title = item.title.ifBlank { known?.title.orEmpty() },
                            thumbnailUrl = item.thumbnailUrl?.takeIf { it.isNotBlank() }
                                ?: known?.thumbnailUrl
                                ?: detailArtworkLookup(id),
                        ),
                    )
                }
        }

        // 3. Remaining library, local, and Spotify playlists to fill up to 5 slots.
        index.values.forEach(::push)
        // 4. Liked Songs fallback when fewer than maxItems playlists are cached.
        if (out.size < maxItems && !likedArtworkUrl.isNullOrBlank()) {
            push(
                WidgetShortcutItem(
                    browseId = YtMusicRepository.LIKED_MUSIC,
                    title = "Liked Songs",
                    thumbnailUrl = likedArtworkUrl,
                ),
            )
        }
        return out
    }

    private fun isCollectionShortcut(item: ShelfItem): Boolean {
        val id = item.browseId?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        if (id.startsWith("UC")) return false // skip bare artist channel pages
        return id.startsWith("VL") ||
            id.startsWith("PL") ||
            id.startsWith("MPRE") ||
            id.startsWith("OLAK") ||
            id.startsWith("local:playlist:") ||
            id.startsWith("spotify:playlist:")
    }

    private fun canonicalId(browseId: String): String =
        browseId.trim().removePrefix("VL").lowercase(Locale.ROOT)
}

internal object WidgetShortcuts {

    fun load(context: Context): List<WidgetShortcutItem> {
        val app = context.applicationContext
        runCatching { LocalPlaylistStore.init(app) }
        val auth = runCatching { RaagaApplication.authStore }.getOrNull()
        val listenerKey = auth?.activeAccountId?.let { acc ->
            auth.activeProfileId?.let { prof -> listenerCacheKey(acc, prof) }
        }
        val librarySnapshot = runCatching { PlaylistCache.getLibrarySnapshotBlocking(listenerKey) }.getOrNull()
        val spotifySnapshot = runCatching { PlaylistCache.getSpotifyStateBlocking() }.getOrNull()
        val homeShelves = runCatching { FeedCache.getCachedHomeBlocking() }.getOrNull().orEmpty()
        val local = runCatching { LocalPlaylistStore.playlists.value }.getOrDefault(emptyList())
        val pinned = runCatching { AppSettings.pinnedPlaylists.value }.getOrDefault(emptyList())
        val detailCache = HashMap<String, Pair<String, String?>>()
        fun detailFor(id: String): Pair<String, String?>? {
            detailCache[id]?.let { return it }
            val loaded = runCatching { PlaylistCache.getPlaylistDetailBlocking(listenerKey, id) }.getOrNull()
                ?: return null
            return (loaded.title to loaded.thumbnailUrl).also { detailCache[id] = it }
        }
        val likedArt = librarySnapshot?.likedSongs?.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl

        return WidgetShortcutResolver.resolve(
            pinnedIds = pinned,
            homeShelves = homeShelves,
            libraryShelves = librarySnapshot?.shelves?.map { it.toModel() }.orEmpty(),
            userPlaylists = librarySnapshot?.playlists?.map { it.toModel() }.orEmpty(),
            localPlaylists = local,
            spotifyPlaylists = spotifySnapshot?.playlists?.map { it.toModel() }.orEmpty(),
            detailArtworkLookup = { id -> detailFor(id)?.second },
            detailTitleLookup = { id -> detailFor(id)?.first },
            likedArtworkUrl = likedArt,
        )
    }
}
