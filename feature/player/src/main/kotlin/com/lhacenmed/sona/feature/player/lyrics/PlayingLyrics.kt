package com.lhacenmed.sona.feature.player.lyrics

import com.lhacenmed.sona.core.data.LibraryRepository
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.feature.tageditor.TrackTagsRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** Where a song's lyrics are: the line sung now - a note where only music plays, null for a song with none - and the one after. */
data class LyricsLines(val current: String?, val next: String?)

/** The lyrics of the song playing for what shows them outside the player - the home screen's widget - timed as the player's are. */
@Singleton
class PlayingLyrics @Inject constructor(
    private val trackTagsRepository: TrackTagsRepository,
    private val libraryRepository: LibraryRepository,
) {
    /** The lines [track] is at as it plays through [positionMs]. */
    fun linesOf(track: Track, positionMs: Flow<Long>): Flow<LyricsLines> = combine(
        trackTagsRepository.lyrics(track).map { LyricsTimeline.parse(it, track.durationMs) },
        libraryRepository.lyricsOffsetsMs.map { it[track.id] ?: 0 },
        positionMs,
    ) { timeline, offsetMs, position -> timeline.linesAt(timeline.lyricsPositionMs(position, offsetMs)) }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
}

private const val MUSIC_NOTE = "\u266A"

internal fun LyricsTimeline.linesAt(lyricsPositionMs: Long): LyricsLines {
    val index = if (isSynced) lineIndexAt(lyricsPositionMs) else 0
    fun wordsAt(at: Int): String? = entries.getOrNull(at)?.takeUnless { it.isInstrumental }?.text?.takeIf { it.isNotBlank() }
    return LyricsLines(
        current = if (entries.isEmpty()) null else wordsAt(index) ?: MUSIC_NOTE,
        next = (index + 1..entries.lastIndex).firstNotNullOfOrNull(::wordsAt),
    )
}
