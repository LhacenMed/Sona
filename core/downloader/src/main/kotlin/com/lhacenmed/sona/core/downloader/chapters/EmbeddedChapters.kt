package com.lhacenmed.sona.core.downloader.chapters

import com.lhacenmed.sona.core.model.VideoChapter
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/**
 * The chapter list a video's file holds as its format defines it - the one every other player and editor reads: MP4's and
 * QuickTime's chapter track, and Matroska's and WebM's Chapters. Both keep a list with nothing in it, too, so chapters all
 * deleted stay so.
 *
 * Writing it never moves or overwrites a byte of the video: what is new goes where the file holds nothing, and takes the old
 * list's place only once it is whole on the disk. So a file is written while it plays, and one cut short is as it was.
 */
object EmbeddedChapters {

    /** [file]'s chapters - null where it holds no list of them, or cannot be read. */
    fun read(file: File): List<VideoChapter>? = runCatching {
        synchronized(FileWrites) { RandomAccessFile(file, "r").use { formatOf(it)?.read(it) } }
    }.getOrNull()

    /** Whether [file]'s chapters can be written: it can be, and its format, as it is laid out, has room for them. */
    fun canWrite(file: File): Boolean = file.canWrite() && runCatching {
        synchronized(FileWrites) { RandomAccessFile(file, "r").use { formatOf(it)?.canWrite(it) } }
    }.getOrNull() == true

    /** Makes [chapters] - in the order they come, the first from the video's beginning - the ones [file] holds. */
    @Throws(IOException::class)
    fun write(file: File, chapters: List<VideoChapter>) {
        synchronized(FileWrites) {
            RandomAccessFile(file, "rw").use { opened ->
                (formatOf(opened) ?: throw IOException("$file's format holds no chapters")).write(opened, chapters)
            }
        }
    }

    /** The format [file] says it is by how it begins, whatever its name says. */
    private fun formatOf(file: RandomAccessFile): ChapterFormat? {
        val head = file.bytesAt(0L, minOf(file.length(), 8L).toInt())
        return when {
            head.size < 8 -> null
            head.copyOf(4).contentEquals(MatroskaChapters.SIGNATURE) -> MatroskaChapters
            String(head, 4, 4, Charsets.ISO_8859_1) in Mp4Chapters.FIRST_BOXES -> Mp4Chapters
            else -> null
        }
    }
}

/** Held by whatever writes into a media file, so no two ever write into one at once. */
internal object FileWrites

/** One format's own chapter list - see [EmbeddedChapters]. Each throws where the file is not laid out as it should be. */
internal interface ChapterFormat {
    fun read(file: RandomAccessFile): List<VideoChapter>?
    fun canWrite(file: RandomAccessFile): Boolean
    fun write(file: RandomAccessFile, chapters: List<VideoChapter>)
}

internal fun RandomAccessFile.bytesAt(position: Long, count: Int): ByteArray = ByteArray(count).also {
    seek(position)
    readFully(it)
}

internal fun RandomAccessFile.writeAt(position: Long, bytes: ByteArray) {
    seek(position)
    write(bytes)
}

/** Adds [bytes] at the end, whole and on the disk - or not at all. */
internal fun RandomAccessFile.append(bytes: ByteArray) {
    val end = length()
    try {
        writeAt(end, bytes)
        fd.sync()
    } catch (e: IOException) {
        setLength(end)
        throw e
    }
}
