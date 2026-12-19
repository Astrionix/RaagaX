package com.music.raaga.data.lyrics

/**
 * One stamped run of text as a provider wrote it, its spacing untouched: a
 * word, or one syllable of one. [raw] keeps whatever whitespace sat around it,
 * because that whitespace is the only thing saying where one word stops.
 */
internal class TimedRun(val startMs: Long, val endMs: Long, val raw: String)

/**
 * Glues [runs] into words, preserving unspaced scripts (CJK/Thai) and falling
 * back to one run per word when the writer omits whitespace across the line.
 */
internal fun wordsFromRuns(runs: List<TimedRun>, spacingIsExplicit: Boolean = false): List<LyricWord> {
    val glue = spacingIsExplicit || runs.any { run -> run.raw.any(Char::isWhitespace) }

    val words = ArrayList<LyricWord>()
    val current = StringBuilder()
    var start = 0L
    var end = 0L

    fun flush() {
        if (current.isNotEmpty()) {
            words += LyricWord(start, maxOf(start, end), current.toString())
        }
        current.setLength(0)
    }

    for (run in runs) {
        val content = run.raw.trim()
        if (content.isEmpty()) {
            flush()
            continue
        }
        val joins = glue && current.isNotEmpty() && !run.raw.first().isWhitespace() &&
            !current.last().isUnspacedScript() && !content.first().isUnspacedScript()
        if (!joins) flush()
        if (current.isEmpty()) {
            start = run.startMs
            end = run.startMs
        }
        current.append(content)
        end = maxOf(end, maxOf(run.startMs, run.endMs))
        if (!glue || run.raw.last().isWhitespace()) flush()
    }
    flush()
    return words
}

/**
 * Drops empty closing stamps between syllables in BetterLyrics-style LRC after
 * the caller has already read their timestamp as the previous run's end.
 * Keeps the trailing empty terminator so the final word retains its end time.
 */
internal fun List<TimedRun>.withoutClosingStamps(): List<TimedRun> =
    filterIndexed { index, run -> run.raw.isNotEmpty() || index == lastIndex }

private fun Char.isUnspacedScript(): Boolean =
    this in '\u3400'..'\u9FFF' ||
        this in '\u3040'..'\u30FF' ||
        this in '\u3000'..'\u303F' ||
        this in '\uFF00'..'\uFFEF' ||
        this in '\u0E00'..'\u0E7F'
