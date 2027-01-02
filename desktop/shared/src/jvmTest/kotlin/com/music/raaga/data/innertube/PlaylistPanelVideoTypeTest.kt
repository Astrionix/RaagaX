package com.music.raaga.data.innertube

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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
    fun musicVideoTypeAndLocalizedViewsMarkVideoIndependentlyOfLocale() {
        val json = """
        {
          "contents": [
            { "playlistPanelVideoRenderer": ${panelItem("omv", "Song A", "Artist • 5M reproducciones", "MUSIC_VIDEO_TYPE_OMV")} },
            { "playlistPanelVideoRenderer": ${panelItem("atv", "Song C", "Artist • Album • 2025", "MUSIC_VIDEO_TYPE_ATV", 120, 120)} },
            { "playlistPanelVideoRenderer": ${panelItem("wide", "Song F", "Artist • 2025", null, 1280, 720)} }
          ]
        }
        """.trimIndent()

        val tracks = InnertubeParser.parseWatchQueue(Json.parseToJsonElement(json)).associateBy { it.videoId }
        assertTrue(tracks.getValue("omv").isVideo)
        assertFalse(tracks.getValue("atv").isVideo)
        assertTrue(tracks.getValue("wide").isVideo)
    }
}
