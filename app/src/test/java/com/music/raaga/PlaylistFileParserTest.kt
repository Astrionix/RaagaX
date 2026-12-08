package com.music.raaga

import com.music.raaga.data.model.Song
import com.music.raaga.data.playlist.PlaylistFileParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistFileParserTest {

    @Test
    fun parsesM3u8WithPlaylistTitleAndExtinf() {
        val content = """
            #EXTM3U
            #PLAYLIST:Late Night Drive
            #EXTALB:Demos
            #EXTINF:98,Dominic Fike - Babydoll
            /storage/emulated/0/Music/Raaga/Dominic Fike - Babydoll.webm
            #EXTINF:156,Veera Veera
            https://example.com/streams/veera.m4a
        """.trimIndent()

        val parsed = PlaylistFileParser.parse("ignore.m3u8", content)
        assertEquals("Late Night Drive", parsed.title)
        assertEquals(2, parsed.entries.size)
        assertEquals("Dominic Fike", parsed.entries[0].artist)
        assertEquals("Babydoll", parsed.entries[0].title)
        assertEquals("Demos", parsed.entries[0].albumName)
        assertEquals(98, parsed.entries[0].durationSeconds)
        assertEquals("Veera Veera", parsed.entries[1].title)
    }

    @Test
    fun parsesPlsOrderedByEntryIndex() {
        val content = """
            [playlist]
            PlaylistName=Road Trip
            File2=D:\Music\TrackTwo.flac
            Title2=Artist B - Track Two
            Length2=210
            File1=/sdcard/Music/TrackOne.mp3
            Title1=Artist A - Track One
            Length1=185
            NumberOfEntries=2
        """.trimIndent()

        val parsed = PlaylistFileParser.parse("roadtrip.pls", content)
        assertEquals("Road Trip", parsed.title)
        assertEquals(2, parsed.entries.size)
        assertEquals("Track One", parsed.entries[0].title)
        assertEquals("Artist A", parsed.entries[0].artist)
        assertEquals(185, parsed.entries[0].durationSeconds)
        assertEquals("Track Two", parsed.entries[1].title)
        assertEquals("Artist B", parsed.entries[1].artist)
    }

    @Test
    fun parsesXspfSafelyWithoutXxe() {
        val content = """
            <?xml version="1.0" encoding="UTF-8"?>
            <playlist version="1" xmlns="http://xspf.org/ns/0/">
              <title>Ambient Favorites</title>
              <trackList>
                <track>
                  <location>file:///storage/emulated/0/Music/Dawn.flac</location>
                  <title>Dawn</title>
                  <creator>Composer X</creator>
                  <album>Morning</album>
                  <duration>245000</duration>
                </track>
              </trackList>
            </playlist>
        """.trimIndent()

        val parsed = PlaylistFileParser.parse("ambient.xspf", content)
        assertEquals("Ambient Favorites", parsed.title)
        assertEquals(1, parsed.entries.size)
        assertEquals("Dawn", parsed.entries[0].title)
        assertEquals("Composer X", parsed.entries[0].artist)
        assertEquals("Morning", parsed.entries[0].albumName)
        assertEquals(245, parsed.entries[0].durationSeconds)
    }

    @Test
    fun resolvesOfflineMatchesAndRemoteStreams() {
        val offline = listOf(
            Song(
                videoId = "yt1",
                title = "Babydoll",
                artist = "Dominic Fike",
                thumbnailUrl = "cover.jpg",
                localUri = "content://media/external/audio/media/42",
                localPath = "/storage/emulated/0/Music/Raaga/Dominic Fike - Babydoll.webm",
            ),
        )
        val parsed = PlaylistFileParser.parse(
            "mix.m3u",
            """
            #EXTM3U
            #EXTINF:98,Dominic Fike - Babydoll
            C:\Users\Music\Dominic Fike - Babydoll.webm
            #EXTINF:120,Radio Stream - Live
            https://stream.example.org/live.mp3
            missing_unresolvable_relative_file.flac
            """.trimIndent(),
        )
        val resolved = PlaylistFileParser.resolveTracks(parsed, offline)
        assertEquals(2, resolved.size)
        assertEquals("yt1", resolved[0].videoId)
        assertEquals("https://stream.example.org/live.mp3", resolved[1].videoId)
        assertTrue(resolved[1].durationText == "2:00")
    }
}
