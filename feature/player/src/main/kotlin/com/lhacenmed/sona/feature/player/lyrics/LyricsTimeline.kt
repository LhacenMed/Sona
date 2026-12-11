package com.lhacenmed.sona.feature.player.lyrics

import com.lhacenmed.sona.core.data.lyrics.LyricsRomanizationPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.data.lyrics.LyricsEntry
import com.lhacenmed.sona.core.data.lyrics.LyricsUtils.providedRomanizedTextForEntry
import com.lhacenmed.sona.core.data.lyrics.LyricsUtils.romanizeLyricsLine
import com.lhacenmed.sona.core.data.lyrics.LyricsUtils.shouldRomanizeLyricsLine
import com.lhacenmed.sona.core.data.lyrics.LyricsUtils.findCurrentLineIndex
import com.lhacenmed.sona.core.data.lyrics.LyricsUtils.insertInstrumentalBreaks
import com.lhacenmed.sona.core.data.lyrics.LyricsUtils.isLineSyncedLrc
import com.lhacenmed.sona.core.data.lyrics.LyricsUtils.isTtml
import com.lhacenmed.sona.core.data.lyrics.LyricsUtils.parseLyrics
import com.lhacenmed.sona.core.data.lyrics.LyricsUtils.parseTtml
import com.lhacenmed.sona.core.model.Track
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch

/** Lead time offset for LRC-style line-synced lyrics (ms). */
private const val LRC_LEAD_MS = 300L

/** Lead time offset for TTML word-synced lyrics (ms). */
private const val TTML_LEAD_MS = 0L

private const val LYRIC_VISUAL_TUNING_OFFSET_MS = 150L

/** Sentinel entry prepended so auto-scroll has headroom above the first line. */
internal val HEAD_LYRICS_ENTRY = LyricsEntry(time = 0L, text = "")

/**
 * A track's lyrics read once for everything the player shows of them - the line in the lyrics pill and the
 * full lyrics it opens into, or the line in the player and the lyrics sheet - so all agree on which line is playing.
 *
 * Synced lyrics start with [HEAD_LYRICS_ENTRY]; plain ones are their lines, untimed.
 */
@Immutable
internal class LyricsTimeline(
    val entries: List<LyricsEntry>,
    val isSynced: Boolean,
    val isWordSynced: Boolean,
) {
    private val leadMs = if (isWordSynced) TTML_LEAD_MS else LRC_LEAD_MS

    /** Where the lyrics are at [positionMs] of the track, moved by the user's [syncOffsetMs]. */
    fun lyricsPositionMs(positionMs: Long, syncOffsetMs: Int): Long = (positionMs + syncOffsetMs).coerceAtLeast(0L)

    /** Where the highlight is drawn at [lyricsPositionMs]: a little ahead, so a line lights as it is sung. */
    fun highlightPositionMs(lyricsPositionMs: Long): Long = lyricsPositionMs + leadMs + LYRIC_VISUAL_TUNING_OFFSET_MS

    /** The line playing at [lyricsPositionMs]. */
    fun lineIndexAt(lyricsPositionMs: Long): Int = findCurrentLineIndex(entries, highlightPositionMs(lyricsPositionMs), 0L)

    companion object {
        /**
         * [lyrics] as a track's file holds them - blank where it holds none, which reads as no lines - each line with its
         * [translation], where the song has one.
         */
        fun parse(lyrics: String, durationMs: Long, translation: Map<String, String> = emptyMap()): LyricsTimeline {
            if (lyrics.isBlank()) return LyricsTimeline(emptyList(), isSynced = false, isWordSynced = false)
            val isTtml = isTtml(lyrics)
            val isSynced = isTtml || isLineSyncedLrc(lyrics)
            val parsed =
                when {
                    isTtml -> parseTtml(lyrics)
                    isSynced -> insertInstrumentalBreaks(parseLyrics(lyrics), durationMs.coerceAtLeast(0L))
                    else -> lyrics.lines().filter { it.isNotBlank() }.map { line -> LyricsEntry(time = -1L, text = line.trim()) }
                }
                    .map { entry -> translation[entry.text]?.let { entry.copy(translatedText = it) } ?: entry }
            val entries = if (parsed.isNotEmpty() && parsed.first().time >= 0) listOf(HEAD_LYRICS_ENTRY) + parsed else parsed
            // Word by word wherever the lines carry their words' times: TTML, and LRC with a time before each word.
            val isWordSynced = isTtml || parsed.any { !it.words.isNullOrEmpty() }
            return LyricsTimeline(entries, isSynced, isWordSynced)
        }
    }
}

/**
 * A track's lyrics as the player has them, read once for all it shows of them: [timeline] null while its file is
 * being read, with no lines where it holds none - [isFinding] while they are looked for on the web.
 */
@Immutable
internal data class TrackLyrics(val timeline: LyricsTimeline?, val isFinding: Boolean)

/**
 * [track]'s lyrics, romanized as the user has it - or translated, where they had them translated. Keyed by the whole track, so they are read again as the library
 * reads it anew.
 */
@Composable
internal fun rememberTrackLyrics(
    track: Track,
    durationMs: Long,
    lyricsViewModel: LyricsViewModel,
): TrackLyrics {
    val lyrics by remember(track) { lyricsViewModel.lyrics(track) }.collectAsStateWithLifecycle(initialValue = null)
    val isFinding by remember(track) { lyricsViewModel.isFindingLyrics(track) }.collectAsStateWithLifecycle(initialValue = false)
    val translation by remember(track) { lyricsViewModel.translation(track) }.collectAsStateWithLifecycle(initialValue = emptyMap())
    val timeline = remember(lyrics, durationMs, translation) { lyrics?.let { LyricsTimeline.parse(it, durationMs, translation) } }
    val romanization = rememberLyricsRomanization(lyricsViewModel)

    LaunchedEffect(timeline, romanization) {
        val entries = timeline?.entries.orEmpty()
        if (!romanization.isEnabled) {
            entries.forEach { entry ->
                if (entry.romanizedTextFlow.value != null) {
                    entry.romanizedTextFlow.value = null
                }
            }
            return@LaunchedEffect
        }

        entries.forEach { entry ->
            // A translated line is shown by its translation instead.
            if (entry.translatedText != null) {
                entry.romanizedTextFlow.value = null
                return@forEach
            }
            val providerRomanized = providedRomanizedTextForEntry(entry, romanization)
            if (providerRomanized != null) {
                if (entry.romanizedTextFlow.value != providerRomanized) {
                    entry.romanizedTextFlow.value = providerRomanized
                }
                return@forEach
            }

            if (!shouldRomanizeLyricsLine(entry.text, romanization)) {
                if (entry.romanizedTextFlow.value != null) {
                    entry.romanizedTextFlow.value = null
                }
                return@forEach
            }

            launch {
                val romanized =
                    try {
                        romanizeLyricsLine(entry.text, romanization)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                entry.romanizedTextFlow.value = romanized
            }
        }
    }

    return TrackLyrics(timeline, isFinding)
}

/** Which languages the user has romanized. */
@Composable
private fun rememberLyricsRomanization(lyricsViewModel: LyricsViewModel): LyricsRomanizationPreferences {
    val romanizeArabic by lyricsViewModel.romanizeArabic.collectAsStateWithLifecycle()
    val romanizeJapanese by lyricsViewModel.romanizeJapanese.collectAsStateWithLifecycle()
    val romanizeKorean by lyricsViewModel.romanizeKorean.collectAsStateWithLifecycle()
    val romanizeChinese by lyricsViewModel.romanizeChinese.collectAsStateWithLifecycle()
    val romanizeHindi by lyricsViewModel.romanizeHindi.collectAsStateWithLifecycle()
    val romanizeOther by lyricsViewModel.romanizeOtherLanguages.collectAsStateWithLifecycle()
    return remember(romanizeArabic, romanizeJapanese, romanizeKorean, romanizeChinese, romanizeHindi, romanizeOther) {
        LyricsRomanizationPreferences(
            romanizeArabic = romanizeArabic,
            romanizeJapanese = romanizeJapanese,
            romanizeKorean = romanizeKorean,
            romanizeChinese = romanizeChinese,
            romanizeHindi = romanizeHindi,
            romanizeOther = romanizeOther,
        )
    }
}
