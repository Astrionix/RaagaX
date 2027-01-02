package com.music.raaga.data.innertube

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression tests for watch-queue version pairing and locale-independent
 * video detection (#2749).
 */
class PlaylistPanelVideoTypeTest {

    private fun panelItem(
        id: String,
        title: String,
        byline: String,
        musicVideoType: String? = null,
        width: Int? = null,
        height: Int? = null,
    ): String {
        val nav = if (musicVideoType != null) {
            """
            ,"navigationEndpoint": {
              "watchEndpoint": {
                "videoId": "$id",
                "watchEndpointMusicSupportedConfigs": {
                  "watchEndpointMusicConfig": { "musicVideoType": "$musicVideoType" }
                }
              }
            }
            """.trimIndent()
        } else ""
        val thumb = if (width != null && height != null) {
            """{ "url": "https://example.test/$id.jpg", "width": $width, "height": $height }"""
        } else {
            """{ "url": "https://example.test/$id.jpg" }"""
        }
        return """
        {
          "videoId": "$id",
          "title": { "runs": [{ "text": "$title" }] },
          "longBylineText": { "runs": [{ "text": "$byline" }] },
          "lengthText": { "runs": [{ "text": "3:15" }] },
          "thumbnail": { "thumbnails": [$thumb] }
          $nav
        }
        """.trimIndent()
    }

    @Test
    fun pairedWrapperEmitsOnlyAudioWhenPreferAudioIsTrue() {
        val json = """
        {
          "contents": [{
            "playlistPanelVideoWrapperRenderer": {
              "primaryRenderer": {
                "playlistPanelVideoRenderer": ${panelItem("audio-1", "PASIEMPRE", "Tainy • DATA • 2023", "MUSIC_VIDEO_TYPE_ATV", 120, 120)}
              },
              "counterpart": [{
                "counterpartRenderer": {
                  "playlistPanelVideoRenderer": ${panelItem("video-1", "PASIEMPRE (Video Oficial)", "Tainy • 10M reproducciones", "MUSIC_VIDEO_TYPE_OMV", 1280, 720)}
                }
              }]
            }
          }]
        }
        """.trimIndent()

        val tracks = InnertubeParser.parseWatchQueue(Json.parseToJsonElement(json), preferAudio = true)
        assertEquals(listOf("audio-1"), tracks.map { it.videoId })
        assertFalse(tracks.single().isVideo)
    }

    @Test
    fun pairedWrapperWithVideoPrimarySwapsToAudioWhenPreferAudioIsTrue() {
        val json = """
        {
          "contents": [{
            "playlistPanelVideoWrapperRenderer": {
              "primaryRenderer": {
                "playlistPanelVideoRenderer": ${panelItem("video-1", "PASIEMPRE (Video Oficial)", "Tainy • 10M reproducciones", "MUSIC_VIDEO_TYPE_OMV", 1280, 720)}
              },
              "counterpart": [{
                "counterpartRenderer": {
                  "playlistPanelVideoRenderer": ${panelItem("audio-1", "PASIEMPRE", "Tainy • DATA • 2023", "MUSIC_VIDEO_TYPE_ATV", 120, 120)}
                }
              }]
            }
          }]
        }
        """.trimIndent()

        val tracks = InnertubeParser.parseWatchQueue(Json.parseToJsonElement(json), preferAudio = true)
        assertEquals(listOf("audio-1"), tracks.map { it.videoId })
        assertFalse(tracks.single().isVideo)
    }

    @Test
    fun pairedWrapperWithUnclassifiedHalvesNeverEmitsBoth() {
        val json = """
        {
          "contents": [{
            "playlistPanelVideoWrapperRenderer": {
              "primaryRenderer": {
                "playlistPanelVideoRenderer": ${panelItem("first-1", "Track", "Artist • Album • 2025")}
              },
              "counterpart": [{
                "counterpartRenderer": {
                  "playlistPanelVideoRenderer": ${panelItem("second-1", "Track (Video)", "Artist • 1M reproducciones")}
                }
              }]
            }
          }]
        }
        """.trimIndent()

        val audioQueue = InnertubeParser.parseWatchQueue(Json.parseToJsonElement(json), preferAudio = true)
        assertEquals(listOf("first-1"), audioQueue.map { it.videoId })

        val videoQueue = InnertubeParser.parseWatchQueue(Json.parseToJsonElement(json), preferVideo = true)
        assertEquals(listOf("first-1"), videoQueue.map { it.videoId })
    }

    @Test
    fun musicVideoTypeAndLocalizedViewsMarkVideoIndependentlyOfLocale() {
        val json = """
        {
          "contents": [
            { "playlistPanelVideoRenderer": ${panelItem("omv", "Song A", "Artist • 5M reproducciones", "MUSIC_VIDEO_TYPE_OMV")} },
            { "playlistPanelVideoRenderer": ${panelItem("ugc", "Song B", "Artist • 2M vues", "MUSIC_VIDEO_TYPE_UGC")} },
            { "playlistPanelVideoRenderer": ${panelItem("atv", "Song C", "Artist • Album • 2025", "MUSIC_VIDEO_TYPE_ATV", 120, 120)} },
            { "playlistPanelVideoRenderer": ${panelItem("es", "Song D", "Artist • 800k reproducciones")} },
            { "playlistPanelVideoRenderer": ${panelItem("fr", "Song E", "Artist • 800k vues")} },
            { "playlistPanelVideoRenderer": ${panelItem("wide", "Song F", "Artist • 2025", null, 1280, 720)} },
            { "playlistPanelVideoRenderer": ${panelItem("ru", "Song G", "Artist • 2 млн просмотров")} }
          ]
        }
        """.trimIndent()

        val tracks = InnertubeParser.parseWatchQueue(Json.parseToJsonElement(json)).associateBy { it.videoId }
        assertTrue(tracks.getValue("omv").isVideo)
        assertTrue(tracks.getValue("ugc").isVideo)
        assertFalse(tracks.getValue("atv").isVideo)
        assertTrue(tracks.getValue("es").isVideo)
        assertTrue(tracks.getValue("fr").isVideo)
        assertTrue(tracks.getValue("wide").isVideo)
        assertTrue(tracks.getValue("ru").isVideo)
    }

    @Test
    fun pairedWrapperEmitsOnlyVideoWhenPreferVideoIsTrue() {
        val json = """
        {
          "contents": [{
            "playlistPanelVideoWrapperRenderer": {
              "primaryRenderer": {
                "playlistPanelVideoRenderer": ${panelItem("audio-1", "PASIEMPRE", "Tainy • DATA • 2023", "MUSIC_VIDEO_TYPE_ATV", 120, 120)}
              },
              "counterpart": [{
                "counterpartRenderer": {
                  "playlistPanelVideoRenderer": ${panelItem("video-1", "PASIEMPRE (Video Oficial)", "Tainy • 10M reproducciones", "MUSIC_VIDEO_TYPE_OMV", 1280, 720)}
                }
              }]
            }
          }]
        }
        """.trimIndent()

        val tracks = InnertubeParser.parseWatchQueue(Json.parseToJsonElement(json), preferVideo = true)
        assertEquals(listOf("video-1"), tracks.map { it.videoId })
        assertTrue(tracks.single().isVideo)
    }

    @Test
    fun albumNamedViewsIsNotMisclassifiedAsVideo() {
        val json = """
        {
          "contents": [{
            "playlistPanelVideoRenderer": {
              "videoId": "drake-1",
              "title": { "runs": [{ "text": "One Dance" }] },
              "longBylineText": {
                "runs": [
                  { "text": "Drake" },
                  { "text": " • " },
                  { "text": "Views" },
                  { "text": " • " },
                  { "text": "2016" }
                ]
              },
              "lengthText": { "runs": [{ "text": "2:54" }] },
              "thumbnail": { "thumbnails": [{ "url": "https://example.test/drake-1.jpg", "width": 120, "height": 120 }] }
            }
          }]
        }
        """.trimIndent()

        val song = InnertubeParser.parseWatchQueue(Json.parseToJsonElement(json)).single()
        assertFalse(song.isVideo)
    }

    @Test
    fun wrapperWithDuplicateVideoIdDoesNotDropTrack() {
        val json = """
        {
          "contents": [{
            "playlistPanelVideoWrapperRenderer": {
              "primaryRenderer": {
                "playlistPanelVideoRenderer": ${panelItem("dup-1", "Track", "Artist • Album • 2025", "MUSIC_VIDEO_TYPE_ATV", 120, 120)}
              },
              "counterpart": [{
                "counterpartRenderer": {
                  "playlistPanelVideoRenderer": ${panelItem("dup-1", "Track", "Artist • Album • 2025", "MUSIC_VIDEO_TYPE_ATV", 120, 120)}
                }
              }]
            }
          }]
        }
        """.trimIndent()

        val tracks = InnertubeParser.parseWatchQueue(Json.parseToJsonElement(json), preferAudio = true)
        assertEquals(listOf("dup-1"), tracks.map { it.videoId })
    }
}
