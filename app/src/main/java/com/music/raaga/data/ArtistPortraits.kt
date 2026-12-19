package com.music.raaga.data

/**
 * Cached portrait URLs for the "Open artist" multi-artist picker.
 */
object ArtistPortraits {
    private const val CACHE_SIZE = 64

    private val cache = object : LinkedHashMap<String, String?>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String?>): Boolean =
            size > CACHE_SIZE
    }

    fun cached(browseId: String): String? = synchronized(cache) { cache[browseId] }

    suspend fun load(browseId: String): String? {
        synchronized(cache) {
            if (cache.containsKey(browseId)) return cache[browseId]
        }
        val page = YtMusicRepository.artistPage(browseId)
        val url = if (page.isSuccess) page.getOrNull()?.thumbnailUrl else null
        if (page.isSuccess) {
            synchronized(cache) { cache[browseId] = url }
        }
        return url
    }
}
