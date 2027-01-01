package com.lhacenmed.sona.feature.download

import android.content.Context
import android.media.MediaScannerConnection
import com.lhacenmed.sona.core.common.coroutines.runSuspendCatching
import com.lhacenmed.sona.core.common.network.NetworkMonitor
import com.lhacenmed.sona.core.common.storage.storageFolderAt
import com.lhacenmed.sona.core.data.LibraryRepository
import com.lhacenmed.sona.core.database.dao.DownloadDao
import com.lhacenmed.sona.core.database.entity.DownloadEntity
import com.lhacenmed.sona.core.database.entity.toDomain
import com.lhacenmed.sona.core.datastore.DownloadSettings
import com.lhacenmed.sona.core.designsystem.component.toast
import com.lhacenmed.sona.core.downloader.DirectTransfer
import com.lhacenmed.sona.core.downloader.DownloadEvent
import com.lhacenmed.sona.core.downloader.DownloadSource
import com.lhacenmed.sona.core.downloader.DownloadWorkspaces
import com.lhacenmed.sona.core.downloader.DownloadedBeforeException
import com.lhacenmed.sona.core.downloader.EmbeddedExtras
import com.lhacenmed.sona.core.downloader.Extraction
import com.lhacenmed.sona.core.downloader.HeldBytes
import com.lhacenmed.sona.core.downloader.LiveDownloads
import com.lhacenmed.sona.core.downloader.MediaInfo
import com.lhacenmed.sona.core.downloader.MediaResolver
import com.lhacenmed.sona.core.downloader.PlayerHotspots
import com.lhacenmed.sona.core.downloader.SavedCovers
import com.lhacenmed.sona.core.downloader.SavedNames
import com.lhacenmed.sona.core.downloader.YtDlp
import com.lhacenmed.sona.core.downloader.failureOf
import com.lhacenmed.sona.core.downloader.isStaleRead
import com.lhacenmed.sona.core.downloader.repairingReads
import com.lhacenmed.sona.core.downloader.retryingConnection
import com.lhacenmed.sona.core.model.Download
import com.lhacenmed.sona.core.model.DownloadBatch
import com.lhacenmed.sona.core.model.DownloadFailure
import com.lhacenmed.sona.core.model.DownloadKind
import com.lhacenmed.sona.core.model.DownloadOptions
import com.lhacenmed.sona.core.model.DownloadStatus
import com.lhacenmed.sona.core.model.DownloaderPreferences
import com.lhacenmed.sona.core.model.TITLE_FILE_NAME_TEMPLATE
import com.lhacenmed.sona.core.model.toFileName
import com.lhacenmed.sona.feature.download.work.DownloadNotifications
import com.lhacenmed.sona.feature.scanner.MediaScanner
import com.lhacenmed.sona.feature.tageditor.SongTagging
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** What stops a download already in the library - the copy found at [path]. See [LibraryCopies]. */
private class AlreadySavedException(val path: String) : Exception("Already in the library: $path")

/** Where [kind] is saved: the folder picked for it - or for what [runsCommand], where one is - which the library reads as any other. */
internal fun downloadFolderOf(preferences: DownloaderPreferences, kind: DownloadKind, runsCommand: Boolean): File =
    storageFolderAt(preferences.folderFor(kind, runsCommand))

/**
 * Runs the [DownloadQueue]: as many at once as the settings say, the longest waiting first - each read once (see
 * [MediaResolver]), downloaded straight from its site where its choices allow (see [DirectTransfer]) or by yt-dlp handed that
 * read, and every file saved brought into the library, carrying what its site gave it.
 */
@Singleton
class DownloadRunner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val queue: DownloadQueue,
    private val dao: DownloadDao,
    private val settings: DownloadSettings,
    private val resolver: MediaResolver,
    private val ytDlp: YtDlp,
    private val directTransfer: DirectTransfer,
    private val savedNames: SavedNames,
    private val playerHotspots: PlayerHotspots,
    private val mediaScanner: MediaScanner,
    private val workspaces: DownloadWorkspaces,
    private val networkMonitor: NetworkMonitor,
    private val logs: DownloadLogs,
    private val live: LiveDownloads,
    private val libraryCopies: LibraryCopies,
    private val libraryRepository: LibraryRepository,
    private val heldBytes: HeldBytes,
    private val channelPictures: ChannelPictureFinder,
) {
    /**
     * Runs what is queued until nothing is left that can start now. Whether any of it waits for the connection to come back -
     * cut off by the device going offline, to carry on from its last byte once it is online. [onlyStartedNow]: of it, only what
     * the user had start at once - see [DownloadQueue.startedNow] - the rest waiting for Wi-Fi.
     */
    suspend fun runQueue(onlyStartedNow: Boolean = false): Boolean = coroutineScope {
        // What is fetched is kept only for the downloads that may still carry on.
        workspaces.discardAllBut(dao.resumableIds().toSet())
        logs.discardAllBut(dao.ids().toSet())
        val active = mutableMapOf<Long, Job>()
        val waitingForNetwork = ConcurrentHashMap.newKeySet<Long>()
        while (true) {
            queue.changes.tryReceive()
            fun start(downloads: List<DownloadEntity>) = downloads.map(DownloadEntity::toDomain).forEach { download ->
                val job = launch { if (run(download)) waitingForNetwork += download.id }
                active[download.id] = job
                queue.track(download.id, job)
            }
            start(queue.waitingStartedNow(except = active.keys + waitingForNetwork))
            val room = settings.preferences.value.downloadsAtOnce - active.size
            if (room > 0 && !onlyStartedNow) start(dao.nextToRun(active.keys + waitingForNetwork, System.currentTimeMillis(), room))
            if (active.isEmpty()) break
            // Until one ends, or more is queued.
            select {
                active.values.forEach { job -> job.onJoin {} }
                queue.changes.onReceive {}
            }
            active.values.removeAll { !it.isActive }
        }
        waitingForNetwork.isNotEmpty()
    }

    /** Runs [download] to its end, or until it is stopped. Whether it waits for the connection to come back. */
    private suspend fun run(download: Download): Boolean {
        // The name the user gave it, where they gave one: what it is called everywhere, over its site's title.
        val name = download.options.fileName
        // Resumed, it starts from as far as it had got - never from nothing until its first figure comes.
        val held = queue.heldOf(download.id)
        var running = RunningDownload(download.id, download.title, downloadedBytes = held?.first, totalBytes = held?.second)
        fun show(next: RunningDownload) {
            running = next
            queue.setRunning(download.id, next)
        }
        show(running)
        dao.setStatus(download.id, DownloadStatus.RUNNING.name)
        val saved = mutableListOf<DownloadEvent.Saved>()
        var pageHeatmap: String? = null
        var picture = download.thumbnailUrl
        var kind = download.choices.kind
        // The playlist it is of: the one it was queued with, or - a playlist's own link, downloaded whole - that one.
        var playlist = download.batch
        val workspace = workspaces.of(download.id)
        live.resume(download.id)
        val log = logs.open(download.id)
        log.append("[sona] Downloading ${download.url} as ${download.choices.kind.name.lowercase()}")
        val outcome = runCatching {
            pageHeatmap = download(download, settings.preferences.value, workspace, onFound = { found ->
                show(running.copy(title = name ?: found.title))
                // Named as it starts, where it was queued before its link was read: queued named, it was said then.
                if (download.title == null) context.toast(context.getString(R.string.download_queued_one, name ?: found.title))
                picture = found.thumbnailUrl ?: picture
                kind = found.kindFor(kind)
                if (playlist == null && found.isPlaylist) playlist = DownloadBatch("playlist:${download.url}", found.title)
            }) { event ->
                when (event) {
                    // A playlist's next video counted from its start; one video alone, as far as it had got.
                    is DownloadEvent.Item -> show(
                        if (event.count == null) running.copy(title = name ?: event.title)
                        else running.copy(title = event.title, item = event.index, itemCount = event.count, downloadedBytes = null, totalBytes = null, isFetching = false),
                    )
                    is DownloadEvent.Progress -> {
                        show(running.copy(downloadedBytes = event.downloadedBytes, totalBytes = event.totalBytes, bytesPerSecond = event.bytesPerSecond, isFetching = true))
                        // The file playing, not the whole: what of it a seek bar can reach.
                        live.setFraction(download.id, event.fileFraction ?: event.fraction)
                    }
                    is DownloadEvent.Part -> live.addPart(download.id, event)
                    is DownloadEvent.Log -> {
                        log.append(event.line)
                        show(running.copy(line = event.line))
                    }
                    is DownloadEvent.Saved -> {
                        saved += event
                        log.append("[sona] Saved ${event.file.path}")
                    }
                }
            }
        }
        return withContext(NonCancellable) {
            if (outcome.isSuccess) show(running.copy(isFinishing = true))
            // A song saved as the song it is: found, tagged, covered and given its lyrics, before the library reads it.
            if (outcome.isSuccess && kind == DownloadKind.AUDIO && download.choices.savesAsSong) {
                log.append("[sona] Tagging as the song it is")
                // The song as it stands now - picked, or found as it began.
                val song = dao.byId(download.id)?.song
                saved.forEach { runCatching { SongTagging.tag(context, it.file, song, title = name) } }
            }
            // Its cover - the one now in each file, the song's where it was saved as one - as a picture of its own beside it.
            val covers = if (download.choices.savesCover && kind.isMedia) saved.mapNotNull { SavedCovers.saveBeside(it.file, picture) } else emptyList()
            // Whatever was saved before it stopped is the user's: brought into the library all the same.
            if (saved.isNotEmpty()) {
                bringIntoLibrary(saved.map { if (it.heatmapJson == null && pageHeatmap != null) it.copy(heatmapJson = pageHeatmap) else it }, covers)
                dao.setSaved(download.id, saved.joinToString("\n") { it.file.path }, saved.sumOf { it.file.length() }, System.currentTimeMillis())
                channelPictures.onSaved(saved.last().file.path)
            }
            val error = outcome.exceptionOrNull()
            // In the library's playlist of it too, with the copy the library held already where it was not downloaded for that.
            playlist?.let { batch ->
                val paths = saved.map { it.file.path } + listOfNotNull((error as? AlreadySavedException)?.path)
                runSuspendCatching { libraryRepository.addDownloaded(batch, paths, download.createdAt) }
            }
            // How the user stopped it, where they did - asked once.
            val stop = if (error is CancellationException) queue.stopOf(download.id) else null
            // Played as it downloaded, it is played on from the file saved - before what it was fetched into goes. Paused, it plays
            // on as far as it got, and waits there for the rest.
            if (stop != DownloadStop.PAUSE) live.finish(download.id, saved.firstOrNull()?.file?.takeIf { outcome.isSuccess })
            // Cut off by the device going offline, not failed: queued again, to carry on once it is back.
            val failure = error?.let { if (it is AlreadySavedException || it is DownloadedBeforeException) DownloadFailure.ALREADY_SAVED else failureOf(it) }
            val waitsForNetwork = error != null && error !is CancellationException && failure == DownloadFailure.NO_NETWORK &&
                !networkMonitor.isOnline.value
            when {
                error == null -> {
                    // Incognito, it leaves the list once saved, as clearing the history would take it: its files stay.
                    if (settings.preferences.value.isIncognito) dao.delete(listOf(download.id)) else dao.setStatus(download.id, DownloadStatus.DONE.name)
                    workspaces.discard(listOf(download.id))
                    queue.release(download.id)
                }
                error is CancellationException -> when (stop) {
                    DownloadStop.CANCEL -> {
                        dao.setStatus(download.id, DownloadStatus.CANCELED.name)
                        workspaces.discard(listOf(download.id))
                    }
                    // Paused as it was told to - see DownloadQueue.pause: not written again, which would undo a resume since.
                    DownloadStop.PAUSE -> {
                        queue.hold(download.id, running.downloadedBytes to running.totalBytes)
                        queue.heldOf(download.id)?.let { (done, total) -> workspaces.saveProgress(download.id, done, total) }
                    }
                    // Stopped with the worker, it is taken up again the next time the queue runs - and restarted, at once. Android
                    // stops the worker as its network goes, often before the download itself fails: it waits for it all the same.
                    DownloadStop.RESTART, null -> dao.setStatus(
                        download.id, DownloadStatus.QUEUED.name,
                        failure = DownloadFailure.NO_NETWORK.name.takeIf { stop == null && !networkMonitor.isOnline.value },
                    )
                }
                waitsForNetwork -> dao.setStatus(download.id, DownloadStatus.QUEUED.name, failure = DownloadFailure.NO_NETWORK.name)
                else -> {
                    dao.setStatus(download.id, DownloadStatus.FAILED.name, error.message, checkNotNull(failure).name)
                    queue.release(download.id)
                }
            }
            log.append(
                when {
                    error == null -> "[sona] Done"
                    error is CancellationException -> when (stop) {
                        DownloadStop.PAUSE -> "[sona] Paused"
                        DownloadStop.CANCEL -> "[sona] Canceled"
                        DownloadStop.RESTART -> "[sona] Stopped: starting again"
                        null -> "[sona] Stopped by Android: carrying on once it lets downloads run, or the network is back"
                    }
                    waitsForNetwork -> "[sona] Offline: carrying on once the connection is back"
                    else -> "ERROR: ${error.message}"
                },
            )
            log.close()
            queue.setRunning(download.id, null)
            if (error !is CancellationException && !waitsForNetwork) {
                val title = running.title ?: download.url
                DownloadNotifications.postResult(context, download.id, title, failure)
                // Why, and only why: a title first would push the reason out of a toast's two lines - its notification names it.
                failure?.let { context.toast(it.presentation.rowRes) }
            }
            waitsForNetwork
        }
    }

    /**
     * Downloads [queued], saying what it does to [onEvent]. The Most replayed graph its page hands its player, where it has
     * one - see [PlayerHotspots] - read beside the download: for what is saved with no graph of its own.
     */
    private suspend fun download(
        queued: Download,
        preferences: DownloaderPreferences,
        workspace: File,
        onFound: (MediaInfo) -> Unit,
        onEvent: (DownloadEvent) -> Unit,
    ): String? = coroutineScope {
        val extraction = resolver.resolveForDownload(queued.url, preferences, queued.options.requestHeaders)
        val info = extraction.info
        // Downloaded as what its link serves - see MediaInfo.kindFor - and kept as that from here on.
        val kind = info.kindFor(queued.choices.kind)
        val download = if (kind == queued.choices.kind) queued else queued.copy(choices = queued.choices.copy(kind = kind)).also { dao.setKind(it.id, kind.name) }
        val outputDir = downloadFolderOf(preferences, kind, runsCommand = download.options.commandArguments != null)
        dao.setFound(download.id, download.options.fileName ?: info.title, info.thumbnailUrl, info.uploader, info.site, info.durationSeconds)
        onFound(info)
        // A sound is found as the song it is first - picked, or looked for now: kept with it where it is saved as that song, so
        // it is shown as one as it downloads and tagged as the very one shown; and looked for in the library as that song.
        val isSound = download.choices.kind == DownloadKind.AUDIO && !info.isPlaylist
        val plan = if (isSound) download.options.song ?: SongTagging.planFor(info.track ?: info.title, info.artist ?: info.uploader) else null
        if (plan != null && download.options.song == null && download.choices.savesAsSong) dao.setSong(download.id, plan)
        // Already in the library, it is not downloaded again unless asked for once told so.
        if (!download.options.downloadsAgain && !info.isPlaylist && download.choices.kind.isMedia) {
            val song = plan?.let(SongTagging::summaryOf)
            val query = CopyQuery(
                download.url, info.id ?: videoIdOf(download.url), download.choices.kind, info.title,
                song?.title ?: info.track ?: info.title, song?.artist ?: info.artist ?: info.uploader, info.durationSeconds,
            )
            // Only a copy in the form asked for - and, for what is queued many at once, a playlist's or a watched channel's, only
            // a certain one: no one is there to be asked about one merely like it.
            libraryCopies.of(listOf(query))[download.url].orEmpty()
                .firstOrNull { it.isOf(formOf(download.choices, download.options)) && (download.batch == null || it.isExact) }
                ?.let { throw AlreadySavedException(it.path) }
        }
        if (!info.isPlaylist && kind != DownloadKind.SUBTITLES) carryOnFromStopped(download, info, preferences, onEvent)
        // One video's page, read as no one - not where the user goes by way of a proxy.
        val pageHeatmap = info.durationSeconds?.takeIf { !info.isPlaylist && preferences.activeProxy == null && download.choices.kind.isMedia }?.let { duration ->
            async { runSuspendCatching { playerHotspots.heatmapJson(download.url, duration) }.getOrNull() }
        }
        transfer(download, extraction, preferences, workspace, outputDir, onEvent)
        pageHeatmap?.await()
    }

    /**
     * Carries [download] on from what a stopped download of the same [info] fetched - paused or failed, its link since expired
     * or given again - where every byte of it is the file [download]'s link serves: see [HeldBytes]. The stopped one is then
     * the same download, and leaves the list for this one.
     */
    private suspend fun carryOnFromStopped(download: Download, info: MediaInfo, preferences: DownloaderPreferences, onEvent: (DownloadEvent) -> Unit) {
        heldBytes.mark(download.id, info)
        dao.stoppedBut(download.id).map(DownloadEntity::toDomain)
            .filter { fetchesSame(it.choices, it.options, download.choices, download.options) && heldBytes.isSameMedia(it.id, it.url, info, download.url) }
            .forEach { stopped ->
                val carried = try {
                    heldBytes.carryOver(stopped.id, download.id, info, download.options.requestHeaders, preferences) {
                        (dao.deleteStopped(stopped.id) > 0).also { taken ->
                            if (taken) {
                                queue.release(stopped.id)
                                live.finish(stopped.id, null)
                                logs.discard(listOf(stopped.id))
                                DownloadNotifications.cancelSettled(context, stopped.id)
                            }
                        }
                    }
                } catch (e: IOException) {
                    // Left as it is, to be carried on another time: this download goes on from what it holds.
                    onEvent(DownloadEvent.Log("[sona] Could not compare what an earlier download of it fetched: ${e.message}"))
                    null
                } ?: return@forEach
                onEvent(DownloadEvent.Log("[sona] Carrying on from the $carried bytes an earlier download of it fetched, the same file at this link"))
            }
    }

    /**
     * Fetches [download] from [extraction], and from as many further reads of its link as it takes - see [repairingReads]. A
     * playlist's videos are each read by yt-dlp as they are downloaded: another read of its list repairs none of them.
     */
    private suspend fun transfer(
        download: Download,
        extraction: Extraction,
        preferences: DownloaderPreferences,
        workspace: File,
        outputDir: File,
        onEvent: (DownloadEvent) -> Unit,
    ) {
        // The saved commands added to its kind and for its link, as they stand when it starts, beside the one picked.
        val options = download.options.copy(commandArguments = dao.commandArgumentsFor(download.choices.kind, download.url, download.options.commandArguments))
        val info = extraction.info
        val name = options.fileName ?: info.title.toFileName().takeIf { preferences.fileNameTemplate == TITLE_FILE_NAME_TEMPLATE }
        // Named by its id too, or not one song or video, it is no other's.
        if (name == null || info.isPlaylist || !download.choices.kind.isMedia) {
            return transferNamed(download, extraction, options, preferences, workspace, outputDir, onEvent)
        }
        savedNames.holding(outputDir, name, isSame = { file -> EmbeddedExtras.linkOf(file)?.let { isSameVideo(it, download.url) } == true }) { free ->
            transferNamed(download, extraction, options.copy(fileName = free), preferences, workspace, outputDir, onEvent)
        }
    }

    /** [transfer], with [options] as they stand, the file's name settled. */
    private suspend fun transferNamed(
        download: Download,
        extraction: Extraction,
        options: DownloadOptions,
        preferences: DownloaderPreferences,
        workspace: File,
        outputDir: File,
        onEvent: (DownloadEvent) -> Unit,
    ) {
        var fetchedBytes = 0L
        val counting = { event: DownloadEvent ->
            if (event is DownloadEvent.Progress) fetchedBytes = maxOf(fetchedBytes, event.downloadedBytes ?: 0)
            onEvent(event)
        }
        suspend fun fetch(read: Extraction) = fetchFrom(read, download, options, preferences, workspace, outputDir, { fetchedBytes }, counting)
        if (extraction.info.isPlaylist) return fetch(extraction)
        try {
            repairingReads(
                first = extraction,
                fetchedBytes = { fetchedBytes },
                readAgain = { refused, attempt ->
                    onEvent(DownloadEvent.Log("[sona] The site refused what ${readerOf(refused)} read: reading the link again ($attempt)"))
                    resolver.readAgain(download.url, preferences, download.options.requestHeaders, refused)
                        .also { onEvent(DownloadEvent.Log("[sona] Read by ${readerOf(it)}: carrying on")) }
                },
                download = ::fetch,
            )
        } catch (e: Exception) {
            // Tried again, it starts from a new read, not from the one refused last.
            if (isStaleRead(e)) resolver.forget(download.url)
            throw e
        }
    }

    private fun readerOf(extraction: Extraction) = if (extraction.isYtDlps) "yt-dlp" else "the app"

    /** Fetches [download] from [extraction]: straight from its site where its choices allow, else by yt-dlp. */
    private suspend fun fetchFrom(
        extraction: Extraction,
        download: Download,
        options: DownloadOptions,
        preferences: DownloaderPreferences,
        workspace: File,
        outputDir: File,
        fetchedBytes: () -> Long,
        onEvent: (DownloadEvent) -> Unit,
    ) {
        val info = extraction.info
        directTransfer.formatFor(info, download.choices, options, preferences)?.let { format ->
            return retryingConnection(
                isOnline = { networkMonitor.isOnline.value },
                fetchedBytes = fetchedBytes,
                onRetry = { onEvent(DownloadEvent.Log("[sona] $it")) },
            ) { directTransfer.download(info, format, preferences, workspace, outputDir, options.fileName, onEvent) }
        }

        // The read, still good, is handed over, so yt-dlp does not read the link again - and the captions to embed are chosen
        // from it. A playlist's videos are each read as they are downloaded.
        val infoFile = if (!info.isPlaylist && extraction.isFresh()) {
            File(context.cacheDir, "download-info/${download.id}.json").apply {
                parentFile?.mkdirs()
                writeText(extraction.json)
            }
        } else {
            null
        }
        try {
            ytDlp.download(DownloadSource(download.url, infoFile), download.choices, options, preferences, workspace, outputDir, onEvent)
        } catch (_: DownloadedBeforeException) {
            // yt-dlp's archive keeps every video it ever saved, deleted since or not: the library, just looked through - see
            // download - holds no copy of it, so it is gone, and downloaded again. A playlist's videos are not looked for.
            if (info.isPlaylist) throw DownloadedBeforeException()
            onEvent(DownloadEvent.Log("[sona] Downloaded before, but no longer on the device: downloading it again"))
            ytDlp.download(DownloadSource(download.url, infoFile), download.choices, options.copy(downloadsAgain = true), preferences, workspace, outputDir, onEvent)
        } finally {
            infoFile?.delete()
        }
    }

    /**
     * Writes into each of the [saved] files what its site gave it - see [EmbeddedExtras] - then has Android index them and the
     * [covers] saved beside them, and the library read them in, with all they carry.
     */
    private suspend fun bringIntoLibrary(saved: List<DownloadEvent.Saved>, covers: List<File>) {
        saved.forEach { runCatching { EmbeddedExtras.write(it.file, it.heatmapJson, it.chaptersJson, it.statsJson) } }
        val files = saved.map { it.file } + covers
        suspendCancellableCoroutine { continuation ->
            var left = files.size
            MediaScannerConnection.scanFile(context, files.map(File::getPath).toTypedArray(), null) { _, _ ->
                synchronized(this) { if (--left == 0) continuation.resume(Unit) }
            }
        }
        runSuspendCatching { mediaScanner.refresh() }
    }
}
