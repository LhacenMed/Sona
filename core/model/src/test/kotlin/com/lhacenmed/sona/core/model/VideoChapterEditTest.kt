package com.lhacenmed.sona.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoChapterEditTest {

    private val intro = VideoChapter(0L, "Intro")
    private val middle = VideoChapter(60_000L, "Middle")
    private val end = VideoChapter(90_000L, "End")
    private val chapters = listOf(intro, middle, end)

    @Test
    fun `the first one added leaves what comes before it a chapter too`() {
        val added = VideoChapter(30_000L, "Song")

        assertEquals(listOf(VideoChapter(0L, ""), added), emptyList<VideoChapter>().withChapter(added))
        assertEquals(listOf(intro), emptyList<VideoChapter>().withChapter(intro))
    }

    @Test
    fun `one added goes where it starts, and one changed goes where it now does`() {
        val added = VideoChapter(70_000L, "New")
        assertEquals(listOf(intro, middle, added, end), chapters.withChapter(added))

        val moved = VideoChapter(120_000L, "Moved")
        assertEquals(listOf(intro, end, moved), chapters.withChapter(moved, replaced = middle))
    }

    @Test
    fun `one put where another starts takes its place`() {
        assertEquals(listOf(intro, VideoChapter(60_000L, "New"), end), chapters.withChapter(VideoChapter(60_000L, "New")))
    }

    @Test
    fun `the first one deleted, the next starts from the beginning`() {
        assertEquals(listOf(middle.copy(startMs = 0L), end), chapters.withoutChapters(setOf(intro)))
    }

    @Test
    fun `none is left once all are deleted, or only an unnamed one is`() {
        assertEquals(emptyList<VideoChapter>(), chapters.withoutChapters(chapters.toSet()))
        assertEquals(emptyList<VideoChapter>(), listOf(VideoChapter(0L, ""), middle).withoutChapters(setOf(middle)))
    }
}
