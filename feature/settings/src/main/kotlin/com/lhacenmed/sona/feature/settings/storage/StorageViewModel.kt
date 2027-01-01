package com.lhacenmed.sona.feature.settings.storage

import android.content.Context
import android.os.Process
import android.os.storage.StorageManager
import android.app.usage.StorageStatsManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil3.SingletonImageLoader
import com.lhacenmed.sona.core.common.coroutines.launchOperation
import com.lhacenmed.sona.core.common.storage.bytesOnDisk
import com.lhacenmed.sona.core.data.artist.ArtistPictures
import com.lhacenmed.sona.core.downloader.DownloaderRuntime
import com.lhacenmed.sona.core.vault.vaultDirectory
import com.lhacenmed.sona.feature.download.DownloadQueue
import com.lhacenmed.sona.feature.download.UnfinishedDownload
import com.lhacenmed.sona.feature.scanner.MediaScanner
import com.lhacenmed.sona.feature.scanner.service.ScanService
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The library database's file, as Room names it, and the journal files beside it. */
private const val DATABASE_FILE_NAME = "sona.db"
private val DatabaseFileSuffixes = listOf("", "-wal", "-shm")

/** The room the app takes, and what it goes to. */
data class StorageUse(
    val totalBytes: Long,
    /** The app itself: as installed, its programs unpacked, and what Android compiles of it to run it fast. */
    val appBytes: Long,
    val imageCacheBytes: Long,
    val libraryBytes: Long,
    val artistPicturesBytes: Long,
    val downloaderBytes: Long,
    val unfinishedDownloadsBytes: Long,
    val privateFolderBytes: Long,
) {
    /** All else - the other caches, the pages signed in on, the settings. */
    val otherBytes: Long
        get() = (totalBytes - appBytes - imageCacheBytes - libraryBytes - artistPicturesBytes - downloaderBytes - unfinishedDownloadsBytes - privateFolderBytes)
            .coerceAtLeast(0L)
}

/** What the app keeps on the device - the storage section's sizes - and the ways to reclaim or rebuild it. */
@HiltViewModel
class StorageViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val downloadQueue: DownloadQueue,
    private val downloaderRuntime: DownloaderRuntime,
    private val artistPictures: ArtistPictures,
    mediaScanner: MediaScanner,
) : ViewModel() {

    private val _use = MutableStateFlow<StorageUse?>(null)

    /** The room the app takes and what it goes to - null until measured. */
    val use: StateFlow<StorageUse?> = _use.asStateFlow()

    private val _unfinishedDownloads = MutableStateFlow(emptyList<UnfinishedDownload>())

    /** The downloads stopped before their end that still take room. */
    val unfinishedDownloads: StateFlow<List<UnfinishedDownload>> = _unfinishedDownloads.asStateFlow()

    val isScanning: StateFlow<Boolean> = mediaScanner.isScanning

    init {
        // Measured now, and again as every scan ends - the database it rebuilt.
        viewModelScope.launch { isScanning.collect { if (!it) measure() } }
    }

    /** Reads every track again, whatever the last scan found - in the background, shown in a notification. */
    fun rescan() {
        ScanService.start(context)
    }

    /** Empties the image cache - on disk and in memory - reporting how it went to [onFinished]. */
    fun clearImageCache(onFinished: (succeeded: Boolean) -> Unit) {
        viewModelScope.launchOperation(onFinished) {
            val imageLoader = SingletonImageLoader.get(context)
            imageLoader.memoryCache?.clear()
            withContext(Dispatchers.IO) { imageLoader.diskCache?.clear() }
            measure()
        }
    }

    /** Deletes the downloads [ids], with what they fetched - see [unfinishedDownloads]. */
    fun deleteUnfinishedDownloads(ids: Set<Long>, onFinished: (succeeded: Boolean) -> Unit) {
        viewModelScope.launchOperation(onFinished) {
            downloadQueue.deleteUnfinished(ids)
            measure()
        }
    }

    private fun measure() {
        viewModelScope.launch(Dispatchers.IO) {
            val unfinished = downloadQueue.unfinished()
            _unfinishedDownloads.value = unfinished
            val database = context.getDatabasePath(DATABASE_FILE_NAME)
            val stats = context.getSystemService(StorageStatsManager::class.java)
                .queryStatsForPackage(StorageManager.UUID_DEFAULT, context.packageName, Process.myUserHandle())
            _use.value = StorageUse(
                totalBytes = stats.appBytes + stats.dataBytes,
                appBytes = stats.appBytes,
                imageCacheBytes = SingletonImageLoader.get(context).diskCache?.size ?: 0L,
                libraryBytes = DatabaseFileSuffixes.sumOf { File(database.path + it).length() },
                artistPicturesBytes = artistPictures.bytesOnDisk(),
                downloaderBytes = downloaderRuntime.bytesOnDisk(),
                unfinishedDownloadsBytes = unfinished.sumOf { it.bytes },
                privateFolderBytes = context.vaultDirectory.bytesOnDisk(),
            )
        }
    }
}
