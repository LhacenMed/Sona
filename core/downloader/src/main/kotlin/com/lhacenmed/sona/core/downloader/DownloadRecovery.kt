package com.lhacenmed.sona.core.downloader

import com.lhacenmed.sona.core.model.DownloadFailure
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** How many times in a row a link is read again as its streams are refused: each way of reading it had twice. */
internal const val READ_REPAIRS = 3

/** How many times in a row what was cut off is tried again while online, the wait growing by [RETRY_DELAY_MILLIS] each time. */
internal const val CONNECTION_RETRIES = 3
private const val RETRY_DELAY_MILLIS = 5_000L

/** How much more must arrive for a failure to be a new one: a long download outlives any number of them, one going nowhere ends. */
internal const val PROGRESS_BYTES = 10L * 1024 * 1024

/** At most [max] tries in a row, counted afresh each time [fetchedBytes] has grown by [PROGRESS_BYTES]. */
private class Tries(private val max: Int, private val fetchedBytes: () -> Long) {
    private var made = 0
    private var countedFrom = fetchedBytes()

    /** Which try the next one is - null once there are none left. */
    fun next(): Int? {
        val fetched = fetchedBytes()
        if (fetched - countedFrom >= PROGRESS_BYTES) {
            made = 0
            countedFrom = fetched
        }
        return if (made < max) ++made else null
    }
}

/**
 * Runs [download] with [first] - a link's read - and, as often as the read turns out to be the failure rather than the link, with
 * what [readAgain] makes of the one refused. A read that then cannot serve the download - without the format picked, or only by a
 * downloader that is not here - is passed over as a refused one is. Out of tries, it fails as the last refusal did; any other
 * failure is thrown as it is.
 */
suspend fun <R> repairingReads(first: R, fetchedBytes: () -> Long, readAgain: suspend (refused: R, attempt: Int) -> R, download: suspend (R) -> Unit) {
    val tries = Tries(READ_REPAIRS, fetchedBytes)
    var read = first
    var refusal: Exception? = null
    while (true) {
        try {
            return download(read)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (isStaleRead(e)) refusal = e
            else if (refusal == null || failureOf(e) !in setOf(DownloadFailure.FORMAT_GONE, DownloadFailure.NO_DOWNLOADER)) throw e
        }
        read = readAgain(read, tries.next() ?: throw refusal)
    }
}

/**
 * Runs [transfer], again from where it stopped each time its connection is lost while the device is online. Offline, it fails at
 * once: the download then waits for the connection instead. [onRetry] is told why, and which try it is.
 */
suspend fun retryingConnection(
    isOnline: () -> Boolean,
    fetchedBytes: () -> Long,
    onRetry: (reason: String) -> Unit,
    retryDelayMillis: Long = RETRY_DELAY_MILLIS,
    transfer: suspend () -> Unit,
) {
    val tries = Tries(CONNECTION_RETRIES, fetchedBytes)
    while (true) {
        val attempt = try {
            return transfer()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (failureOf(e) != DownloadFailure.NO_NETWORK || !isOnline()) throw e
            (tries.next() ?: throw e).also { onRetry("${e.message?.lineSequence()?.first()} - trying again from where it stopped ($it of $CONNECTION_RETRIES)") }
        }
        delay((retryDelayMillis * attempt).milliseconds)
    }
}
