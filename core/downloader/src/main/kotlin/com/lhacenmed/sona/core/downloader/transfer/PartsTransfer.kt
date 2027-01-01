package com.lhacenmed.sona.core.downloader.transfer

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Throttler
import okio.buffer

/** How many connections a download begins with, how many more it tries at a time, and the most it opens. */
internal const val FIRST_CONNECTIONS = 8
private const val MORE_CONNECTIONS = 8
internal const val MAX_CONNECTIONS = 32

/** How often a download says how far it is. */
internal const val REPORT_EVERY_MS = 500L

/** How many reports a number of connections is judged over: the first few while they are still being made, then the rest. */
private const val REPORTS_JUDGED = 6
private const val REPORTS_SETTLING = 2

/** How much faster more connections must make a download for more still to be worth trying. */
private const val WORTHWHILE_GAIN = 1.1

/** What every connection of every download waits on the network in, kept apart from the threads the rest of the app reads with. */
internal val TransferDispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(4 * MAX_CONNECTIONS)

/** A file served differently than it was as its download began: changed, or no longer served in ranges. */
internal class FileChangedException : IOException("The file changed on its site")

/** A file served in ranges: where, asked for with which headers, how large it is, and what tells it from a changed one - see [validatorOf]. */
internal class RangedFile(val url: String, val headers: Map<String, String>, val totalBytes: Long, val validator: String?)

/**
 * How many connections a file is fetched over: more for as long as more make it faster. A site that holds each connection to a
 * speed is so fetched from as fast as the line goes; one that fills the line by itself is asked for no more than it began with.
 */
internal class ConnectionGrowth {
    var count = FIRST_CONNECTIONS
        private set

    private val speeds = mutableListOf<Long>()
    private var fastest = 0.0
    private var isSettled = false

    /** Takes in how fast the file came since the last report. */
    fun measured(bytesPerSecond: Long) {
        if (isSettled) return
        speeds += bytesPerSecond
        if (speeds.size < REPORTS_JUDGED) return
        val speed = speeds.drop(REPORTS_SETTLING).average()
        speeds.clear()
        if (speed > fastest * WORTHWHILE_GAIN && count < MAX_CONNECTIONS) count += MORE_CONNECTIONS else isSettled = true
        fastest = maxOf(fastest, speed)
    }
}

/**
 * Fetches [parts] of [file] into [channel], each at its place, over as many connections as make it faster - see
 * [ConnectionGrowth]. A connection cut off with some of its part fetched takes up another; one that fetched nothing - a site
 * takes no more of them - leaves its part to the others, and the whole fails only where they could not finish it. How many
 * bytes a second came is told to [onReport] every [REPORT_EVERY_MS].
 */
internal suspend fun OkHttpClient.fetchParts(file: RangedFile, parts: FileParts, channel: FileChannel, throttler: Throttler?, onReport: (bytesPerSecond: Long) -> Unit) {
    val failure = AtomicReference<IOException>()
    val calls = ConcurrentHashMap.newKeySet<Call>()

    suspend fun fetchUntilDone() {
        var part = parts.next(done = null)
        while (part != null) {
            val startedAt = part.current
            try {
                fetchPart(file, parts, part, channel, throttler, calls)
            } catch (e: FileChangedException) {
                throw e
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                failure.set(e)
                if (part.current == startedAt) return parts.release(part)
            }
            part = parts.next(done = part)
        }
    }

    coroutineScope {
        val growth = ConnectionGrowth()
        val connections = mutableListOf<Job>()
        var reportedAt = System.nanoTime()
        var reportedBytes = parts.doneBytes
        try {
            while (true) {
                repeat(growth.count - connections.size) { connections += launch(TransferDispatcher) { fetchUntilDone() } }
                if (withTimeoutOrNull(REPORT_EVERY_MS.milliseconds) { connections.joinAll() } != null) break
                val now = System.nanoTime()
                val done = parts.doneBytes
                val speed = (done - reportedBytes) * 1_000_000_000 / (now - reportedAt).coerceAtLeast(1)
                reportedAt = now
                reportedBytes = done
                onReport(speed)
                // One already gone was refused, or found nothing left to fetch: no more would be let in, or needed.
                if (connections.none(Job::isCompleted)) growth.measured(speed)
            }
        } finally {
            // Stopped, a connection waiting on the network would otherwise hold it up until that answers.
            calls.forEach(Call::cancel)
        }
    }
    if (!parts.isComplete) throw checkNotNull(failure.get())
}

/**
 * Fetches [part] until it is whole - or until another connection has taken the rest of it. The answer must be the range asked
 * for, of this very file - see [continuesPart] - or the file is taken to have changed.
 */
private suspend fun OkHttpClient.fetchPart(file: RangedFile, parts: FileParts, part: FilePart, channel: FileChannel, throttler: Throttler?, calls: MutableSet<Call>) {
    val buffer = ByteArray(64 * 1024)
    while (!part.isComplete) {
        val offset = part.current
        val request = Request.Builder().url(file.url)
            .apply { file.headers.forEach { (name, value) -> header(name, value) } }
            .header("Range", "bytes=$offset-${part.to}")
            .apply { file.validator?.let { header("If-Range", it) } }
            .build()
        val call = newCall(request)
        calls += call
        try {
            // Told apart from one stopped before it was known of here.
            currentCoroutineContext().ensureActive()
            call.execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP Error ${response.code}")
                if (!continuesPart(response.code, contentRangeOf(response.header("Content-Range")), offset, file.totalBytes)) throw FileChangedException()
                val body = checkNotNull(response.body).source().let { source -> throttler?.source(source)?.buffer() ?: source }
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val allowed = parts.claim(part, buffer.size.toLong())
                    if (allowed <= 0) break
                    val read = body.read(buffer, 0, minOf(buffer.size.toLong(), allowed).toInt())
                    if (read < 0) break
                    var written = 0
                    while (written < read) written += channel.write(ByteBuffer.wrap(buffer, written, read - written), part.current + written)
                    part.current += read
                }
            }
        } finally {
            calls -= call
        }
        // Answered with nothing, it would be asked for the same again without end.
        if (part.current == offset && !part.isComplete) throw IOException("The site sent nothing")
    }
}

/**
 * Whether an answer to a request for the bytes from [offset] of a file of [heldTotal] bytes carries that file on: the range
 * asked for, of a file of its very size - never the whole sent again, nor another file.
 */
internal fun continuesPart(code: Int, range: ContentRange?, offset: Long, heldTotal: Long): Boolean =
    code == 206 && range?.start == offset && range.total == heldTotal
