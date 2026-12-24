package com.music.raaga.data.lyrics

/** Shorter instrumental breaks aren't worth interrupting the line for. */
internal const val MIN_GAP_MS = 4_000L

private val JUNK_PATTERNS = listOf(
    "纯音乐",
    "请欣赏",
    "没有填词",
    "此歌曲为没有填词的纯音乐",
    "纯音乐，请欣赏",
)

/** Strips pseudo-lyric boilerplate strings from providers (KuGou/QQMusic/metadata credits). */
internal fun isJunkLyricText(raw: String): Boolean {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return false
    if (JUNK_PATTERNS.any { trimmed.contains(it, ignoreCase = true) }) return true
    if (trimmed.startsWith("Written by:", ignoreCase = true) ||
        trimmed.startsWith("Lyrics by:", ignoreCase = true) ||
        trimmed.startsWith("Composed by:", ignoreCase = true) ||
        trimmed.startsWith("Arranged by:", ignoreCase = true) ||
        trimmed.startsWith("Producer:", ignoreCase = true) ||
        trimmed.equals("Instrumental", ignoreCase = true)
    ) return true
    return false
}

internal fun List<LyricLine>.stripJunkLines(): List<LyricLine> =
    filterNot { isJunkLyricText(it.text) }

/**
 * Marks the instrumental stretches with blank lines, the way an LRC file
 * marks them with a bare timestamp.
 */
internal fun List<LyricLine>.withInstrumentalGaps(): List<LyricLine> {
    val cleaned = stripJunkLines()
    if (cleaned.isEmpty()) return cleaned
    val out = ArrayList<LyricLine>(cleaned.size + 4)
    if (cleaned.first().timeMs >= MIN_GAP_MS) out += LyricLine(0L, "")
    cleaned.forEachIndexed { index, line ->
        out += line
        val next = cleaned.getOrNull(index + 1) ?: return@forEachIndexed
        if (!line.hasKnownEnd) return@forEachIndexed
        val silence = next.timeMs - line.endMs
        if (silence >= MIN_GAP_MS && line.endMs > line.timeMs) out += LyricLine(line.endMs, "")
    }
    return out
}

/** The music notes a source writes in place of words over an instrumental stretch. */
private val INSTRUMENTAL_MARKS = setOf(0x266A, 0x266B, 0x266C, 0x2669, 0x1F3B5, 0x1F3B6)

/**
 * True for a line that is only music notes, like YouTube Music's "♪": the
 * source's own way of saying "no singing here". Read as a break, it gets the
 * dots and the instrumental one-liner instead of a lone note sung as a word.
 */
internal fun isInstrumentalMark(text: String): Boolean {
    var any = false
    var i = 0
    while (i < text.length) {
        val cp = text.codePointAt(i)
        when {
            cp in INSTRUMENTAL_MARKS -> any = true
            !Character.isWhitespace(cp) && cp != 0xFE0F && cp != 0xFE0E -> return false
        }
        i += Character.charCount(cp)
    }
    return any
}

/** Drops a break that follows another one, which would only repeat it. */
internal fun List<LyricLine>.withoutDoubledGaps(): List<LyricLine> =
    filterIndexed { index, line -> !line.isGap || getOrNull(index - 1)?.isGap != true }
