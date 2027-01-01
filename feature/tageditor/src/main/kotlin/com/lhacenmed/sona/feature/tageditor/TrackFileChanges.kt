package com.lhacenmed.sona.feature.tageditor

import android.content.Context
import android.media.MediaScannerConnection
import com.lhacenmed.sona.core.common.di.ApplicationScope
import com.lhacenmed.sona.core.data.LibraryWriter
import com.lhacenmed.sona.core.data.files.nameBeside
import com.lhacenmed.sona.core.data.files.sideFilesOnDevice
import com.lhacenmed.sona.core.datastore.LibrarySettings
import com.lhacenmed.sona.core.downloader.FileFormat
import com.lhacenmed.sona.core.downloader.MediaConverter
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.feature.scanner.MediaScanner
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** What a file name cannot hold. */
private val NotInAName = Regex("""[\\/:*?"<>|\x00-\x1f]""")

/** A file of that name is there already: nothing is written over. */
class FileExistsException(val file: File) : Exception("${file.name} is there already")

/** A move of [total] files into [folder]: how many it is [done] with, and how many of those [failed] to go. */
data class FilesMove(val folder: File, val total: Int, val done: Int = 0, val failed: Int = 0, val isOver: Boolean = false)

/** The file [name] is in [folder] - "Song (1).mp3", or the next number free, where that is taken. */
internal fun freeFile(folder: File, name: String): File {
    val base = name.substringBeforeLast('.')
    val extension = name.removePrefix(base)
    return generateSequence(0) { it + 1 }.map { File(folder, if (it == 0) name else "$base ($it)$extension") }.first { !it.exists() }
}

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
    private val librarySettings: LibrarySettings,
    @ApplicationScope private val appScope: CoroutineScope,
) {
    private val _filesMove = MutableStateFlow<FilesMove?>(null)

    /** The move of many files under way, or last made - until [endFilesMove] has it seen. */
    val filesMove: StateFlow<FilesMove?> = _filesMove.asStateFlow()

    /**
     * Moves the files of [tracks] into [folder], the lyrics and subtitles beside each along with it - on the app's own time, so
     * it is finished whatever the user goes on to. Nothing is written over: a file whose name is taken there gets a number. One
     * that cannot be moved stays where it was, and the rest go on. The library reads them all once, at the end.
     */
    fun moveAll(tracks: List<Track>, folder: File) {
        if (_filesMove.value?.isOver == false) return
        _filesMove.value = FilesMove(folder, tracks.size)
        appScope.launch(Dispatchers.IO) {
            val moves = LinkedHashMap<String, String>()
            val sidesByTrack = sideFilesOnDevice(tracks.map { it.path }).groupBy { it.trackPath }
            var failed = 0
            for (track in tracks) {
                val from = File(track.path)
                if (from.parentFile != folder) {
                    val to = freeFile(folder, from.name)
                    if (runCatching { folder.mkdirs(); moveFile(from, to) }.isSuccess) {
                        moves[from.path] = to.path
                        // Theirs is a copy of what the song has to lose: one that stays behind fails nothing.
                        sidesByTrack[track.path].orEmpty().forEach { side ->
                            val beside = File(folder, nameBeside(side, to))
                            if (!beside.exists()) runCatching { moveFile(File(side.path), beside) }
                        }
                        libraryWriter.expectMove(from.path, to.path)
                    } else {
                        failed++
                    }
                }
                _filesMove.update { it?.copy(done = it.done + 1) }
            }
            if (moves.isNotEmpty()) {
                librarySettings.followMoves(moves)
                scan(moves.keys + moves.values)
                mediaScanner.refresh()
            }
            _filesMove.update { it?.copy(failed = failed, isOver = true) }
        }
    }

    /** Has the move that is over seen: there is none to tell of any more. */
    fun endFilesMove() = _filesMove.update { move -> move?.takeUnless { it.isOver } }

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
        librarySettings.followMoves(mapOf(from.path to to.path))
        scan(listOf(from.path, to.path))
        mediaScanner.refresh()
    }

    /** Moves [from] to [to] - in one step on the same storage, by copying it across another. */
    private fun moveFile(from: File, to: File) {
        if (from.renameTo(to)) return
        try {
            from.copyTo(to)
            if (to.length() != from.length()) throw IOException("${from.name} was not copied whole")
            to.setLastModified(from.lastModified())
            if (!from.delete()) throw IOException("${from.name} could not be taken away")
        } catch (failure: IOException) {
            // Never in both places, nor in neither.
            if (from.exists()) to.delete()
            throw failure
        }
    }

    /** Has Android index [paths] - the one gone, the other there - so other apps see the file where it is now. */
    private suspend fun scan(paths: Collection<String>) = suspendCancellableCoroutine { continuation ->
        var left = paths.size
        MediaScannerConnection.scanFile(context, paths.toTypedArray(), null) { _, _ ->
            synchronized(paths) { if (--left == 0) continuation.resume(Unit) }
        }
    }
}
