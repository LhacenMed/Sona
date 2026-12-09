package com.lhacenmed.sona.feature.tageditor.lyrics

import android.content.Context
import com.lhacenmed.sona.core.common.di.ApplicationScope
import com.lhacenmed.sona.core.data.lyrics.LyricsTranslations
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.dialog.displayLanguageName
import com.lhacenmed.sona.core.designsystem.component.toast
import com.lhacenmed.sona.core.downloader.TextTranslator
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Each of [lines] - a song's lyrics, line by line - to its words in [language] by [translate], every line once. Null where
 * there are none, or they cannot be translated.
 */
internal suspend fun translatedLines(
    lines: List<String>,
    language: String,
    translate: suspend (texts: List<String>, language: String) -> List<String>? = TextTranslator::translate,
): Map<String, String>? {
    val texts = lines.filter(String::isNotBlank).distinct().ifEmpty { return null }
    val translated = translate(texts, language)?.takeIf { it.size == texts.size } ?: return null
    return texts.zip(translated).toMap()
}

/** Translates songs' lyrics into [LyricsTranslations], whichever screen asked - see [translate]. */
@Singleton
class LyricsTranslator @Inject constructor(
    @ApplicationContext private val context: Context,
    private val translations: LyricsTranslations,
    @ApplicationScope private val scope: CoroutineScope,
) {
    /**
     * Keeps the song [trackId]'s [lines] in [language] - see [translatedLines] - in place of any translation it had, its file
     * left as it is. Said as it starts, and said where it cannot be done.
     */
    fun translate(trackId: Long, lines: List<String>, language: String) {
        scope.launch {
            context.toast(context.getString(DesignR.string.translate_translating, displayLanguageName(language)))
            val translation = try {
                translatedLines(lines, language)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Exception) {
                null
            }
            if (translation != null) translations.write(trackId, translation) else context.toast(DesignR.string.translate_failed)
        }
    }

    fun remove(trackId: Long) {
        scope.launch { translations.remove(trackId) }
    }
}
