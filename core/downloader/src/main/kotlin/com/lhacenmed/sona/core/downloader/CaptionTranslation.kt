package com.lhacenmed.sona.core.downloader

import com.lhacenmed.sona.core.common.coroutines.runSuspendCatching
import java.io.File
import java.net.URI
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/** How a caption translated by Sona is picked: "fr@en", French translated from the captions "en" names. */
private const val TRANSLATED_FROM = '@'

/** A line of captions: from [startMs] to [endMs], saying [text]. */
data class CaptionLine(val startMs: Long, val endMs: Long, val text: String)

/** The code that picks [language] translated from the captions [from] names - see [CaptionTranslation]. */
fun translatedCaptionCode(language: String, from: String): String = "$language$TRANSLATED_FROM$from"

/** The language a picked caption [code] is in - its own, or the one it is translated into. */
fun captionLanguageOf(code: String): String = code.substringBefore(TRANSLATED_FROM)

/** The captions a picked caption [code] is translated from - null for one not translated. */
internal fun translationSourceOf(code: String): String? = code.substringAfter(TRANSLATED_FROM, "").ifEmpty { null }

/**
 * Captions translated by Sona into another language, from the video's own - YouTube refuses its own translations to every
 * reader now. Picked as [translatedCaptionCode]; made before yt-dlp downloads, from the read it is handed: each source's text
 * fetched, translated by [TextTranslator] - a whole file in a request or two - and written as a caption file
 * the read then lists under its language, so yt-dlp embeds it as it embeds any other.
 */
internal object CaptionTranslation {
    private val client by lazy { OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS).build() }

    /**
     * [picked], with each translation among them made into [folder] and listed in [read] under its language - its code then
     * that language's. A translation that cannot be made, or one with no read to list it in, is left out.
     */
    suspend fun make(read: JSONObject?, picked: List<String>, folder: File): List<String> = withContext(Dispatchers.IO) {
        picked.mapNotNull { code ->
            val from = translationSourceOf(code) ?: return@mapNotNull code
            val language = captionLanguageOf(code)
            val lines = read?.let { runSuspendCatching { translate(it, from, language) }.getOrNull() } ?: return@mapNotNull null
            read.listMadeCaptions(language, lines, folder)
        }
    }

    /** The captions [from] names in [read], translated into [language] - null where it has none. */
    private suspend fun translate(read: JSONObject, from: String, language: String): List<CaptionLine>? {
        val lines = linesOf(read, from) ?: return null
        val texts = TextTranslator.translate(lines.map { it.text }, language) ?: return null
        return lines.zip(texts) { line, text -> line.copy(text = text) }
    }

    /** The lines of the captions [code] names in [read] - people's, else its site's - null where it has none, or they cannot be fetched. */
    fun linesOf(read: JSONObject, code: String): List<CaptionLine>? {
        val formats = (read.optJSONObject("subtitles")?.optJSONArray(code) ?: read.optJSONObject("automatic_captions")?.optJSONArray(code)) ?: return null
        val url = formats.objects().firstNotNullOfOrNull { it.stringOrNull("url") } ?: return null
        return runCatching { linesOf(url) }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    /**
     * The lines of the captions at [url] - YouTube's asked for in its own first form, sentence by sentence, which its
     * speech's captions in WebVTT roll over line by line.
     */
    private fun linesOf(url: String): List<CaptionLine>? {
        // Captions Sona made itself - transcribed from the speech - are a file of its own, in SubRip, which reads as WebVTT does.
        if (url.startsWith("file:")) return vttLinesOf(File(URI(url)).readText())
        val youTube = url.toHttpUrlOrNull()?.takeIf { it.encodedPath == "/api/timedtext" }
        val address = youTube?.newBuilder()?.removeAllQueryParameters("fmt")?.build()?.toString() ?: url
        val text = client.newCall(Request.Builder().url(address).build()).execute().use { if (it.isSuccessful) it.body?.string() else null } ?: return null
        return if (youTube != null) sentencesOf(text) else vttLinesOf(text)
    }
}

/**
 * [lines], captions Sona made in [language], written into [folder] as SubRip and listed in this read as a file of its own - so
 * yt-dlp embeds or saves them as any other. Listed under [language], or beside the video's own in it. The code that picks them.
 */
internal fun JSONObject.listMadeCaptions(language: String, lines: List<CaptionLine>, folder: File): String {
    val subtitles = optJSONObject("subtitles") ?: JSONObject().also { put("subtitles", it) }
    val taken = subtitles.has(language) || optJSONObject("automatic_captions")?.has(language) == true
    val code = if (taken) "$language-sona" else language
    val file = File(folder.apply { mkdirs() }, "${optString("id")}.$code.srt").apply { writeText(srtOf(lines)) }
    subtitles.put(code, JSONArray().put(JSONObject().put("ext", "srt").put("url", file.toURI().toString())))
    return code
}

/** YouTube's captions as sentences: `<text start="1.5" dur="2.1">…</text>`. */
internal fun sentencesOf(xml: String): List<CaptionLine> =
    Regex("""<text start="([\d.]+)"(?: dur="([\d.]+)")?[^>]*>(.*?)</text>""", RegexOption.DOT_MATCHES_ALL).findAll(xml).mapNotNull { match ->
        val start = (match.groupValues[1].toDouble() * 1000).toLong()
        val length = ((match.groupValues[2].toDoubleOrNull() ?: 0.0) * 1000).toLong()
        val text = unescaped(match.groupValues[3]).replace('\n', ' ').trim()
        CaptionLine(start, start + length, text).takeIf { text.isNotEmpty() }
    }.toList()

/** WebVTT's lines: each cue's times and its text, its tags left out. */
internal fun vttLinesOf(vtt: String): List<CaptionLine> =
    vtt.replace("\r\n", "\n").split(Regex("\n{2,}")).mapNotNull { block ->
        val lines = block.lines()
        val timing = lines.indexOfFirst { "-->" in it }.takeIf { it >= 0 } ?: return@mapNotNull null
        val (start, end) = lines[timing].split("-->").map { millisOf(it.trim().substringBefore(' ')) ?: return@mapNotNull null }
        val text = lines.drop(timing + 1).joinToString(" ") { unescaped(it.replace(Regex("<[^>]+>"), "")).trim() }.trim()
        CaptionLine(start, end, text).takeIf { text.isNotEmpty() }
    }

/** "01:02:03.456", or "02:03.456", in milliseconds. */
private fun millisOf(time: String): Long? {
    val parts = time.replace(',', '.').split(':')
    val seconds = parts.lastOrNull()?.toDoubleOrNull() ?: return null
    return (parts.dropLast(1).fold(0L) { total, part -> total * 60 + (part.toLongOrNull() ?: return null) } * 60_000) + (seconds * 1000).toLong()
}

private fun unescaped(text: String): String =
    text.replace("&amp;#39;", "'").replace("&#39;", "'").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")

/** [lines] as SubRip - how Sona writes every caption file it makes. */
fun srtOf(lines: List<CaptionLine>): String = lines.mapIndexed { index, line ->
    "${index + 1}\n${srtTime(line.startMs)} --> ${srtTime(line.endMs)}\n${line.text}\n"
}.joinToString("\n")

// In ASCII digits whatever the app's language: an Arabic locale would write ones no player reads.
private fun srtTime(ms: Long) = "%02d:%02d:%02d,%03d".format(Locale.ROOT, ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000)
