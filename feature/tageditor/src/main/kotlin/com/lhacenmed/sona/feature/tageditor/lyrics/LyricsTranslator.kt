package com.lhacenmed.sona.feature.tageditor.lyrics

import android.content.Context
import com.lhacenmed.sona.core.common.di.ApplicationScope
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.dialog.displayLanguageName
import com.lhacenmed.sona.core.designsystem.component.toast
import com.lhacenmed.sona.core.downloader.TextTranslator
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.feature.tageditor.TrackTagsRepository
import com.lhacenmed.sona.feature.tageditor.lyricseditor.lyricsLinesOf
import com.lhacenmed.sona.feature.tageditor.lyricseditor.lyricsTextOf
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * [lyrics] - as a file holds them, in any form - with every line's words in [language] by [translate], at the line's own
 * time: read and written as the lyrics editor reads and writes them, so they follow the song as before. Words timed one
 * by one keep their line's time, as the editor keeps it. Null where there are no lyrics, or they cannot be translated.
 */
internal suspend fun translatedLyrics(
    lyrics: String,
    language: String,
    translate: suspend (texts: List<String>, language: String) -> List<String>? = TextTranslator::translate,
): String? {
    var nextId = 0L
    val lines = lyricsLinesOf(lyrics) { nextId++ } ?: return null
    val texts = translate(lines.map { it.text }, language) ?: return null
    return lyricsTextOf(lines.zip(texts) { line, text -> line.copy(text = text) })
}

/** Translates songs' lyrics in their files, whichever screen asked - see [translate]. */
@Singleton
class LyricsTranslator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val trackTagsRepository: TrackTagsRepository,
    @ApplicationScope private val scope: CoroutineScope,
) {
    /**
     * Writes [track]'s lyrics into its file in [language], in place of its own - see [translatedLyrics] - once Sona may change
     * the file: see `rememberFileChangeRequest`. Said as it starts, and said where it cannot be done; done, the lyrics on
     * screen are read again from the file, as every change to it is.
     */
    fun translate(track: Track, language: String) {
        scope.launch {
            context.toast(context.getString(DesignR.string.translate_translating, displayLanguageName(language)))
            val isWritten = try {
                translatedLyrics(trackTagsRepository.readLyrics(track), language)?.also { trackTagsRepository.saveLyrics(track, it) } != null
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                false
            }
            if (!isWritten) context.toast(DesignR.string.translate_failed)
        }
    }
}
