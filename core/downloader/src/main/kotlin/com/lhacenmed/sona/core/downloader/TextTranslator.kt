package com.lhacenmed.sona.core.downloader

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray

/** The most text one translation request carries - well within what the endpoint takes. */
private const val MaxBatchChars = 4_000

/** How many requests are under way at once: a film's subtitles go in a few at a time, rather than one after another. */
private const val ConcurrentRequests = 4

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
        val requests = Semaphore(ConcurrentRequests)
        lines.chunkedByLength()
            .map { batch -> async { requests.withPermit { translated(batch, language) } } }
            .awaitAll()
            .flatMap { it ?: return@coroutineScope null }
    }

    /** [lines] translated into [language] - one request for them all, each line kept apart; null where the endpoint fails. */
    private fun translated(lines: List<String>, language: String): List<String>? {
        val request = Request.Builder()
            .url("https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&dt=t&tl=$language")
            .post(FormBody.Builder().add("q", lines.joinToString("\n")).build())
            .build()
        val answer = runCatching {
            client.newCall(request).execute().use { if (it.isSuccessful) it.body?.string() else null }
        }.getOrNull() ?: return null
        val texts = runCatching {
            JSONArray(answer).optJSONArray(0)?.let { parts -> (0 until parts.length()).joinToString("") { parts.optJSONArray(it)?.optString(0).orEmpty() } }
        }.getOrNull()?.split('\n')?.map(String::trim) ?: return null
        // A line the endpoint ran into the next is asked for again, alone.
        if (texts.size != lines.size) return lines.map { line -> if (lines.size == 1) return null else translated(listOf(line), language)?.single() ?: return null }
        return texts
    }

    private fun List<String>.chunkedByLength(): List<List<String>> = fold(mutableListOf(mutableListOf<String>())) { batches, line ->
        if (batches.last().isNotEmpty() && batches.last().sumOf { it.length + 1 } + line.length > MaxBatchChars) batches += mutableListOf<String>()
        batches.last() += line
        batches
    }
}
