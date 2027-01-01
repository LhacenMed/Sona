package com.lhacenmed.sona.feature.scanner

import android.content.Context
import android.os.Build
import com.lhacenmed.sona.core.common.cover.rankedCoverArtUris
import com.lhacenmed.sona.core.common.di.ApplicationScope
import com.lhacenmed.sona.core.common.di.IoDispatcher
import com.lhacenmed.sona.core.common.lifecycle.isAppInForeground
import com.lhacenmed.sona.core.data.GONE_FILE_SETTLE_MS
import com.lhacenmed.sona.core.data.LibrarySubtitleStore
import com.lhacenmed.sona.core.data.LibraryWriter
import com.lhacenmed.sona.core.data.SyncStats
import com.lhacenmed.sona.core.database.dao.AddedDateDao
import com.lhacenmed.sona.core.database.dao.CleanUpDao
import com.lhacenmed.sona.core.database.dao.TrackDao
import com.lhacenmed.sona.core.database.entity.FileTagsEntity
import com.lhacenmed.sona.core.database.entity.HiddenRecordingEntity
import com.lhacenmed.sona.core.database.entity.toDomain
import com.lhacenmed.sona.core.database.stableIdOf
import com.lhacenmed.sona.core.datastore.LibrarySettings
import com.lhacenmed.sona.core.datastore.ScanSettings
import com.lhacenmed.sona.core.model.Album
import com.lhacenmed.sona.core.model.Artist
import com.lhacenmed.sona.core.model.Genre
import com.lhacenmed.sona.core.model.RecordingReason
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.model.UnknownNames
import com.lhacenmed.sona.core.model.genreNamesIn
import com.lhacenmed.sona.core.model.genres
import com.lhacenmed.sona.core.model.joinedGenreNames
import com.lhacenmed.sona.feature.scanner.filesystem.ManualFileWalker
import com.lhacenmed.sona.feature.scanner.mediastore.MediaStoreChangeObserver
import com.lhacenmed.sona.feature.scanner.mediastore.MediaStoreQuerier
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * How long MediaStore must stay quiet before a change is acted on. It reports a single download
 * several times over (inserted pending, then scanned, then published) and an album as dozens of
 * files; waiting for the burst to settle turns all of it into one refresh.
 */
private const val CHANGE_SETTLE_MS = 500L

/** How much of the pipeline a scan runs, ordered narrowest first so two requests merge as the wider. */
private enum class ScanKind {
    /** MediaStore reported a change: re-read it, keeping what the last storage walk found. */
    REFRESH,

    /** MediaStore and the storage walk - skipped when the device reports nothing changed. */
    FULL,

    /** [FULL], even when the device reports nothing changed. */
    FORCED,
}

/**
 * Scans the device's audio library - and its videos, played as audio - and reconciles it into Room.
 *
 * Still the Fossify pipeline - query MediaStore first because it is cheap and already indexed, then
 * (Q+ only) top it up with a manual filesystem walk for files MediaStore hasn't picked up. Two
 * things changed, and both exist to make a *relaunch* cost nothing:
 *
 *  1. **The scan is skipped when the device says nothing changed.** [scanSignatureOf] asks
 *     MediaStore for its version and generation counter; if they match the last completed scan and
 *     the database already holds tracks, the whole pipeline is skipped.
 *  2. **When it does run, it writes a difference, not a rewrite.** [LibraryWriter] compares the
 *     result against what is stored and issues only genuine changes - usually none.
 *
 * Together those mean the second launch of an unchanged library performs zero database writes, so
 * nothing invalidates, nothing re-emits and nothing repaints. Previously every launch rewrote every
 * row, which is exactly what the UI was reacting to.
 *
 * Once the first scan is requested, the library also follows the device live: every change
 * MediaStore reports ([MediaStoreChangeObserver]) is a [ScanKind.REFRESH] - MediaStore re-read and
 * diffed, without walking storage again - so a download appears without a relaunch or a rescan.
 * So is every return to the foreground: a process in the background is frozen once nothing keeps it
 * alive - nothing playing - and MediaStore's reports wait until it thaws, arriving seconds late and
 * piecemeal. Re-reading on return makes the library current at once, playing or not; when nothing
 * changed meanwhile, the signature check makes it cost one counter read.
 *
 * Requests are queued, not dropped: one arriving mid-scan runs once that scan ends, and any number
 * arriving meanwhile collapse into that one, as the widest of them. Scans are serialised by a
 * [Mutex] and run on the [ApplicationScope], so a rotation or a finished activity can neither start
 * a second concurrent scan nor cancel one in flight.
 */
@OptIn(FlowPreview::class)
@Singleton
class MediaScanner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mediaStoreQuerier: MediaStoreQuerier,
    private val manualFileWalker: ManualFileWalker,
    private val libraryWriter: LibraryWriter,
    private val librarySubtitles: LibrarySubtitleStore,
    private val trackDao: TrackDao,
    private val addedDateDao: AddedDateDao,
    private val cleanUpDao: CleanUpDao,
    private val fileTags: FileTags,
    private val videoExtras: VideoExtras,
    private val librarySettings: LibrarySettings,
    private val scanSettings: ScanSettings,
    mediaStoreChangeObserver: MediaStoreChangeObserver,
    @ApplicationScope private val appScope: CoroutineScope,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {

    private val _progress = MutableStateFlow<ScanProgress?>(null)

    /** Where the scan in progress is - what the rescan notification shows - or null while none runs. */
    val progress: StateFlow<ScanProgress?> = _progress.asStateFlow()

    /**
     * Whether a scan is currently in progress - lets the UI show "scanning" instead of a misleading
     * "no tracks"/"no permission" state while the library is still empty.
     */
    val isScanning: StateFlow<Boolean> = _progress
        .map { it != null }
        .stateIn(appScope, SharingStarted.Eagerly, false)

    private val scanMutex = Mutex()

    /** The widest scan asked for since the queue last took one; null when nothing is waiting. */
    private val pendingScan = AtomicReference<ScanKind?>(null)

    /** Wakes the queue. Conflated, since [pendingScan] already holds everything a wake-up means. */
    private val scanWakeups = Channel<Unit>(Channel.CONFLATED)

    /**
     * Follows MediaStore, and catches up on every return to the foreground, for as long as the
     * process lives. Lazy, because watching - like scanning - needs the permission the first
     * [requestScan] is only ever made with.
     */
    private val changeWatch = appScope.launch(start = CoroutineStart.LAZY) {
        merge(
            // What the device did is followed only while the user lets it; turning that back on catches up at once.
            merge(mediaStoreChangeObserver.changes.debounce(CHANGE_SETTLE_MS.milliseconds), returnsToForeground()).filter { librarySettings.automaticReloading.value },
            librarySettings.automaticReloading.flow.drop(1).filter { it }.map { },
            // Separating artists or not changes what every artist is, though no file changed.
            librarySettings.separateArtists.flow.drop(1).map { },
        ).map { ScanKind.REFRESH }.let { refreshes ->
            // Recordings let back in can be files only walking storage finds.
            merge(refreshes, merge(librarySettings.hidesRecordings.flow.drop(1), librarySettings.knownMusic.flow.drop(1)).map { ScanKind.FULL })
        }.collect(::enqueue)
    }

    init {
        appScope.launch {
            scanWakeups.consumeEach { pendingScan.getAndSet(null)?.let { scan(it) } }
        }
    }

    /**
     * Requests a scan and returns immediately.
     *
     * This is what launch should call. It runs on the application scope, so it is not tied to the
     * activity that asked for it - the previous code launched it from `lifecycleScope` in
     * `onCreate`, which restarted the whole scan on every configuration change.
     */
    fun requestScan() {
        changeWatch.start()
        enqueue(ScanKind.FULL)
    }

    /**
     * Rescans with the current exclusions and waits for it to finish - for a change the user is
     * watching take effect, such as excluding a folder. [force] reads every file again even when the
     * device reports nothing changed: the user asking for a rescan outright, where their intent
     * overrides the check.
     *
     * The scan itself runs on the application scope, like [requestScan], so a screen closing mid-way
     * cannot leave the library half-rewritten; only the waiting belongs to the caller. A failure is
     * thrown here, to the caller that is waiting on it.
     */
    suspend fun rescan(force: Boolean = false): SyncStats =
        appScope.async { scan(if (force) ScanKind.FORCED else ScanKind.FULL) }.await()

    /**
     * Re-reads MediaStore - without walking storage again - and waits for it: all a file Sona changed itself
     * needs, once Android has read it back, for every list to show the change. Runs on the application
     * scope, as [rescan] does.
     */
    suspend fun refresh(): SyncStats = appScope.async { scan(ScanKind.REFRESH) }.await()

    /**
     * Takes the tracks [trackIds] name out of the library the moment their files are deleted, then
     * queues a [ScanKind.REFRESH] behind it to bring their albums, artists and genres up to date -
     * MediaStore re-read without walking storage, which is all a deletion changes. Only the first part
     * is waited on, so a deletion is gone from every list at once.
     */
    suspend fun forgetTracks(trackIds: Collection<Long>) {
        libraryWriter.deleteTracks(trackIds)
        withContext(ioDispatcher) { librarySubtitles.forget(trackIds) }
        enqueue(ScanKind.REFRESH)
    }

    /**
     * Every time the app comes back to the foreground - not the first time it gets there, which is the
     * launch [requestScan] already scans for.
     */
    private fun returnsToForeground(): Flow<Unit> =
        isAppInForeground()
            .dropWhile { !it }
            .drop(1)
            .filter { it }
            .map { }

    private fun enqueue(kind: ScanKind) {
        pendingScan.getAndUpdate { pending -> if (pending == null || kind > pending) kind else pending }
        scanWakeups.trySend(Unit)
    }

    /** Runs a scan with the current exclusions, awaiting its completion. */
    private suspend fun scan(kind: ScanKind): SyncStats =
        scanMutex.withLock {
            withContext(ioDispatcher) {
                val excludedFolders = librarySettings.excludedFolders.value
                val signature = scanSignatureOf(context, excludedFolders, librarySettings.separateArtists.value, librarySettings.hidesRecordings.value)
                if (kind != ScanKind.FORCED && canSkip(signature)) return@withContext SyncStats()

                _progress.value = ScanProgress(ScanStep.READING_MEDIA_STORE)
                try {
                    val stats = runScan(excludedFolders, walksStorage = kind != ScanKind.REFRESH)
                    // A track left waiting - a file that may be moving - is not settled: the look again is not skipped.
                    if (stats.heldTracks == 0) {
                        scanSettings.setLastScanSignature(signature)
                    } else {
                        appScope.launch {
                            delay(GONE_FILE_SETTLE_MS.milliseconds)
                            enqueue(ScanKind.REFRESH)
                        }
                    }
                    stats
                } finally {
                    _progress.value = null
                }
            }
        }

    /**
     * The library is considered current when the device reports the same media state as the last
     * completed scan *and* there is actually something stored - a matching signature over an empty
     * database would otherwise permanently suppress the first real scan.
     */
    private suspend fun canSkip(signature: String): Boolean {
        if (!signature.isSkippableSignature()) return false
        if (scanSettings.lastScanSignature.first() != signature) return false
        return trackDao.count() > 0
    }

    private suspend fun runScan(excludedFolders: Set<String>, walksStorage: Boolean): SyncStats {
        val mediaStoreResult = mediaStoreQuerier.query()
        // Before anything is derived from them - an album is as new as its first track.
        val addedDates = addedDateDao.getAll().associate { it.path to it.addedAtSeconds }

        val albumIds = mediaStoreResult.albums.mapTo(HashSet()) { it.id }
        val artistIds = mediaStoreResult.artists.mapTo(HashSet()) { it.id }

        // A recording the user put in a playlist, or said is music, is one they listen to: it stays, and so does its place there.
        val keptPaths = if (librarySettings.hidesRecordings.value) trackDao.getPathsInPlaylists().toHashSet() + librarySettings.knownMusic.value else null
        val recordings = mutableListOf<HiddenRecordingEntity>()
        // Those of an excluded folder are out of the library already, by the user's own word.
        fun List<Track>.withoutRecordings(tags: Map<Long, FileTagsEntity> = emptyMap()): List<Track> = filterNot { track ->
            val reason = if (keptPaths == null || track.path in keptPaths) null else track.recordingReason(tags[track.id])
            if (reason != null && track.folderPath !in excludedFolders && track.path !in excludedFolders) recordings += track.toHiddenRecording(reason)
            reason != null
        }
        val audible = mediaStoreResult.tracks.withoutRecordings()

        // Drop tracks in an excluded folder, and tracks whose album/artist row didn't make it
        // through MediaStore's own query (Audio.Albums/Audio.Artists only return rows with at least
        // one track/album, so a track referencing a since-emptied album/artist is orphaned).
        val songs = audible.withAddedDates(addedDates).filterNot { track ->
            track.folderPath in excludedFolders || track.path in excludedFolders ||
                track.albumId !in albumIds ||
                track.artistId !in artistIds
        }

        val albumCovers = mediaStoreResult.albums.associate { it.id to it.coverArtUri }
        val credits = ArtistCredits(separatesArtists = librarySettings.separateArtists.value, songs.map { it.artist })
        val taggedSongs = fileTags.read(songs).let { read -> TaggedTracks(read.tracks.withoutRecordings(read.tags), read.albumArtists, read.tags) }
        var library = libraryOf(taggedSongs, albumCovers, mediaStoreResult.genres, credits)

        // Videos are rows of their own: no album, artist or genre is made of them, so they skip every
        // pass above and are stored alongside the music.
        val videos = mediaStoreResult.videos.withAddedDates(addedDates).filterNot { it.folderPath in excludedFolders || it.path in excludedFolders }

        var stats = SyncStats()
        val (manualVideos, manualTracks) = if (walksStorage) {
            // Stage 1: publish MediaStore's fast, already-indexed results right away, without
            // deletions - on a first run this is what paints the library, and the slow filesystem
            // walk below never gets to delay it. Because it is a diff, on any later scan it writes
            // nothing.
            stats = libraryWriter.sync(library.tracks + videos, library.albums, library.artists, library.genres, deleteMissing = false)
            // Stage 2: pick up files MediaStore hasn't indexed yet.
            findUnindexedTracks((library.tracks + videos).map { it.path } + recordings.map { it.path }, excludedFolders)
        } else {
            // A refresh: MediaStore is all that changed, so what the last walk found is kept as is.
            storedUnindexedTracks(library.tracks + videos)
        }.withoutRecordings().withAddedDates(addedDates).partition { it.isVideo }

        if (manualTracks.isNotEmpty()) {
            // Made anew from every song at once: one MediaStore missed can be what tells whose album the others are on.
            val taggedManual = fileTags.read(manualTracks).let { read -> TaggedTracks(read.tracks.withoutRecordings(read.tags), read.albumArtists) }
            val everySong = TaggedTracks(taggedSongs.tracks + taggedManual.tracks, taggedSongs.albumArtists + taggedManual.albumArtists)
            library = libraryOf(everySong, albumCovers, mediaStoreResult.genres, credits)
        }

        // Final pass: the authoritative one, and the only one allowed to delete. When stage 1
        // already stored exactly this, it opens no transaction at all.
        _progress.value = ScanProgress(ScanStep.SAVING)
        stats += libraryWriter.sync(library.tracks + videos + manualVideos, library.albums, library.artists, library.genres)
        // A refresh does not walk storage: what the last walk left out and Android still has not indexed is left out still.
        if (!walksStorage && keptPaths != null) {
            val seen = recordings.mapTo(HashSet()) { it.path }
            recordings += cleanUpDao.hiddenRecordings().filter { it.mediaStoreId == 0L && it.path !in seen && it.path !in keptPaths && File(it.path).exists() }
        }
        if (recordings.toSet() != cleanUpDao.hiddenRecordings().toSet()) cleanUpDao.replaceHiddenRecordings(recordings)
        // Once the videos are tracks: what their files carry is kept by the track each is saved as.
        videoExtras.index()
        return stats
    }

    /** Audio and video files on storage that MediaStore has not indexed, found by walking it (Q+ only). */
    private fun findUnindexedTracks(indexedPaths: List<String>, excludedFolders: Set<String>): List<Track> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return emptyList()
        val pathsToSkip = indexedPaths.toHashSet().apply { addAll(excludedFolders) }
        return manualFileWalker.findTracks(pathsToSkip) { _progress.value = it }
    }

    /**
     * What the last walk found and MediaStore still has not indexed, less any file since deleted -
     * the walk's result, carried into a refresh without walking again. A file MediaStore has indexed
     * since is left to MediaStore's row, which shares its path-derived id.
     */
    private suspend fun storedUnindexedTracks(indexedTracks: List<Track>): List<Track> {
        val indexedPaths = indexedTracks.mapTo(HashSet()) { it.path }
        return trackDao.getManuallyScanned()
            .filter { it.path !in indexedPaths && File(it.path).exists() }
            .map { it.toDomain() }
    }

    // Grouping once up front turns what used to be an O(entities * tracks) scan (each album/
    // artist/genre re-filtering the *entire* track list) into a single O(tracks) pass - the
    // dominant cost of every scan on any library past a few hundred tracks.

    /**
     * Every track pointed at the one genre for each name its tag has - several where it names several, see
     * [genreNamesIn] - and named after them.
     *
     * MediaStore hands out a genre row per tag occurrence rather than per genre, so the same name
     * arrives several times under different ids - which is what listed "Urbano latino" twice. Auxio
     * groups genres by name, whatever its case, so a genre's id is derived from its [nameKey] here,
     * every track is repointed at it and named the way most of them spell it. A track naming no
     * genre joins [UnknownNames.GENRE], as Auxio gathers those.
     */
    private fun canonicalGenreTracks(tracks: List<Track>, genres: List<Genre>): List<Track> {
        val nameByMediaStoreId = genres.associate { it.id to it.name.trim() }
        val names = tracks.map { track ->
            // MediaStore's genre row reads a numbered ID3v1 genre for what it is, but holds one genre of a tag naming
            // several: the file's own tag wins where it names more.
            val ofRow = genreNamesIn(track.genreId?.let { nameByMediaStoreId[it] })
            val ofTag = genreNamesIn(track.genre)
            (if (ofTag.size > ofRow.size) ofTag else ofRow).ifEmpty { listOf(UnknownNames.GENRE) }
        }
        val spellings = commonestSpellings(names.flatten())
        return tracks.mapIndexed { index, track ->
            track.inGenres(names[index].map { spellings.getValue(nameKey(it)) }.distinctBy(::nameKey))
        }
    }

    /** Songs, and the albums, artists and genres made of them. */
    private class ScannedLibrary(val tracks: List<Track>, val albums: List<Album>, val artists: List<Artist>, val genres: List<Genre>)

    /**
     * [songs] as the library lists them, each pointed at its album, its artists and its genres - rows made of what the songs'
     * own tags say, wherever the songs were found. MediaStore's rows are not used: it groups albums by each song's artist or
     * folder, and gives a file it has not indexed yet no id at all. Every id here is made from the name instead, so a song
     * found by the storage walk and then by MediaStore is under the same rows both times.
     *
     * Names are taken whatever their case, as Auxio clusters artists - "5 Seconds of Summer" and "5 Seconds Of Summer" are one
     * artist - and spelled as most songs spell them. Whose album each is, [AlbumCredits] says.
     *
     * @param albumCovers MediaStore's cover for each of its albums, by the id the songs still carry.
     */
    private fun libraryOf(songs: TaggedTracks, albumCovers: Map<Long, String?>, mediaStoreGenres: List<Genre>, credits: ArtistCredits): ScannedLibrary {
        val named = canonicalGenreTracks(songs.tracks, mediaStoreGenres).map {
            it.copy(artist = it.artist.orUnknownName(UnknownNames.ARTIST), album = it.album.orUnknownName(UnknownNames.ALBUM))
        }
        val albumArtists = AlbumCredits(songs.albumArtists).albumArtistsOf(named)
        val artistSpellings = commonestSpellings(named.map { it.artist } + named.map { albumArtists.getValue(it.id) })

        val albums = mutableListOf<Album>()
        val tracks = mutableListOf<Track>()
        named.groupBy { albumIdOf(albumArtists.getValue(it.id), it.album) }.forEach { (albumId, albumSongs) ->
            val title = commonest(albumSongs.map { it.album })
            albums += albumOf(albumId, title, artistSpellings.getValue(nameKey(albumArtists.getValue(albumSongs.first().id))), albumSongs, albumCovers, credits)
            albumSongs.mapTo(tracks) { track ->
                val artist = artistSpellings.getValue(nameKey(track.artist))
                val artistIds = credits.artistIdsOf(artist)
                track.copy(artist = artist, artistId = artistIds.first(), artistIds = artistIds, album = title, albumId = albumId)
            }
        }
        return ScannedLibrary(
            tracks = tracks,
            albums = albums,
            artists = recomputeArtists(artistsOf(tracks, albums, credits), albums, tracks),
            genres = recomputeGenres(genresOf(tracks), albums, tracks),
        )
    }

    /**
     * The album [songs] are, with what it is made of worked out from them: how many, when the first was added, and the year -
     * the one most of them give, the earliest of a tie. Its cover is the one MediaStore has for most of them - drawn from
     * whichever of its files has a picture - or, where it has none, its first track's own.
     */
    private fun albumOf(id: Long, title: String, artistName: String, songs: List<Track>, albumCovers: Map<Long, String?>, credits: ArtistCredits): Album {
        val artistIds = credits.artistIdsOf(artistName)
        return Album(
            id = id,
            title = title,
            artistId = artistIds.first(),
            artistName = artistName,
            artistIds = artistIds,
            coverArtUri = rankedCoverArtUris(songs.map { albumCovers[it.albumId] }).firstOrNull()
                ?: songs.sortedWith(AlbumOrder).firstNotNullOfOrNull { it.coverArtUri },
            year = commonestYear(songs),
            trackCount = songs.size,
            dateAddedSeconds = songs.minOf { it.dateAddedSeconds },
        )
    }

    /**
     * The artists [tracks] and [albums] are credited to, one row per name - as [genresOf] is for genres - each
     * artist a credit names, as [credits] reads it, a row of its own - spelled as most credits naming it do.
     */
    private fun artistsOf(tracks: List<Track>, albums: List<Album>, credits: ArtistCredits): List<Artist> =
        commonestSpellings((tracks.map { it.artist } + albums.map { it.artistName }).flatMap(credits::artistsOf)).values.map { name ->
            Artist(
                id = artistIdOf(name),
                name = name,
                trackCount = 0,
                albumCount = 0,
                coverArtUris = emptyList(),
            )
        }

    /** The genres [tracks] name, one row per name - the only genres that can exist after the pass above. */
    private fun genresOf(tracks: List<Track>): List<Genre> =
        tracks.flatMap { it.genres }.distinctBy(::nameKey).map { name ->
            Genre(
                id = genreIdOf(name),
                name = name,
                trackCount = 0,
                artistCount = 0,
                coverArtUris = emptyList(),
            )
        }

    /**
     * Every artist with a track or an album of its own - Auxio's artists, who are those credited on songs as
     * much as on albums. An artist whose tracks all sit on albums credited to another - a compilation, or an
     * untagged folder's album - is still one, so it can be found; it simply has no albums of its own to list.
     */
    private fun recomputeArtists(
        artists: List<Artist>,
        albums: List<Album>,
        tracks: List<Track>,
    ): List<Artist> {
        val albumsByArtistId = albums.groupByEach { it.artistIds }
        val tracksByArtistId = tracks.groupByEach { it.artistIds }
        val collageCoverOf = collageCovers(albums)
        return artists.mapNotNull { artist ->
            val artistAlbums = albumsByArtistId[artist.id].orEmpty()
            val artistTracks = tracksByArtistId[artist.id].orEmpty()
            if (artistAlbums.isEmpty() && artistTracks.isEmpty()) {
                null
            } else {
                artist.copy(
                    trackCount = artistTracks.size,
                    albumCount = artistAlbums.size,
                    // Auxio falls back to the artist's albums only when none of its tracks has a cover.
                    coverArtUris = rankedCoverArtUris(artistTracks.map(collageCoverOf))
                        .ifEmpty { rankedCoverArtUris(artistAlbums.map { it.coverArtUri }) },
                )
            }
        }
    }

    private fun recomputeGenres(genres: List<Genre>, albums: List<Album>, tracks: List<Track>): List<Genre> {
        val tracksByGenreId = tracks.groupByEach { it.genreIds }
        val collageCoverOf = collageCovers(albums)
        return genres.mapNotNull { genre ->
            val genreTracks = tracksByGenreId[genre.id]
            if (genreTracks.isNullOrEmpty()) {
                null
            } else {
                genre.copy(
                    trackCount = genreTracks.size,
                    artistCount = genreTracks.flatMapTo(HashSet()) { it.artistIds }.size,
                    coverArtUris = rankedCoverArtUris(genreTracks.map(collageCoverOf)),
                )
            }
        }
    }

    /**
     * The cover a track stands for in a collection's collage: its album's. Every track has its own cover, so
     * ten tracks of one album would otherwise fill the collage with the one picture ten times; its album's
     * counts it once. A track on no album the scan knows stands for its own.
     */
    private fun collageCovers(albums: List<Album>): (Track) -> String? {
        val albumCovers = albums.associate { it.id to it.coverArtUri }
        return { track -> albumCovers[track.albumId] ?: track.coverArtUri }
    }

}

/** These tracks, each counted as added when [addedDates] says - see `AddedDateEntity` - where it says. */
private fun List<Track>.withAddedDates(addedDates: Map<String, Long>): List<Track> =
    if (addedDates.isEmpty()) this else map { track -> addedDates[track.path]?.let { track.copy(dateAddedSeconds = it) } ?: track }

/** The year most of [tracks] give, the earliest of a tie, or null where none gives one. */
private fun commonestYear(tracks: List<Track>): Int? =
    tracks.mapNotNull { it.year }.groupingBy { it }.eachCount().entries
        .minWithOrNull(compareByDescending<Map.Entry<Int, Int>> { it.value }.thenBy { it.key })
        ?.key

/** An album's tracks in the order it plays: by disc, then by number, the unnumbered last. */
private val AlbumOrder: Comparator<Track> =
    compareBy<Track>({ it.discNumber ?: Int.MAX_VALUE }, { it.trackNumber ?: Int.MAX_VALUE }, { it.title })

/**
 * The name a row goes under: what the file said, trimmed - or [unknown], when it said nothing.
 *
 * MediaStore normalises the names it reports; a file read straight off the disk by
 * [ManualFileWalker] is reported exactly as it was tagged. Both pass through here, so the two
 * cannot name the same artist or album differently and end up as two rows.
 */
private fun String?.orUnknownName(unknown: String): String =
    this?.trim()?.takeIf { nameKey(it).isNotEmpty() } ?: unknown

/** The marks a name can carry that nothing shows: right-to-left and joining marks, a byte order mark, zero-width spaces. */
private val InvisibleMarks = Regex("""\p{Cf}""")

private val Spacing = Regex("""\s+""")

/**
 * What tells one name from another, the one place it is decided: what the name reads as - whatever its case, Auxio's
 * `rawName.lowercase()`, however its letters are encoded, and whatever marks or extra spaces nothing shows. Two
 * spellings with the same key are one artist, album or genre, since every row of each takes its id from this.
 */
internal fun nameKey(name: String): String =
    Normalizer.normalize(name, Normalizer.Form.NFKC)
        .replace(InvisibleMarks, "")
        .replace(Spacing, " ")
        .trim()
        .lowercase(Locale.ROOT)

/**
 * The spelling most of [spellings] use - Auxio melds a cluster into its most popular variant. A tie
 * goes to the first in order, so every scan settles on the same one.
 */
internal fun commonest(spellings: List<String>): String =
    spellings.groupingBy { it }.eachCount().entries
        .minWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .key

/** The [commonest] spelling of every [nameKey] among [names]. */
private fun commonestSpellings(names: List<String>): Map<String, String> =
    names.groupBy(::nameKey).mapValues { (_, spellings) -> commonest(spellings) }

/** An artist's id, derived from its name - the one place it is worked out. */
private fun artistIdOf(name: String): Long = stableIdOf("artist", nameKey(name))

/** The ids of the artists [credit] names, its first artist's leading. */
private fun ArtistCredits.artistIdsOf(credit: String): List<Long> = artistsOf(credit).map(::artistIdOf)

/** [this] grouped under every key [keys] gives an item - so an item is in each of its groups. */
private inline fun <T> List<T>.groupByEach(keys: (T) -> List<Long>): Map<Long, List<T>> {
    val groups = HashMap<Long, MutableList<T>>()
    for (item in this) keys(item).forEach { key -> groups.getOrPut(key) { mutableListOf() } += item }
    return groups
}

/** An album's id, derived from the artist and title that tell it apart from every other album. */
private fun albumIdOf(artistName: String, title: String): Long = stableIdOf("album", nameKey(artistName), nameKey(title))

/** A genre's id, derived from its name. */
private fun genreIdOf(name: String): Long = stableIdOf("genre", nameKey(name))

/** [this] track in [names]' genres, the first leading - each spelled as its row is, and none twice. */
private fun Track.inGenres(names: List<String>): Track {
    val ids = names.map(::genreIdOf)
    return copy(genre = joinedGenreNames(names), genreId = ids.first(), genreIds = ids)
}

private fun Track.toHiddenRecording(reason: RecordingReason) =
    HiddenRecordingEntity(path, if (isManuallyScanned) 0L else mediaStoreId, title, durationMs, sizeBytes, reason)
