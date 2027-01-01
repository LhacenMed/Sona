package com.lhacenmed.sona.core.data.files

import java.io.File
import java.util.Locale

/** The file types lyrics and subtitles are kept in beside a song or a video. */
private val SideFileExtensions = setOf("lrc", "qrc", "ttml", "txt", "srt", "ass", "ssa", "vtt", "dfxp")

/** The largest file taken for lyrics or subtitles - far past any of either, so no other file swells a backup. */
private const val MAX_SIDE_FILE_BYTES = 8L * 1024 * 1024

/** A lyrics or subtitle file beside the track at [trackPath], found by its name: `Song.lrc` or `Song.ar.srt` to `Song.mp3`. */
data class SideFile(val trackPath: String, val path: String)

/**
 * The lyrics and subtitle files beside each of [trackPaths]. One that two tracks share - `Song.mp3` and `Song.flac` - is
 * given for both, so it comes back with whichever of them a restore finds.
 *
 * @param namesIn the names of the files in a folder - asked once for each folder.
 */
fun sideFilesOf(trackPaths: List<String>, namesIn: (folder: String) -> List<String>): List<SideFile> =
    trackPaths.groupBy { it.substringBeforeLast('/') }.flatMap { (folder, paths) ->
        val namesByBase = HashMap<String, MutableList<String>>()
        for (name in namesIn(folder)) {
            if (name.substringAfterLast('.', "").lowercase(Locale.ROOT) !in SideFileExtensions) continue
            // "Song.ar.srt" is found by "Song.ar" and by "Song".
            generateSequence(name.substringBeforeLast('.')) { base -> base.substringBeforeLast('.', "").ifEmpty { null } }
                .forEach { base -> namesByBase.getOrPut(base.lowercase(Locale.ROOT)) { mutableListOf() } += name }
        }
        paths.flatMap { path -> namesByBase[baseNameOf(path).lowercase(Locale.ROOT)].orEmpty().sorted().map { SideFile(path, "$folder/$it") } }
    }

/** [sideFilesOf], as they are on this device. */
fun sideFilesOnDevice(trackPaths: List<String>): List<SideFile> =
    sideFilesOf(trackPaths) { folder -> File(folder).list()?.toList().orEmpty() }
        .filter { File(it.path).let { file -> file.isFile && file.length() <= MAX_SIDE_FILE_BYTES } }

/** The name [side] takes beside its track once that is the file [trackNow]: `Song.ar.srt` goes with `Song (1).mp3` as `Song (1).ar.srt`. */
fun nameBeside(side: SideFile, trackNow: File): String =
    trackNow.nameWithoutExtension + side.path.substringAfterLast('/').drop(baseNameOf(side.trackPath).length)

private fun baseNameOf(path: String): String = path.substringAfterLast('/').substringBeforeLast('.')
