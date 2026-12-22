package com.lhacenmed.sona.core.downloader

import java.io.IOException
import java.net.SocketException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadRecoveryTest {

    private val refused = YtDlpException("unable to download video data: HTTP Error 403: Forbidden")
    private val tried = mutableListOf<Int>()

    /** Downloads with reads numbered from 0, each failing as [failureOf] says of it, or not at all. */
    private fun repair(fetchedBytes: () -> Long = { 0 }, failure: (Int) -> Exception?) = runBlocking {
        repairingReads(0, fetchedBytes, readAgain = { read, _ -> read + 1 }) { read ->
            tried += read
            failure(read)?.let { throw it }
        }
    }

    @Test
    fun `a refused read is replaced until one is served`() {
        repair { read -> refused.takeIf { read < 2 } }
        assertEquals(listOf(0, 1, 2), tried)
    }

    @Test
    fun `reads refused every time end as the refusal`() {
        assertSame(refused, assertThrows(YtDlpException::class.java) { repair { refused } })
        assertEquals(READ_REPAIRS + 1, tried.size)
    }

    @Test
    fun `a new read without the format picked is passed over, a first one is the link's failure`() {
        val formatGone = YtDlpException("[youtube] a: Requested format is not available")
        repair { read -> listOf(refused, formatGone, null)[read] }
        assertEquals(listOf(0, 1, 2), tried)
        assertSame(formatGone, assertThrows(YtDlpException::class.java) { repair { formatGone } })
    }

    @Test
    fun `a download that keeps moving outlives any number of refusals`() {
        repair(fetchedBytes = { tried.size * PROGRESS_BYTES }) { read -> refused.takeIf { read < 20 } }
        assertEquals(21, tried.size)
    }

    @Test
    fun `any other failure is not the read's`() {
        val full = YtDlpException("unable to download video data: [Errno 28] No space left on device")
        assertSame(full, assertThrows(YtDlpException::class.java) { repair { full } })
        assertEquals(1, tried.size)
        assertFalse(isStaleRead(YtDlpException("unable to download video data: [Errno 101] Network is unreachable")))
        assertFalse(isStaleRead(YtDlpException("[generic] a: Unable to download webpage: HTTP Error 403: Forbidden")))
        assertTrue(isStaleRead(IOException("HTTP Error 403")))
    }

    @Test
    fun `a lost connection is tried again only while online`() {
        var runs = 0
        fun transfer(isOnline: Boolean, failures: Int) = runBlocking {
            retryingConnection({ isOnline }, { 0 }, onRetry = {}, retryDelayMillis = 0) { if (runs++ < failures) throw SocketException("Connection reset") }
        }
        transfer(isOnline = true, failures = 2)
        assertEquals(3, runs)
        runs = 0
        assertThrows(SocketException::class.java) { transfer(isOnline = true, failures = Int.MAX_VALUE) }
        assertEquals(CONNECTION_RETRIES + 1, runs)
        runs = 0
        assertThrows(SocketException::class.java) { transfer(isOnline = false, failures = 1) }
        assertEquals(1, runs)
    }
}
