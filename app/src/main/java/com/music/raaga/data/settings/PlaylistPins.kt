package com.music.raaga.data.settings

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Ordered pins for the Playlists shelf. All edits run on the main thread. */
internal class PlaylistPins(
    private val read: (String) -> String?,
    private val write: (String, String) -> Unit,
    private val onChanged: () -> Unit = {},
) {
    private val current = MutableStateFlow<List<String>>(emptyList())
    val ids = current.asStateFlow()
    private var activeKey = keyFor(null)

    private fun keyFor(listener: String?) = "$KEY:${listener.orEmpty()}"

    // Older versions shared a single list across profiles. Leave it intact as
    // the initial value for each profile until that profile makes its own edit.
    private fun load(key: String) = (read(key) ?: read(KEY)).orEmpty()
        .split(',').filter { it.isNotBlank() }.distinct()

    fun select(listener: String?) {
        activeKey = keyFor(listener)
        current.value = load(activeKey)
        onChanged()
    }

    private fun save(key: String, ids: List<String>) {
        write(key, ids.joinToString(","))
        if (key == activeKey) {
            current.value = ids
            onChanged()
        }
    }

    fun isPinned(browseId: String?): Boolean {
        if (browseId.isNullOrBlank()) return false
        return current.value.any { equivalent(it, browseId) }
    }

    /** A delete or unsave may finish after the listener has switched profiles. */
    fun remove(listener: String?, browseId: String) {
        val key = keyFor(listener)
        val pins = load(key)
        val updated = pins.filterNot { equivalent(it, browseId) }
        if (updated.size != pins.size) save(key, updated)
    }

    /** Legacy fallback toggle when a caller lacks the current library shelf snapshot. */
    fun toggleDirect(browseId: String): Boolean {
        val pins = current.value
        val existing = pins.firstOrNull { equivalent(it, browseId) }
        val updated = when {
            existing != null -> pins - existing
            pins.size >= LIMIT -> return false
            else -> pins + canonicalId(browseId)
        }
        save(activeKey, updated)
        return existing == null
    }

    enum class Result { PINNED, UNPINNED, FULL, INCOMPLETE, NOT_IN_LIBRARY }

    fun toggle(browseId: String, libraryIds: Set<String>, complete: Boolean): Result {
        val pins = current.value
        val existing = pins.firstOrNull { equivalent(it, browseId) }
        if (existing != null) {
            save(activeKey, pins - existing)
            return Result.UNPINNED
        }
        if (!inSet(browseId, libraryIds)) return Result.NOT_IN_LIBRARY

        // Reclaim stale slots on an explicit pin, never on a background refresh.
        val retained = if (complete) pins.filter { inSet(it, libraryIds) } else pins
        if (retained.size >= LIMIT) {
            return if (retained.all { inSet(it, libraryIds) }) Result.FULL else Result.INCOMPLETE
        }
        save(activeKey, retained + canonicalId(browseId))
        return Result.PINNED
    }

    companion object {
        const val LIMIT = 5
        private const val KEY = "pinned_playlists"

        internal fun canonicalId(browseId: String): String {
            val raw = browseId.removePrefix("VL")
            return if (browseId.startsWith("VL") || browseId.startsWith("PL")) "VL$raw" else browseId
        }

        private fun equivalent(a: String, b: String): Boolean {
            if (a == b) return true
            val rawA = a.removePrefix("VL")
            val rawB = b.removePrefix("VL")
            return a == rawB || rawA == b || rawA == rawB
        }

        private fun inSet(id: String, ids: Set<String>): Boolean =
            id in ids || ids.any { equivalent(it, id) }
    }
}
