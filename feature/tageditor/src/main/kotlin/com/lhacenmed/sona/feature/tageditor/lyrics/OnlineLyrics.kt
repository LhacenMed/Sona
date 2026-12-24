package com.lhacenmed.sona.feature.tageditor.lyrics

import com.lhacenmed.sona.core.data.lyrics.LyricsUtils
import com.lhacenmed.sona.feature.tageditor.net.attempt
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch

/** How near a recording's length has to be to the track's for lyrics timed to it to fit - LrcLib's own margin. */
private const val FITTING_DURATION_MARGIN_MS = 2_000L

/**
 * Lyrics one of the [OnlineLyrics] sources found, as a file holds them, which source it was, and the length of
 * the recording they were timed to where the source says - the same song is released at more than one length,
 * and synced lyrics only follow the one they were timed to.
 */
data class FoundLyrics(val lyrics: LyricsText, val source: String, val durationMs: Long?) {

    /**
     * How much longer - or, below zero, shorter - the recording these lyrics were timed to is than a track
     * [trackDurationMs] long; null where the source did not say.
     */
    fun durationDifferenceMs(trackDurationMs: Long): Long? = durationMs?.let { it - trackDurationMs }

    /** Whether these lyrics were timed to a recording as long as a track [trackDurationMs] long. */
    fun fits(trackDurationMs: Long): Boolean =
        durationDifferenceMs(trackDurationMs)?.let { abs(it) <= FITTING_DURATION_MARGIN_MS } == true

    /**
     * Whether these lyrics can be given a track [trackDurationMs] long unasked: plain, or timed to a recording not
     * known to be of another length.
     */
    fun isTrustedFor(trackDurationMs: Long): Boolean = lyrics.timing == LyricsTiming.NONE || durationMs == null || fits(trackDurationMs)
}

/**
 * A song's lyrics from the web - ArchiveTune's `LyricsHelper.getAllLyrics`, over the sources that find a song
 * by its names: every source asked at once, and every set of lyrics each finds handed on the moment it arrives,
 * so the first are on screen while the slowest source is still answering.
 */
internal object OnlineLyrics {
    /**
     * In the order that decides between two alike answers: ArchiveTune's, then syncedlyrics' own - NetEase and
     * Musixmatch, and Genius last, as it has words but never their timing. Adding a source is adding it here.
     */
    private val sources = listOf(
        BetterLyricsSource,
        BetterLyricsPortatoSource,
        YouLyPlusSource,
        LrcLibSource,
        KuGouSource,
        SimpMusicSource,
        UnisonSource,
        NetEaseSource,
        MusixmatchSource,
        GeniusSource,
    )

    val sourceNames: List<String> = sources.map { it.name }

    /** Every set of lyrics any source has for [query], each once, as it is found; the flow ends when all have answered. */
    fun search(query: LyricsQuery): Flow<FoundLyrics> = channelFlow {
        val wellSpaced = ConcurrentLinkedQueue<String>()
        val runTogether = ConcurrentLinkedQueue<Pair<LyricsSource, SourceLyrics>>()
        coroutineScope {
            sources.forEach { source ->
                launch(Dispatchers.IO) {
                    val (unspaced, spaced) = attempt { source.fetchAll(query) }.orEmpty().partition { LyricsUtils.isRunTogether(it.text) }
                    unspaced.forEach { runTogether += source to it }
                    spaced.mapNotNull { foundIn(source, it) }.distinctBy { it.lyrics.text }.forEach {
                        wellSpaced += it.lyrics.text
                        send(it)
                    }
                }
            }
        }
        // Sent with their words run together, they are given the spaces every other source has them with - so they are last.
        runTogether.forEach { (source, found) -> foundIn(source, found, wellSpaced.toList())?.let { send(it) } }
    }.flowOn(Dispatchers.IO)

    /** Lyrics found are words to show: a source's timing with none is nothing found. */
    private fun foundIn(source: LyricsSource, found: SourceLyrics, references: List<String> = emptyList()): FoundLyrics? =
        LyricsText.of(found.text, references)?.takeIf { LyricsUtils.hasMeaningfulLyricsContent(it.text) }?.let { FoundLyrics(it, source.name, found.durationMs) }

    /**
     * The lyrics to give a track [trackDurationMs] long unasked, once every source has answered for [query]: the
     * first in [order] among those that can be trusted to fit it - see [FoundLyrics.isTrustedFor]. Null where none can.
     */
    suspend fun best(query: LyricsQuery, trackDurationMs: Long): FoundLyrics? =
        search(query).toList()
            .filter { it.isTrustedFor(trackDurationMs) }
            .minWithOrNull(order(trackDurationMs))

    /**
     * The order lyrics are offered in, for a track [trackDurationMs] long: word-timed before line-timed before
     * plain, the way ArchiveTune picks; then those timed to a recording of the track's length, before those of
     * an unknown length, before those of another; then the earlier source first.
     */
    fun order(trackDurationMs: Long): Comparator<FoundLyrics> =
        compareBy<FoundLyrics>(
            { it.lyrics.timing.ordinal },
            {
                when {
                    it.fits(trackDurationMs) -> 0
                    it.durationMs == null -> 1
                    else -> 2
                }
            },
            { sourceNames.indexOf(it.source) },
        )
}
