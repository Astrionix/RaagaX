package com.music.raaga.desktop

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopUpdateCheckerTest {

    @Test
    fun formatReleaseNotesStripsMarkdownAndKeepsBullets() {
        val raw = """
            ### Raaga v2.1.6 — Update
            #### What's New:
            - **Connect LAN**: Direct pairing on port `47232`
            - [Docs](https://raaga.me)
            ---
        """.trimIndent()
        val formatted = DesktopUpdateChecker.formatReleaseNotes(raw)
        assertFalse(formatted.contains("###"))
        assertFalse(formatted.contains("**"))
        assertFalse(formatted.contains("`"))
        assertFalse(formatted.contains("---"))
        assertTrue(formatted.contains("• Connect LAN: Direct pairing on port 47232"))
        assertTrue(formatted.contains("• Docs"))
    }

    @Test
    fun formatReleaseNotesTruncatesOnWordBoundary() {
        val raw = "word ".repeat(250).trim()
        val formatted = DesktopUpdateChecker.formatReleaseNotes(raw, maxChars = 60)
        assertTrue(formatted.endsWith("…"))
        assertTrue(formatted.length <= 61)
    }

    @Test
    fun isNewerComparesSemverCorrectly() {
        assertTrue(DesktopUpdateChecker.isNewer("2.1.6", "2.1.5"))
        assertFalse(DesktopUpdateChecker.isNewer("2.1.6", "2.1.6"))
        assertFalse(DesktopUpdateChecker.isNewer("2.1.5", "2.1.6"))
    }

    @Test
    fun detachedProcessBuilderUsesReadableNullRedirectAndStarts() {
        val isWin = System.getProperty("os.name").contains("win", ignoreCase = true)
        val cmd = if (isWin) arrayOf("cmd.exe", "/c", "exit", "0") else arrayOf("sh", "-c", "exit 0")
        val process = DesktopUpdateChecker.detachedProcessBuilder(*cmd).start()
        assertTrue(process.waitFor() == 0)
    }
}
