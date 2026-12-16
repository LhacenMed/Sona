package com.lhacenmed.sona.feature.backup.media

import java.io.File
import java.io.IOException
import java.util.Locale

/** The file types lyrics and subtitles are kept in beside a song or a video. */
private val SideFileExtensions = setOf("lrc", "qrc", "ttml", "txt", "srt", "ass", "ssa", "vtt", "dfxp")

/** The largest file taken for lyrics or subtitles - far past any of either, so no other file swells a backup. */
private const val MAX_SIDE_FILE_BYTES = 8L * 1024 * 1024

/** A lyrics or subtitle file beside the track at [trackPath], found by its name: `Song.lrc` or `Song.ar.srt` to `Song.mp3`. */
internal data class SideFile(val trackPath: String, val path: String)

/**
 * The lyrics and subtitle files beside each of [trackPaths]. One that two tracks share - `Song.mp3` and `Song.flac` - is
 * given for both, so it comes back with whichever of them a restore finds.
 *
 * @param namesIn the names of the files in a folder - asked once for each folder.
 */
internal fun sideFilesOf(trackPaths: List<String>, namesIn: (folder: String) -> List<String>): List<SideFile> =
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
internal fun sideFilesOnDevice(trackPaths: List<String>): List<SideFile> =
    sideFilesOf(trackPaths) { folder -> File(folder).list()?.toList().orEmpty() }
        .filter { File(it.path).let { file -> file.isFile && file.length() <= MAX_SIDE_FILE_BYTES } }

/**
 * Puts [copy], which was the file at [sidePath] beside the track at [trackPath], beside that track where it now is -
 * [trackNow] - under its name there. A file there already is kept as it is. It only appears once whole.
 */
@Throws(IOException::class)
internal fun restoreSideFile(copy: File, sidePath: String, trackPath: String, trackNow: String) {
    val suffix = sidePath.substringAfterLast('/').drop(baseNameOf(trackPath).length)
    val target = File(File(trackNow).parentFile, baseNameOf(trackNow) + suffix)
    if (target.exists()) return
    val partial = File(target.parentFile, ".${target.name}.part")
    try {
        copy.copyTo(partial, overwrite = true)
        if (!partial.renameTo(target)) throw IOException("${target.path} could not be put in place")
    } finally {
        partial.delete()
    }
}

private fun baseNameOf(path: String): String = path.substringAfterLast('/').substringBeforeLast('.')
