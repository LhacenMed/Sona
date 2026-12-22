package com.lhacenmed.sona.core.downloader.chapters

import com.lhacenmed.sona.core.model.VideoChapter
import java.io.File
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** On videos FFmpeg made, half a minute long, with chapters it wrote. */
class EmbeddedChaptersTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val written = listOf(VideoChapter(0L, "Intro"), VideoChapter(10_000L, "Zweite — Größe 日本"), VideoChapter(20_500L, "End"))
    private val formats = listOf("mp4", "mkv")

    private fun video(extension: String): File = folder.newFile("${System.nanoTime()}.$extension").apply {
        writeBytes(checkNotNull(EmbeddedChaptersTest::class.java.getResource("/chapters/video.$extension")).readBytes())
    }

    @Test
    fun `reads the chapters another app wrote`() {
        for (format in formats) assertEquals(format, written, EmbeddedChapters.read(video(format)))
    }

    @Test
    fun `writes them again and again, any number of them, down to none`() {
        val many = List(400) { VideoChapter(it * 50L, "Part $it") }
        for (format in formats) {
            val file = video(format)
            assertTrue(format, EmbeddedChapters.canWrite(file))
            for (chapters in listOf(written.drop(1).map { it.copy(startMs = it.startMs - 10_000L) }, many, listOf(VideoChapter(0L, ""), VideoChapter(9_999L, "é".repeat(500))), emptyList(), written)) {
                EmbeddedChapters.write(file, chapters)
                assertEquals(format, chapters, EmbeddedChapters.read(file))
            }
        }
    }

    @Test
    fun `leaves every byte of the video where it was`() {
        val file = video("mp4")
        val media = file.readBytes().let { bytes -> bytes.copyOfRange(0, String(bytes, Charsets.ISO_8859_1).indexOf("moov") - 4) }

        repeat(3) { EmbeddedChapters.write(file, written.take(it + 1)) }

        // But for the word that says the old chapters' titles, which follow it, count no more.
        val after = file.readBytes().copyOf(media.size)
        assertEquals(media.size, after.size)
        assertTrue(media.indices.count { media[it] != after[it] } <= 4)
    }

    @Test
    fun `takes the place of what it wrote before rather than growing the file each time`() {
        val file = video("mp4")
        repeat(3) { EmbeddedChapters.write(file, written) }
        val size = file.length()

        repeat(10) { EmbeddedChapters.write(file, written.take(1 + it % 3)) }

        assertEquals(size, file.length())
    }

    @Test
    fun `leaves alone what is not a whole video it knows`() {
        val text = folder.newFile("notes.mp4").apply { writeText("Not a video at all") }
        val cut = video("mp4").apply { writeBytes(readBytes().dropLast(20).toByteArray()) }
        for (file in listOf(text, cut)) {
            val before = file.readBytes()
            assertNull(EmbeddedChapters.read(file))
            assertFalse(EmbeddedChapters.canWrite(file))
            assertThrows(IOException::class.java) { EmbeddedChapters.write(file, written) }
            assertArrayEquals(before, file.readBytes())
        }
    }
}
