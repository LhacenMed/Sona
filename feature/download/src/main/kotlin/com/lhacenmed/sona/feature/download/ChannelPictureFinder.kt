package com.lhacenmed.sona.feature.download

import com.lhacenmed.sona.core.common.coroutines.runSuspendCatching
import com.lhacenmed.sona.core.common.di.ApplicationScope
import com.lhacenmed.sona.core.common.di.IoDispatcher
import com.lhacenmed.sona.core.common.network.NetworkMonitor
import com.lhacenmed.sona.core.data.LibraryContent
import com.lhacenmed.sona.core.data.LibraryRepository
import com.lhacenmed.sona.core.data.artist.ArtistPictures
import com.lhacenmed.sona.core.data.artist.channelPictureIdOf
import com.lhacenmed.sona.core.database.dao.DownloadDao
import com.lhacenmed.sona.core.datastore.DownloadSettings
import com.lhacenmed.sona.core.datastore.LibrarySettings
import com.lhacenmed.sona.core.downloader.EmbeddedExtras
import com.lhacenmed.sona.core.downloader.MediaResolver
import com.lhacenmed.sona.core.downloader.SavedCovers
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.model.channel
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** How long a channel's picture is taken to be the latest as its page is opened, and as another of its videos is saved. */
private val OpenedCheckEvery = 30.days
private val SavedCheckEvery = 1.days

/** The videos of a channel whose links are asked for its picture: one deleted from its site leaves another to try. */
private const val VIDEOS_ASKED = 3

/**
 * Gives a channel - a page, a profile, whoever published a video - the picture it goes by at its own site, read from the link of
 * its latest video here: as its page is opened, and again as another of its videos is downloaded. One the user chose is left as
 * it is, and none is looked for while the user wants no pictures but their own - see [LibrarySettings.showsArtistPictures].
 */
@Singleton
class ChannelPictureFinder @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val pictures: ArtistPictures,
    private val librarySettings: LibrarySettings,
    private val networkMonitor: NetworkMonitor,
    private val downloadDao: DownloadDao,
    private val downloadSettings: DownloadSettings,
    private val resolver: MediaResolver,
    @ApplicationScope private val scope: CoroutineScope,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    /** Held while one is looked for: several videos of a channel, saved together, look for it once. */
    private val searching = Mutex()

    fun start() {
        scope.launch {
            combine(pictures.openedChannel, networkMonitor.isOnline, librarySettings.showsArtistPictures.flow, pictures.chosenArtistIds) { channel, isOnline, isWanted, chosen ->
                channel?.takeIf { isOnline && isWanted && channelPictureIdOf(it) !in chosen }
            }
                .distinctUntilChanged()
                .collectLatest { channel -> channel?.let { find(it, OpenedCheckEvery) } }
        }
    }

    /** Looks again for the picture of the channel of the video saved at [path], beside whatever is downloading. */
    fun onSaved(path: String) {
        scope.launch {
            if (librarySettings.showsArtistPictures.value) libraryRepository.trackAt(path)?.channel?.let { find(it, SavedCheckEvery) }
        }
    }

    private suspend fun find(channel: String, checkEvery: Duration) = searching.withLock {
        val id = channelPictureIdOf(channel)
        if (id in pictures.chosenArtistIds.first()) return@withLock
        val checkedAt = pictures.checkedAt()[id] ?: 0L
        if (checkedAt >= System.currentTimeMillis() - checkEvery.inWholeMilliseconds) return@withLock
        // Many sites' addresses for a picture last a few days: one gone, as after a restore, is looked for again where its own no longer answers.
        pictures.goneFrom(id)?.let { url -> if (pictures.keep(id, url, SavedCovers::read)) return@withLock }
        var isSettled = false
        for (link in linksOf(channel)) {
            runSuspendCatching { resolver.publisherPicture(link, downloadSettings.preferences.value) }
                .onSuccess { url ->
                    if (url != null && pictures.keep(id, url, SavedCovers::read)) return@withLock
                    isSettled = isSettled || url == null
                }
        }
        if (isSettled) pictures.keepNone(id)
    }

    /** The links of [channel]'s latest videos: each the one its file names, whatever saved it - else its download's, which may be a whole playlist's. */
    private suspend fun linksOf(channel: String): List<String> = withContext(ioDispatcher) {
        val videos = libraryRepository.channelVideos(channel).filterIsInstance<LibraryContent.Ready<Track>>().first().items
        val links = mutableListOf<String>()
        for (video in videos.sortedByDescending { it.dateAddedSeconds }) {
            (EmbeddedExtras.linkOf(File(video.path)) ?: downloadDao.urlOfSaved(video.path))?.let(links::add)
            if (links.size == VIDEOS_ASKED) break
        }
        links
    }
}
