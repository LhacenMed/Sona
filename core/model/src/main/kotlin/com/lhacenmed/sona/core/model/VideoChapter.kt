package com.lhacenmed.sona.core.model

/** One of a video's chapters: where it starts, and what it is called - blank for one without a name. It runs until the next one starts. */
data class VideoChapter(val startMs: Long, val title: String)

/** The chapter [positionMs] falls in - the last to start by then - or null for a video without chapters. */
fun List<VideoChapter>.indexAt(positionMs: Long): Int? {
    if (isEmpty()) return null
    return indexOfLast { it.startMs <= positionMs }.coerceAtLeast(0)
}

/**
 * These with [chapter] among them, in place of [replaced] where it changes one, and of any starting where it does. A video
 * without any gets one from its beginning too, unnamed: what comes before the one added.
 */
fun List<VideoChapter>.withChapter(chapter: VideoChapter, replaced: VideoChapter? = null): List<VideoChapter> =
    (ifEmpty { listOf(VideoChapter(0L, "")) }.filter { it != replaced && it.startMs != chapter.startMs } + chapter).coveringVideo()

/** These without [chapters]: each one's part of the video goes to the chapter before it - or after it, for the first. */
fun List<VideoChapter>.withoutChapters(chapters: Set<VideoChapter>): List<VideoChapter> = (this - chapters).coveringVideo()

/** These in order, the first from the video's beginning - and none, for one alone that is not even named: it says nothing. */
private fun List<VideoChapter>.coveringVideo(): List<VideoChapter> = sortedBy { it.startMs }
    .mapIndexed { index, chapter -> if (index == 0) chapter.copy(startMs = 0L) else chapter }
    .takeUnless { it.singleOrNull()?.title?.isBlank() == true }
    .orEmpty()
