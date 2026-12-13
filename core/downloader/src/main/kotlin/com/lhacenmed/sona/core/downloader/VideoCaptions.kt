package com.lhacenmed.sona.core.downloader

import android.util.Log
import com.lhacenmed.sona.core.model.DownloaderPreferences
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val LOG_TAG = "VideoCaptions"

/**
 * A video's captions in a language, for one already saved - got the way its download would get them, the video's page read
 * as it was then: see [inLanguage].
 */
@Singleton
class VideoCaptions @Inject internal constructor(
    private val resolver: MediaResolver,
    private val usage: TranscriptionUsage,
) {
    /**
     * The captions of a video in [language] - a language code, "fr" - every line at its time: the first of
     * 1. its page's own in [language] - [url], where it came from one - people's, else those its site made from the speech;
     * 2. its own subtitles - [own], read where it is kept - translated;
     * 3. its page's own in another language, translated;
     * 4. with none of its own anywhere, its speech transcribed by the user's keys - see [CaptionTranscription] - translated
     *    where it is spoken in another.
     *
     * Null where none can be had: offline, or with nothing to make them from.
     */
    suspend fun inLanguage(
        url: String?,
        language: String,
        preferences: DownloaderPreferences,
        own: suspend () -> List<CaptionLine>?,
    ): List<CaptionLine>? = withContext(Dispatchers.IO) {
        val extraction = url?.let { readOf(it, preferences) }
        val read = extraction?.let { JSONObject(it.json) }
        val groups = extraction?.info?.captionGroups
        firstCaptionsIn(
            language = language,
            pageCodes = groups?.let { it.made + it.spoken }.orEmpty(),
            translationSource = groups?.translationSource,
            pageLines = { code -> read?.let { CaptionTranslation.linesOf(it, code) } },
            own = own,
            translate = { lines -> translated(lines, language) },
            transcribe = read?.let { json -> { CaptionTranscription.transcribe(json, preferences, usage) { Log.i(LOG_TAG, it) } } },
        )
    }

    /** [url] read - null where it cannot be: offline, or a link the site no longer serves. */
    private suspend fun readOf(url: String, preferences: DownloaderPreferences): Extraction? = try {
        resolver.resolve(url, preferences)
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (e: Exception) {
        Log.w(LOG_TAG, "Couldn't read $url for its captions", e)
        null
    }

    private suspend fun translated(lines: List<CaptionLine>, language: String): List<CaptionLine>? =
        TextTranslator.translate(lines.map { it.text }, language)?.let { texts -> lines.zip(texts) { line, text -> line.copy(text = text) } }
}

/**
 * The order [VideoCaptions.inLanguage] gets captions in [language] by: [pageCodes], the page's own, in it; [own] translated;
 * the page's own in [translationSource], translated; then - with none of its own anywhere - [transcribe]'s, translated where
 * spoken in another language.
 */
internal suspend fun firstCaptionsIn(
    language: String,
    pageCodes: List<String>,
    translationSource: String?,
    pageLines: (code: String) -> List<CaptionLine>?,
    own: suspend () -> List<CaptionLine>?,
    translate: suspend (List<CaptionLine>) -> List<CaptionLine>?,
    transcribe: (suspend () -> Transcript?)?,
): List<CaptionLine>? {
    (pageCodes.firstOrNull { comparable(it) == comparable(language) } ?: pageCodes.firstOrNull { isInLanguage(it, language) })
        ?.let(pageLines)?.let { return it }
    val ownLines = own()?.takeIf { it.isNotEmpty() }
    ownLines?.let { translate(it) }?.let { return it }
    translationSource?.let(pageLines)?.let { translate(it) }?.let { return it }
    if (ownLines != null || pageCodes.isNotEmpty()) return null
    val transcript = transcribe?.invoke() ?: return null
    return if (isInLanguage(transcript.language, language)) transcript.lines else translate(transcript.lines)
}
