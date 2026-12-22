package com.lhacenmed.sona.core.downloader.chapters

import com.lhacenmed.sona.core.model.VideoChapter
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/** Past this, what says it is a movie's header is not one: a day of video takes a few MB. */
private const val MAX_MOOV_BYTES = 128L * 1024 * 1024

/** What is left free after a header, so the next one, a little longer, takes its place rather than more of the disk. */
private const val SPARE_BYTES = 4_096

/** The chapter track counts in milliseconds, as chapters are kept. */
private const val TRACK_TIMESCALE = 1_000

/** Nero's list counts in tenths of a microsecond, and holds no more than a byte counts, in titles no longer. */
private const val NERO_UNITS_PER_MS = 10_000L
private const val NERO_LIMIT = 255

/**
 * MP4's and QuickTime's chapters: a text track the others name as their chapters - Apple's, which holds any number of them -
 * and Nero's list beside it, which older players read. Written as FFmpeg writes both.
 *
 * They live in the movie's header, `moov`. A new one is written whole into free space or at the end of the file, then the old
 * one is marked free: the media it points into never moves.
 */
internal object Mp4Chapters : ChapterFormat {

    /** What an MP4 or a QuickTime file may begin with. */
    val FIRST_BOXES = setOf("ftyp", "moov", "mdat", "free", "skip", "wide", "pnot")

    override fun read(file: RandomAccessFile): List<VideoChapter>? {
        val moov = file.readMoov(topBoxesOf(file).first { it.type == "moov" })
        val nero = moov.child("udta")?.child("chpl")?.let(::neroChapters)
        // In fragments, the track holds nothing here whatever it holds in all, so its being empty says nothing.
        val track = moov.chapterTracks().firstOrNull()?.let { trackChapters(file, it) }?.takeUnless { it.isEmpty() && moov.child("mvex") != null } ?: return nero
        // The track says when each lasts until, not that the first may start late, which Nero's says. Its titles are whole.
        return if (nero?.size == track.size) track.zip(nero) { full, exact -> VideoChapter(exact.startMs, full.title) } else track
    }

    override fun canWrite(file: RandomAccessFile): Boolean {
        val boxes = topBoxesOf(file)
        // In fragments, the header has to come before the media, which follows it at once: there is no room for more.
        return boxes.last().end == file.length() && !boxes.last().isOpenEnded && boxes.none { it.type == "moof" } &&
            file.readMoov(boxes.first { it.type == "moov" }).let { it.child("mvex") == null && it.child("mvhd") != null && it.children().sumOf(Box::size) == it.size - it.headerSize }
    }

    override fun write(file: RandomAccessFile, chapters: List<VideoChapter>) {
        if (!canWrite(file)) throw IOException("No room for chapters")
        val boxes = topBoxesOf(file)
        val moov = file.readMoov(boxes.first { it.type == "moov" })
        val samples = chapters.map { sampleOf(it.title) }
        val media = if (samples.isEmpty()) ByteArray(0) else box("mdat", *samples.toTypedArray())
        // Its length is the same wherever it goes: only the place it gives for the titles differs.
        val needed = media.size + moov.withChapters(chapters, samples, titlesAt = 0L).size
        val space = freeSpaces(boxes).firstOrNull { it.size == needed.toLong() || it.size >= needed + 8L }
        val start = space?.start ?: file.length()
        val written = media + moov.withChapters(chapters, samples, titlesAt = start + 8)
        if (space == null) {
            file.append(written + free(SPARE_BYTES))
        } else {
            // All of it but its first bytes, which make it count, while the space is still one free box.
            file.writeAt(start, header("free", space.size.toInt()))
            val left = (space.size - needed).toInt()
            file.writeAt(start + 8, written.copyOfRange(8, written.size) + if (left > 0) header("free", left) else ByteArray(0))
            file.fd.sync()
            file.writeAt(start, written.copyOf(8))
            file.fd.sync()
        }
        // Every header there was, and the titles of the last one's chapters, where they are in a box of their own.
        val titles = moov.chapterTracks().mapNotNull { track -> samplesOf(track)?.takeIf { it.isNotEmpty() } }.map { it.first().position to it.sumOf(Sample::size) }
        boxes.filter { it.type == "moov" || (it.type == "mdat" && (it.bodyStart to it.end - it.bodyStart) in titles) }
            .forEach { file.writeAt(it.start + 4, "free".toByteArray(Charsets.ISO_8859_1)) }
        file.fd.sync()
    }

    // The file's own boxes.

    private class TopBox(val type: String, val start: Long, val bodyStart: Long, val end: Long, val isOpenEnded: Boolean) {
        val size: Long get() = end - start
    }

    /** [file]'s boxes, as far as they add up. */
    private fun topBoxesOf(file: RandomAccessFile): List<TopBox> = buildList {
        val length = file.length()
        var start = 0L
        while (start + 8 <= length) {
            val head = ByteBuffer.wrap(file.bytesAt(start, minOf(16L, length - start).toInt()))
            val short = head.getInt().toUInt().toLong()
            val type = head.fourChars()
            val isLong = short == 1L && head.remaining() >= 8
            val size = if (isLong) head.getLong() else if (short == 0L) length - start else short
            val bodyStart = start + if (isLong) 16 else 8
            if (size < bodyStart - start || size > length - start) break
            add(TopBox(type, start, bodyStart, start + size, isOpenEnded = short == 0L))
            start += size
        }
    }

    /** The free space there is, that of boxes side by side as one. */
    private fun freeSpaces(boxes: List<TopBox>): List<TopBox> = boxes.fold(mutableListOf<TopBox>()) { spaces, box ->
        val last = spaces.lastOrNull()
        when {
            box.type != "free" && box.type != "skip" -> Unit
            last?.end == box.start -> spaces[spaces.lastIndex] = TopBox("free", last.start, last.bodyStart, box.end, isOpenEnded = false)
            else -> spaces += box
        }
        spaces
    }.filter { it.size <= Int.MAX_VALUE }

    private fun RandomAccessFile.readMoov(moov: TopBox): Box {
        if (moov.size > MAX_MOOV_BYTES) throw IOException("A header of ${moov.size} bytes")
        return Box("moov", bytesAt(moov.start, moov.size.toInt()), 0, (moov.bodyStart - moov.start).toInt(), moov.size.toInt())
    }

    // The boxes within the header.

    private class Box(val type: String, private val data: ByteArray, private val start: Int, val headerSize: Int, private val end: Int) {
        val size: Int get() = end - start

        fun bytes(): ByteArray = data.copyOfRange(start, end)

        /** What it holds, past its first [skipped] bytes. */
        fun body(skipped: Int = 0): ByteBuffer = ByteBuffer.wrap(data, start + headerSize + skipped, size - headerSize - skipped).slice()

        /** The boxes in it, as far as they add up - and what follows them, where it is anything else, is left out. */
        fun children(): List<Box> = buildList {
            var at = start + headerSize
            while (at + 8 <= end) {
                val head = ByteBuffer.wrap(data, at, end - at)
                val short = head.getInt().toUInt().toLong()
                val type = head.fourChars()
                val isLong = short == 1L && head.remaining() >= 8
                val size = if (isLong) head.getLong() else short
                val headerSize = if (isLong) 16 else 8
                if (size < headerSize || size > end - at) break
                add(Box(type, data, at, headerSize, at + size.toInt()))
                at += size.toInt()
            }
        }

        fun child(vararg path: String): Box? = path.fold(this as Box?) { box, type -> box?.children()?.firstOrNull { it.type == type } }
    }

    private fun Box.trackId(): Int = checkNotNull(child("tkhd")).body().let { it.getInt(if (it.get(0).toInt() == 1) 20 else 12) }

    private fun Box.handler(): String? = child("mdia", "hdlr")?.body(skipped = 8)?.fourChars()

    /** The ids of the tracks holding this one's chapters. */
    private fun Box.chapterTrackIds(): List<Int> = child("tref", "chap")?.body()?.let { ids -> List(ids.remaining() / 4) { ids.getInt() } }.orEmpty()

    /** The tracks holding the chapters' titles - not those holding their pictures, which are left as they are. */
    private fun Box.chapterTracks(): List<Box> {
        val tracks = children().filter { it.type == "trak" }
        val ids = tracks.flatMap { it.chapterTrackIds() }.toSet()
        return tracks.filter { it.trackId() in ids && it.handler() != "vide" }
    }

    // Reading.

    private class Sample(val position: Long, val size: Long, val startUnits: Long)

    /** Where each of [track]'s samples is, and when - null where its tables do not add up. */
    private fun samplesOf(track: Box): List<Sample>? {
        val tables = track.child("mdia", "minf", "stbl") ?: return null
        val sizes = tables.child("stsz")?.body(skipped = 4) ?: return null
        val sharedSize = sizes.getInt()
        val count = sizes.getInt()
        if (count < 0 || (sharedSize == 0 && count > sizes.remaining() / 4)) return null
        val chunks = tables.child("co64")?.body(skipped = 4)?.let { List(it.getInt()) { _ -> it.getLong() } }
            ?: tables.child("stco")?.body(skipped = 4)?.let { List(it.getInt()) { _ -> it.getInt().toUInt().toLong() } } ?: return null
        // Each run of chunks: the first of them, counted from 1, and how many samples each holds.
        val runs = tables.child("stsc")?.body(skipped = 4)?.let { List(it.getInt()) { _ -> (it.getInt() to it.getInt()).also { _ -> it.getInt() } } } ?: return null
        val times = tables.child("stts")?.body(skipped = 4)?.let { List(it.getInt()) { _ -> it.getInt() to it.getInt().toUInt().toLong() } } ?: return null
        val durations = times.asSequence().flatMap { (samples, units) -> generateSequence { units }.take(samples) }.iterator()
        var startUnits = 0L
        return buildList {
            chunks.forEachIndexed { index, chunk ->
                var position = chunk
                val held = runs.lastOrNull { (first, _) -> first <= index + 1 }?.second ?: 0
                repeat(minOf(held, count - size)) {
                    val size = if (sharedSize != 0) sharedSize.toLong() else sizes.getInt().toUInt().toLong()
                    add(Sample(position, size, startUnits))
                    position += size
                    startUnits += if (durations.hasNext()) durations.next() else 0L
                }
            }
        }
    }

    private fun trackChapters(file: RandomAccessFile, track: Box): List<VideoChapter>? {
        val timescale = track.child("mdia", "mdhd")?.body()?.let { it.getInt(if (it.get(0).toInt() == 1) 20 else 12).toUInt().toLong() }?.takeIf { it > 0L } ?: return null
        return samplesOf(track)?.map { sample ->
            VideoChapter(startMs = sample.startUnits * 1_000 / timescale, title = titleOf(file.bytesAt(sample.position, minOf(sample.size, 2L + 0xFFFF).toInt())))
        }
    }

    /** The text a sample holds after its length: UTF-8, but where it says it is UTF-16. */
    private fun titleOf(sample: ByteArray): String {
        if (sample.size < 2) return ""
        val length = minOf(ByteBuffer.wrap(sample).getShort().toUShort().toInt(), sample.size - 2)
        val isUtf16 = length >= 2 && sample[2] to sample[3] in setOf(0xFE.toByte() to 0xFF.toByte(), 0xFF.toByte() to 0xFE.toByte())
        return String(sample, 2, length, if (isUtf16) Charsets.UTF_16 else Charsets.UTF_8)
    }

    private fun neroChapters(list: Box): List<VideoChapter>? = runCatching {
        val body = list.body()
        val version = body.getInt() ushr 24
        if (version > 0) body.getInt()
        List(body.get().toUByte().toInt()) {
            val startMs = body.getLong() / NERO_UNITS_PER_MS
            VideoChapter(startMs, ByteArray(body.get().toUByte().toInt()).also(body::get).decodeToString())
        }
    }.getOrNull()

    // Writing.

    /** This header with [chapters] as its only ones, their titles the [samples] written one after another from [titlesAt]. */
    private fun Box.withChapters(chapters: List<VideoChapter>, samples: List<ByteArray>, titlesAt: Long): ByteArray {
        val replaced = chapterTracks().map { it.trackId() }.toSet()
        val movie = checkNotNull(child("mvhd"))
        val trackId = children().filter { it.type == "trak" }.maxOf { it.trackId() } + 1
        val parts = children().mapNotNull { part ->
            when (part.type) {
                "mvhd" -> part.bytes().also { ByteBuffer.wrap(it).putInt(it.size - 4, trackId + 1) }
                "trak" -> if (part.trackId() in replaced) null else part.withChapterTrack(replaced, trackId.takeIf { chapters.isNotEmpty() })
                "udta" -> null
                else -> part.bytes()
            }
        }
        val track = if (chapters.isEmpty()) ByteArray(0) else chapterTrack(trackId, movie, chapters, samples, titlesAt)
        val extras = child("udta")?.children().orEmpty().filter { it.type != "chpl" }.map { it.bytes() }
        return box("moov", *parts.toTypedArray(), track, box("udta", *extras.toTypedArray(), neroList(chapters)))
    }

    /** This track naming [trackId] - nothing, for null - as its chapters, in place of those [replaced]. */
    private fun Box.withChapterTrack(replaced: Set<Int>, trackId: Int?): ByteArray {
        val kept = chapterTrackIds().filter { it !in replaced }
        val ids = if (handler() in setOf("vide", "soun")) listOfNotNull(trackId) + kept else kept
        val references = child("tref")?.children().orEmpty().filter { it.type != "chap" }.map { it.bytes() } +
            if (ids.isEmpty()) emptyList() else listOf(box("chap", bytes(4 * ids.size) { ids.forEach(::putInt) }))
        val others = children().filter { it.type != "tref" }
        // Where FFmpeg puts it: after the track's header, before its media.
        return box(
            "trak",
            *others.filter { it.type == "tkhd" }.map { it.bytes() }.toTypedArray(),
            if (references.isEmpty()) ByteArray(0) else box("tref", *references.toTypedArray()),
            *others.filter { it.type != "tkhd" }.map { it.bytes() }.toTypedArray(),
        )
    }

    /** A chapter's title as its track holds it: how long it is, the text, and that it is UTF-8. */
    private fun sampleOf(title: String): ByteArray {
        val text = title.utf8Within(0xFFFF)
        return bytes(2 + text.size + 12) {
            putShort(text.size.toShort())
            put(text)
            putInt(12)
            put("encd".toByteArray(Charsets.ISO_8859_1))
            putInt(0x100)
        }
    }

    private fun chapterTrack(trackId: Int, movie: Box, chapters: List<VideoChapter>, samples: List<ByteArray>, titlesAt: Long): ByteArray {
        val header = movie.body()
        val isLong = header.get(0).toInt() == 1
        val movieTimescale = header.getInt(if (isLong) 20 else 12).toUInt().toLong().coerceAtLeast(1L)
        val movieDuration = if (isLong) header.getLong(24) else header.getInt(16).toUInt().toLong()
        // The last runs to the video's end - and none ends before it starts, whatever the header says.
        val endMs = maxOf(movieDuration.toBigInteger().multiply(1_000.toBigInteger()).divide(movieTimescale.toBigInteger()).toLong(), chapters.last().startMs + 1)
        val starts = chapters.map { it.startMs }
        return box(
            "trak",
            box("tkhd", bytes(84) {
                // In the movie, yet not enabled: shown by no player as a text of its own.
                putInt(2)
                position(12)
                putInt(trackId)
                position(20)
                putInt((endMs * movieTimescale / 1_000).coerceAtMost(0xFFFFFFFFL).toInt())
                position(40)
                putInt(0x10000).position(56)
                putInt(0x10000).position(72)
                putInt(0x40000000)
            }),
            box(
                "mdia",
                box("mdhd", bytes(24) {
                    position(12)
                    putInt(TRACK_TIMESCALE)
                    putInt(endMs.toInt())
                    // "und", in the three letters' five bits each.
                    putShort(0x55C4)
                }),
                box("hdlr", bytes(8), "text".toByteArray(Charsets.ISO_8859_1), bytes(12), "Chapters\u0000".toByteArray(Charsets.ISO_8859_1)),
                box(
                    "minf",
                    box(
                        "gmhd",
                        box("gmin", bytes(16) { putInt(0).putShort(0x40).putShort(0x8000.toShort()).putShort(0x8000.toShort()).putShort(0x8000.toShort()) }),
                        box("text", bytes(36) { putShort(1).position(14); putInt(1).position(30); putInt(0x4000) }),
                    ),
                    box("dinf", box("dref", bytes(8) { putInt(0).putInt(1) }, box("url ", bytes(4) { putInt(1) }))),
                    box(
                        "stbl",
                        box("stsd", bytes(8) { putInt(0).putInt(1) }, box("text", bytes(51) {
                            position(6)
                            putShort(1).putInt(1)
                            // The style's font, and the one font there is, unnamed.
                            position(30)
                            putShort(1)
                            position(38)
                            putInt(13).put("ftab".toByteArray(Charsets.ISO_8859_1)).putShort(1).putShort(1)
                        })),
                        box("stts", bytes(8 + 8 * chapters.size) {
                            putInt(0).putInt(chapters.size)
                            (starts.drop(1) + endMs).forEachIndexed { index, end -> putInt(1).putInt((end - starts[index]).toInt()) }
                        }),
                        box("stsc", bytes(20) { putInt(0).putInt(1).putInt(1).putInt(chapters.size).putInt(1) }),
                        box("stsz", bytes(12 + 4 * samples.size) {
                            putInt(0).putInt(0).putInt(samples.size)
                            samples.forEach { putInt(it.size) }
                        }),
                        box("co64", bytes(16) { putInt(0).putInt(1).putLong(titlesAt) }),
                    ),
                ),
            ),
        )
    }

    private fun neroList(chapters: List<VideoChapter>): ByteArray {
        val listed = chapters.take(NERO_LIMIT).map { it.startMs to it.title.utf8Within(NERO_LIMIT) }
        return box("chpl", bytes(9 + listed.sumOf { 9 + it.second.size }) {
            putInt(0x01000000).putInt(0).put(listed.size.toByte())
            listed.forEach { (startMs, title) -> putLong(startMs * NERO_UNITS_PER_MS).put(title.size.toByte()).put(title) }
        })
    }

    private fun header(type: String, size: Int): ByteArray = bytes(8) { putInt(size).put(type.toByteArray(Charsets.ISO_8859_1)) }

    private fun box(type: String, vararg parts: ByteArray): ByteArray = bytes(8 + parts.sumOf { it.size }) {
        put(header(type, capacity()))
        parts.forEach(::put)
    }

    private fun free(size: Int): ByteArray = box("free", ByteArray(size - 8))

    private fun ByteBuffer.fourChars(): String = String(ByteArray(4).also(::get), Charsets.ISO_8859_1)
}

/** [size] bytes, 0 but for what [fill] writes. */
internal fun bytes(size: Int, fill: ByteBuffer.() -> Unit = {}): ByteArray = ByteArray(size).also { ByteBuffer.wrap(it).fill() }

/** This in UTF-8, cut to [limit] bytes between two characters. */
private fun String.utf8Within(limit: Int): ByteArray {
    val whole = encodeToByteArray()
    if (whole.size <= limit) return whole
    // A byte continuing a character starts with the bits 10.
    val end = (limit downTo 0).first { whole[it].toInt() and 0xC0 != 0x80 }
    return whole.copyOf(end)
}
