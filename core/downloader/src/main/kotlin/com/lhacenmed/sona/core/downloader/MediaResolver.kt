package com.lhacenmed.sona.core.downloader

import com.lhacenmed.sona.core.common.di.ApplicationScope
import com.lhacenmed.sona.core.downloader.sites.SiteHttp
import com.lhacenmed.sona.core.downloader.sites.SiteReaders
import com.lhacenmed.sona.core.downloader.transfer.transferClient
import com.lhacenmed.sona.core.model.DownloaderPreferences
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import org.json.JSONObject

/** How long NewPipe is given a link before yt-dlp reads it instead - Nezzel's budget. */
private const val NEW_PIPE_BUDGET_MS = 10_000L

/** How long a site's own reader is given a post - its requests' own limit, so a reader is never cut off mid-answer. */
private const val SITE_BUDGET_MS = 20_000L

/** How long NewPipe is given again for a YouTube link yt-dlp could not read: past a first read's warming up. */
private const val NEW_PIPE_RETRY_BUDGET_MS = 30_000L

/** How long a link no site here reads is given to say whether it serves a file - see [FileLinks]. */
private const val FILE_BUDGET_MS = 10_000L

/** How many links NewPipe could not read are remembered, so yt-dlp reads them straight away the next time. */
private const val REMEMBERED_MISSES = 16

/**
 * What every link is read through - looked up as it is typed, and downloaded: NewPipe first, in the app itself, for YouTube -
 * Nezzel's fast path - and yt-dlp for everything it does not read in full.
 *
 * A link read is kept - see [ReadCache] - so reopening it, or downloading it, reads nothing again; a link being read is read
 * once, every caller waiting on the same read; and a link NewPipe could not read goes straight to yt-dlp the next time. Links
 * are known by [linkKeyOf]: the same video, however it was shared, is one link.
 */
@Singleton
class MediaResolver @Inject internal constructor(
    private val newPipe: NewPipeSource,
    private val ytDlp: YtDlp,
    private val cache: ReadCache,
    private val readingArguments: ReadingArguments,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val reading = mutableMapOf<String, Deferred<Extraction>>()
    private val fileClient = OkHttpClient()
    /** The links the app's own readers could not read lately - yt-dlp's, straight away, the next time. */
    private val appMisses = LinkedHashSet<String>()

    /** [url], as it was last read, while that read still holds - from memory alone, so it is answered at once. */
    fun cached(url: String): Extraction? = cache.inMemory(linkKeyOf(url))

    /**
     * Readies the reads to come - the app's own, where they are its to make: what the first link pasted would otherwise wait
     * on is done before it is there.
     */
    fun warmUp(preferences: DownloaderPreferences) {
        if (readsItself(preferences)) scope.launch(Dispatchers.IO) { runCatching { newPipe.warmUp() } }
    }

    /**
     * [url], read - from what is kept where it was read before. Fails as yt-dlp does, or with [DownloaderMissingException] for
     * a link only yt-dlp reads while the downloader is not here. [headers] are what the browser it was found in sent for it - see
     * `DownloadOptions.requestHeaders`.
     */
    suspend fun resolve(url: String, preferences: DownloaderPreferences, headers: Map<String, String> = emptyMap()): Extraction {
        val key = linkKeyOf(url)
        cache.inMemory(key)?.let { return it }
        val read = synchronized(reading) {
            reading.getOrPut(key) {
                // In the app's scope: one caller leaving does not stop the read the others wait on.
                scope.async(Dispatchers.IO) {
                    try {
                        cache.get(key) ?: read(key, preferences, headers).also { cache.put(key, it) }
                    } finally {
                        synchronized(reading) { reading -= key }
                    }
                }
            }
        }
        return read.await()
    }

    /**
     * [url], read as it is downloaded: [resolve]'s read, completed with all yt-dlp's would hold - see [Extraction.isComplete] -
     * so yt-dlp is handed it, and does not read the link again.
     */
    suspend fun resolveForDownload(url: String, preferences: DownloaderPreferences, headers: Map<String, String> = emptyMap()): Extraction {
        val extraction = resolve(url, preferences, headers)
        if (extraction.isComplete) return extraction
        return withContext(Dispatchers.IO) { extractionOf(newPipe.complete(extraction.json), isComplete = true).also { cache.put(linkKeyOf(url), it) } }
    }

    /**
     * Through a proxy, links are yt-dlp's to read: the app's own readers go straight to the site. Signed in, they are read by
     * the app first all the same: what signing in is for - what a site keeps from no one in particular - is what they fail on,
     * and such a link goes on to yt-dlp, signed in.
     */
    private fun readsItself(preferences: DownloaderPreferences) = preferences.activeProxy == null

    /** Lets [url]'s read go - one whose streams were found to work no longer. */
    fun forget(url: String) {
        cache.remove(linkKeyOf(url))
    }

    /**
     * What [url]'s video's details are now - when it was published, how often watched, liked, commented on, shared, as
     * [VIDEO_STATS_FIELDS] names them - read the surest way there is for it: a YouTube video's from its watch page's own data,
     * which needs neither its player, refused to whatever YouTube takes for a bot, nor its streams - see [YouTubeDetails]; a
     * post of one of [SiteReaders] by its own reader, afresh; and anything else - or where those fail - as a download reads
     * it, afresh. Through the proxy where one is set, as every read is. Throws, saying why, where none of them could.
     */
    suspend fun readDetails(url: String, preferences: DownloaderPreferences): String = withContext(Dispatchers.IO) {
        val failures = mutableListOf<Throwable>()
        fun counted(json: String?): String? = json?.takeIf { EmbeddedExtras.statsOf(JSONObject(it))?.hasCounts == true }
        YouTubeDetails.watchUrlOf(url)?.let { watchUrl ->
            runCatching { YouTubeDetails.read(watchUrl, preferences.transferClient(fileClient)) }
                .onSuccess { return@withContext it }.onFailure(failures::add)
        }
        if (readsItself(preferences)) {
            SiteReaders.readerFor(url)?.let { reader ->
                runCatching { counted(reader.read(url, SiteHttp())?.let { mediaInfoOf(JSONObject(it)).statsJson }) ?: error("$url's page held none of its details") }
                    .onSuccess { return@withContext it }.onFailure(failures::add)
            }
        }
        runCatching { counted(readAgain(url, preferences).info.statsJson) ?: error("$url's read held none of its details") }
            .onSuccess { return@withContext it }.onFailure(failures::add)
        throw IOException(failures.joinToString("; ") { it.message ?: it.javaClass.simpleName }, failures.lastOrNull())
    }

    /**
     * The picture whoever published [url]'s video goes by, as large as its site keeps it: the one on their own page, else the one
     * its read holds. Null where neither has one. Throws where the link could not be read, as [resolve] does.
     */
    suspend fun publisherPicture(url: String, preferences: DownloaderPreferences): String? = withContext(Dispatchers.IO) {
        var info = resolve(url, preferences).info
        // Read before what tells its publisher was kept of a read.
        if (info.uploaderUrl == null && info.uploaderPicture == null && hasAppReader(url)) info = readAgain(url, preferences).info
        val onPage = info.uploaderUrl?.takeIf { readsItself(preferences) }?.let { page ->
            if (newPipe.accepts(page)) newPipe.channelPicture(page) else PublisherPictures.on(page, SiteHttp())
        }
        (onPage ?: info.uploaderPicture)?.let(PublisherPictures::largest)
    }

    /**
     * [url] read afresh, as it is downloaded - see [resolveForDownload]: nothing kept of an earlier read, and the app's own
     * readers tried again even where they missed it once - with [headers], as it was read first. What a video's details are read
     * again with: they change.
     *
     * In place of a [refused] read - one whose streams its site would not serve - it is read the other way first: a reader refused
     * once is as likely refused again, however fresh its read. Refused as the app's own, it is yt-dlp's to read from here on;
     * refused as yt-dlp's, the app's own.
     */
    suspend fun readAgain(
        url: String,
        preferences: DownloaderPreferences,
        headers: Map<String, String> = emptyMap(),
        refused: Extraction? = null,
    ): Extraction {
        val key = linkKeyOf(url)
        cache.remove(key)
        if (refused != null) newPipe.forgetVisitor()
        if (refused != null && !refused.isYtDlps && hasAppReader(key)) rememberMiss(key) else synchronized(appMisses) { appMisses -= key }
        return resolveForDownload(url, preferences, headers)
    }

    /**
     * [url] read the fastest way there is: by NewPipe for YouTube, by its site's own reader for a post of one of [SiteReaders],
     * each within its budget; a link of no site here, as the file it serves where it serves one - see [FileLinks] - asked
     * through the proxy as yt-dlp would ask; and by yt-dlp for everything else.
     */
    private suspend fun read(url: String, preferences: DownloaderPreferences, headers: Map<String, String>): Extraction {
        val isAppsToRead = readsItself(preferences) && hasAppReader(url)
        val isKnownMiss = synchronized(appMisses) { url in appMisses }
        if (isAppsToRead && !isKnownMiss) {
            readByApp(url, NEW_PIPE_BUDGET_MS)?.let { return it }
            rememberMiss(url)
        }
        if (!hasAppReader(url)) {
            readWithin(FILE_BUDGET_MS) { FileLinks.read(url, preferences.transferClient(fileClient), headers) }?.let { return extractionOf(it, isComplete = true) }
        }
        return try {
            extractionOf(ytDlp.infoJson(url, preferences, readingArguments.forLink(url) + headerArguments(headers)).toString(), isComplete = true)
        } catch (e: Exception) {
            // yt-dlp asks YouTube as its website's player does, which YouTube refuses whatever it takes for a bot - "Sign in to
            // confirm you're not a bot", signed in or not. NewPipe asks as YouTube's own apps do, which it lets by: given the
            // time a slow first read takes, it reads what yt-dlp could not, so the download goes on from its read. A reader passed
            // over just now is asked too: it may read what yt-dlp cannot, or is not here to.
            val isAppsAfterAll = when (e) {
                is YtDlpException -> isKnownMiss || newPipe.accepts(url)
                is DownloaderMissingException -> isKnownMiss
                else -> false
            }
            if (!isAppsToRead || !isAppsAfterAll) throw e
            readByApp(url, NEW_PIPE_RETRY_BUDGET_MS) ?: throw e
        }
    }

    /** Whether one of the app's own readers reads [url]'s site. */
    private fun hasAppReader(url: String): Boolean = newPipe.accepts(url) || SiteReaders.readerFor(url) != null

    /** [url] read by the app's own reader of its site, NewPipe given [newPipeBudgetMs] - null where it could not. */
    private suspend fun readByApp(url: String, newPipeBudgetMs: Long): Extraction? = when {
        newPipe.accepts(url) -> readWithin(newPipeBudgetMs) { newPipe.read(url) }?.let { extractionOf(it, isComplete = false) }
        else -> SiteReaders.readerFor(url)?.let { reader ->
            // Its own requests, its own budget: one read's never spends another's.
            readWithin(SITE_BUDGET_MS) { reader.read(url, SiteHttp()) }?.let { extractionOf(it, isComplete = true) }
        }
    }

    private fun rememberMiss(url: String) {
        synchronized(appMisses) {
            appMisses += url
            if (appMisses.size > REMEMBERED_MISSES) appMisses.remove(appMisses.first())
        }
    }

    /**
     * What [read] answers within [budgetMs] - null past it, or where it fails. Not a child of the caller: a reader may not stop
     * when asked, and must not hold yt-dlp up once out of time.
     */
    private suspend fun readWithin(budgetMs: Long, read: () -> String?): String? {
        val reading = scope.async(Dispatchers.IO) { runCatching(read).getOrNull() }
        return withTimeoutOrNull(budgetMs.milliseconds) { reading.await() } ?: run {
            reading.cancel()
            null
        }
    }
}
