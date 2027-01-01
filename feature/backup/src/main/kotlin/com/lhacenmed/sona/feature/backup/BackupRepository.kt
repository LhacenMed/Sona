package com.lhacenmed.sona.feature.backup

import com.lhacenmed.sona.core.common.storage.DownloaderFiles
import com.lhacenmed.sona.core.model.FAVORITES_PLAYLIST_ID
import com.lhacenmed.sona.core.model.sort.SortableList
import com.lhacenmed.sona.feature.backup.library.planDownloadsMerge
import android.content.Context
import android.net.ConnectivityManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import androidx.core.content.pm.PackageInfoCompat
import androidx.room.withTransaction
import com.lhacenmed.sona.core.common.di.IoDispatcher
import com.lhacenmed.sona.core.data.LibrarySubtitleStore
import com.lhacenmed.sona.core.data.background.CustomBackgroundImages
import com.lhacenmed.sona.core.data.artist.ArtistPictures
import com.lhacenmed.sona.core.data.playlist.PlaylistCoverImages
import com.lhacenmed.sona.core.database.ArtistIdsConverter
import com.lhacenmed.sona.core.database.SonaDatabase
import com.lhacenmed.sona.core.database.dao.BackupDao
import com.lhacenmed.sona.core.database.dao.AddedDateDao
import com.lhacenmed.sona.core.database.entity.AddedDateEntity
import com.lhacenmed.sona.feature.backup.drive.DriveAccessLostException
import com.lhacenmed.sona.feature.backup.media.MissingMedia
import com.lhacenmed.sona.feature.backup.media.restoredAddedDates
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import com.lhacenmed.sona.core.database.entity.PlaylistCoverSource
import com.lhacenmed.sona.core.datastore.PlayerStyleSettings
import com.lhacenmed.sona.core.datastore.SettingsBackup
import com.lhacenmed.sona.core.designsystem.theme.CustomFontLoader
import com.lhacenmed.sona.feature.backup.archive.BackupArchive
import com.lhacenmed.sona.feature.backup.archive.BackupCipher
import com.lhacenmed.sona.feature.backup.archive.BackupContents
import com.lhacenmed.sona.feature.backup.archive.BackupEntries
import com.lhacenmed.sona.feature.backup.archive.BackupKey
import com.lhacenmed.sona.feature.backup.archive.UnsupportedBackupException
import com.lhacenmed.sona.feature.backup.drive.DriveBackups
import com.lhacenmed.sona.feature.backup.library.LocalLibrary
import com.lhacenmed.sona.feature.backup.library.planLibraryMerge
import com.lhacenmed.sona.core.data.fingerprint.MediaFingerprints
import com.lhacenmed.sona.feature.backup.media.CloudMediaStore
import com.lhacenmed.sona.feature.backup.media.LibraryFile
import com.lhacenmed.sona.feature.backup.media.MediaPlan
import com.lhacenmed.sona.feature.backup.media.MediaRestorer
import com.lhacenmed.sona.feature.backup.media.reconcileMedia
import com.lhacenmed.sona.feature.backup.media.restoreSideFile
import com.lhacenmed.sona.feature.backup.media.sideFilesOnDevice
import com.lhacenmed.sona.feature.scanner.MediaScanner
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Base64
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

private const val RESTORE_DIRECTORY_NAME = "restore"
private const val INCOMING_DIRECTORY_NAME = ".incoming"
private const val FILES_TO_RESTORE_NAME = "files-to-restore"
private const val PARTS_TO_RESTORE_NAME = "parts-to-restore"
private const val RESTORE_KEY_NAME = "key"

/** How many files download at once - as many as upload at once, see `DriveMedia`. */
private const val PARALLEL_DOWNLOADS = 4

/** How a backup ended. */
enum class BackupOutcome {
    /** Nothing written: it would have held just what the last one did. */
    UNCHANGED,

    SAVED,

    /** Saved, its music and videos waiting for Wi-Fi to go to Drive. */
    SAVED_FILES_WAITING,

    /** Saved, some of its music and videos not uploaded for an error - for the next backup to try again. */
    SAVED_FILES_LEFT,

    /** Saved, some of its music and videos not uploaded for want of room in Drive. */
    SAVED_DRIVE_FULL,
}

/**
 * What restoring an opened backup would do, worked out before anything changes: when it was made, and the files it can
 * bring back from Drive - none where Drive is connected but [isDriveUnreachable], to be looked at again.
 */
data class RestorePreview(
    val createdAt: Long,
    /** The device it was made on - none for a backup from before that was kept. */
    val device: BackupDevice?,
    val files: RestoreFiles,
    val isDriveUnreachable: Boolean,
    /** How much of the user's own it holds - see [RestoreSummary]. */
    val summary: RestoreSummary = RestoreSummary(),
)

/** How much a backup holds of what the user made: their own [playlists], their [favorites], and the [plays] of their history. */
data class RestoreSummary(val playlists: Int = 0, val favorites: Int = 0, val plays: Int = 0)

/** A part of a backup's library that a restore can leave out - every part comes back unless chosen otherwise. */
enum class RestorePart { SETTINGS, PLAYLISTS, FAVORITES, HISTORY }

/** How opening a backup went. */
sealed interface OpenedBackup {
    data class Ready(val preview: RestorePreview) : OpenedBackup

    /** Encrypted with a passphrase this device does not hold. */
    data object NeedsPassphrase : OpenedBackup

    data object WrongPassphrase : OpenedBackup

    /** Made by a later version of Sona. */
    data object Unsupported : OpenedBackup

    /** Not a backup, or a damaged one. */
    data object Unreadable : OpenedBackup
}

/**
 * Backs the user's library up, and restores one - the one place either is done.
 *
 * A backup holds what the user made - playlists, favorites, hand-made orders, play history, resume positions -
 * every setting, and the user's own covers, artists' pictures, background and font. It is kept on this device, and in Google Drive
 * once that is connected - one at each, the latest, in place of the one before. The library's music and videos
 * are listed by fingerprint, not carried - only the lyrics and subtitle files beside them are: Drive keeps one copy
 * of each file, and a restore compares the list with this device and brings back, from Drive, only what it lacks.
 *
 * A restore merges rather than replaces, and every step of it keeps what is already there, so it can run again
 * from the start - after being cut short, or once restored files are in - and arrive at the same library.
 */
@Singleton
class BackupRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: SonaDatabase,
    private val backupDao: BackupDao,
    private val settingsBackup: SettingsBackup,
    private val playerStyleSettings: PlayerStyleSettings,
    private val playlistCoverImages: PlaylistCoverImages,
    private val artistPictures: ArtistPictures,
    private val customBackgroundImages: CustomBackgroundImages,
    private val fingerprints: MediaFingerprints,
    private val localBackups: LocalBackups,
    private val backupSettings: BackupSettings,
    private val mediaScanner: MediaScanner,
    private val driveBackups: DriveBackups,
    private val backupFolders: BackupFolders,
    private val librarySubtitles: LibrarySubtitleStore,
    private val addedDateDao: AddedDateDao,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    /**
     * One backup at a time - a user's, an automatic one, the one waiting for Wi-Fi - and no deleting while one runs:
     * two at once would upload the same files twice, and tidying Drive could take files a backup is still uploading.
     */
    private val runs = Mutex()

    /** Where an opened backup is unpacked until it is restored - kept across a restart, so a restore can resume. */
    private val restoreDirectory get() = File(context.noBackupFilesDir, RESTORE_DIRECTORY_NAME)

    /** Encrypts every backup from now on with a key made from [passphrase] - or, for null, none. */
    suspend fun encryptBackups(passphrase: CharArray?) {
        val key = withContext(Dispatchers.Default) { passphrase?.let(BackupCipher::newKey) }
        backupSettings.setKey(key)
    }

    /**
     * Makes a backup, and keeps it on this device - and in Drive, with the library's files Drive does not have yet,
     * uploaded over Wi-Fi, or on mobile data too where the user allows it. Nothing is written when the last backup
     * already holds the same and is kept whole everywhere it should be - see [isCurrent].
     *
     * It goes in [BackupStep] order, each step said to [onProgress]: the library read, the files uploaded, then the
     * backup saved - on this device, then in Drive - last, so the backup Drive keeps never lists a file it lacks.
     */
    suspend fun backUp(onProgress: (BackupProgress) -> Unit): BackupOutcome = runs.withLock { withContext(ioDispatcher) {
        val isDriveConnected = backupSettings.isDriveConnectedNow()
        val foldersLeftOut = backupFolders.foldersLeftOutNow()
        val trackFiles = backupDao.trackFiles()
        val pathOf = trackFiles.associate { it.id to it.path }
        val media = trackFiles.mapIndexedNotNull { index, track ->
            onProgress(BackupProgress(BackupStep.CHECKING_FILES, index, trackFiles.size))
            val fingerprint = fingerprints.of(track.path) ?: return@mapIndexedNotNull null
            val file = File(track.path)
            BackedUpMedia(
                fingerprint = fingerprint,
                path = track.path,
                sizeBytes = file.length(),
                modifiedAt = file.lastModified(),
                isVideo = track.isVideo,
                isKeptInDrive = backupFolders.isBackedUp(track.folderPath, track.path, track.isVideo, foldersLeftOut),
                durationMs = track.durationMs,
                addedAtSeconds = track.dateAddedSeconds,
            )
        }
        // Storage access taken back: a backup naming no file would take the place of a good one, and empty Drive.
        if (media.isEmpty() && trackFiles.isNotEmpty()) throw IOException("None of the library's files can be read")
        onProgress(BackupProgress(BackupStep.READING_LIBRARY))

        val playlists = backupDao.playlists()
        val coverFiles = playlists.mapNotNull { playlist ->
            val file = playlist.coverImageUri?.takeIf { playlist.coverSource == PlaylistCoverSource.IMAGE }?.let(::fileOf)
            file?.takeIf { it.isFile }?.let { playlist.id to it }
        }.toMap()
        val pictures = artistPictures.kept()
        val playlistTracks = backupDao.playlistTracks().groupBy { it.playlistId }
        val videoSubtitleRows = backupDao.videoSubtitles()
        val subtitleFiles = videoSubtitleRows.mapNotNull { row ->
            val file = row.attachedName?.let { librarySubtitles.attachedFile(row.trackId, it) }
            file?.takeIf { it.isFile }?.let { row.trackId to it }
        }.toMap()
        // Each kept in the backup as `7.fr`, beside the attached file's `7`.
        val translationFiles = videoSubtitleRows.associate { row -> row.trackId to librarySubtitles.translationFiles(row.trackId) }
        val sideFiles = sideFilesOnDevice(media.map { it.path })
        // Each kept in the backup by a number, once, however many tracks it lies beside.
        val sideFileNames = sideFiles.map { it.path }.distinct().withIndex().associate { (index, path) -> path to index.toString() }
        val library = BackupLibrary(
            playlists = playlists.map { playlist ->
                BackedUpPlaylist(
                    id = playlist.id,
                    name = playlist.name,
                    isBuiltIn = playlist.isBuiltIn,
                    createdAt = playlist.createdAt,
                    modifiedAt = playlist.modifiedAt,
                    coverSource = playlist.coverSource,
                    coverTrackPath = playlist.coverTrackId?.let(pathOf::get),
                    coverImage = playlist.id.toString().takeIf { playlist.id in coverFiles },
                    tracks = playlistTracks[playlist.id].orEmpty().mapNotNull { row ->
                        pathOf[row.trackId]?.let { BackedUpPlaylistTrack(it, row.addedAt) }
                    },
                    isPinned = playlist.isPinned,
                    position = playlist.position,
                    isGrouped = playlist.isGrouped,
                    downloadKey = playlist.downloadKey,
                    isChannel = playlist.isChannel,
                    folder = playlist.folder,
                    coverShuffle = playlist.coverShuffle,
                    coverTrackPaths = playlist.coverTrackIds.mapNotNull(pathOf::get),
                )
            },
            favoriteCollections = backupDao.favoriteCollections().map { BackedUpFavoriteCollection(it.collection, it.favoritedAt) },
            arrangements = backupDao.arrangements().mapNotNull { row ->
                pathOf[row.trackId]?.let { BackedUpArrangement(row.list, row.instanceId, it, row.position) }
            },
            playStats = backupDao.playStats().mapNotNull { row ->
                pathOf[row.trackId]?.let { BackedUpPlayStats(it, row.playCount, row.lastPlayedAt) }
            },
            listens = backupDao.listens().mapNotNull { row ->
                pathOf[row.trackId]?.let {
                    BackedUpListen(it, row.startedAt, row.utcOffsetSeconds, row.listenedMs, row.isPlay, row.isVideo, row.heardShare, row.isChosen, row.isSkipped)
                }
            },
            tasteSignals = backupDao.tasteSignals().mapNotNull { row ->
                pathOf[row.trackId]?.let { BackedUpTasteSignal(it, row.at, row.kind, row.strength) }
            },
            resumePositions = backupDao.resumePositions().mapNotNull { row ->
                pathOf[row.trackId]?.let { BackedUpResumePosition(it, row.positionMs) }
            },
            watchedVideos = backupDao.watchedVideos().mapNotNull { row ->
                pathOf[row.trackId]?.let { BackedUpWatchedVideo(it, row.watchedAt) }
            },
            videoBookmarks = backupDao.videoBookmarks().mapNotNull { row ->
                pathOf[row.trackId]?.let { BackedUpVideoBookmark(it, row.positionMs) }
            },
            lyricsOffsets = backupDao.lyricsOffsets().mapNotNull { row ->
                pathOf[row.trackId]?.let { BackedUpLyricsOffset(it, row.offsetMs) }
            },
            media = media,
            videoSubtitles = videoSubtitleRows.mapNotNull { row ->
                pathOf[row.trackId]?.let { path ->
                    BackedUpVideoSubtitle(
                        path = path,
                        attachedName = row.attachedName,
                        attachedFile = row.trackId.toString().takeIf { row.trackId in subtitleFiles },
                        offsetMs = row.offsetMs,
                        choice = row.choice,
                        translations = translationFiles[row.trackId].orEmpty().mapValues { (language, _) -> "${row.trackId}.$language" },
                    )
                }
            },
            replayHeatmaps = backupDao.replayHeatmaps().mapNotNull { row ->
                pathOf[row.trackId]?.let { BackedUpReplayHeatmap(it, row.durationMs, row.playedMs.toBase64()) }
            },
            downloads = localDownloads(),
            sideFiles = sideFiles.map { BackedUpSideFile(it.trackPath, it.path, sideFileNames.getValue(it.path)) },
            artistPictures = pictures.map { BackedUpArtistPicture(it.artistId, it.sourceUrl) },
        )
        val settings = settingsBackup.read()
        val files = buildMap<String, () -> InputStream?> {
            coverFiles.forEach { (playlistId, file) -> put(BackupEntries.cover(playlistId.toString())) { file.inputStream() } }
            pictures.filter { it.isChosen }.forEach { picture ->
                // One replaced while the backup is made is left out, for the next to carry.
                put(BackupEntries.artistPicture(picture.artistId)) { runCatching { picture.uri?.let(::fileOf)?.inputStream() }.getOrNull() }
            }
            subtitleFiles.forEach { (trackId, file) -> put(BackupEntries.subtitle(trackId.toString())) { file.inputStream() } }
            translationFiles.forEach { (trackId, files) ->
                files.forEach { (language, file) -> put(BackupEntries.subtitle("$trackId.$language")) { file.inputStream() } }
            }
            sideFileNames.forEach { (path, name) ->
                // The user's own files, in folders anything may change: one gone since it was found is left out.
                put(BackupEntries.sideFile(name)) { runCatching { File(path).inputStream() }.getOrNull() }
            }
            playerStyleSettings.appearance.value.customBackground.imageUri?.let { uri ->
                // An image picked before copies were kept is read through its grant, as long as that still holds.
                put(BackupEntries.BACKGROUND) { runCatching { context.contentResolver.openInputStream(Uri.parse(uri)) }.getOrNull() }
            }
            CustomFontLoader.fontDirectory(context).listFiles { file -> file.isFile && file.extension == "ttf" }.orEmpty().forEach { font ->
                put(BackupEntries.font(font.name)) { font.inputStream() }
            }
            // The sites signed in on, and what was downloaded once - the downloader's own files of the user's.
            DownloaderFiles.cookies(context).takeIf { it.isFile }?.let { put(BackupEntries.DOWNLOAD_COOKIES) { it.inputStream() } }
            DownloaderFiles.archive(context).takeIf { it.isFile }?.let { put(BackupEntries.DOWNLOAD_ARCHIVE) { it.inputStream() } }
        }

        val key = backupSettings.key()
        // Sealed with another key, or none, the same library is another backup.
        val content = BackupArchive.contentFingerprint(library, settings, files) + key?.salt?.toBase64().orEmpty()
        onProgress(BackupProgress(BackupStep.CHECKING_LAST_BACKUP))
        if (isCurrent(content, key, media, isDriveConnected)) return@withContext BackupOutcome.UNCHANGED
        val createdAt = System.currentTimeMillis()
        val device = thisDevice(context)
        val manifest = BackupManifest(BACKUP_FORMAT_VERSION, createdAt, appVersionCode(), device)
        val name = backupFileName(createdAt)
        val write: (OutputStream) -> Unit = { output ->
            BackupArchive.write(key?.let { BackupCipher.encrypting(output, it) } ?: output, manifest, library, settings, files)
        }
        // The backup on this device waits on nothing of Drive's: one Drive fails is still saved here, then reported.
        var driveFailure: IOException? = null
        val outcome = when {
            !isDriveConnected -> BackupOutcome.SAVED
            !backupSettings.usesMobileDataNow() && !isOnWifi() -> BackupOutcome.SAVED_FILES_WAITING
            else -> try {
                val upload = driveBackups.media(key).upload(media.filter { it.isKeptInDrive }, onProgress)
                when {
                    upload.leftForSpace > 0 -> BackupOutcome.SAVED_DRIVE_FULL
                    upload.failed > 0 -> BackupOutcome.SAVED_FILES_LEFT
                    else -> BackupOutcome.SAVED
                }
            } catch (e: IOException) {
                driveFailure = e
                BackupOutcome.SAVED
            }
        }
        onProgress(BackupProgress(BackupStep.SAVING_ON_DEVICE))
        val localChecksum = keep(localBackups, name, device, write)
        driveFailure?.let { throw it }
        var driveChecksum: String? = null
        if (isDriveConnected) {
            onProgress(BackupProgress(BackupStep.SAVING_TO_DRIVE))
            driveChecksum = keep(driveBackups, name, device, write)
            // Only once every file is there: what a file still on its way replaces is all Drive has of it until then.
            // And only with every file read: one out of reach - on a memory card taken out - is in Drive still, unlisted.
            if (outcome == BackupOutcome.SAVED && media.size == trackFiles.size) {
                onProgress(BackupProgress(BackupStep.CLEANING_DRIVE))
                collectDriveMedia(key)
            }
        }
        // A backup whose files did not all go is not the last word: the next automatic one is made all the same.
        if (outcome != BackupOutcome.SAVED) return@withContext outcome
        backupSettings.recordBackup(createdAt, LastBackup(content, name, localChecksum, driveChecksum))
        BackupOutcome.SAVED
    } }

    /**
     * Whether the last backup already holds [content], and is kept whole everywhere backups go: on this device and,
     * while connected, in Drive - with every file it keeps there whole - each byte for byte as written. One that is not
     * is replaced by the backup made instead, so a damaged one is never kept.
     */
    private suspend fun isCurrent(content: String, key: BackupKey?, media: List<BackedUpMedia>, isDriveConnected: Boolean): Boolean {
        val last = backupSettings.lastBackup()?.takeIf { it.content == content } ?: return false
        if (!isKeptWhole(localBackups, last.name, last.localChecksum)) return false
        if (!isDriveConnected) return true
        return try {
            isKeptWhole(driveBackups, last.name, last.driveChecksum ?: return false) &&
                driveBackups.media(key).isSettled(media.filter { it.isKeptInDrive })
        } catch (_: IOException) {
            false // Drive out of reach: the backup is made, and says so where Drive is needed.
        }
    }

    /** Whether the backup [destination] keeps is the one named [name], byte for byte as written - its [checksum]. */
    private suspend fun isKeptWhole(destination: BackupDestination, name: String, checksum: String): Boolean {
        val kept = destination.list().firstOrNull()?.takeIf { it.name == name } ?: return false
        return destination.checksumOf(kept) == checksum
    }

    /**
     * Deletes a backup from this device, as [onDevice], and from Drive, as [inDrive] - each where given - and then from
     * Drive the files no backup kept still lists.
     */
    suspend fun delete(onDevice: StoredBackup?, inDrive: StoredBackup?) = runs.withLock {
        onDevice?.let { localBackups.delete(it) }
        if (inDrive == null) return@withLock
        driveBackups.delete(inDrive)
        collectDriveMedia(backupSettings.key())
    }

    /**
     * Adds the backup [write] writes to [destination], as [name], in place of every one kept there before that it may
     * replace - see [BackupDestination.isReplaceable] - only once it is kept whole, so there is never none. The checksum of what it kept.
     */
    private suspend fun keep(destination: BackupDestination, name: String, device: BackupDevice, write: (OutputStream) -> Unit): String {
        val checksum = destination.add(name, device, write)
        destination.list().filter { it.name != name && destination.isReplaceable(it) }.forEach { destination.delete(it) }
        return checksum
    }

    /**
     * Deletes from Drive each file no backup still kept - here or there - lists. Files of encrypted backups are
     * named with their key, so their folder is tidied only when every encrypted backup kept opens with [key], and
     * emptied once none is kept at all.
     */
    private suspend fun collectDriveMedia(key: BackupKey?) {
        val plainFiles = HashSet<String>()
        val sealedFiles = HashSet<String>()
        var hasSealedBackups = false
        var areSealedBackupsReadable = true
        try {
            for (destination in listOf(localBackups, driveBackups)) {
                for (backup in destination.list()) {
                    destination.open(backup).buffered().use { input ->
                        val salt = BackupCipher.saltOf(input)
                        when {
                            salt == null -> plainFiles += BackupArchive.driveFingerprints(input)
                            key != null && key.salt.contentEquals(salt) -> {
                                hasSealedBackups = true
                                sealedFiles += BackupArchive.driveFingerprints(BackupCipher.decrypting(input, key))
                            }
                            else -> {
                                hasSealedBackups = true
                                areSealedBackupsReadable = false
                            }
                        }
                    }
                }
            }
            driveBackups.media(null).keepOnly(plainFiles)
            when {
                !hasSealedBackups -> driveBackups.deleteSealedMedia()
                key != null && areSealedBackupsReadable -> driveBackups.media(key).keepOnly(sealedFiles)
            }
        } catch (_: IOException) {
            // Tidying is not the backup: what it leaves now, the next backup tidies.
        }
    }

    /** On Wi-Fi - or any network that costs nothing, which is what Android says a metered one is not. */
    private fun isOnWifi(): Boolean =
        context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == false

    /**
     * Opens the backup [open] reads - with [passphrase] where it is encrypted with one this device does not hold -
     * and works out what restoring it would do.
     */
    suspend fun open(open: suspend () -> InputStream, passphrase: CharArray?): OpenedBackup = withContext(ioDispatcher) {
        var isEncrypted = false
        try {
            open().buffered().use { input ->
                val salt = BackupCipher.saltOf(input)
                val key = salt?.let {
                    isEncrypted = true
                    backupSettings.key()?.takeIf { it.salt.contentEquals(salt) }
                        ?: passphrase?.let { BackupCipher.keyFor(it, salt) }
                        ?: return@withContext OpenedBackup.NeedsPassphrase
                }
                val contents = BackupArchive.extract(key?.let { BackupCipher.decrypting(input, it) } ?: input, restoreDirectory)
                // Kept beside what it opened, for the restore to open the backup's files in Drive with it too.
                key?.let { File(restoreDirectory, RESTORE_KEY_NAME).writeText(it.salt.toBase64() + "\n" + it.bytes.toBase64()) }
                OpenedBackup.Ready(previewOf(contents, key))
            }
        } catch (_: UnsupportedBackupException) {
            OpenedBackup.Unsupported
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            // A wrong key fails the first segment's check; anything else is a file that is not a whole backup.
            if (isEncrypted) OpenedBackup.WrongPassphrase else OpenedBackup.Unreadable
        }
    }

    /** Works out again what restoring the backup [open] last opened would do - once Drive could not be reached. */
    suspend fun reopen(): OpenedBackup = withContext(ioDispatcher) {
        try {
            OpenedBackup.Ready(previewOf(BackupArchive.read(restoreDirectory), restoreKey()))
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            OpenedBackup.Unreadable
        }
    }

    /** Chooses which [parts] of the library the next [restore] brings back - every one, until this is called. */
    suspend fun chooseLibraryToRestore(parts: Set<RestorePart>) = withContext(ioDispatcher) {
        File(restoreDirectory, PARTS_TO_RESTORE_NAME).writeText(parts.joinToString("\n") { it.name })
    }

    /** Chooses, by fingerprint, which of the files this device is missing the next [restore] brings back. */
    suspend fun chooseFilesToRestore(fingerprints: Set<String>) = withContext(ioDispatcher) {
        File(restoreDirectory, FILES_TO_RESTORE_NAME).writeText(fingerprints.joinToString("\n"))
    }

    /**
     * Restores the backup [open] last opened: the library merged into this device's, every setting, the user's
     * own files - and the missing files chosen with [chooseFilesToRestore], brought back from the cloud
     * [PARALLEL_DOWNLOADS] at a time, counted added in the order they were where backed up and newest here - see
     * [restoredAddedDates] - and the library merged again once they are in.
     *
     * A file that does not download leaves the others to go on, and the restore failed once they are done, its
     * backup kept unpacked: run again, it finds what came in already and brings back only the rest.
     */
    suspend fun restore(onProgress: (BackupProgress) -> Unit) = withContext(ioDispatcher) {
        onProgress(BackupProgress(BackupStep.READING_BACKUP))
        val contents = BackupArchive.read(restoreDirectory)
        val parts = File(restoreDirectory, PARTS_TO_RESTORE_NAME).takeIf { it.isFile }?.readLines()
            ?.mapNotNullTo(HashSet()) { line -> RestorePart.entries.firstOrNull { it.name == line } }
            ?: RestorePart.entries.toSet()
        val library = contents.library.keeping(parts)
        val filesToRestore = File(restoreDirectory, FILES_TO_RESTORE_NAME).takeIf { it.isFile }?.readLines()?.toSet().orEmpty()
        // One for the whole run, so Drive's files are listed once.
        val cloud = driveBackups.media(restoreKey())
        val restorer = restorerOf(cloud)
        // A fresh install has not read its library yet; every track the backup names is looked for in it.
        onProgress(BackupProgress(BackupStep.FINDING_FILES))
        mediaScanner.rescan()
        // Asked only where files are to come from it: out of reach, the restore fails, to be tried again, rather than
        // leave them behind unsaid.
        val inCloud = if (filesToRestore.isEmpty()) emptySet() else cloudFingerprints(contents, cloud)
        val plan = mediaPlanOf(contents, restorer, inCloud)
        onProgress(BackupProgress(BackupStep.RESTORING_LIBRARY))
        val playlistIds = mergeLibrary(contents, library, plan.present)
        restoreSettingsAndFiles(contents, playlistIds, withSettings = RestorePart.SETTINGS in parts)

        var present = plan.present
        var failedDownloads = 0
        val missing = plan.missing.filter { it.media.fingerprint in filesToRestore }
        if (missing.isNotEmpty()) {
            val downloads = download(missing, restorer, onProgress)
            if (downloads.restored.isNotEmpty()) {
                onProgress(BackupProgress(BackupStep.ADDING_FILES))
                scanIntoMediaStore(downloads.restored.map { it.second })
                recordAddedDates(downloads.restored)
                // Forced: the files may be in already, read by a scan their arrival started, without the dates just kept.
                mediaScanner.rescan(force = true)
                // Where each restored file now is, for every path the backup had its bytes at - nothing to compare again.
                val restoredAt = downloads.restored.flatMap { (item, file) -> (listOf(item.media.path) + item.otherPaths).map { it to file.path } }
                present = present + restoredAt
                mergeLibrary(contents, library, present)
            }
            failedDownloads = downloads.failed
        }
        val failedSideFiles = restoreSideFiles(contents, present)
        if (failedDownloads > 0) throw IOException("$failedDownloads of ${missing.size} files could not be downloaded")
        if (failedSideFiles > 0) throw IOException("$failedSideFiles lyrics or subtitle files could not be put in place")
        restoreDirectory.deleteRecursively()
    }

    /**
     * Puts the backup's lyrics and subtitle files beside their tracks, found through [present], where there is none of that
     * name. One that fails leaves the others to go on: how many did.
     */
    private fun restoreSideFiles(contents: BackupContents, present: Map<String, String>): Int = contents.library.sideFiles.count { side ->
        val trackNow = present[side.trackPath] ?: return@count false
        val copy = contents.file(BackupEntries.sideFile(side.file)) ?: return@count false
        try {
            restoreSideFile(copy, side.path, side.trackPath, trackNow)
            false
        } catch (_: IOException) {
            true
        }
    }

    /**
     * Brings [missing] back, [PARALLEL_DOWNLOADS] at a time, each checked and remembered by its fingerprint. One that
     * fails is counted and left; losing access to Drive stops them all.
     */
    private suspend fun download(missing: List<MissingMedia>, restorer: MediaRestorer, onProgress: (BackupProgress) -> Unit): Downloads =
        coroutineScope {
            val slots = Semaphore(PARALLEL_DOWNLOADS)
            val done = AtomicInteger()
            onProgress(BackupProgress(BackupStep.DOWNLOADING_FILES, 0, missing.size))
            val results = missing.map { item ->
                async {
                    slots.withPermit {
                        try {
                            val restored = restorer.restore(item.media)
                            fingerprints.remember(restored.file, restored.fingerprint)
                            item to restored.file
                        } catch (e: DriveAccessLostException) {
                            throw e
                        } catch (_: IOException) {
                            null
                        } finally {
                            onProgress(BackupProgress(BackupStep.DOWNLOADING_FILES, done.incrementAndGet(), missing.size))
                        }
                    }
                }
            }.awaitAll()
            Downloads(restored = results.filterNotNull(), failed = results.count { it == null })
        }

    /** Counts [restored] added now, newest in the library, in the order they were added where backed up. */
    private suspend fun recordAddedDates(restored: List<Pair<MissingMedia, File>>) {
        val restoredPaths = restored.mapTo(HashSet()) { it.second.path }
        val libraryNewest = backupDao.trackFiles().filter { it.path !in restoredPaths }.maxOfOrNull { it.dateAddedSeconds } ?: 0L
        val dates = restoredAddedDates(restored.map { (item, file) -> item.media to file.path }, libraryNewest, System.currentTimeMillis() / 1000)
        addedDateDao.upsertAll(dates.map { (path, addedAt) -> AddedDateEntity(path, addedAt) })
    }

    private suspend fun previewOf(contents: BackupContents, key: BackupKey?): RestorePreview {
        val cloud = driveBackups.media(key)
        val createdAt = contents.manifest.createdAt
        val device = contents.manifest.device
        val summary = contents.library.summary()
        val inCloud = try {
            cloudFingerprints(contents, cloud)
        } catch (_: IOException) {
            return RestorePreview(createdAt, device, RestoreFiles(emptyList()), isDriveUnreachable = true, summary = summary)
        }
        val plan = mediaPlanOf(contents, restorerOf(cloud), inCloud)
        // What of the backup is on this device already, by kind - for a list of what comes back to say how much is not in it.
        val isVideoByPath = contents.library.media.associate { it.path to it.isVideo }
        val here = plan.present.keys.groupingBy { isVideoByPath[it] == true }.eachCount()
        val files = RestoreFiles(plan.missing, musicHere = here[false] ?: 0, videosHere = here[true] ?: 0)
        return RestorePreview(createdAt, device, files, isDriveUnreachable = false, summary = summary)
    }

    /** Which of the backup's files [cloud] keeps - none while Drive is not connected. Asks Drive, so it may fail. */
    private suspend fun cloudFingerprints(contents: BackupContents, cloud: CloudMediaStore): Set<String> =
        if (backupSettings.isDriveConnectedNow()) cloud.keeps(contents.library.media) else emptySet()

    /** How the backup's files stand against this device, with [inCloud] those the cloud keeps. */
    private suspend fun mediaPlanOf(contents: BackupContents, restorer: MediaRestorer, inCloud: Set<String>): MediaPlan = reconcileMedia(
        media = contents.library.media,
        libraryFiles = backupDao.trackFiles().map { LibraryFile(it.path, it.durationMs) },
        placeOf = restorer::placeOf,
        sizeOf = { path -> File(path).takeIf { it.isFile }?.length() },
        fingerprintOf = fingerprints::of,
        cloudFingerprints = inCloud,
    )

    /** The key the backup [open] last opened was sealed with, kept beside it - or null for a plain one. */
    private fun restoreKey(): BackupKey? = File(restoreDirectory, RESTORE_KEY_NAME).takeIf { it.isFile }?.readLines()?.let { (salt, bytes) ->
        BackupKey(salt.fromBase64(), bytes.fromBase64())
    }

    private fun restorerOf(cloud: CloudMediaStore) = MediaRestorer(
        cloud = cloud,
        incoming = File(localBackups.directory, INCOMING_DIRECTORY_NAME),
        primaryStorage = Environment.getExternalStorageDirectory(),
    )

    /** Merges the backup's library into this device's, its tracks found through [present]. Its playlists' ids here. */
    private suspend fun mergeLibrary(contents: BackupContents, library: BackupLibrary, present: Map<String, String>): Map<Long, Long> {
        val idByPath = backupDao.trackFiles().associate { it.path to it.id }
        val local = LocalLibrary(
            playlists = backupDao.playlists(),
            arrangedLists = backupDao.arrangements().mapTo(HashSet()) { it.list to it.instanceId },
            playStats = backupDao.playStats().associateBy { it.trackId },
            resumePositionTrackIds = backupDao.resumePositions().mapTo(HashSet()) { it.trackId },
            videoSubtitleTrackIds = backupDao.videoSubtitles().mapTo(HashSet()) { it.trackId },
            replayHeatmapTrackIds = backupDao.replayHeatmaps().mapTo(HashSet()) { it.trackId },
            artistPictures = artistPictures.kept().associate { it.artistId to it.isChosen },
        )
        val downloads = planDownloadsMerge(contents.library.downloads, localDownloads())
        val plan = planLibraryMerge(library, local) { path -> present[path]?.let(idByPath::get) }
        // Copied in before the playlists are written, so none is ever written pointing at a cover not yet there.
        val newPlaylists = plan.newPlaylists.map { new ->
            val image = new.coverImage?.let { contents.file(BackupEntries.cover(it)) }
            when {
                image != null -> new.playlist.copy(coverImageUri = playlistCoverImages.import(Uri.fromFile(image).toString()))
                new.playlist.coverSource == PlaylistCoverSource.IMAGE -> new.playlist.copy(coverSource = PlaylistCoverSource.STACKED)
                else -> new.playlist
            }
        }
        // The same for the covers given to playlists the device had: one whose image is not in the backup is left as it was.
        val playlistCovers = plan.playlistCovers.mapNotNull { cover ->
            if (cover.image == null) return@mapNotNull cover to null
            val image = contents.file(BackupEntries.cover(cover.image)) ?: return@mapNotNull null
            cover to playlistCoverImages.import(Uri.fromFile(image).toString())
        }
        // As with the covers: copied in first, and a subtitle whose file the backup does not hold is written without one.
        val videoSubtitles = plan.videoSubtitles.map { new ->
            new.translations.forEach { (language, name) ->
                contents.file(BackupEntries.subtitle(name))?.copyTo(librarySubtitles.translationFile(new.subtitle.trackId, language), overwrite = true)
            }
            val copy = new.attachedFile?.let { contents.file(BackupEntries.subtitle(it)) }
            val name = new.subtitle.attachedName
            if (copy != null && name != null) {
                copy.copyTo(librarySubtitles.attachedFile(new.subtitle.trackId, name), overwrite = true)
                new.subtitle
            } else {
                new.subtitle.copy(attachedName = null)
            }
        }
        plan.artistPictures.forEach { picture ->
            val url = picture.sourceUrl
            if (url != null) {
                artistPictures.restoreFound(picture.artistId, url)
            } else {
                contents.file(BackupEntries.artistPicture(picture.artistId))?.let { artistPictures.choose(picture.artistId, it) }
            }
        }
        database.withTransaction {
            backupDao.insertPlaylists(newPlaylists)
            backupDao.insertPlaylistTracks(plan.playlistTracks)
            plan.playlistsModifiedAt.forEach { (playlistId, modifiedAt) -> backupDao.raiseModifiedAt(playlistId, modifiedAt) }
            playlistCovers.forEach { (cover, imageUri) ->
                backupDao.setCover(cover.playlistId, cover.source.name, cover.trackId, imageUri, cover.shuffle, ArtistIdsConverter().toColumn(cover.trackIds))
            }
            backupDao.insertFavoriteCollections(plan.favoriteCollections)
            backupDao.insertArrangements(plan.arrangements)
            backupDao.upsertPlayStats(plan.playStats)
            backupDao.insertListens(plan.listens)
            backupDao.insertTasteSignals(plan.tasteSignals)
            backupDao.insertResumePositions(plan.resumePositions)
            backupDao.insertWatchedVideos(plan.watchedVideos)
            backupDao.insertVideoBookmarks(plan.videoBookmarks)
            backupDao.insertLyricsOffsets(plan.lyricsOffsets)
            backupDao.insertVideoSubtitles(videoSubtitles)
            backupDao.insertReplayHeatmaps(plan.replayHeatmaps)
            backupDao.insertDownloads(downloads.history)
            backupDao.insertDownloadCommands(downloads.commands)
            backupDao.insertDownloadCommandShortcuts(downloads.shortcuts)
            backupDao.insertDownloadWatches(downloads.watches)
        }
        return plan.playlistIds
    }

    /** The downloader's rows this device holds - what a backup carries of them, and what a restore adds to. */
    private suspend fun localDownloads() = BackedUpDownloads(
        history = backupDao.downloads(),
        commands = backupDao.downloadCommands(),
        shortcuts = backupDao.downloadCommandShortcuts(),
        watches = backupDao.downloadWatches(),
    )

    /** Puts the backup's settings in place, with the player's background and the custom font it carries. */
    /** Every setting, the player's background and the fonts - only [withSettings] - then what downloading had kept. */
    private suspend fun restoreSettingsAndFiles(contents: BackupContents, playlistIds: Map<Long, Long>, withSettings: Boolean) {
        if (withSettings) {
            val previousBackground = playerStyleSettings.appearance.value.customBackground.imageUri
            settingsBackup.restore(contents.settings, playlistIds)
            val background = contents.file(BackupEntries.BACKGROUND)?.let { customBackgroundImages.import(Uri.fromFile(it).toString()) }
            playerStyleSettings.setCustomBackgroundImage(background)
            previousBackground?.takeIf { it != background }?.let { customBackgroundImages.release(it) }
        }

        contents.file(BackupEntries.DOWNLOAD_COOKIES)?.let { mergeCookies(it, DownloaderFiles.cookies(context)) }
        contents.file(BackupEntries.DOWNLOAD_ARCHIVE)?.let { mergeLines(it, DownloaderFiles.archive(context)) { line -> line } }

        if (withSettings && contents.fonts.isNotEmpty()) {
            val fontDirectory = CustomFontLoader.fontDirectory(context)
            fontDirectory.deleteRecursively()
            fontDirectory.mkdirs()
            contents.fonts.forEach { it.copyTo(File(fontDirectory, it.name)) }
        }
    }

    /** Has Android read [files] in - waiting for it - so the library's next read finds them. */
    private suspend fun scanIntoMediaStore(files: List<File>) = suspendCancellableCoroutine { continuation ->
        val remaining = AtomicInteger(files.size)
        MediaScannerConnection.scanFile(context, files.map { it.path }.toTypedArray(), null) { _, _ ->
            if (remaining.decrementAndGet() == 0) continuation.resume(Unit)
        }
    }

    private fun appVersionCode(): Long =
        PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0))
}

/** The files a restore brought back - each, and where it now is - and how many did not come. */
private class Downloads(val restored: List<Pair<MissingMedia, File>>, val failed: Int)

/**
 * The cookies [saved] holds added to those in [file] - each a site's cookie by its domain, path and name: the device's own where
 * both have one, so a site signed in on here stays signed in as it is.
 */
private fun mergeCookies(saved: File, file: File) = mergeLines(saved, file) { line ->
    line.split('\t').takeIf { it.size >= 7 }?.let { "${it[0]}\t${it[2]}\t${it[5]}" }
}

/**
 * The lines of [saved] added to [file]'s, each one [keyOf] names - none for a comment or a blank - where [file] has none of
 * that name; [file] made where it is not yet. Nothing of [file]'s is changed.
 */
private fun mergeLines(saved: File, file: File, keyOf: (String) -> String?) {
    val own = file.takeIf { it.isFile }?.readLines().orEmpty()
    val names = own.mapNotNullTo(HashSet()) { line -> line.takeIf(String::isNotBlank)?.let(keyOf) }
    val added = saved.readLines().filter { line -> line.isNotBlank() && keyOf(line)?.let(names::add) == true }
    if (added.isEmpty()) return
    file.parentFile?.mkdirs()
    // A file made here starts as the saved one does: its comments - a cookie file's header - with none of its lines.
    val heading = own.ifEmpty { saved.readLines().filter { it.isNotBlank() && keyOf(it) == null } }
    file.writeText((heading + added).joinToString("\n", postfix = "\n"))
}

private fun fileOf(uri: String): File? = Uri.parse(uri).takeIf { it.scheme == "file" }?.path?.let(::File)

private fun ByteArray.toBase64(): String = Base64.getEncoder().encodeToString(this)

private fun String.fromBase64(): ByteArray = Base64.getDecoder().decode(this)

/** How much [this] holds of what the user made - see [RestoreSummary]. */
private fun BackupLibrary.summary(): RestoreSummary {
    val favorites = playlists.firstOrNull { it.id == FAVORITES_PLAYLIST_ID }?.tracks?.size ?: 0
    return RestoreSummary(
        playlists = playlists.count { !it.isBuiltIn && it.id != FAVORITES_PLAYLIST_ID },
        favorites = favorites + favoriteCollections.size,
        plays = playStats.sumOf { it.playCount } + listens.count { it.isPlay },
    )
}

/**
 * [this], with only [parts] of it: a playlist left out takes its hand-made order with it, so that order never lands on a
 * playlist of this device's that happens to have the same id.
 */
internal fun BackupLibrary.keeping(parts: Set<RestorePart>): BackupLibrary {
    val keepsPlaylists = RestorePart.PLAYLISTS in parts
    val keepsFavorites = RestorePart.FAVORITES in parts
    val kept = playlists.filter { if (it.id == FAVORITES_PLAYLIST_ID) keepsFavorites else keepsPlaylists }
    val leftOut = (playlists - kept.toSet()).mapTo(HashSet()) { it.id.toString() }
    return copy(
        playlists = kept,
        favoriteCollections = if (keepsFavorites) favoriteCollections else emptyList(),
        arrangements = arrangements.filterNot { it.list == SortableList.PLAYLIST_TRACKS && it.instanceId in leftOut },
        playStats = if (RestorePart.HISTORY in parts) playStats else emptyList(),
        listens = if (RestorePart.HISTORY in parts) listens else emptyList(),
        tasteSignals = if (RestorePart.HISTORY in parts) tasteSignals else emptyList(),
    )
}
