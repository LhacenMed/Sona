package com.lhacenmed.sona.feature.tageditor.lyricseditor

import kotlin.math.roundToLong
import com.lhacenmed.sona.core.data.lyrics.LyricsEntry
import androidx.compose.runtime.Immutable
import com.lhacenmed.sona.core.data.lyrics.LyricsUtils
import com.lhacenmed.sona.feature.tageditor.lyrics.LyricsText
import com.lhacenmed.sona.feature.tageditor.lyrics.LyricsTiming
import java.util.Locale

/** One line of lyrics as the editor holds it: the time into the track it is sung at, and its words. */
@Immutable
data class LyricsLine(
    /** Which line it is, kept as its time and words change and as lines are added around it. */
    val id: Long,
    val timeMs: Long,
    val text: String,
    /**
     * Its words, each with its own time, where the lyrics are timed word by word - [text], word by word. Null for a line
     * timed as a whole. Their times are kept from the line's, so they move with it as it is retimed.
     */
    val words: List<LyricsWord>? = null,
    /** Where its last word ends, from the line's time - where the lyrics say so, as a time after it. */
    val wordsEndOffsetMs: Long? = null,
)

/** A word of a line timed word by word: how long after its line it is sung, and its text as the line spaces it. */
@Immutable
data class LyricsWord(val offsetMs: Long, val text: String)

/** An LRC info tag - `[ar:Artist]`, `[offset:+120]` - which tells about the lyrics rather than being one of their lines. */
private val InfoTag = Regex("""^\[[A-Za-z#]+:.*]$""")

/**
 * [raw] - lyrics from the store, the clipboard, a file or the web - as the editor's lines, in time order: each timed
 * line at its time, once for each time it is stamped with, and every untimed one at the start, keeping the order
 * it is sung in - as plain lyrics pasted in are, waiting to be timed. A blank line - where only music plays - is a line as
 * any other, but between timed ones, where it is only the file's spacing. Null where [raw] holds no lyrics.
 *
 * Lyrics timed word by word keep their words' times, each line with its own - see [LyricsLine.words].
 */
internal fun lyricsLinesOf(raw: String, nextId: () -> Long): List<LyricsLine>? {
    // As a file holds them: TTML and QRC become LRC, and LRC and plain text stay as they are.
    val lyrics = LyricsText.of(raw) ?: return null
    val isPlain = lyrics.timing == LyricsTiming.NONE
    return lyrics.text.lines()
        .flatMap { line ->
            val trimmed = line.trim()
            LyricsUtils.parseSyncedLine(trimmed)?.map { entry -> lyricsLineOf(nextId(), entry) }
                ?: if ((trimmed.isEmpty() && !isPlain) || InfoTag.matches(trimmed)) emptyList() else listOf(LyricsLine(nextId(), 0L, trimmed))
        }
        .sortedBy { it.timeMs }
        .takeIf { it.isNotEmpty() }
}

/** [entry] as the editor's line [id], its words' times kept where they spell out its text. */
private fun lyricsLineOf(id: Long, entry: LyricsEntry): LyricsLine {
    val words = entry.words?.takeIf { words -> words.joinToString("") { it.text } == entry.text }
    return LyricsLine(
        id = id,
        timeMs = entry.time,
        text = entry.text,
        words = words?.map { LyricsWord(offsetMs = (it.startTime * 1000).roundToLong() - entry.time, text = it.text) },
        wordsEndOffsetMs = words?.last()?.endTime?.takeUnless(Double::isNaN)?.let { (it * 1000).roundToLong() - entry.time },
    )
}

/**
 * [lines] as lyrics are kept: LRC, each line at its time, in time order - or, while not one of them is timed yet,
 * plain lines, which show as lyrics that do not follow the song rather than as every line at once. Lines all blank are
 * timed even so: plain, they would be nothing - a file keeps no lyrics of spaces - and timed, a song with no words.
 */
internal fun lyricsTextOf(lines: List<LyricsLine>): String {
    val ordered = lines.sortedBy { it.timeMs }
    if (ordered.all { it.timeMs == 0L } && ordered.any { it.text.isNotBlank() }) return ordered.joinToString("\n") { it.text }
    return ordered.joinToString("\n") { "[${lrcTimeOf(it.timeMs)}]${it.timedText()}" }
}

/** The line's text, each of its words' times written before it - and where the last ends, after it - as LRC times words. */
private fun LyricsLine.timedText(): String {
    val words = words ?: return text
    val end = wordsEndOffsetMs?.let { "<${lrcTimeOf(timeMs + it)}>" }.orEmpty()
    return words.joinToString("") { "<${lrcTimeOf(timeMs + it.offsetMs)}>${it.text}" } + end
}

/** [timeMs] as LRC writes a time, to the millisecond - "01:02.345" - which every player reads. */
private fun lrcTimeOf(timeMs: Long): String =
    timeMs.coerceAtLeast(0L).let { "%02d:%02d.%03d".format(Locale.ROOT, it / 60_000, it / 1_000 % 60, it % 1_000) }

/**
 * The parts of a line's time the editor shows, takes typed in, and nudges each by its own step - as
 * "01 : 02 . 345" reads: [unitMs] long each, from none to [maxValue], shown in [digits] digits.
 */
internal enum class LyricsTimePart(val unitMs: Long, val stepMs: Long, val maxValue: Long, val digits: Int) {
    MINUTES(unitMs = 60_000, stepMs = 60_000, maxValue = 99, digits = 2),
    SECONDS(unitMs = 1_000, stepMs = 1_000, maxValue = 59, digits = 2),

    /** Nudged ten at a time: a millisecond is finer than a finger can hear. */
    MILLISECONDS(unitMs = 1, stepMs = 10, maxValue = 999, digits = 3),
    ;

    /** This part of [timeMs]. */
    fun valueOf(timeMs: Long): Long =
        when (this) {
            MINUTES -> timeMs / 60_000
            SECONDS -> timeMs / 1_000 % 60
            MILLISECONDS -> timeMs % 1_000
        }

    /** This part of [timeMs], as the editor shows it. */
    fun of(timeMs: Long): String = valueOf(timeMs).toString().padStart(digits, '0')

    /** [timeMs] with this part set to [value] - held within what the part can be - and the others as they were. */
    fun withValue(timeMs: Long, value: Long): Long = timeMs + (value.coerceIn(0, maxValue) - valueOf(timeMs)) * unitMs
}

/** The line [positionMs] into the track is on: the one timed latest at or before it - the first of those, on a tie. */
internal fun List<LyricsLine>.lineAt(positionMs: Long): LyricsLine? =
    filter { it.timeMs <= positionMs }.maxByOrNull { it.timeMs }
