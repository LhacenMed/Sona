package com.lhacenmed.sona.feature.backup.media

import java.io.File
import com.lhacenmed.sona.core.data.files.SideFile
import com.lhacenmed.sona.core.data.files.sideFilesOf
import kotlin.io.path.createTempDirectory
import org.junit.Assert.assertEquals
import org.junit.Test

class SideFilesTest {

    private val root = createTempDirectory("beside").toFile()

    private fun found(trackPaths: List<String>, vararg names: String) = sideFilesOf(trackPaths) { names.toList() }

    @Test
    fun `lyrics and subtitles are found by their track's name, whatever its letter case`() {
        assertEquals(
            listOf(SideFile("/m/Song.mp3", "/m/Song.ar.srt"), SideFile("/m/Song.mp3", "/m/song.LRC")),
            found(listOf("/m/Song.mp3"), "song.LRC", "Song.ar.srt", "Song.mp3", "Song.jpg", "Song 2.lrc", "Other.lrc"),
        )
    }

    @Test
    fun `a name with dots in it finds its own`() {
        assertEquals(listOf(SideFile("/m/S01.E01.mkv", "/m/S01.E01.srt")), found(listOf("/m/S01.E01.mkv"), "S01.E01.srt", "S01.E02.srt"))
    }

    @Test
    fun `lyrics two tracks share are given for both`() {
        assertEquals(
            listOf(SideFile("/m/a.mp3", "/m/a.lrc"), SideFile("/m/a.flac", "/m/a.lrc")),
            found(listOf("/m/a.mp3", "/m/a.flac"), "a.lrc"),
        )
    }

    @Test
    fun `a restored file follows its track to its new place and name`() {
        val copy = File(root, "0").apply { writeText("[00:01.00]line") }
        restoreSideFile(copy, "/m/Song.ar.lrc", "/m/Song.mp3", File(root, "Song (1).mp3").path)
        assertEquals("[00:01.00]line", File(root, "Song (1).ar.lrc").readText())
        assertEquals(setOf("0", "Song (1).ar.lrc"), root.list()?.toSet())
    }

    @Test
    fun `a file already there is kept`() {
        val copy = File(root, "0").apply { writeText("backed up") }
        File(root, "Song.lrc").writeText("the device's own")
        restoreSideFile(copy, "/m/Song.lrc", "/m/Song.mp3", File(root, "Song.mp3").path)
        assertEquals("the device's own", File(root, "Song.lrc").readText())
    }
}
