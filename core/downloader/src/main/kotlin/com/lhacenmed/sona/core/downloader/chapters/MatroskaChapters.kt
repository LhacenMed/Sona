package com.lhacenmed.sona.core.downloader.chapters

import com.lhacenmed.sona.core.model.VideoChapter
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/** Past this, what says it is an element of a few names and times is not one. */
private const val MAX_ELEMENT_BYTES = 16L * 1024 * 1024

/** Matroska tells a chapter's times in nanoseconds - and its own length in ticks of as many, unless it says otherwise. */
private const val NANOS_PER_MS = 1_000_000L

/** Matroska's elements, by the ids its format gives them. */
private const val SEGMENT = 0x18538067L
private const val SEEK_HEAD = 0x114D9B74L
private const val SEEK = 0x4DBBL
private const val SEEK_ID = 0x53ABL
private const val SEEK_POSITION = 0x53ACL
private const val VOID = 0xECL
private const val INFO = 0x1549A966L
private const val INFO_TICK = 0x2AD7B1L
private const val INFO_DURATION = 0x4489L
private const val CHAPTERS = 0x1043A770L
private const val EDITION = 0x45B9L
private const val EDITION_UID = 0x45BCL
private const val EDITION_DEFAULT = 0x45DBL
private const val ATOM = 0xB6L
private const val ATOM_UID = 0x73C4L
private const val ATOM_START = 0x91L
private const val ATOM_END = 0x92L
private const val ATOM_HIDDEN = 0x98L
private const val DISPLAY = 0x80L
private const val DISPLAY_TITLE = 0x85L
private const val DISPLAY_LANGUAGE = 0x437CL

/**
 * Matroska's and WebM's chapters: an element of the file's segment, which the index at its beginning, `SeekHead`, says the
 * place of. A new one is written whole at the end of the file, the index told of it, then the old one is marked void.
 */
internal object MatroskaChapters : ChapterFormat {

    /** What every Matroska and WebM file begins with. */
    val SIGNATURE = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte())

    override fun read(file: RandomAccessFile): List<VideoChapter>? {
        val list = partsOf(file, segmentOf(file)).firstOrNull { it.id == CHAPTERS } ?: return null
        val editions = file.childrenOf(list).filter { it.id == EDITION }.map { it.children() }
        // One cut of the video among several: the one meant to be played.
        val edition = editions.firstOrNull { parts -> parts.any { it.id == EDITION_DEFAULT && it.number() == 1L } } ?: editions.firstOrNull()
        return edition.orEmpty().filter { it.id == ATOM }.map { it.children() }.filter { parts -> parts.none { it.id == ATOM_HIDDEN && it.number() == 1L } }.map { parts ->
            VideoChapter(
                startMs = (parts.firstOrNull { it.id == ATOM_START }?.number() ?: 0L) / NANOS_PER_MS,
                title = parts.firstOrNull { it.id == DISPLAY }?.children()?.firstOrNull { it.id == DISPLAY_TITLE }?.text().orEmpty(),
            )
        }.sortedBy { it.startMs }
    }

    override fun canWrite(file: RandomAccessFile): Boolean {
        val segment = segmentOf(file)
        val parts = partsOf(file, segment)
        // Whole, and told of whole, so what is added at its end is the segment's.
        return segment.end == file.length() && parts.lastOrNull()?.end == segment.end && file.seekHeadWith(parts, chaptersAt = 0L) != null &&
            (segment.isOpenEnded || file.length() - segment.bodyStart + MAX_ELEMENT_BYTES < largestSize(segment.sizeLength))
    }

    override fun write(file: RandomAccessFile, chapters: List<VideoChapter>) {
        if (!canWrite(file)) throw IOException("No room for chapters")
        val segment = segmentOf(file)
        val parts = partsOf(file, segment)
        val at = file.length()
        val (seekHeadAt, seekHead) = checkNotNull(file.seekHeadWith(parts, chaptersAt = at - segment.bodyStart))
        file.append(chaptersElement(chapters, file.durationNanos(parts)))
        if (!segment.isOpenEnded) file.writeAt(segment.bodyStart - segment.sizeLength, sizeBytes(file.length() - segment.bodyStart, segment.sizeLength))
        file.writeAt(seekHeadAt, seekHead)
        file.fd.sync()
        parts.filter { it.id == CHAPTERS }.forEach { file.writeAt(it.start, voidHeader(it.end - it.start)) }
        file.fd.sync()
    }

    /**
     * Where the file's index is, and it, naming the chapters at [chaptersAt] from the segment's beginning, as long as what it
     * takes the place of: the index there is and the void after it. Null where there is no room for it.
     */
    private fun RandomAccessFile.seekHeadWith(parts: List<Element>, chaptersAt: Long): Pair<Long, ByteArray>? {
        val first = parts.firstOrNull()?.takeIf { it.id == SEEK_HEAD || it.id == VOID } ?: return null
        val space = parts.drop(1).takeWhile { it.id == VOID }.lastOrNull()?.end ?: first.end
        // Its other entries alone: a checksum of it as it was would no longer be right, and none is needed.
        val kept = if (first.id == VOID) emptyList() else childrenOf(first)
            .filter { entry -> entry.id == SEEK && entry.children().none { it.id == SEEK_ID && it.number() == CHAPTERS } }.map { it.whole() }
        val entry = element(SEEK, element(SEEK_ID, idBytes(CHAPTERS)), element(SEEK_POSITION, bytes(8) { putLong(chaptersAt) }))
        val index = element(SEEK_HEAD, *kept.toTypedArray(), entry)
        val left = space - first.start - index.size
        // Nothing is as short as one byte: the void's own header takes two.
        if (left < 0L || left == 1L) return null
        return first.start to if (left == 0L) index else index + voidHeader(left)
    }

    /** How long the video is - 0 where it does not say. */
    private fun RandomAccessFile.durationNanos(parts: List<Element>): Long {
        val info = parts.firstOrNull { it.id == INFO }?.let { childrenOf(it) }.orEmpty()
        val tick = info.firstOrNull { it.id == INFO_TICK }?.number() ?: NANOS_PER_MS
        return ((info.firstOrNull { it.id == INFO_DURATION }?.decimal() ?: 0.0) * tick).toLong()
    }

    /** [chapters], each ending as the next starts - the last with the video, [durationNanos] long. */
    private fun chaptersElement(chapters: List<VideoChapter>, durationNanos: Long): ByteArray = element(
        CHAPTERS,
        element(
            EDITION,
            element(EDITION_UID, byteArrayOf(1)),
            *chapters.mapIndexed { index, chapter ->
                val startNanos = chapter.startMs * NANOS_PER_MS
                val endNanos = chapters.getOrNull(index + 1)?.let { it.startMs * NANOS_PER_MS } ?: maxOf(durationNanos, startNanos + NANOS_PER_MS)
                element(
                    ATOM,
                    element(ATOM_UID, bytes(4) { putInt(index + 1) }),
                    element(ATOM_START, bytes(8) { putLong(startNanos) }),
                    element(ATOM_END, bytes(8) { putLong(endNanos) }),
                    element(DISPLAY, element(DISPLAY_TITLE, chapter.title.encodeToByteArray()), element(DISPLAY_LANGUAGE, "und".encodeToByteArray())),
                )
            }.toTypedArray(),
        ),
    )

    // The elements of the file.

    private class Element(val id: Long, val start: Long, val bodyStart: Long, val end: Long, val sizeLength: Int, val isOpenEnded: Boolean)

    private fun segmentOf(file: RandomAccessFile): Element {
        val head = file.elementAt(0L, file.length())
        return file.elementAt(checkNotNull(head).end, file.length())?.takeIf { it.id == SEGMENT } ?: throw IOException("No segment")
    }

    /** What [segment] holds, as far as each part says how long it is: a stream written as it came does not. */
    private fun partsOf(file: RandomAccessFile, segment: Element): List<Element> =
        generateSequence(file.elementAt(segment.bodyStart, segment.end)) { file.elementAt(it.end, segment.end) }.takeWhile { !it.isOpenEnded }.toList()

    /** The element at [position] - null where none fits before [limit]. */
    private fun RandomAccessFile.elementAt(position: Long, limit: Long): Element? {
        // The longest id, then the longest size.
        val head = bytesAt(position, minOf(12L, limit - position).coerceAtLeast(0L).toInt())
        val (id, idLength) = idAt(head, 0) ?: return null
        val sizeLength = head.getOrNull(idLength)?.let(::lengthOf)?.takeIf { idLength + it <= head.size } ?: return null
        val size = sizeAt(head, idLength, sizeLength)
        val bodyStart = position + idLength + sizeLength
        val isOpenEnded = size == largestSize(sizeLength)
        if (!isOpenEnded && size > limit - bodyStart) return null
        return Element(id, position, bodyStart, if (isOpenEnded) limit else bodyStart + size, sizeLength, isOpenEnded)
    }

    private fun RandomAccessFile.childrenOf(element: Element): List<Part> {
        if (element.end - element.bodyStart > MAX_ELEMENT_BYTES) throw IOException("An element of ${element.end - element.bodyStart} bytes")
        val body = bytesAt(element.bodyStart, (element.end - element.bodyStart).toInt())
        return Part(element.id, body, 0, 0, body.size).children()
    }

    /** An element within one read whole. */
    private class Part(val id: Long, private val data: ByteArray, private val start: Int, private val bodyStart: Int, private val end: Int) {
        fun whole(): ByteArray = data.copyOfRange(start, end)
        fun number(): Long = (bodyStart until end).fold(0L) { number, at -> (number shl 8) or (data[at].toLong() and 0xFF) }
        fun decimal(): Double = if (end - bodyStart == 4) Float.fromBits(number().toInt()).toDouble() else Double.fromBits(number())
        fun text(): String = data.copyOfRange(bodyStart, end).decodeToString().trimEnd('\u0000')

        fun children(): List<Part> = buildList {
            var at = bodyStart
            while (at < end) {
                val (id, idLength) = idAt(data, at) ?: break
                val sizeLength = data.getOrNull(at + idLength)?.let(::lengthOf)?.takeIf { at + idLength + it <= end } ?: break
                val size = sizeAt(data, at + idLength, sizeLength)
                val body = at + idLength + sizeLength
                if (size > end - body) break
                add(Part(id, data, at, body, body + size.toInt()))
                at = body + size.toInt()
            }
        }
    }

    // Its numbers: how long each is, is how many zeros it begins with.

    private fun lengthOf(first: Byte): Int? = (Integer.numberOfLeadingZeros(first.toInt() and 0xFF) - 24 + 1).takeIf { it <= 8 }

    private fun idAt(data: ByteArray, at: Int): Pair<Long, Int>? {
        val length = data.getOrNull(at)?.let(::lengthOf)?.takeIf { it <= 4 && at + it <= data.size } ?: return null
        return (0 until length).fold(0L) { id, index -> (id shl 8) or (data[at + index].toLong() and 0xFF) } to length
    }

    private fun sizeAt(data: ByteArray, at: Int, length: Int): Long =
        (0 until length).fold(0L) { size, index -> (size shl 8) or (data[at + index].toLong() and 0xFF) } and largestSize(length)

    /** The largest a size [length] bytes long tells - which says it is not known. */
    private fun largestSize(length: Int): Long = (1L shl (7 * length)) - 1

    private fun sizeBytes(size: Long, length: Int): ByteArray =
        bytes(8) { putLong(size or (1L shl (7 * length))) }.copyOfRange(8 - length, 8)

    private fun idBytes(id: Long): ByteArray = bytes(8) { putLong(id) }.dropWhile { it == 0.toByte() }.toByteArray()

    private fun element(id: Long, vararg parts: ByteArray): ByteArray {
        val size = parts.sumOf { it.size }
        val body = ByteBuffer.allocate(size).also { buffer -> parts.forEach(buffer::put) }.array()
        return idBytes(id) + sizeBytes(size.toLong(), if (size < 127) 1 else 8) + body
    }

    /** The beginning of a void [length] bytes long, all told: what follows it in the file is left as it is. */
    private fun voidHeader(length: Long): ByteArray {
        val sizeLength = if (length < 9L) 1 else 8
        return idBytes(VOID) + sizeBytes(length - 1 - sizeLength, sizeLength)
    }
}
