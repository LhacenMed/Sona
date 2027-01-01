package com.lhacenmed.sona.feature.playback

import android.content.Context
import android.util.Log
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.session.MediaSession
import com.lhacenmed.sona.core.common.coroutines.runSuspendCatching
import com.lhacenmed.sona.core.data.LibraryRepository
import com.lhacenmed.sona.core.database.dao.DownloadDao
import com.lhacenmed.sona.core.database.dao.OnlineHeatmapDao
import com.lhacenmed.sona.core.database.dao.VideoBookmarkDao
import com.lhacenmed.sona.core.database.dao.VideoChapterDao
import com.lhacenmed.sona.core.database.dao.VideoExtrasDao
import com.lhacenmed.sona.core.database.entity.VideoChapterEntity
import com.lhacenmed.sona.core.database.entity.toDomain
import com.lhacenmed.sona.core.datastore.DownloadSettings
import com.lhacenmed.sona.core.datastore.ImageSettings
import com.lhacenmed.sona.core.datastore.PlaybackSettings
import com.lhacenmed.sona.core.datastore.VideoSettings
import com.lhacenmed.sona.core.downloader.DownloadedExtras
import com.lhacenmed.sona.core.downloader.EmbeddedExtras
import com.lhacenmed.sona.core.downloader.LiveDownloads
import com.lhacenmed.sona.core.downloader.MediaResolver
import com.lhacenmed.sona.core.downloader.chapters.EmbeddedChapters
import com.lhacenmed.sona.core.model.RepeatMode
import com.lhacenmed.sona.core.model.ReplayHeatmap
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.model.VideoBookmarkStore
import com.lhacenmed.sona.core.model.VideoChapter
import com.lhacenmed.sona.core.model.VideoStats
import com.lhacenmed.sona.core.vault.VaultRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val FILES_HOLDER = "video"

/** How long a video waits for its first frame before playing regardless - its picture may be one the device cannot decode. */
private const val PICTURE_WAIT_MS = 2_000L

/**
 * How much of a video is read ahead, however large it is: every byte of it sits on the app's heap, and an app near its heap's
 * limit has Android destroy the screens stopped behind it. Two seconds are read in any case, which a badly interleaved or very
 * high bitrate file may need more of this to reach.
 */
private const val READ_AHEAD_BYTES = 16 * 1024 * 1024

/** How the video player opens on a video started - over everything, or floating over the app as it goes on. */
enum class VideoPlayerOpening {
    FULL_SCREEN,

    /** In its floating window, so what was on screen goes on under it - a video looked at while picking files. */
    FLOATING,
}

/** A slot of the watched queue with the video it holds. */
data class QueueVideo(
    val entry: QueueEntry,
    val video: Track,
    val isPrivate: Boolean,
)

/** A player screen to open, on [opening] - see [VideoPlaybackState.opening] - as it asks to. */
data class VideoScreenRequest(val opening: Long, val isFloating: Boolean)

/** One video to watch, as the player takes it. */
internal class VideoQueueItem(val track: Track, val mediaItem: MediaItem)

/** A queue passed on to the music player, in the order it plays, to be listened to from where it was watched - as fast. */
internal class VideoHandOver(val queue: List<VideoQueueItem>, val index: Int, val positionMs: Long, val speed: Float)

/**
 * What is being watched. Holds no position, which moves on its own - see [VideoPlayback.currentPositionMs].
 */
// Its replay heights are replaced whole, never changed in place: compared by reference, as they are, a state is equal
// exactly when it is the same.
@Suppress("ArrayInDataClass")
data class VideoPlaybackState(
    /** Which opening of a video this is - 0 with nothing being watched. What a screen is given, and all it may act on. */
    val opening: Long = 0L,
    /** The video playing - null with nothing being watched. */
    val current: Track? = null,
    /**
     * What [current] is watched as, by its id: a download played on as the video it saved is still what it was, so what its screen
     * holds of it - its zoom, its picture, a scrub - goes on with it.
     */
    val watchedAs: Long? = null,
    /** The queue in the order it plays. */
    val queue: List<QueueVideo> = emptyList(),
    /** Where [current] sits in [queue]. */
    val currentQueueIndex: Int = -1,
    /** Whether [current] is the Private Folder's. */
    val isPrivate: Boolean = false,
    /** Whether playback is on - including while it buffers - which is what play and pause show. */
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    /** Whether the video could not be played, and nothing follows it to go on to. */
    val hasFailed: Boolean = false,
    val durationMs: Long = 0L,
    val canSkipPrevious: Boolean = false,
    val canSkipNext: Boolean = false,
    val playbackSpeed: Float = 1f,
    val isMuted: Boolean = false,
    /** How the videos repeat, and whether they are shuffled - the videos' own, apart from the music's. */
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val isShuffled: Boolean = false,
    /** The picture as it is shown, its pixels' own shape applied - 0 by 0 before it is known. */
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    /** Whether [current]'s first frame has been drawn. */
    val hasPicture: Boolean = false,
    /** Where [current] came back from, having been left there - null for one that began at its beginning. */
    val resumedFromMs: Long? = null,
    /** The file's own audio and subtitle tracks the device can play. */
    val audioTracks: List<MediaTrack> = emptyList(),
    val subtitleTracks: List<MediaTrack> = emptyList(),
    /** [current]'s chapters, as its file holds them, in order. */
    val chapters: List<VideoChapter> = emptyList(),
    /** Whether they can be changed: its file is whole on the device, and of a format that has room for them. */
    val canEditChapters: Boolean = false,
    /**
     * What [current]'s site counted of it as it was downloaded, or last read again - see [VideoPlayback.refreshStats]: null for
     * one downloaded without, or not downloaded at all.
     */
    val stats: VideoStats? = null,
    /** The page [current] was downloaded from, which its [stats] are read again from - null where it is not known. */
    val sourceUrl: String? = null,
    /** Whether its [stats] are being read again from its site. */
    val isRefreshingStats: Boolean = false,
    /** Where the user marked [current], to come back to - earliest first. See [VideoPlayback.toggleBookmark]. */
    val bookmarksMs: List<Long> = emptyList(),
    /**
     * The heights of [current]'s Most replayed graph, from 0 to 1 along it - null with none to show. The site's own where it
     * was downloaded with one - YouTube's, from everyone's watching - and this device's otherwise, as it grows - see
     * [ReplayHeatmap.heights].
     */
    val replayHeights: FloatArray? = null,
    /** How much of [current] is downloaded, from 0 to 1, while it plays as it downloads - null for a video whole on the device. */
    val downloadedFraction: Float? = null,
)

/**
 * The videos being watched, on a player of their own - apart from the music's, which is told to pause and is otherwise
 * left exactly as it was: its queue, its mini player and its notification never hear of a video.
 *
 * Every command goes straight to the one player, on the main thread, in the order it is given - there is no session or
 * saved queue between them, so nothing arrives late. Opening and closing are done before they return, and each opening is
 * known by a number - [VideoPlaybackState.opening] - that its screen is given: a screen acts only on its own, so one still
 * on its way out cannot touch the next.
 *
 * Decoding starts as a video is opened, while the player's window is still on its way; playing waits until its first frame
 * is on the screen's own surface, so the sound never runs ahead of a black screen. A queue is all videos: music in a list a video is started from stays out
 * of it. Played for its sound, a queue is handed to the music player - see [handOver].
 */
@OptIn(UnstableApi::class)
@Singleton
class VideoPlayback @Inject constructor(
    @ApplicationContext private val context: Context,
    private val trackFiles: TrackFiles,
    private val liveSources: LiveDownloadSources,
    private val liveDownloads: LiveDownloads,
    private val library: LibraryRepository,
    private val videoSettings: VideoSettings,
    private val playbackSettings: PlaybackSettings,
    private val listenHistory: ListenHistory,
    private val resumePositions: ResumePositions,
    private val replayHeatmaps: ReplayHeatmaps,
    private val onlineHeatmaps: OnlineHeatmapDao,
    private val videoChapters: VideoChapterDao,
    private val videoExtras: VideoExtrasDao,
    videoBookmarkDao: VideoBookmarkDao,
    private val downloads: DownloadDao,
    private val resolver: MediaResolver,
    private val downloadSettings: DownloadSettings,
    vault: VaultRepository,
    private val equalizer: SonaEqualizer,
    private val soundDelay: SoundDelay,
    private val imageSettings: ImageSettings,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(VideoPlaybackState())
    val state: StateFlow<VideoPlaybackState> = _state.asStateFlow()

    private val _subtitleCues = MutableStateFlow<List<Cue>>(emptyList())

    /** The lines of the subtitle track playing, as they show - apart from [state], as they change so often. */
    val subtitleCues: StateFlow<List<Cue>> = _subtitleCues.asStateFlow()

    /** The video playing, by its id in its space - what its heatmaps and chapters are kept by. */
    private val watchedVideo: Flow<VideoKey?> = _state
        .map { it.watchedKey }
        .distinctUntilChanged()

    /** The watched video's [VideoPlaybackState.replayHeights], as they are kept and as they grow. */
    @kotlin.OptIn(ExperimentalCoroutinesApi::class)
    private val watchedReplayHeights: Flow<FloatArray?> = watchedVideo
        .flatMapLatest { video ->
            if (video == null) return@flatMapLatest flowOf(null)
            val site = if (video.space == PlaybackSpace.Library) onlineHeatmaps.observe(video.id).map { it?.heightsAlong() } else fileExtrasOf(video).map { it?.heatmap }
            combine(site, replayHeatmaps.observe(video)) { siteHeights, own -> siteHeights ?: own?.heights() }
        }

    /** How much of the watched video is downloaded, while it plays as it downloads - see [LiveDownloads]. */
    @kotlin.OptIn(ExperimentalCoroutinesApi::class)
    private val watchedDownload: Flow<Float?> = _state
        .map { state -> state.current?.path?.let(LiveDownloads::parse)?.first }
        .distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) flowOf(null) else liveDownloads.downloads.map { it[id]?.downloadedFraction } }
        .distinctUntilChanged()

    /** The watched video's chapters as they were last changed here, shown at once: before its file holds them. See [setChapters]. */
    private val editedChapters = MutableStateFlow<Pair<VideoKey, List<VideoChapter>>?>(null)

    /** Held while chapters are written, so changes made one after another reach the file in the order they were made. */
    private val chapterWrites = Mutex()

    /** The watched video's [VideoPlaybackState.chapters], as they are kept. */
    @kotlin.OptIn(ExperimentalCoroutinesApi::class)
    private val watchedChapters: Flow<List<VideoChapter>> = watchedVideo
        .flatMapLatest { video ->
            // Come back to, it is read as it is kept again.
            if (editedChapters.value?.first != video) editedChapters.value = null
            val kept = when (video?.space) {
                null -> flowOf(emptyList())
                PlaybackSpace.Library -> videoChapters.observe(video.id).map { rows -> rows.map { it.toDomain() } }
                else -> fileExtrasOf(video).map { it?.chapters.orEmpty() }
            }
            combine(kept, editedChapters) { keptChapters, edited -> edited?.takeIf { it.first == video }?.second ?: keptChapters }
        }

    /**
     * The watched video's [VideoPlaybackState.stats], from its file, whichever space it is in: the file is where they are kept,
     * and they are read only as a video is opened - with the page they are read again from: the one kept with them, else the
     * one another downloader wrote into the file, else its download's, while that is still listed.
     */
    @kotlin.OptIn(ExperimentalCoroutinesApi::class)
    private val watchedStats: Flow<Pair<VideoStats?, String?>> = watchedVideo
        .flatMapLatest { video ->
            if (video == null) return@flatMapLatest flowOf(null to null)
            fileExtrasOf(video).map { extras ->
                val stats = extras?.stats
                val path = _state.value.current?.takeIf { it.id == video.id }?.path
                stats to (stats?.sourceUrl ?: path?.let { withContext(Dispatchers.IO) { EmbeddedExtras.linkOf(File(it)) ?: downloads.urlOfSaved(it) } })
            }
        }

    /** Each space's bookmarks - the Private Folder's kept in the vault, apart from the library's database. */
    private val bookmarkStores: Map<PlaybackSpace, VideoBookmarkStore> = mapOf(
        PlaybackSpace.Library to object : VideoBookmarkStore {
            override suspend fun read(videoId: Long) = videoBookmarkDao.get(videoId)
            override suspend fun add(videoId: Long, positionMs: Long) = videoBookmarkDao.save(videoId, positionMs)
            override suspend fun remove(videoId: Long, positionMs: Long) = videoBookmarkDao.delete(videoId, positionMs)
        },
        PlaybackSpace.Private to vault.videoBookmarks,
    )

    /** The watched video's [VideoPlaybackState.bookmarksMs], read as it is opened - then kept in the state as they change. */
    @kotlin.OptIn(ExperimentalCoroutinesApi::class)
    private val watchedBookmarks: Flow<List<Long>> = watchedVideo
        .flatMapLatest { video ->
            if (video == null) {
                flowOf(emptyList())
            } else {
                flow { emit(withContext(Dispatchers.IO) { bookmarkStores.getValue(video.space).read(video.id) }) }
            }
        }

    /**
     * Counts read again from their sites, by the file they are to be written into once nothing plays it: written under a
     * player reading it, the tags could move what it reads from.
     */
    private val pendingStats = HashMap<String, String>()

    private val statsRefreshChannel = Channel<StatsRefresh>(Channel.CONFLATED)

    /** Each time a video's details were read again from its site, or could not be. See [refreshStats]. */
    val statsRefreshes: Flow<StatsRefresh> = statsRefreshChannel.receiveAsFlow()

    /**
     * What [video]'s file carries of its site - see [EmbeddedExtras] - read from the file itself: the library's index holds
     * the library's videos alone, and a video moved out of it keeps all it was downloaded with.
     */
    private fun fileExtrasOf(video: VideoKey): Flow<DownloadedExtras?> = flow {
        val path = _state.value.current?.takeIf { it.id == video.id }?.path
        emit(path?.let { withContext(Dispatchers.IO) { EmbeddedExtras.read(File(it)) } })
    }

    private val screenRequests = Channel<VideoScreenRequest>(Channel.CONFLATED)

    /**
     * Each time a video is opened, the video player is to open. Taken by one screen, the one in front, so it opens once; held
     * until a screen is there to take it, and forgotten if that video has ended by then.
     */
    val openings: Flow<VideoScreenRequest> = screenRequests.receiveAsFlow().filter { it.opening == _state.value.opening }

    /** Built with the first video watched, and kept: it holds nothing while idle, and starts the next one sooner. */
    private val player: ExoPlayer by lazy(LazyThreadSafetyMode.NONE, ::buildPlayer)

    private val scrubPreview = VideoScrubPreviewPlayer(context, trackFiles, liveSources)

    /** Made with [player], on it. */
    private lateinit var replayHeatmapRecorder: ReplayHeatmapRecorder

    /** Whether the user is scrubbing through the video - see [setScrubbing]. */
    private var isScrubbing = false

    /** Whether the video was playing as the scrub began: played on from wherever it lets go. */
    private var playsAfterScrub = false

    private var isOpen = false

    /** The number of the latest opening - see [VideoPlaybackState.opening]. */
    private var lastOpening = 0L

    private var tracksByMediaId: Map<String, Track> = emptyMap()

    /** What each video a download became is still watched as, by its item - see [VideoPlaybackState.watchedAs]. */
    private val watchedAs = HashMap<String, Long>()

    /** The item the download playing is about to become - see [onDownloadSaved]. */
    private var becomingMediaId: String? = null
    private var queueVideos: List<QueueVideo> = emptyList()

    /** What to tell of where the video was left, as it closes. */
    private var onClosed: ((MediaItem, Long) -> Unit)? = null

    /** What shows the picture: a [SurfaceView], or a [TextureView]. */
    private var pictureView: View? = null

    /** Whether it has yet to start playing, once its first frame is on the screen's surface. */
    private var isAwaitingPicture = false
    private var pictureWait: Job? = null

    /** Where the video playing came back from, having been left there - null for one that began at its beginning. */
    private var resumedFromMs: Long? = null

    /** The item whose first frame has been drawn. */
    private var pictureMediaId: String? = null

    /** What media buttons reach while a video plays - made once it does, and gone with it, so they go back to the music. */
    private var mediaSession: MediaSession? = null

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // The same video come round again keeps its picture; another has none until its first frame.
            if (mediaItem?.mediaId != pictureMediaId) pictureMediaId = null
            // A download become the video it saved plays on: it has come back from nowhere.
            if (mediaItem?.mediaId == becomingMediaId) {
                becomingMediaId = null
                return
            }
            // One opened says for itself; the next in the queue comes back where it was left - see ResumePositionRecorder.
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                resumedFromMs = mediaItem?.takeUnless { reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT }
                    ?.let(resumePositions::startPositionOf)?.takeIf { it > 0L }
            }
        }

        override fun onCues(cueGroup: CueGroup) {
            _subtitleCues.value = if (isPlayingMp4Subtitles()) cueGroup.cues.map(Cue::withoutContainerPlacement) else cueGroup.cues
        }

        /** A file gone or unreadable gives way to the next one; with none, the screen says so. */
        override fun onPlayerError(error: PlaybackException) {
            if (!isOpen || !player.hasNextMediaItem()) return
            player.seekToNextMediaItem()
            player.prepare()
            player.play()
        }

        override fun onEvents(player: Player, events: Player.Events) {
            if (!isOpen) return
            if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)) readQueue()
            if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)) trackFiles.hold(FILES_HOLDER, player.heldFileUris())
            if (events.containsAny(*PublishedEvents)) publish()
        }
    }

    /**
     * A first frame drawn, known by the item the renderer drew it for. Not by the item the player says is playing: moving
     * on to the next by itself, the player can draw that one's first frame a moment before it says it has moved on - read
     * then, the frame would be taken for the last video's, and this one's picture never shown, its sound playing on black.
     */
    private val firstFrameListener = object : AnalyticsListener {
        override fun onRenderedFirstFrame(eventTime: AnalyticsListener.EventTime, output: Any, renderTimeMs: Long) {
            // Reported a moment late, it may be of a video closed since.
            if (!isOpen || eventTime.timeline.isEmpty) return
            // A frame on the stand-in the player draws to until the screen's surface arrives, which nobody sees.
            if (!pictureView.isReady) return
            pictureMediaId = eventTime.timeline.getWindow(eventTime.windowIndex, Timeline.Window()).mediaItem.mediaId
            if (isAwaitingPicture) startPlaying()
            if (mediaSession == null) {
                mediaSession = MediaSession.Builder(context, player)
                    .setId("video")
                    // The music's artwork loader, which draws a video's from its thumbnail: Media3's own would read the
                    // whole video file into memory as a picture, and the collector's struggle with it freezes the screen.
                    .setBitmapLoader(DefaultCoverBitmapLoader(context, imageSettings))
                    .build()
            }
            publish()
        }
    }

    init {
        // Part of the state, so a screen keeps them with the rest of what it shows as it leaves.
        scope.launch {
            combine(watchedChapters, watchedReplayHeights, ::Pair).collect { (chapters, replayHeights) ->
                _state.update { it.copy(chapters = chapters, replayHeights = replayHeights) }
            }
        }
        scope.launch {
            _state.map { it.current?.path }.distinctUntilChanged().collectLatest { path ->
                val canEdit = path != null && withContext(Dispatchers.IO) { EmbeddedChapters.canWrite(File(path)) }
                _state.update { it.copy(canEditChapters = canEdit) }
            }
        }
        scope.launch {
            watchedStats.collect { (stats, link) -> _state.update { it.copy(stats = stats, sourceUrl = link, isRefreshingStats = false) } }
        }
        scope.launch { watchedBookmarks.collect { bookmarks -> _state.update { it.copy(bookmarksMs = bookmarks) } } }
        // Another video taken up: the counts read again for those no longer played are written into their files.
        scope.launch { _state.map { it.current?.path }.distinctUntilChanged().collect { writePendingStats() } }
        scope.launch { watchedDownload.collect { fraction -> _state.update { it.copy(downloadedFraction = fraction) } } }
        // Changed while a video plays, from its queue or the settings, each takes hold at once - shown at once too: from repeating
        // the video to stopping after it, the player's own repeat stays as it was, and says nothing of the change.
        scope.launch {
            videoSettings.repeatMode.flow.collect { repeatMode ->
                if (isOpen) {
                    applyRepeatMode()
                    _state.update { it.copy(repeatMode = repeatMode) }
                }
            }
        }
        scope.launch {
            videoSettings.shuffleEnabled.flow.collect { isShuffled -> if (isOpen) player.shuffleModeEnabled = isShuffled }
        }
    }

    /**
     * Starts [queue] from [startIndex], in place of anything being watched, at [startPositionMs] - where it was left, while
     * that is 0 - at [speed]. [onClosed] is told where the video was left, should it end by being closed rather than replaced.
     *
     * [shuffled] is a Play's or a Shuffle's, kept as the videos' shuffle from now on - or, while null, as a row tapped,
     * the videos' shuffle as it stands.
     *
     * Asked for the very video already playing - its row tapped twice, or tapped under its floating window - it simply goes on.
     */
    internal fun open(
        queue: List<VideoQueueItem>,
        startIndex: Int,
        shuffled: Boolean? = null,
        startPositionMs: Long = 0L,
        speed: Float = 1f,
        opening: VideoPlayerOpening = VideoPlayerOpening.FULL_SCREEN,
        onClosed: ((MediaItem, Long) -> Unit)? = null,
    ) {
        val start = queue.getOrNull(startIndex) ?: return
        if (isOpen && player.currentMediaItem?.mediaId == start.mediaItem.mediaId) {
            if (!isAwaitingPicture) player.play()
            return
        }
        isOpen = true
        lastOpening++
        stopAwaitingPicture()
        isAwaitingPicture = true
        pictureMediaId = null
        this.onClosed = onClosed
        tracksByMediaId = queue.associate { it.mediaItem.mediaId to it.track }
        watchedAs.clear()
        _subtitleCues.value = emptyList()

        val player = player
        // A scrub left on by a screen gone mid-way ends with it.
        isScrubbing = false
        playsAfterScrub = false
        replayHeatmapRecorder.isScrubbing = false
        // The last screen's surface, kept until now for its last frame to stand as it leaves: this video waits for its own.
        pictureView = null
        player.clearVideoSurface()
        player.playWhenReady = false
        player.setPlaybackSpeed(speed)
        player.volume = if (videoSettings.muted.value) 0f else 1f
        applyRepeatMode()
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverrides()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .setPreferredAudioLanguage(videoSettings.audioLanguage.value)
            .build()
        soundDelay.refresh()
        // On the music's audio session, so the equalizer shapes its sound just the same.
        equalizer.audioSessionId?.takeIf { it != player.audioSessionId }?.let { player.audioSessionId = it }
        // Before the items, for the shuffle order to be built around the one starting.
        player.shuffleModeEnabled = shuffled ?: videoSettings.shuffleEnabled.value
        if (shuffled != null) scope.launch { videoSettings.setShuffleEnabled(shuffled) }
        val position = startPositionMs.takeIf { it > 0L } ?: resumePositions.startPositionOf(start.mediaItem)
        // Asked to go on from a place, it has come back from nothing: only where it was left says so.
        resumedFromMs = position.takeIf { startPositionMs <= 0L && it > 0L }
        player.setMediaItems(queue.map { it.mediaItem }, startIndex, position)
        player.prepare()
        readQueue()
        publish()
        screenRequests.trySend(VideoScreenRequest(lastOpening, opening == VideoPlayerOpening.FLOATING))
    }

    /** Closes whatever is being watched, for whichever reason. */
    fun close() {
        if (!isOpen) return
        val closedItem = player.currentMediaItem
        val closedAtMs = player.currentPosition
        val notifyClosed = onClosed
        shutDown()
        if (closedItem != null) notifyClosed?.invoke(closedItem, closedAtMs)
    }

    /** Closes what is being watched and gives it over to be played on - null with nothing to give. */
    internal fun handOver(): VideoHandOver? {
        if (!isOpen) return null
        val current = player.currentMediaItem ?: return null
        val video = tracksByMediaId[current.mediaId] ?: return null
        // A video of no library is in no queue: it is all there is.
        val queue = queueVideos.map { VideoQueueItem(it.video, player.getMediaItemAt(it.entry.mediaItemIndex)) }.ifEmpty { listOf(VideoQueueItem(video, current)) }
        val index = queueVideos.indexOfFirst { it.entry.mediaItemIndex == player.currentMediaItemIndex }.coerceAtLeast(0)
        val handOver = VideoHandOver(queue, index, player.currentPosition, player.playbackParameters.speed)
        shutDown()
        return handOver
    }

    /** Adds [videos] to those being watched - see [Player.enqueue]. */
    internal fun enqueue(videos: List<VideoQueueItem>, playNext: Boolean) {
        if (!isOpen) return
        tracksByMediaId = tracksByMediaId + videos.associate { it.mediaItem.mediaId to it.track }
        player.enqueue(videos.map { it.mediaItem }, playNext)
    }

    /** Closes what is being watched where it is of the Private Folder, so nothing of it plays once that is locked. */
    internal fun closeIfPrivate() {
        if (isOpen && player.currentMediaItem?.isVaultItem == true) close()
    }

    /** Takes the [space]'s items with the ids [ids] out of the queue - their files about to go. Emptied, it closes. */
    internal fun remove(ids: Set<Long>, space: PlaybackSpace) {
        if (!isOpen) return
        for (index in player.mediaItemCount - 1 downTo 0) {
            val item = player.getMediaItemAt(index)
            if (item.space == space && item.idInSpace in ids) player.removeMediaItem(index)
        }
        if (player.mediaItemCount == 0) close()
    }

    fun pause() {
        if (!isOpen) return
        stopAwaitingPicture()
        player.pause()
    }

    /** Shows the picture on [view], and starts the video if that is what it was waiting for. */
    fun attachSurface(view: View) {
        if (!isOpen || pictureView === view) return
        pictureView = view
        when (view) {
            is SurfaceView -> {
                player.setVideoSurfaceView(view)
                view.holder.addCallback(pictureRedraw)
                if (view.isReady) redrawPaused()
            }
            is TextureView -> player.setVideoTextureView(view)
        }
        if (isAwaitingPicture) {
            pictureWait = scope.launch {
                delay(PICTURE_WAIT_MS.milliseconds)
                startPlaying()
            }
        }
    }

    /**
     * Has a paused video draw its picture on a surface it has just been given: left to itself, the player shows nothing there until
     * played. Going a millisecond back does it - to where it is already, the player does not go.
     */
    private fun redrawPaused() {
        if (isOpen && pictureMediaId != null && !player.isPlaying) player.seekTo((player.currentPosition - 1).coerceAtLeast(1))
    }

    private val pictureRedraw = object : SurfaceHolder.Callback {
        override fun surfaceCreated(holder: SurfaceHolder) = redrawPaused()

        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

        override fun surfaceDestroyed(holder: SurfaceHolder) = Unit
    }

    private val View?.isReady: Boolean
        get() = (this as? SurfaceView)?.holder?.surface?.isValid ?: (this as? TextureView)?.isAvailable ?: false

    private fun startPlaying() {
        stopAwaitingPicture()
        player.play()
    }

    private fun stopAwaitingPicture() {
        isAwaitingPicture = false
        pictureWait?.cancel()
        pictureWait = null
    }

    /** Lets go of [view], should it still be the one showing the picture - never another screen's that came since. */
    fun detachSurface(view: View) {
        if (pictureView !== view) return
        pictureView = null
        when (view) {
            is SurfaceView -> {
                view.holder.removeCallback(pictureRedraw)
                player.clearVideoSurfaceView(view)
            }
            is TextureView -> player.clearVideoTextureView(view)
        }
    }

    /** Pauses or plays by what the button shows - plays again from the start once ended, and tries again once failed. */
    fun togglePlayPause() {
        if (!isOpen) return
        if (isAwaitingPicture) {
            // It shows as playing, so a press means to pause: it stays as it is, and no longer starts by itself.
            stopAwaitingPicture()
            publish()
        } else {
            Util.handlePlayPauseButtonAction(player)
        }
    }

    fun seekTo(positionMs: Long) {
        if (isOpen) player.seekTo(positionMs)
    }

    /**
     * Seeks to the keyframe within [SCRUB_TOLERANCE] of the video around [positionMs] - the frame a scrub's preview showed there -
     * so the picture is there at once, not after every frame from the keyframe before to the exact moment is decoded.
     */
    fun seekNear(positionMs: Long) {
        if (!isOpen) return
        val toleranceUs = (Util.msToUs(player.duration.coerceAtLeast(0L)) * SCRUB_TOLERANCE).toLong()
        // Taken by the seek alone: the player reads each in the order given.
        player.setSeekParameters(SeekParameters(toleranceUs, toleranceUs))
        player.seekTo(positionMs)
        player.setSeekParameters(SeekParameters.EXACT)
    }

    /** Shows on [view] the frames a scrub reaches, starting at [positionMs], the video itself left where it stands. */
    fun startScrubPreview(view: TextureView, positionMs: Long) {
        if (isOpen) player.currentMediaItem?.let { scrubPreview.start(it, view, positionMs) }
    }

    fun moveScrubPreview(positionMs: Long) = scrubPreview.moveTo(positionMs)

    /**
     * Whether the user is scrubbing - the video playing on meanwhile, held at its end rather than moving on to the next, and
     * played on, where it was playing, from wherever the scrub lets go. Nothing is watched meanwhile, so nothing adds to
     * [replayHeatmap] - which takes in, as a scrub begins, what had played until then, to be shown as it stands.
     */
    fun setScrubbing(isScrubbing: Boolean) {
        if (!isOpen || this.isScrubbing == isScrubbing) return
        this.isScrubbing = isScrubbing
        replayHeatmapRecorder.isScrubbing = isScrubbing
        applyRepeatMode()
        // Let go, after the seek it asked for: played on from there, should it have stopped at the end meanwhile.
        if (isScrubbing) {
            playsAfterScrub = player.playWhenReady
        } else if (playsAfterScrub) {
            playsAfterScrub = false
            player.play()
        }
    }

    /** Plays the video from its beginning, rather than from where it came back. */
    fun startOver() {
        if (!isOpen) return
        resumedFromMs = null
        player.seekTo(0L)
        startPlaying()
        publish()
    }

    fun skipToNext() {
        if (!isOpen) return
        player.seekToNext()
        if (!playbackSettings.rememberPause.value) player.play()
    }

    fun skipToPrevious() {
        if (!isOpen) return
        player.seekToPrevious()
        if (!playbackSettings.rememberPause.value) player.play()
    }

    private fun queueIndexOf(item: QueueVideo): Int? = if (isOpen) {
        queueVideos.firstOrNull { it.entry.key == item.entry.key && it.isPrivate == item.isPrivate }?.entry?.mediaItemIndex
    } else null

    fun playQueueItem(item: QueueVideo) {
        val index = queueIndexOf(item) ?: return
        if (index == player.currentMediaItemIndex) {
            togglePlayPause()
            return
        }
        player.seekToDefaultPosition(index)
        player.play()
    }

    /** Plays [item] right after the video playing, moved there rather than repeated. */
    fun playQueueItemNext(item: QueueVideo) {
        val index = queueIndexOf(item) ?: return
        player.enqueue(listOf(player.getMediaItemAt(index)), playNext = true)
    }

    /**
     * Takes [item] out of the queue, and returns what puts it back exactly where it was, shuffled or not. Removing the last video closes the player.
     */
    fun removeQueueItem(item: QueueVideo): (() -> Unit)? {
        val index = queueIndexOf(item) ?: return null
        if (player.mediaItemCount == 1) {
            close()
            return null
        }
        val mediaItem = player.getMediaItemAt(index)
        val playPosition = player.playOrder().indexOf(index)
        val opening = lastOpening
        player.removeMediaItem(index)
        // Another video opened since has a queue of its own.
        return { if (isOpen && lastOpening == opening) player.restoreQueueItem(mediaItem, index, playPosition, ::dealShuffle) }
    }

    fun setPlaybackSpeed(speed: Float) {
        if (!isOpen) return
        player.setPlaybackSpeed(speed)
        // Said at once rather than as the player reports it, so a control held steps on from the speed it just set.
        _state.update { it.copy(playbackSpeed = speed) }
    }

    fun setMuted(isMuted: Boolean) {
        if (isOpen) player.volume = if (isMuted) 0f else 1f
    }

    /** The player's position at this moment, for whatever follows it closer than [state] could. */
    fun currentPositionMs(): Long = if (isOpen) player.currentPosition else 0L

    /** The language a file's audio is played in from now on, wherever it has a track in it. */
    fun setPreferredAudioLanguage(language: String) {
        if (!isOpen) return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setPreferredAudioLanguage(language).build()
    }

    fun selectAudioTrack(track: MediaTrack) = selectTrack(C.TRACK_TYPE_AUDIO, track)

    /**
     * Whether the subtitle track playing is an MP4's own - tx3g, what a downloaded video's captions are embedded as - read, as
     * Media3 reads tracks, into its cues as the file is read, the format it had kept as the track's codec.
     */
    private fun isPlayingMp4Subtitles(): Boolean = player.currentTracks.groups.any { group ->
        group.type == C.TRACK_TYPE_TEXT && (0 until group.length).any { index ->
            group.isTrackSelected(index) && group.getTrackFormat(index).let { MimeTypes.APPLICATION_TX3G in listOf(it.sampleMimeType, it.codecs) }
        }
    }

    /** Plays the subtitle [track] of the video - none at all while null. */
    fun selectSubtitleTrack(track: MediaTrack?) {
        if (!isOpen) return
        if (track != null) {
            selectTrack(C.TRACK_TYPE_TEXT, track)
        } else {
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
        }
    }

    /** Leaves it to the player which subtitle track plays, which is one the file itself marks to be shown, if any. */
    fun followDefaultSubtitleTrack() {
        if (!isOpen) return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .build()
    }

    private fun selectTrack(type: @C.TrackType Int, track: MediaTrack) {
        if (!isOpen) return
        // Read afresh: the queue may have moved on from the file this track was listed for.
        val group = player.currentTracks.groups.getOrNull(track.groupIndex)?.takeIf { it.type == type && track.trackIndex < it.length } ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(type, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, track.trackIndex))
            .build()
    }

    /** Puts the videos' repeat mode on the player - and, stopping after the current video, the pause at its end. */
    private fun applyRepeatMode() {
        val repeatMode = videoSettings.repeatMode.value
        player.repeatMode = repeatMode.toPlayerRepeatMode()
        // A scrub is through one video: reaching its end under one waits there rather than taking up the next.
        player.pauseAtEndOfMediaItems = isScrubbing || repeatMode.stopsAfterCurrentTrack()
    }

    private fun shutDown() {
        // Written down now, whatever the player tells of it as it stops: it may have been sought while paused.
        player.currentMediaItem?.let { resumePositions.record(it, player.currentPosition) }
        isOpen = false
        stopAwaitingPicture()
        onClosed = null
        pictureMediaId = null
        resumedFromMs = null
        player.stop()
        player.clearMediaItems()
        scrubPreview.clear()
        mediaSession?.release()
        mediaSession = null
        tracksByMediaId = emptyMap()
        watchedAs.clear()
        queueVideos = emptyList()
        trackFiles.hold(FILES_HOLDER, emptySet())
        _subtitleCues.value = emptyList()
        _state.value = VideoPlaybackState()
        writePendingStats()
    }

    /**
     * Marks where the video is, to come back to - or, at a place already marked, within [BOOKMARK_TOLERANCE_MS], unmarks it.
     * Kept by the video, in its own space.
     */
    fun toggleBookmark() {
        if (!isOpen) return
        val video = player.currentMediaItem?.videoKey ?: return
        val positionMs = player.currentPosition
        val marked = bookmarkAt(positionMs, _state.value.bookmarksMs)
        _state.update { state ->
            state.copy(bookmarksMs = if (marked != null) state.bookmarksMs - marked else (state.bookmarksMs + positionMs).sorted())
        }
        val store = bookmarkStores.getValue(video.space)
        scope.launch(Dispatchers.IO) { if (marked != null) store.remove(video.id, marked) else store.add(video.id, positionMs) }
    }

    /**
     * Makes [chapters] the watched video's: shown at once, and written into its file, which is where they are kept - as it
     * plays, since what plays is never touched: see [EmbeddedChapters] - then into the library's index of it. [onFinished] is
     * told whether they were; those that were not are taken back.
     */
    fun setChapters(chapters: List<VideoChapter>, onFinished: (saved: Boolean) -> Unit) {
        val state = _state.value
        val key = state.watchedKey ?: return onFinished(false)
        val path = state.current?.path ?: return onFinished(false)
        val before = editedChapters.value
        val edit = key to chapters
        editedChapters.value = edit
        scope.launch {
            val saved = chapterWrites.withLock {
                runSuspendCatching {
                    withContext(Dispatchers.IO) {
                        EmbeddedChapters.write(File(path), chapters)
                        if (key.space == PlaybackSpace.Library) {
                            videoExtras.keepChapters(key.id, chapters.map { VideoChapterEntity(key.id, it.startMs, it.title) })
                        }
                    }
                }.onFailure { Log.w(CHAPTERS_LOG_TAG, "Couldn't write the chapters of $path", it) }.isSuccess
            }
            // One made since has all of this one in it, and says for itself whether it was saved.
            if (!saved && editedChapters.value === edit) editedChapters.value = before
            onFinished(saved)
        }
    }

    /**
     * Reads the watched video's counts again from its page - see [VideoPlaybackState.sourceUrl] - and shows them. They, and the
     * page, are written into its file once it is no longer played, so they go wherever it goes, and are read again even once
     * its download is long gone from the list.
     */
    fun refreshStats() {
        val state = _state.value
        val video = state.current ?: return
        val savedUrl = state.sourceUrl ?: return
        if (state.isRefreshingStats) return
        _state.update { it.copy(isRefreshingStats = true) }
        scope.launch {
            var failure: Throwable? = null
            val fresh = withContext(Dispatchers.IO) {
                // The page kept with it first, then the link it was downloaded from, while its download is still listed: a
                // site may serve the one and not the other.
                val links = listOfNotNull(savedUrl, runCatching { downloads.urlOfSaved(video.path) }.getOrNull()).distinct()
                links.firstNotNullOfOrNull { link ->
                    runCatching {
                        EmbeddedExtras.statsOf(JSONObject(resolver.readDetails(link, downloadSettings.preferences.value)))
                            ?.takeIf { it.hasCounts } ?: error("$link holds none of its details")
                    }.onFailure {
                        failure = it
                        Log.w(STATS_LOG_TAG, "Couldn't read the details of ${video.path} again from $link", it)
                    }.getOrNull()
                }
            }
            val isSameVideo = _state.value.current?.id == video.id
            // A count the site no longer shows - hidden, or not read this time - stays as it was.
            val stats = fresh?.let { (if (isSameVideo) _state.value.stats else null)?.updatedBy(it) ?: it }
                ?.let { if (it.sourceUrl == null) it.copy(sourceUrl = savedUrl) else it }
            if (isSameVideo) _state.update { it.copy(stats = stats ?: it.stats, isRefreshingStats = false) }
            statsRefreshChannel.trySend(if (stats != null) StatsRefresh.Read else StatsRefresh.Failed(failure?.message?.lineSequence()?.firstOrNull()))
            if (stats == null) return@launch
            pendingStats[video.path] = EmbeddedExtras.statsJsonOf(stats)
            if (!isSameVideo) writePendingStats()
        }
    }

    /** Writes into each file the counts read again for it - see [pendingStats] - but those of the videos still being played. */
    private fun writePendingStats() {
        val playing = tracksByMediaId.values.mapTo(HashSet()) { it.path }
        val written = pendingStats.filterKeys { it !in playing }
        if (written.isEmpty()) return
        written.keys.forEach(pendingStats::remove)
        scope.launch(Dispatchers.IO) { written.forEach { (path, json) -> runCatching { EmbeddedExtras.writeStats(File(path), json) } } }
    }

    /** A download watched is over: what plays goes on as the [track] it saved, its picture staying up - see [followLiveDownloads]. */
    private fun onDownloadSaved(from: MediaItem, saved: MediaItem, track: Track?) {
        if (player.currentMediaItem?.mediaId == from.mediaId) becomingMediaId = saved.mediaId
        if (track == null) return
        tracksByMediaId[from.mediaId]?.let { watchedAs[saved.mediaId] = it.id }
        tracksByMediaId = tracksByMediaId - from.mediaId + (saved.mediaId to track)
        if (pictureMediaId == from.mediaId) pictureMediaId = saved.mediaId
    }

    private fun readQueue() {
        queueVideos = player.queueEntries().mapNotNull { entry ->
            val mediaItem = player.getMediaItemAt(entry.mediaItemIndex)
            tracksByMediaId[mediaItem.mediaId]?.let { QueueVideo(entry, it, mediaItem.isVaultItem) }
        }
    }

    private fun publish() {
        val player = player
        val item = player.currentMediaItem
        val videoSize = player.videoSize
        val currentIndex = player.currentMediaItemIndex
        _state.update {
            it.copy(
                opening = lastOpening,
                current = item?.let { current -> tracksByMediaId[current.mediaId] },
                watchedAs = item?.let { current -> watchedAs[current.mediaId] ?: tracksByMediaId[current.mediaId]?.id },
                queue = queueVideos,
                currentQueueIndex = queueVideos.indexOfFirst { video -> video.entry.mediaItemIndex == currentIndex },
                isPrivate = item?.isVaultItem == true,
                // As the user asked for it rather than as heard: a video starting stays playing while it buffers.
                isPlaying = isAwaitingPicture || !Util.shouldShowPlayButton(player),
                isBuffering = player.playbackState == Player.STATE_BUFFERING,
                hasFailed = player.playerError != null,
                durationMs = player.duration.takeUnless { duration -> duration == C.TIME_UNSET } ?: item?.mediaMetadata?.durationMs ?: 0L,
                canSkipPrevious = player.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS),
                canSkipNext = player.hasNextMediaItem(),
                playbackSpeed = player.playbackParameters.speed,
                isMuted = player.volume == 0f,
                repeatMode = videoSettings.repeatMode.value,
                isShuffled = player.shuffleModeEnabled,
                videoWidth = (videoSize.width * videoSize.pixelWidthHeightRatio).roundToInt(),
                videoHeight = videoSize.height,
                hasPicture = item != null && item.mediaId == pictureMediaId,
                resumedFromMs = resumedFromMs,
                audioTracks = player.currentTracks.mediaTracksOf(C.TRACK_TYPE_AUDIO),
                subtitleTracks = player.currentTracks.mediaTracksOf(C.TRACK_TYPE_TEXT),
            )
        }
    }

    private fun dealShuffle(count: Int): List<Int> = (0 until count).shuffled()

    private fun buildPlayer(): ExoPlayer {
        // Every file is on the device, read far faster than it plays: a moment of it is all there is to wait for, or to hold.
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 2_000,
                /* maxBufferMs = */ 10_000,
                /* bufferForPlaybackMs = */ 100,
                /* bufferForPlaybackAfterRebufferMs = */ 250,
            )
            .setTargetBufferBytes(READ_AHEAD_BYTES)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        return ExoPlayer.Builder(context, sonaRenderersFactory(context, soundDelayMs = { soundDelay.delayMs.value }))
            .setLoadControl(loadControl)
            .setMediaSourceFactory(videoMediaSourceFactory(context, trackFiles, liveSources))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
            .also { player ->
                player.setShuffleOrder(QueueShuffleOrder(::dealShuffle))
                player.addListener(listener)
                player.addAnalyticsListener(firstFrameListener)
                // On the player itself, so a video counts and is remembered exactly as one heard in the music player does.
                PlayHistoryRecorder(player, scope, listenHistory, playbackSettings).attach()
                ResumePositionRecorder(player, resumePositions).attach()
                replayHeatmapRecorder = ReplayHeatmapRecorder(player, replayHeatmaps).also { it.attach() }
                scope.launch { player.followLiveDownloads(liveDownloads, library, ::onDownloadSaved) }
            }
    }

    private companion object {
        val PublishedEvents = intArrayOf(
            Player.EVENT_TIMELINE_CHANGED,
            Player.EVENT_MEDIA_ITEM_TRANSITION,
            Player.EVENT_TRACKS_CHANGED,
            Player.EVENT_PLAYBACK_STATE_CHANGED,
            Player.EVENT_IS_PLAYING_CHANGED,
            Player.EVENT_PLAY_WHEN_READY_CHANGED,
            Player.EVENT_PLAYER_ERROR,
            Player.EVENT_POSITION_DISCONTINUITY,
            Player.EVENT_PLAYBACK_PARAMETERS_CHANGED,
            Player.EVENT_VOLUME_CHANGED,
            Player.EVENT_REPEAT_MODE_CHANGED,
            Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
            Player.EVENT_VIDEO_SIZE_CHANGED,
            Player.EVENT_AVAILABLE_COMMANDS_CHANGED,
        )
    }
}

/**
 * The videos of [all] to watch, and where the one at [startIndex] now stands among them: music in the same list stays out
 * of a queue that is watched.
 */
internal fun <T> videosFrom(all: List<T>, startIndex: Int, isVideo: (T) -> Boolean): Pair<List<T>, Int> =
    all.filter(isVideo) to all.take(startIndex.coerceAtLeast(0)).count(isVideo)

/**
 * The line without the height an MP4's subtitle track puts every line at - its container's default, low over the controls
 * rather than placed by anyone - so it stands where the screen places lines with no place of their own.
 */
@OptIn(UnstableApi::class)
private fun Cue.withoutContainerPlacement(): Cue = buildUpon().setLine(Cue.DIMEN_UNSET, Cue.TYPE_UNSET).setLineAnchor(Cue.TYPE_UNSET).build()

/** How reading a video's details again went - see [VideoPlayback.refreshStats]. */
sealed interface StatsRefresh {
    data object Read : StatsRefresh

    /** Not read, for [reason] as its site or reader said it - null where it said nothing. */
    data class Failed(val reason: String?) : StatsRefresh
}

/** The video playing, by its id in its space. */
private val VideoPlaybackState.watchedKey: VideoKey?
    get() = current?.let { VideoKey(if (isPrivate) PlaybackSpace.Private else PlaybackSpace.Library, it.id) }

/** What a video's chapters failing to be written is logged under. */
private const val CHAPTERS_LOG_TAG = "VideoChapters"

/** What a video's details failing to be read again is logged under. */
private const val STATS_LOG_TAG = "VideoStats"

/** How near the video has to be to a bookmark to stand at it - where marking it again unmarks it. */
const val BOOKMARK_TOLERANCE_MS = 1_000L

/** The one of [bookmarksMs] the video stands at, at [positionMs] - null at none. */
fun bookmarkAt(positionMs: Long, bookmarksMs: List<Long>): Long? =
    bookmarksMs.filter { abs(it - positionMs) <= BOOKMARK_TOLERANCE_MS }.minByOrNull { abs(it - positionMs) }
