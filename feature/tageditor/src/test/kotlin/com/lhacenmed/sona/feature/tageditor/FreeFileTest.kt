package com.lhacenmed.sona.feature.tageditor

import com.lhacenmed.sona.core.data.files.SideFile
import com.lhacenmed.sona.core.data.files.nameBeside
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FreeFileTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `a file moved never takes another's name`() {
        fun nameFor(name: String) = freeFile(folder.root, name).name
        assertEquals("Song.mp3", nameFor("Song.mp3"))
        folder.newFile("Song.mp3")
        assertEquals("Song (1).mp3", nameFor("Song.mp3"))
        folder.newFile("Song (1).mp3")
        assertEquals("Song (2).mp3", nameFor("Song.mp3"))
        folder.newFile("noextension")
        assertEquals("noextension (1)", nameFor("noextension"))
        folder.newFile("A.B.C.flac")
        assertEquals("A.B.C (1).flac", nameFor("A.B.C.flac"))
    }

    @Test
    fun `lyrics and subtitles are named for their song where it lies now`() {
        val moved = File("/Music/Song (1).mp3")
        assertEquals("Song (1).lrc", nameBeside(SideFile("/a/Song.mp3", "/a/Song.lrc"), moved))
        assertEquals("Song (1).ar.srt", nameBeside(SideFile("/a/Song.mp3", "/a/Song.ar.srt"), moved))
    }
}
