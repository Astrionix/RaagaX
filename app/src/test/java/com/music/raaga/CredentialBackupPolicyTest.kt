package com.music.raaga

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CredentialBackupPolicyTest {

    private fun rules(path: String): String = File("src/main/res/xml/$path").readText()

    private val excluded = listOf(
        "raaga_auth.xml",
        "raaga_auth_plain.xml",
        "raaga_sources.xml",
        "raaga_sources_plain.xml",
        "spotify_auth.xml",
        "spotify_auth_plain.xml",
        "raaga_connect_encrypted.xml",
        "raaga_connect_prefs.xml",
        "raaga_profile_pin_sec.xml",
        "raaga_last_played.xml",
        "bitchord_bounded_context.xml",
        "raaga_party_queue_stash.xml",
        "raaga_listen_together.xml",
        "raaga_party_secret.xml",
        "raaga_party_secret_plain.xml",
        "raaga_drive_backup.xml",
    )

    @Test
    fun `credentials, party keys and listening history are excluded from backup_rules`() {
        val backup = rules("backup_rules.xml")
        excluded.forEach { name -> assertTrue("$name missing from backup_rules", backup.contains(name)) }
        assertTrue("listening history is missing from backup_rules", backup.contains("path=\"listening\""))
    }

    @Test
    fun `legacy and current extraction rules exclude credentials and listening history`() {
        val extraction = rules("data_extraction_rules.xml")
        excluded.forEach { name -> assertTrue("$name missing from data_extraction_rules", extraction.contains(name)) }
        assertTrue("listening history is missing from data_extraction_rules", extraction.contains("path=\"listening\""))
    }

    @Test
    fun `settings stay in backup now that credentials live in AuthStore`() {
        listOf("backup_rules.xml", "data_extraction_rules.xml").forEach { file ->
            assertFalse("raaga_settings.xml must stay in $file", rules(file).contains("raaga_settings.xml"))
        }
    }
}
