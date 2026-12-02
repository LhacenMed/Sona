package com.lhacenmed.sona.feature.tageditor

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FileNameProblemTest {

    private val folder = Files.createTempDirectory("names").toFile()
    private val song = File(folder, "Song.mp3").apply { writeText("") }

    init {
        File(folder, "Taken.mp3").writeText("")
    }

    @Test
    fun `its own name, renamed or recased, is fine`() {
        assertNull(fileNameProblem(song, "Song.mp3", isVideo = false))
        assertNull(fileNameProblem(song, "New name.MP3", isVideo = false))
        assertNull(fileNameProblem(song, "song.mp3", isVideo = false))
    }

    @Test
    fun `another format of its kind is fine, one of another kind or none Sona makes is not`() {
        assertNull(fileNameProblem(song, "Song.flac", isVideo = false))
        assertEquals(FileNameProblem.UNSUPPORTED_EXTENSION, fileNameProblem(song, "Song.mp4", isVideo = false))
        assertEquals(FileNameProblem.UNSUPPORTED_EXTENSION, fileNameProblem(song, "Song.xyz", isVideo = false))
        assertEquals(FileNameProblem.UNSUPPORTED_EXTENSION, fileNameProblem(song, "Song", isVideo = false))
    }

    @Test
    fun `no name, or a name another file has, is refused`() {
        assertEquals(FileNameProblem.EMPTY, fileNameProblem(song, "  ", isVideo = false))
        assertEquals(FileNameProblem.EMPTY, fileNameProblem(song, ".mp3", isVideo = false))
        assertEquals(FileNameProblem.TAKEN, fileNameProblem(song, "Taken.mp3", isVideo = false))
    }
}
