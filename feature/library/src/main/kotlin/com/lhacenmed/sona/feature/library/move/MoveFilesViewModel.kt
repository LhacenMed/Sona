package com.lhacenmed.sona.feature.library.move

import android.content.Context
import android.os.Environment
import android.os.storage.StorageManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lhacenmed.sona.core.common.di.IoDispatcher
import com.lhacenmed.sona.core.data.LibraryRepository
import com.lhacenmed.sona.core.datastore.LibrarySettings
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.feature.scanner.filesystem.storageRoots
import com.lhacenmed.sona.feature.tageditor.FilesMove
import com.lhacenmed.sona.feature.tageditor.TrackFileChanges
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

/** A folder to move into, and how many of the library's songs and videos are in it, all folders inside counted. */
internal data class Destination(val path: String, val name: String, val itemCount: Int)

/** Where the files of [trackIds] can be moved: the device's folders, as they are - a library's empty ones too. */
@HiltViewModel(assistedFactory = MoveFilesViewModel.Factory::class)
internal class MoveFilesViewModel @AssistedInject constructor(
    @Assisted private val trackIds: List<Long>,
    @ApplicationContext private val context: Context,
    private val repository: LibraryRepository,
    private val fileChanges: TrackFileChanges,
    private val librarySettings: LibrarySettings,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(trackIds: List<Long>): MoveFilesViewModel
    }

    val tracks: StateFlow<List<Track>> = repository.tracksById
        .map { library -> trackIds.mapNotNull(library::get) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val move: StateFlow<FilesMove?> = fileChanges.filesMove

    /** Each storage of the device, by its root, as Android names it. */
    val storages: List<Destination> = context.storageRoots().map { root ->
        val volume = context.getSystemService(StorageManager::class.java).getStorageVolume(File(root))
        Destination(root, volume?.getDescription(context) ?: root.substringAfterLast('/'), itemCount = 0)
    }

    /** Where choosing starts: the music folder, where most are going. */
    val start: String = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC).let { music -> if (music.isDirectory) music.path else storages.first().path }

    /** The folders in the one at [path] - the storages, for null - less those hidden, and Android's own, which takes none. */
    suspend fun foldersIn(path: String?): List<Destination> = withContext(ioDispatcher) {
        if (path == null) return@withContext storages
        val counts = HashMap<String, Int>()
        for (track in repository.tracksById.value.values) {
            if (!track.folderPath.startsWith("$path/")) continue
            counts.merge(track.folderPath.drop(path.length + 1).substringBefore('/'), 1, Int::plus)
        }
        val isRoot = storages.any { it.path == path }
        File(path).listFiles { file -> file.isDirectory && !file.isHidden && !(isRoot && file.name == "Android") }.orEmpty()
            .map { Destination(it.path, it.name, counts[it.name] ?: 0) }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }

    /** The folders from a storage down to [path], [path] last. */
    fun levelsTo(path: String?): List<Destination> {
        val storage = storages.firstOrNull { path == it.path || path?.startsWith("${it.path}/") == true } ?: return emptyList()
        val inside = checkNotNull(path).removePrefix(storage.path).split('/').filter(String::isNotEmpty)
        return listOf(storage) + inside.runningFold(storage.path) { parent, name -> "$parent/$name" }.drop(1).map { Destination(it, it.substringAfterLast('/'), 0) }
    }

    fun isExcluded(path: String): Boolean = path in librarySettings.excludedFolders.value

    /** Makes the folder [name] in [parent] - null where that cannot be. */
    suspend fun createFolder(parent: String, name: String): String? = withContext(ioDispatcher) {
        File(parent, name.trim()).takeIf { it.isDirectory || it.mkdir() }?.path
    }

    fun moveTo(path: String) = fileChanges.moveAll(tracks.value, File(path))

    fun endMove() = fileChanges.endFilesMove()
}
