package com.lhacenmed.sona.feature.scanner

import com.lhacenmed.sona.core.data.LibraryRepository
import com.lhacenmed.sona.core.data.itemsOrEmpty
import com.lhacenmed.sona.core.database.dao.CleanUpDao
import com.lhacenmed.sona.core.database.dao.FileTagsDao
import com.lhacenmed.sona.core.database.dao.TrackDao
import com.lhacenmed.sona.core.database.entity.toDomain
import com.lhacenmed.sona.core.datastore.LibrarySettings
import com.lhacenmed.sona.core.model.HiddenRecording
import com.lhacenmed.sona.core.model.Track
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** The recordings on the device: those left out of the library, and the songs in it that may be one. */
@Singleton
class RecordingFiles @Inject constructor(
    cleanUpDao: CleanUpDao,
    fileTagsDao: FileTagsDao,
    trackDao: TrackDao,
    repository: LibraryRepository,
    private val librarySettings: LibrarySettings,
) {
    /** What the last scan left out, each with why. */
    val hidden: Flow<List<HiddenRecording>> = cleanUpDao.observeHiddenRecordings().map { rows -> rows.map { it.toDomain() } }

    /** The songs of the library that may be recordings, until the user says what each is - as putting one in a playlist does. */
    val doubtful: Flow<List<Track>> = combine(
        repository.tracks,
        fileTagsDao.observeUnnamed(),
        librarySettings.knownMusic.flow,
        trackDao.observeIdsInPlaylists(),
    ) { tracks, unnamed, known, listedIds ->
        val tagsByPath = unnamed.associateBy { it.path }
        val listed = listedIds.toHashSet()
        tracks.itemsOrEmpty.filter { track -> track.path !in known && track.id !in listed && tagsByPath[track.path]?.let(track::isMaybeRecording) == true }
    }.distinctUntilChanged()

    /** Takes the files at [paths] for music from now on, whatever they look like: the library has them, and asks no more. */
    suspend fun keepAsMusic(paths: Collection<String>) = librarySettings.addKnownMusic(paths)
}
