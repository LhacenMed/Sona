package com.lhacenmed.sona.feature.tageditor

import android.content.Context
import android.media.MediaScannerConnection
import com.lhacenmed.sona.core.data.LibraryWriter
import com.lhacenmed.sona.core.downloader.FileFormat
import com.lhacenmed.sona.core.downloader.MediaConverter
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.feature.scanner.MediaScanner
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** What a file name cannot hold. */
private val NotInAName = Regex("""[\\/:*?"<>|\x00-\x1f]""")

/** A file of that name is there already: nothing is written over. */
class FileExistsException(val file: File) : Exception("${file.name} is there already")

/** [this] as a file name: what a name cannot hold made `_`, trimmed. */
private fun String.asFileName(): String = replace(NotInAName, "_").trim()

/** Why a file name typed for a file cannot be given it - see [fileNameProblem]. */
enum class FileNameProblem {
    /** No name - or only an extension. */
    EMPTY,

    /** Another file in its folder has it. */
    TAKEN,

    /** An extension that is neither the file's own nor one of its kind it can be turned into - see [FileFormat]. */
    UNSUPPORTED_EXTENSION,
}

/** The [FileFormat] of [isVideo]'s kind that [extension] names - null for none. */
private fun formatOf(extension: String, isVideo: Boolean): FileFormat? =
    FileFormat.entries.firstOrNull { it.extension == extension.lowercase() && it.isVideo == isVideo }

/**
 * Why [typed] - a whole file name, its extension with it - cannot be [file]'s, a video's where [isVideo]; null where it can. Its
 * own name again is no problem, nor the same in other letter case.
 */
fun fileNameProblem(file: File, typed: String, isVideo: Boolean): FileNameProblem? {
    val name = typed.asFileName()
    if (name.isEmpty() || name.startsWith(".")) return FileNameProblem.EMPTY
    val extension = name.substringAfterLast('.', missingDelimiterValue = "")
    if (!extension.equals(file.extension, ignoreCase = true) && formatOf(extension, isVideo) == null) return FileNameProblem.UNSUPPORTED_EXTENSION
    val target = File(file.parentFile, name)
    return FileNameProblem.TAKEN.takeIf { target.exists() && !target.path.equals(file.path, ignoreCase = true) }
}

/**
 * A track's file renamed, moved to another folder, or turned into another format - and the track still the very track: its id,
 * its playlists, play counts, lyrics and downloads follow it to its new file, which the library reads at once. The one way the
 * app changes where a track's file is, or what it is.
 */
@Singleton
class TrackFileChanges @Inject constructor(
    @ApplicationContext private val context: Context,
    private val libraryWriter: LibraryWriter,
    private val mediaScanner: MediaScanner,
    private val converter: MediaConverter,
) {
    /**
     * Gives [track]'s file the whole [fileName], as typed: renamed - or, its extension another [FileFormat] of its kind, turned
     * into that format under the name. One [fileNameProblem] finds with is refused.
     */
    suspend fun changeName(track: Track, fileName: String) {
        val file = File(track.path)
        require(fileNameProblem(file, fileName, track.isVideo) == null) { "$fileName cannot be its name" }
        val name = fileName.asFileName()
        val extension = name.substringAfterLast('.', missingDelimiterValue = "")
        if (extension.equals(file.extension, ignoreCase = true)) return renameWhole(track, name)
        convert(track, checkNotNull(formatOf(extension, track.isVideo)), name.substringBeforeLast('.'))
    }

    /** Renames [track]'s file [fileName], whole - its extension with it, as it is typed. */
    suspend fun renameWhole(track: Track, fileName: String) {
        val cleanName = fileName.asFileName()
        require(cleanName.isNotEmpty() && !cleanName.startsWith(".")) { "A name is needed" }
        relocate(track, File(File(track.path).parentFile, cleanName)) { from, to -> moveFile(from, to) }
    }

    /** Moves [track]'s file into [folder], under its own name. */
    suspend fun move(track: Track, folder: File) = relocate(track, File(folder, File(track.path).name)) { from, to -> moveFile(from, to) }

    /** Turns [track]'s file into [format], beside it under [name] - its own, unless given another - in place of the file it was. */
    suspend fun convert(track: Track, format: FileFormat, name: String = File(track.path).nameWithoutExtension) {
        val file = File(track.path)
        relocate(track, File(file.parentFile, "$name.${format.extension}")) { from, to ->
            converter.convert(from, to, format)
            from.delete()
        }
    }

    /**
     * Has [change] make [track]'s file - nothing written over - the file [to], then has the library take that as its file moved,
     * Android index both paths, and the library read them.
     */
    private suspend fun relocate(track: Track, to: File, change: suspend (from: File, to: File) -> Unit) = withContext(Dispatchers.IO) {
        val from = File(track.path)
        if (to.path == from.path) return@withContext
        // The same file, its name's letter case changed, is no other file there already.
        if (to.exists() && !to.path.equals(from.path, ignoreCase = true)) throw FileExistsException(to)
        to.parentFile?.mkdirs()
        change(from, to)
        libraryWriter.expectMove(from.path, to.path)
        scan(listOf(from.path, to.path))
        mediaScanner.refresh()
    }

    /** Moves [from] to [to] - in one step on the same storage, by copying it across another. */
    private fun moveFile(from: File, to: File) {
        if (from.renameTo(to)) return
        from.copyTo(to)
        from.delete()
    }

    /** Has Android index [paths] - the one gone, the other there - so other apps see the file where it is now. */
    private suspend fun scan(paths: List<String>) = suspendCancellableCoroutine { continuation ->
        var left = paths.size
        MediaScannerConnection.scanFile(context, paths.toTypedArray(), null) { _, _ ->
            synchronized(paths) { if (--left == 0) continuation.resume(Unit) }
        }
    }
}
