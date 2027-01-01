package com.lhacenmed.sona.core.downloader.transfer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FileTransferTest {

    @Test
    fun `a file is named as its Content-Disposition says, its UTF-8 name first`() {
        assertEquals("Episode 5.mp4", fileNameFromContentDisposition("""attachment; filename="Episode 5.mp4""""))
        assertEquals("épisode 5.mp4", fileNameFromContentDisposition("""attachment; filename="x.mp4"; filename*=UTF-8''%C3%A9pisode%205.mp4"""))
        assertEquals("a+b.zip", fileNameFromContentDisposition("attachment; filename*=UTF-8''a+b.zip"))
        assertEquals("résumé.pdf", fileNameFromContentDisposition("attachment; filename=\"=?UTF-8?B?csOpc3Vtw6kucGRm?=\""))
        assertNull(fileNameFromContentDisposition("inline"))
    }

    @Test
    fun `a Content-Range is read with or without its unit, its size unsaid as a star`() {
        assertEquals(ContentRange(start = 0, total = 1_000), contentRangeOf("bytes 0-255/1000"))
        assertEquals(ContentRange(start = 256, total = 1_000), contentRangeOf("256-511/1000"))
        assertEquals(ContentRange(start = 0, total = null), contentRangeOf("bytes 0-255/*"))
        assertNull(contentRangeOf("bytes 0-255"))
        assertNull(contentRangeOf(null))
    }

    @Test
    fun `a media file is known by how it begins`() {
        assertEquals("video/mp4", mediaTypeOf(bytes(0, 0, 0, 0x20) + "ftypisom".toByteArray()))
        assertEquals("audio/mp4", mediaTypeOf(bytes(0, 0, 0, 0x20) + "ftypM4A ".toByteArray()))
        assertEquals("video/x-matroska", mediaTypeOf(bytes(0x1A, 0x45, 0xDF, 0xA3) + "matroska".toByteArray()))
        assertEquals("video/webm", mediaTypeOf(bytes(0x1A, 0x45, 0xDF, 0xA3) + "webm".toByteArray()))
        assertEquals("audio/mpeg", mediaTypeOf("ID3".toByteArray()))
        assertEquals("audio/x-wav", mediaTypeOf("RIFF\u0000\u0000\u0000\u0000WAVE".toByteArray(Charsets.ISO_8859_1)))
        assertNull(mediaTypeOf("PK\u0003\u0004".toByteArray()))
    }

    @Test
    fun `a page, a feed or a stream's playlist is yt-dlp's, whatever it is served as`() {
        assertTrue(beginsMarkupOrPlaylist("<!DOCTYPE html><html>".toByteArray()))
        assertTrue(beginsMarkupOrPlaylist("\uFEFF  <?xml version=\"1.0\"?><MPD>".toByteArray()))
        assertTrue(beginsMarkupOrPlaylist("#EXTM3U\n#EXT-X-VERSION:3".toByteArray()))
        assertFalse(beginsMarkupOrPlaylist("PK\u0003\u0004".toByteArray()))
        assertFalse(beginsMarkupOrPlaylist(ByteArray(0)))
    }

    @Test
    fun `a part let go by a connection that failed is another's to finish, and recorded as it stands`() {
        val parts = FileParts(listOf(FilePart(0, 99)))
        val part = checkNotNull(parts.next(done = null))
        assertNull(parts.next(done = null))
        parts.release(part)
        assertEquals(part, parts.next(done = null))
        assertFalse(parts.isComplete)
        assertEquals(listOf(0L, 99L, 0L), parts.snapshot().single().let { listOf(it.from, it.to, it.current) })
    }

    @Test
    fun `a rate is read as yt-dlp reads it, in 1024s`() {
        assertEquals(500L * 1024, bytesPerSecondOf("500K"))
        assertEquals((4.2 * 1024 * 1024).toLong(), bytesPerSecondOf("4.2M"))
        assertEquals(2048L, bytesPerSecondOf("2048"))
        assertEquals(1024L * 1024 * 1024, bytesPerSecondOf("1GiB"))
        assertNull(bytesPerSecondOf(""))
        assertNull(bytesPerSecondOf("fast"))
    }

    @Test
    fun `a file is taken from its start on, and once all of it is, half of what is left - never what is held`() {
        val parts = FileParts(listOf(FilePart(0, 2 * PART_BYTES - 1)))
        val first = checkNotNull(parts.next(done = null))
        assertEquals(0L..PART_BYTES - 1, first.from..first.to)
        val second = checkNotNull(parts.next(done = null))
        assertEquals(PART_BYTES..2 * PART_BYTES - 1, second.from..second.to)
        val held = parts.claim(first, 64 * 1024)
        assertEquals(64L * 1024, held)
        parts.claim(second, PART_BYTES)
        // The split begins past all the first holds, and the two meet with nothing between or doubled.
        val third = checkNotNull(parts.next(done = null))
        assertTrue(third.from > first.claimedTo)
        assertEquals(first.to + 1, third.from)
        assertEquals(PART_BYTES - 1, third.to)
    }

    @Test
    fun `what is left of a file is taken from where a player waits, then from its start`() {
        val parts = FileParts(listOf(FilePart(0, 4 * PART_BYTES - 1)))
        assertEquals(0L, parts.heldFrom(3 * PART_BYTES + 5, wanted = 100))
        assertEquals(3 * PART_BYTES, checkNotNull(parts.next(done = null)).from)
        assertEquals(0L, checkNotNull(parts.next(done = null)).from)
    }

    @Test
    fun `what a file holds from a place on ends at its first gap`() {
        val parts = FileParts(listOf(FilePart(0, 99, 100), FilePart(100, 199, 150), FilePart(200, 299, 300)))
        assertEquals(150L, parts.heldFrom(0, wanted = 1_000))
        assertEquals(20L, parts.heldFrom(0, wanted = 20))
        assertEquals(0L, parts.heldFrom(150, wanted = 10))
        assertEquals(100L, parts.heldFrom(200, wanted = 1_000))
        assertEquals(0L, parts.heldFrom(300, wanted = 10))
    }

    @Test
    fun `parts fetched whole are recorded as one with the next`() {
        val parts = FileParts(listOf(FilePart(0, 99, 100), FilePart(100, 199, 150), FilePart(200, 299, 300)))
        assertEquals(listOf(Triple(0L, 199L, 150L), Triple(200L, 299L, 300L)), parts.snapshot().map { Triple(it.from, it.to, it.current) })
        assertEquals(150L, parts.snapshot().first().current)
    }

    @Test
    fun `a part too small to be worth a connection is not split`() {
        val parts = FileParts(listOf(FilePart(0, MIN_PART_BYTES)))
        parts.next(done = null)
        assertNull(parts.next(done = null))
    }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
}
