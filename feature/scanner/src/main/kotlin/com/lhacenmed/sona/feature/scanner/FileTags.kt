package com.lhacenmed.sona.feature.scanner

import android.os.ParcelFileDescriptor
import com.kyant.taglib.AudioProperties
import com.kyant.taglib.TagLib
import com.lhacenmed.sona.core.common.format.repairedTagText
import com.lhacenmed.sona.core.database.dao.FileTagsDao
import com.lhacenmed.sona.core.database.entity.FileTagsEntity
import com.lhacenmed.sona.core.model.Track
import java.io.File
import javax.inject.Inject

/** Bumped whenever how a file's tags are read changes, so every file read the old way is read again. */
private const val READ_VERSION = 3

/** The tags that say what a file is. */
private val NamingTags = listOf("TITLE", "ARTIST", "ALBUM", "ALBUMARTIST")

/** The year a date tag gives - its first four digits, so a whole date, "2019-05-03", gives its year - or null for none. */
private val YearPattern = Regex("""\d{4}""")

/** Tracks with their files' years, the album artist of each whose file names one, by its id, and all that was read of each. */
class TaggedTracks(val tracks: List<Track>, val albumArtists: Map<Long, String>, val tags: Map<Long, FileTagsEntity> = emptyMap())

/**
 * Reads what MediaStore leaves out of every music file's own tags, through TagLib - the library the tag editor writes them
 * with, in every format alike - so what is written in Sona is what Sona reads:
 *
 * - the year, which MediaStore reads only where it is a bare one, leaving a whole date, as taggers write one, undated. Its
 *   year stands only for a file that gives none;
 * - the album's artist, without which a song with a guest is an album apart from the rest of its own.
 *
 * Each file is opened for them once, and again only once it changes: what was read is kept - see `FileTagsEntity`.
 */
class FileTags @Inject constructor(private val dao: FileTagsDao) {

    suspend fun read(tracks: List<Track>): TaggedTracks {
        val music = tracks.filterNot { it.isVideo }
        if (music.isEmpty()) return TaggedTracks(tracks, emptyMap())
        val stored = dao.getAll().associateBy { it.path }
        val read = mutableListOf<FileTagsEntity>()
        val tagsById = music.associate { track ->
            val signature = fileSignature(track.path, READ_VERSION)
            track.id to (stored[track.path]?.takeIf { it.signature == signature } ?: readTags(track.path, signature).also { read += it })
        }
        if (read.isNotEmpty()) dao.upsertAll(read)
        return TaggedTracks(
            tracks = tracks.map { track -> tagsById[track.id]?.year?.let { track.copy(year = it) } ?: track },
            albumArtists = buildMap { tagsById.forEach { (id, tags) -> tags.albumArtist?.let { put(id, it) } } },
            tags = tagsById,
        )
    }

    /** What [path]'s own tags give - nothing where it has none, or cannot be read. */
    private fun readTags(path: String, signature: Long): FileTagsEntity {
        var isNamed = true
        var sound: AudioProperties? = null
        val tags = runCatching {
            ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY).use { file ->
                // TagLib takes the descriptor it is handed as its own and closes it: it is given a duplicate.
                val read = TagLib.getMetadata(file.dup().detachFd(), readPictures = false)?.propertyMap
                sound = TagLib.getAudioProperties(file.dup().detachFd())
                // A picture is only looked for where nothing else says what the file is: reading one takes a while.
                isNamed = NamingTags.any { tag -> read?.get(tag)?.any { it.isNotBlank() } == true } || TagLib.getFrontCover(file.dup().detachFd()) != null
                read
            }
        }.getOrNull().orEmpty()
        return FileTagsEntity(
            path = path,
            signature = signature,
            year = tags["DATE"]?.firstOrNull()?.let { YearPattern.find(it)?.value?.toInt() }?.takeIf { it > 0 },
            // "ALBUM ARTIST" is how some taggers name it in a FLAC or Ogg file. One listed name by name is one credit.
            albumArtist = (tags["ALBUMARTIST"] ?: tags["ALBUM ARTIST"])
                ?.mapNotNull { name -> name.repairedTagText().trim().ifEmpty { null } }
                ?.joinToString(" & ")
                ?.ifEmpty { null },
            isNamed = isNamed,
            sampleRate = sound?.sampleRate ?: 0,
            channels = sound?.channels ?: 0,
            bitrate = sound?.bitrate ?: 0,
        )
    }
}
