package com.lhacenmed.sona.core.downloader

import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray

/** The most text one translation request carries - well within what the endpoint takes. */
private const val MAX_BATCH_CHARS = 4_000

/** Chrome's own translator's endpoint: it answers each text sent apart - see [translationsOf]. */
private val TranslateUrl = "https://translate.googleapis.com/translate_a/t?client=dict-chrome-ex&sl=auto".toHttpUrl()

/** How long a refused request waits before it is asked again. */
private const val RETRY_DELAY_MS = 1_500L

/** How many requests are under way at once: a film's subtitles go in a few at a time, rather than one after another. */
private const val CONCURRENT_REQUESTS = 4

/**
 * The one translator in Sona - of captions made as a video downloads, a video's subtitles, a song's lyrics - by Google
 * Translate's free endpoint, the language each text is in told by the endpoint itself.
 *
 * Every line of every text is translated on its own, so a text's line breaks are kept; a line said again is asked for
 * once, and blank ones are left as they are. Lines go many to a request, several requests at once.
 */
object TextTranslator {
    private val client by lazy { OkHttpClient.Builder().callTimeout(30, TimeUnit.SECONDS).build() }

    /**
     * [texts] in [language] - a language code, "fr" - each where it was, line for line: or null where they cannot be
     * translated, offline or refused, rather than some of them.
     */
    suspend fun translate(texts: List<String>, language: String): List<String>? = withContext(Dispatchers.IO) {
        val lines = texts.flatMap { it.lines() }.map(String::trim).filter(String::isNotEmpty).distinct()
        val translations = translateLines(lines, language)?.let { lines.zip(it).toMap() } ?: return@withContext null
        texts.map { text -> text.lines().joinToString("\n") { line -> translations[line.trim()] ?: line } }
    }

    /** [lines] in [language], in their order - null where a request fails. */
    private suspend fun translateLines(lines: List<String>, language: String): List<String>? = coroutineScope {
        val requests = Semaphore(CONCURRENT_REQUESTS)
        lines.chunkedByLength()
            .map { batch -> async { requests.withPermit { translated(batch, language) } } }
            .awaitAll()
            .flatMap { it ?: return@coroutineScope null }
    }

    /**
     * [lines] translated into [language] - one request for them all, each line its own text, so each comes back apart however
     * it is translated; null where the endpoint fails. A refusal - too many asked at once - is asked again, once, a moment later.
     */
    private suspend fun translated(lines: List<String>, language: String): List<String>? {
        val url = TranslateUrl.newBuilder().addQueryParameter("tl", language).build()
        val body = FormBody.Builder().apply { lines.forEach { add("q", it) } }.build()
        repeat(2) { attempt ->
            if (attempt > 0) delay(RETRY_DELAY_MS.milliseconds)
            val answer = runCatching {
                client.newCall(Request.Builder().url(url).post(body).build()).execute().use { if (it.isSuccessful) it.body?.string() else null }
            }.getOrNull()
            if (answer != null) return translationsOf(answer, lines.size)
        }
        return null
    }

    private fun List<String>.chunkedByLength(): List<List<String>> = fold(mutableListOf(mutableListOf<String>())) { batches, line ->
        if (batches.last().isNotEmpty() && batches.last().sumOf { it.length + 1 } + line.length > MAX_BATCH_CHARS) batches += mutableListOf<String>()
        batches.last() += line
        batches
    }
}

/**
 * The [count] texts translated in the endpoint's [answer], in the order sent: each `["texto", "en"]` - with the language it was
 * told to be in - or a bare `"texto"` where it was told the language. Null where the answer is not that, or not of them all.
 */
internal fun translationsOf(answer: String, count: Int): List<String>? = runCatching {
    val texts = JSONArray(answer)
    if (texts.length() != count) return null
    List(count) { texts.optJSONArray(it)?.getString(0) ?: texts.getString(it) }
}.getOrNull()
