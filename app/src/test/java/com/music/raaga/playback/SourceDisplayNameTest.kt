package com.music.raaga.playback

import com.music.raaga.data.sources.SourceConfig
import com.music.raaga.data.sources.SourceKind
import com.music.raaga.data.sources.SourceRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * Verifies [resolveSourceDisplayName] prioritizes live stream evidence over
 * historical source mappings and avoids guessing "YouTube" from id shape alone.
 */
class SourceDisplayNameTest {

    private val before = SourceRegistry.configs.value

    private val youtube = SourceConfig(kind = SourceKind.YOUTUBE, label = "YouTube")
    private val jiosaavn = SourceConfig(kind = SourceKind.JIOSAAVN, label = "JioSaavn")
    private val addon = SourceConfig(
        kind = SourceKind.ADDON,
        label = "Tidal Addon",
        baseUrl = "https://tidal.example.com",
    )

    @Before
    fun setUp() {
        SourceRegistry.configs.value = listOf(addon, jiosaavn, youtube)
    }

    @After
    fun tearDown() {
        SourceRegistry.configs.value = before
    }

    private fun resolve(
        mediaId: String?,
        isLocal: Boolean = false,
        upgradeSourceConfigId: String? = null,
        exactRecorded: String? = null,
        activeStream: StreamChoiceSource? = null,
        hasSourceUri: Boolean = false,
        sourceUriConfigId: String? = null,
        recordedSource: String? = null,
    ) = resolveSourceDisplayName(
        mediaId = mediaId,
        isLocal = isLocal,
        upgradeSourceConfigId = upgradeSourceConfigId,
        exactRecorded = exactRecorded,
        activeStream = activeStream,
        hasSourceUri = hasSourceUri,
        sourceUriConfigId = sourceUriConfigId,
        recordedSource = recordedSource,
    )

    @Test
    fun `missing media id has no source label`() {
        assertNull(resolve(null))
    }

    @Test
    fun `local playback is named local storage`() {
        assertEquals("Local Storage", resolve("content://media/1", isLocal = true))
    }

    @Test
    fun `youtube serving the stream is named youtube`() {
        assertEquals(
            "YouTube",
            resolve(
                mediaId = "dQw4w9WgXcQ",
                activeStream = StreamChoiceSource(sourceConfigId = youtube.id, substituted = false),
            ),
        )
        assertEquals("YouTube", resolve(mediaId = "dQw4w9WgXcQ", recordedSource = "YouTube"))
    }

    @Test
    fun `jiosaavn serving the stream is named jiosaavn`() {
        val key = SourceRegistry.trackKey(jiosaavn.id, "track-123")
        assertEquals("JioSaavn", resolve(key))
        assertEquals(
            "JioSaavn",
            resolve(
                mediaId = "dQw4w9WgXcQ",
                activeStream = StreamChoiceSource(sourceConfigId = jiosaavn.id, substituted = true),
            ),
        )
        assertEquals(
            "JioSaavn",
            resolve(
                mediaId = "dQw4w9WgXcQ",
                hasSourceUri = true,
                sourceUriConfigId = jiosaavn.id,
            ),
        )
    }

    @Test
    fun `an added addon serving a youtube track is named by its config`() {
        assertEquals(
            "Tidal Addon",
            resolve(
                mediaId = "dQw4w9WgXcQ",
                exactRecorded = "YouTube",
                activeStream = StreamChoiceSource(sourceConfigId = addon.id, substituted = true),
            ),
        )
    }

    @Test
    fun `an added addon row is named by its config from the track key or source uri`() {
        val key = SourceRegistry.trackKey(addon.id, "addon-track-9")
        assertEquals("Tidal Addon", resolve(key))
        assertEquals(
            "Tidal Addon",
            resolve(mediaId = "dQw4w9WgXcQ", hasSourceUri = true, sourceUriConfigId = addon.id),
        )
    }

    @Test
    fun `a forced upgrade is named by its stream source`() {
        assertEquals(
            "Tidal Addon",
            resolve(mediaId = "dQw4w9WgXcQ", upgradeSourceConfigId = addon.id),
        )
    }

    @Test
    fun `unknown source is not guessed as youtube from the id or uri shape`() {
        assertEquals("Unknown", resolve(mediaId = "dQw4w9WgXcQ", hasSourceUri = false))
        assertEquals("Unknown", resolve(mediaId = "dQw4w9WgXcQ", hasSourceUri = true))
        assertEquals("Unknown", resolve(mediaId = "not-a-video-id"))
    }

    @Test
    fun `removed or unknown addon config falls back to unknown`() {
        assertEquals(
            "Unknown",
            resolve(
                mediaId = "dQw4w9WgXcQ",
                activeStream = StreamChoiceSource(
                    sourceConfigId = "removed-addon-config",
                    substituted = true,
                ),
            ),
        )
        assertEquals(
            "Unknown",
            resolve(SourceRegistry.trackKey("removed-addon-config", "track-1")),
        )
        assertEquals(
            "Unknown",
            resolve(
                mediaId = "dQw4w9WgXcQ",
                hasSourceUri = true,
                sourceUriConfigId = "removed-addon-config",
            ),
        )
    }

    @Test
    fun `a legacy substitute without a config id is named module`() {
        assertEquals(
            "Module",
            resolve(
                mediaId = "dQw4w9WgXcQ",
                activeStream = StreamChoiceSource(sourceConfigId = null, substituted = true),
            ),
        )
    }
}
