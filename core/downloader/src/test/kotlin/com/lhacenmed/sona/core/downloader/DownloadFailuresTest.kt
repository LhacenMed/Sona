package com.lhacenmed.sona.core.downloader

import com.lhacenmed.sona.core.model.DownloadFailure
import java.io.IOException
import java.net.SocketException
import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadFailuresTest {

    /** What yt-dlp wrote as the network went, as a download's log kept it. */
    private val offline = """
        [download] Got error: [Errno 32] Broken pipe. Retrying (1/10)...
        [download] Got error: [Errno 7] No address associated with hostname. Retrying (2/10)...
        [download] Got error: [Errno 7] No address associated with hostname. Retrying (10/10)...
        ERROR:
        [download] Got error: [Errno 7] No address associated with hostname. Giving up after 10 retries
    """.trimIndent()

    @Test
    fun `an error yt-dlp gives on the line after it is its reason, whole`() {
        assertEquals("[download] Got error: [Errno 7] No address associated with hostname. Giving up after 10 retries", reasonOf(offline))
    }

    @Test
    fun `errors named on their own lines are each said once`() {
        assertEquals("[generic] a: Unable to download webpage: HTTP Error 403: Forbidden", reasonOf("ERROR: [generic] a: Unable to download webpage: HTTP Error 403: Forbidden\nERROR: [generic] a: Unable to download webpage: HTTP Error 403: Forbidden"))
    }

    @Test
    fun `naming no error, its last lines say why - whole, never cut mid-word`() {
        val output = (1..20).joinToString("\n") { "line $it" }
        assertEquals((16..20).joinToString("\n") { "line $it" }, reasonOf(output))
    }

    @Test
    fun `android's words for the network gone are the connection's`() {
        assertEquals(DownloadFailure.NO_NETWORK, failureOf(YtDlpException(reasonOf(offline))))
        assertEquals(DownloadFailure.NO_NETWORK, failureOf(YtDlpException("[Errno 32] Broken pipe")))
        assertEquals(DownloadFailure.NO_NETWORK, failureOf(SocketException("Software caused connection abort")))
        assertEquals(DownloadFailure.NO_NETWORK, failureOf(IOException("unexpected end of stream on https://cdn.example/...")))
    }

    @Test
    fun `a site that locks what it plays is said to`() {
        val spotify = "ERROR: [DRM] The requested site is known to use DRM protection. It will NOT be supported by yt-dlp unless a non-DRM source is found"
        assertEquals(DownloadFailure.PROTECTED, failureOf(YtDlpException(reasonOf(spotify))))
        assertEquals(DownloadFailure.PROTECTED, failureOf(YtDlpException("[site] abc: This video is DRM protected")))
    }

    @Test
    fun `a page refused is unavailable, not the connection`() {
        assertEquals(DownloadFailure.UNAVAILABLE, failureOf(YtDlpException("[generic] a: Unable to download webpage: HTTP Error 403: Forbidden")))
    }
}
