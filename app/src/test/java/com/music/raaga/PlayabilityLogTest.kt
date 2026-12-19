package com.music.raaga.data.innertube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayabilityLogTest {
    @Test
    fun okResponseIsSilent() {
        val req = """{"context":{"client":{"clientName":"WEB_REMIX"}},"videoId":"dQw4w9WgXcQ"}"""
        val res = """{"responseContext":{},"playabilityStatus":{"status":"OK"}}"""
        assertNull(PlayabilityLog.describe(req, res))
    }

    @Test
    fun refusalLogsClientStatusReasonAndVideoId() {
        val req = """{"context":{"client":{"clientName":"VISIONOS"}},"videoId":"dQw4w9WgXcQ"}"""
        val res = """{"playabilityStatus":{"status":"LOGIN_REQUIRED","reason":"Sign in to confirm you\u0027re not a bot"}}"""
        assertEquals(
            "dQw4w9WgXcQ" to "player VISIONOS: LOGIN_REQUIRED — Sign in to confirm you're not a bot",
            PlayabilityLog.describe(req, res),
        )
    }

    @Test
    fun unplayableWithoutReasonStillLogsStatus() {
        val req = """{"context":{"client":{"clientName":"ANDROID_VR"}},"videoId":"abc123def45"}"""
        val res = """{"playabilityStatus":{"status":"UNPLAYABLE"}}"""
        assertEquals(
            "abc123def45" to "player ANDROID_VR: UNPLAYABLE",
            PlayabilityLog.describe(req, res),
        )
    }
}
