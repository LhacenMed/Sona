package com.lhacenmed.sona.feature.playback

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.ViewConfiguration
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.PlaybackException
import androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences
import androidx.media3.common.Tracks
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import com.lhacenmed.sona.core.common.R as CommonR
import com.lhacenmed.sona.core.common.di.ApplicationScope
import com.lhacenmed.sona.core.common.entry.AppEntry
import com.lhacenmed.sona.core.data.LibraryRepository
import com.lhacenmed.sona.core.data.contentUri
import com.lhacenmed.sona.core.data.taste.TasteShuffle
import com.lhacenmed.sona.core.database.dao.QueueItemDao
import com.lhacenmed.sona.core.datastore.EqualizerSettings
import com.lhacenmed.sona.core.datastore.ImageSettings
import com.lhacenmed.sona.core.datastore.PlaybackSettings
import com.lhacenmed.sona.core.datastore.ShuffleSettings
import com.lhacenmed.sona.core.datastore.VideoSettings
import com.lhacenmed.sona.core.downloader.LiveDownloads
import com.lhacenmed.sona.core.model.PlaybackParent
import com.lhacenmed.sona.core.model.RepeatMode
import com.lhacenmed.sona.core.model.Track
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Foreground [MediaSessionService] that owns the [ExoPlayer] instance and its [MediaSession].
 *
 * Hosting the player here (rather than in the UI process) gives us, for free, lock screen transport
 * controls and headset button handling via `androidx.media3.session`.
 *
 * The notification itself is still rendered by media3, but through
 * [SonaMediaNotificationProvider] rather than the bare default, so it carries Sona's icon. Its own
 * buttons follow ArchiveTune's design: [updateMediaButtons] rebuilds them from current state, and it is
 * called from the player's state listeners rather than from the button handlers - a press only changes
 * state, and the buttons follow. That indirection is what keeps a button's icon from ever disagreeing
 * with the player.
 */
@AndroidEntryPoint
@UnstableApi
class PlaybackService : MediaSessionService() {

    @Inject
    lateinit var libraryRepository: LibraryRepository

    @Inject
    lateinit var playbackSettings: PlaybackSettings

    @Inject
    lateinit var repeatCounter: RepeatCounter

    @Inject
    lateinit var playhead: PlaybackPlayhead

    @Inject
    lateinit var shuffleSettings: ShuffleSettings

    @Inject
    lateinit var tasteShuffle: TasteShuffle

    @Inject
    lateinit var imageSettings: ImageSettings

    @Inject
    lateinit var queueItemDao: QueueItemDao

    @Inject
    lateinit var equalizer: SonaEqualizer

    @Inject
    lateinit var listenHistory: ListenHistory

    @Inject
    lateinit var trackFiles: TrackFiles

    @Inject
    lateinit var liveSources: LiveDownloadSources

    @Inject
    lateinit var liveDownloads: LiveDownloads

    @Inject
    lateinit var resumePositions: ResumePositions

    @Inject
    lateinit var playbackController: PlaybackController

    @Inject
    lateinit var videoSettings: VideoSettings

    @Inject
    lateinit var equalizerSettings: EqualizerSettings

    @Inject
    @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var exoPlayer: ExoPlayer
    private lateinit var forwardingPlayer: PlaybackForwardingPlayer
    private lateinit var mediaSession: MediaSession
    private lateinit var playHistoryRecorder: PlayHistoryRecorder
    private lateinit var resumePositionRecorder: ResumePositionRecorder
    private lateinit var crossfade: Crossfade
    private lateinit var mediaSourceFactory: MediaSource.Factory

    // The player's volume is the song's level - see levelledVolume - times how far a crossfade has faded it.
    private var levelVolume = 1f
    private var fadeVolume = 1f

    // Unplayable songs passed over in a row: once every one in the queue has failed, playback stops rather than circling.
    private var unplayableInARow = 0

    // As ACTION_HEADSET_PLUG does, the callback is told of every device already connected as it is registered.
    private var initialAudioDevicesHandled = false

    // Live-updated snapshots read synchronously from Player.Listener / the forwarding player -
    // DataStore is Flow/suspend-based, so runtime changes are mirrored into these volatile fields
    // rather than read on every call.
    @Volatile private var forwardingSettings = PlaybackForwardingPlayer.Snapshot(
        rememberPause = false,
        rewindBeforeSkipBack = false,
    )

    // The player's repeat int cannot tell RepeatMode.ONE from STOP_AFTER_CURRENT apart, so the
    // stored mode is what both the player and the notification are driven from.
    @Volatile private var repeatMode: RepeatMode = RepeatMode.OFF

    // Whether a screen working on the playing track holds it, repeating whatever the stored mode - see
    // PlaybackController.holdCurrentTrack.
    @Volatile private var isTrackHeld = false

    @Volatile private var headsetAutoplayEnabled = false
    @Volatile private var bluetoothAutoplayEnabled = false
    @Volatile private var swapsSkipButtons = false

    // Mirrored into a field because the notification is rebuilt synchronously and cannot suspend to
    // ask whether the playing track is a favorite.
    @Volatile private var favoriteTrackIds: Set<Long> = emptySet()
    private var initialHeadsetPlugEventHandled = false

    // Whether the notification was swiped away since playback last started - see onUpdateNotification.
    private var isNotificationDismissed = false

    private val playerListener = object : Player.Listener {
        // Every way of turning shuffle on - the player, the notification, another controller - arrives
        // here. Left alone, the queue plays the order it was dealt when it was set, the same one each
        // time shuffle comes back on. When the user reshuffles each time, a new order is dealt from the
        // track playing instead, as all three reference players do.
        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (shuffleModeEnabled && shuffleSettings.reshuffleEachTime.value) {
                arrivingQueue = null
                exoPlayer.setShuffleOrder(
                    QueueShuffleOrder.startingFrom(exoPlayer.mediaItemCount, exoPlayer.currentMediaItemIndex, ::dealShuffle),
                )
            }
            updateMediaButtons()
        }

        // The heart belongs to the track, so it has to be redrawn when the track changes - and whether
        // playback pauses at its end depends on whether it is a video.
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            updateMediaButtons()
            // The song repeated a count of times counts down each time round - see RepeatCounter - which puts the mode back on.
            repeatCounter.onTransition(isRepeat = reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)
            applyRepeatMode(repeatMode)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) repeatCounter.onPausedAtEnd()
        }

        override fun onTracksChanged(tracks: Tracks) {
            levelVolume = levelOf(tracks)
            applyVolume()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) unplayableInARow = 0
        }

        // A file gone, damaged or in a format nothing here decodes: on to the next, as Auxio does, unless the user would
        // rather playback stopped there.
        override fun onPlayerError(error: PlaybackException) {
            if (!playbackSettings.skipsUnplayable.value || ++unplayableInARow >= exoPlayer.mediaItemCount) return
            if (!exoPlayer.hasNextMediaItem()) return
            exoPlayer.seekToNextMediaItem()
            exoPlayer.prepare()
            exoPlayer.play()
        }

        // Whatever can change which track plays now or next.
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                    Player.EVENT_REPEAT_MODE_CHANGED,
                )
            ) {
                holdTrackFiles()
            }
            // Whether there is a next - which the buttons' places follow - changes with the queue and the repeat mode.
            if (events.containsAny(Player.EVENT_AVAILABLE_COMMANDS_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED)) updateMediaButtons()
            if (events.contains(Player.EVENT_DEVICE_VOLUME_CHANGED) && playbackSettings.pausesOnMute.value && player.isPlaying &&
                (player.isDeviceMuted || player.deviceVolume == 0)
            ) {
                player.pause()
            }
        }
    }

    private val headsetReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                AudioManager.ACTION_HEADSET_PLUG -> {
                    when (intent.getIntExtra("state", -1)) {
                        0 -> pauseFromHeadsetPlug()
                        1 -> playFromHeadsetPlug()
                    }
                    initialHeadsetPlugEventHandled = true
                }

                AudioManager.ACTION_AUDIO_BECOMING_NOISY -> pauseFromHeadsetPlug()
            }
        }
    }

    // Bluetooth headphones, earbuds or a car's audio connecting - no permission needed to hear of it this way, unlike
    // Bluetooth's own broadcasts.
    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            val isFirst = !initialAudioDevicesHandled
            initialAudioDevicesHandled = true
            if (isFirst || !bluetoothAutoplayEnabled || exoPlayer.currentMediaItem == null || exoPlayer.isPlaying) return
            if (addedDevices.any { it.isSink && it.type in BluetoothOutputs }) exoPlayer.play()
        }
    }

    // The queue about to be set on the player, which deals its shuffle order before it holds it.
    private var arrivingQueue: List<MediaItem>? = null

    /** A shuffled order over [count] items: the queue arriving, or else the one the player holds. */
    private fun dealShuffle(count: Int): List<Int> {
        val items = arrivingQueue?.takeIf { it.size == count } ?: List(exoPlayer.mediaItemCount, exoPlayer::getMediaItemAt)
        arrivingQueue = null
        // Neither: added to an empty queue, unseen here.
        if (items.size != count) return (0 until count).shuffled()
        return tasteShuffle.order(items.map { item -> item.idInSpace?.takeIf { item.space == PlaybackSpace.Library } })
    }

    // Through the session's player, and only where its commands allow, as media3's own answer to these taps is.
    private val headsetTaps = HeadsetTaps(serviceScope, ViewConfiguration.getDoubleTapTimeout().toLong()) { taps ->
        when (taps) {
            1 -> Util.handlePlayPauseButtonAction(forwardingPlayer)
            else -> skipFromHeadphones(towardsNext = (taps == 2) != swapsSkipButtons)
        }
    }

    private val sessionCallback = object : MediaSession.Callback {
        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            arrivingQueue = mediaItems
            return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
        }

        // A wired headset's button: any other key is media3's to answer, as is a press with nothing in the queue - see
        // onPlaybackResumption.
        override fun onMediaButtonEvent(
            session: MediaSession,
            controllerInfo: MediaSession.ControllerInfo,
            intent: Intent,
        ): Boolean {
            val event = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java) ?: return false
            if (event.action != KeyEvent.ACTION_DOWN) return false
            if (swapsSkipButtons && event.keyCode in SkipKeys) {
                skipFromHeadphones(towardsNext = event.keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                return true
            }
            val isCounted = event.isWiredHeadsetTap && event.repeatCount == 0 &&
                controllerInfo.controllerVersion == MediaSession.ControllerInfo.LEGACY_CONTROLLER_VERSION &&
                exoPlayer.mediaItemCount > 0
            if (isCounted) headsetTaps.tap() else headsetTaps.flush()
            return isCounted
        }

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
                .buildUpon()
                .add(PlaybackSessionCommands.toggleFavoriteCommand)
                .add(PlaybackSessionCommands.toggleShuffleCommand)
                .add(PlaybackSessionCommands.toggleRepeatModeCommand)
                .add(PlaybackSessionCommands.playNextCommand)
                .add(PlaybackSessionCommands.addToQueueCommand)
                .add(PlaybackSessionCommands.restoreShuffleOrderCommand)
                .add(PlaybackSessionCommands.moveQueueItemCommand)
                .add(PlaybackSessionCommands.restoreQueueItemCommand)
                .add(PlaybackSessionCommands.removeQueueItemCommand)
                .add(PlaybackSessionCommands.removeTracksCommand)
                .add(PlaybackSessionCommands.holdTrackCommand)
                .add(PlaybackSessionCommands.skipCommand)
                .build()
            return MediaSession.ConnectionResult.accept(
                sessionCommands,
                MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS,
            )
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            // Each branch only changes state. Nothing here touches the notification - the
            // resulting player callback does, via updateMediaButtons().
            when (customCommand.customAction) {
                PlaybackSessionCommands.ACTION_TOGGLE_FAVORITE -> toggleFavorite()

                PlaybackSessionCommands.ACTION_TOGGLE_SHUFFLE -> toggleShuffle()

                PlaybackSessionCommands.ACTION_TOGGLE_REPEAT_MODE -> toggleRepeatMode()

                PlaybackSessionCommands.ACTION_PLAY_NEXT ->
                    enqueue(args.getLongArray(PlaybackSessionCommands.EXTRA_TRACK_IDS) ?: LongArray(0), playNext = true)

                PlaybackSessionCommands.ACTION_ADD_TO_QUEUE ->
                    enqueue(args.getLongArray(PlaybackSessionCommands.EXTRA_TRACK_IDS) ?: LongArray(0), playNext = false)

                PlaybackSessionCommands.ACTION_RESTORE_SHUFFLE_ORDER ->
                    restoreShuffleOrder(args.getIntArray(PlaybackSessionCommands.EXTRA_SHUFFLE_ORDER))

                PlaybackSessionCommands.ACTION_MOVE_QUEUE_ITEM ->
                    moveQueueItem(
                        fromPosition = args.getInt(PlaybackSessionCommands.EXTRA_FROM_POSITION),
                        toPosition = args.getInt(PlaybackSessionCommands.EXTRA_TO_POSITION),
                    )

                PlaybackSessionCommands.ACTION_RESTORE_QUEUE_ITEM ->
                    restoreQueueItem(
                        trackId = args.getLong(PlaybackSessionCommands.EXTRA_TRACK_ID),
                        mediaItemIndex = args.getInt(PlaybackSessionCommands.EXTRA_MEDIA_ITEM_INDEX),
                        playPosition = args.getInt(PlaybackSessionCommands.EXTRA_PLAY_POSITION),
                    )

                PlaybackSessionCommands.ACTION_REMOVE_QUEUE_ITEM ->
                    removeQueueItem(args.getInt(PlaybackSessionCommands.EXTRA_MEDIA_ITEM_INDEX))

                PlaybackSessionCommands.ACTION_REMOVE_TRACKS ->
                    removeTracks(args.getLongArray(PlaybackSessionCommands.EXTRA_TRACK_IDS) ?: LongArray(0))

                PlaybackSessionCommands.ACTION_HOLD_TRACK -> {
                    isTrackHeld = args.getBoolean(PlaybackSessionCommands.EXTRA_HOLD)
                    applyRepeatMode(repeatMode)
                }

                PlaybackSessionCommands.ACTION_SKIP ->
                    args.getString(PlaybackSessionCommands.EXTRA_SKIP)?.let { forwardingPlayer.skip(TrackSkip.valueOf(it)) }

                else -> return super.onCustomCommand(session, controller, customCommand, args)
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        // Ported from Fossify's MediaSessionCallback.onPlaybackResumption: lets a media button
        // (e.g. a headset's play button) start the service and resume the last queue even when
        // no MediaController - and so no PlaybackController - is around to restore it, because
        // nothing in the app process runs before this fires. Reads the same queue table
        // PlaybackController restores from on a normal app launch.
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            serviceScope.launch {
                val savedQueue = loadSavedQueue(queueItemDao, libraryRepository, playbackSettings.playbackParent.value)
                if (savedQueue == null) {
                    future.setException(UnsupportedOperationException())
                    return@launch
                }
                restoreShuffleOrder(savedQueue.shuffleOrder)
                arrivingQueue = savedQueue.mediaItems
                future.set(
                    MediaSession.MediaItemsWithStartPosition(
                        savedQueue.mediaItems,
                        savedQueue.currentIndex,
                        savedQueue.startPositionMs,
                    ),
                )
            }
            return future
        }
    }

    override fun onCreate() {
        super.onCreate()

        // The settings the player and session are built with, read straight from memory: the
        // application loaded every setting before any service could be created (see
        // SettingsLoader), so the player starts configured rather than being corrected later.
        forwardingSettings = PlaybackForwardingPlayer.Snapshot(
            rememberPause = playbackSettings.rememberPause.value,
            rewindBeforeSkipBack = playbackSettings.rewindBeforeSkipBack.value,
            seekIncrementMs = videoSettings.doubleTapSeekSeconds.value * 1000L,
        )
        headsetAutoplayEnabled = playbackSettings.headsetAutoplay.value
        bluetoothAutoplayEnabled = playbackSettings.bluetoothAutoplay.value
        swapsSkipButtons = playbackSettings.swapsSkipButtons.value
        repeatMode = playbackSettings.repeatMode.value

        // Every file is on the device, read far faster than it plays: playback starts, and resumes after a seek, as
        // soon as a moment of it is in, rather than after the seconds a stream from the network would wait for.
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 30_000,
                /* bufferForPlaybackMs = */ 250,
                /* bufferForPlaybackAfterRebufferMs = */ 500,
            )
            .build()
        // Every file read through [trackFiles], so one changed while it plays reads on unchanged - and a download, as it
        // downloads, through [liveSources].
        mediaSourceFactory = trackFiles.dataSourceFactory(liveSources.dataSourceFactory(DefaultDataSource.Factory(this))).let { files ->
            liveSources.mediaSourceFactory(DefaultMediaSourceFactory(files), files)
        }
        exoPlayer = ExoPlayer.Builder(this, sonaRenderersFactory(this))
            .setLoadControl(loadControl)
            .setMediaSourceFactory(mediaSourceFactory)
            // So the player hears the device's volume, for pausing when it is turned all the way down.
            .setDeviceVolumeControlEnabled(true)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
            .apply {
                // Nothing here shows a picture: a video heard in the queue decodes its sound alone. See VideoPlayback.
                trackSelectionParameters = trackSelectionParameters.buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                    .build()
                shuffleModeEnabled = shuffleSettings.enabled.value
                skipSilenceEnabled = playbackSettings.skipsSilence.value
                setShuffleOrder(QueueShuffleOrder(::dealShuffle))
                addListener(playerListener)
            }

        crossfade = Crossfade(
            scope = serviceScope,
            player = exoPlayer,
            newHelper = ::newCrossfadeHelper,
            fadeMs = { playbackSettings.crossfadeSeconds.value * 1000L },
            canFade = { exoPlayer.repeatMode != Player.REPEAT_MODE_ONE && !exoPlayer.pauseAtEndOfMediaItems },
            levelOf = ::levelOf,
            onFade = { fade ->
                fadeVolume = fade
                applyVolume()
            },
        ).also { it.attach() }

        // Bound here rather than in the UI because the session id is the player's, and the
        // curve has to keep applying while no screen is open.
        equalizer.attach(exoPlayer.audioSessionId)

        // On the player itself, so a listen is recorded however it was started and with no screen open.
        playHistoryRecorder = PlayHistoryRecorder(exoPlayer, serviceScope, listenHistory, playbackSettings).also { it.attach() }
        serviceScope.launch { exoPlayer.followLiveDownloads(liveDownloads) }
        resumePositionRecorder = ResumePositionRecorder(exoPlayer, resumePositions).also { it.attach() }

        forwardingPlayer = PlaybackForwardingPlayer(exoPlayer) { forwardingSettings }
        playhead.attach(exoPlayer)

        mediaSession = MediaSession.Builder(this, forwardingPlayer)
            .setCallback(sessionCallback)
            .setSessionActivity(AppEntry.AS_LEFT.pendingIntent(this))
            // Artwork falls back to the default cover exactly where the app's own covers do.
            .setBitmapLoader(DefaultCoverBitmapLoader(this, imageSettings))
            .build()

        setMediaNotificationProvider(
            SonaMediaNotificationProvider(
                context = this,
                smallIconResId = CommonR.drawable.ic_stat_sona,
            ),
        )

        updateMediaButtons()
        applyRepeatMode(repeatMode)
        registerHeadsetReceiver()
        getSystemService(AudioManager::class.java).registerAudioDeviceCallback(audioDeviceCallback, Handler(Looper.getMainLooper()))
        collectRuntimeSettings()
    }

    // Swipe-to-dismiss is routed here by SonaMediaNotificationProvider so the queue can be dropped
    // rather than left behind for a session the user has just dismissed, then the original media3
    // delete intent is forwarded so its own teardown still happens.
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_MEDIA_NOTIFICATION_DISMISSED) {
            handleMediaNotificationDismissed(intent)
            return START_NOT_STICKY
        }
        return super.onStartCommand(intent, flags, startId)
    }

    private fun handleMediaNotificationDismissed(intent: Intent) {
        isNotificationDismissed = true
        val originalDeleteIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_MEDIA_NOTIFICATION_DELETE_INTENT, PendingIntent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_MEDIA_NOTIFICATION_DELETE_INTENT)
        }
        runCatching { originalDeleteIntent?.send() }
    }

    /**
     * Rebuilds the session's own buttons - repeat, shuffle and favorite - from current player state, for
     * everything that shows them: the notification, the system's media controls, a car or a watch.
     *
     * Always in this order, after the transport buttons. Where there is no next - a track repeating, or the
     * queue's last - repeat takes the place next leaves, so shuffle and the heart still both show: media3 puts a
     * button in next's place whenever it is asked to, next or not, so it is asked to only then.
     */
    private fun updateMediaButtons() {
        // As the session's player has them - next hidden while a track repeats - not as the player it wraps has them.
        val takesNextsPlace = !forwardingPlayer.availableCommands.contains(Player.COMMAND_SEEK_TO_NEXT)
        mediaSession.setMediaButtonPreferences(
            listOf(buildRepeatCommandButton(takesNextsPlace), buildShuffleCommandButton(), buildFavoriteCommandButton()),
        )
    }

    // Deviation from ArchiveTune, which mutates the player and nothing else: Sona persists shuffle
    // and repeat, so a toggle from the notification has to reach PlaybackSettings too or the choice
    // would be forgotten on the next launch.
    private fun toggleShuffle() {
        val enabled = !exoPlayer.shuffleModeEnabled
        exoPlayer.shuffleModeEnabled = enabled
        serviceScope.launch { shuffleSettings.setEnabled(enabled) }
    }

    /**
     * Has the saved queue about to be set on the empty player play in [order], the order it was
     * shuffled in when the app closed - when the user keeps that order. Restored whether or not
     * shuffle is on, so turning it on later still brings back the order the queue had.
     *
     * Sent ahead of the queue rather than after it: media3 runs a custom command at once but queues
     * player commands behind each other, so an order sent after the queue could arrive before it.
     */
    private fun restoreShuffleOrder(order: IntArray?) {
        if (order == null || !shuffleSettings.rememberOrder.value) return
        if (exoPlayer.mediaItemCount != 0) return
        exoPlayer.setShuffleOrder(QueueShuffleOrder.restoring(order, ::dealShuffle))
    }

    /**
     * Moves the track at [fromPosition] of the queue, in the order it plays, to [toPosition] - what the
     * queue's list shows, shuffled or not. Unshuffled, that order is the player's own; shuffled, it is the
     * shuffle order, rearranged, and the player's own order stays as it was.
     */
    private fun moveQueueItem(fromPosition: Int, toPosition: Int) {
        val count = exoPlayer.mediaItemCount
        if (fromPosition !in 0 until count || toPosition !in 0 until count) return
        if (!exoPlayer.shuffleModeEnabled) {
            exoPlayer.moveMediaItem(fromPosition, toPosition)
            return
        }
        val order = playOrder()
        order.add(toPosition, order.removeAt(fromPosition))
        exoPlayer.setShuffleOrder(QueueShuffleOrder.of(order.toIntArray(), ::dealShuffle))
    }

    /**
     * Puts the track [trackId] names back exactly where it was taken from: at [mediaItemIndex] in the
     * player's own order and, shuffled, at [playPosition] in the order the queue plays - where adding it
     * alone would file it beside whichever track now follows its index.
     *
     * Shuffled, the order is armed with that place before the track is added, so the queue changes once,
     * with the track already where it belongs - arming it changes nothing that plays.
     */
    private fun restoreQueueItem(trackId: Long, mediaItemIndex: Int, playPosition: Int) {
        val track = libraryRepository.tracksById.value[trackId] ?: return
        if (exoPlayer.shuffleModeEnabled) {
            exoPlayer.setShuffleOrder(QueueShuffleOrder.insertingAt(playOrder().toIntArray(), playPosition, ::dealShuffle))
        }
        exoPlayer.addMediaItem(mediaItemIndex.coerceIn(0, exoPlayer.mediaItemCount), track.toMediaItem())
    }

    private fun removeQueueItem(mediaItemIndex: Int) {
        if (mediaItemIndex in 0 until exoPlayer.mediaItemCount) exoPlayer.removeMediaItem(mediaItemIndex)
    }

    /**
     * Takes every copy of the tracks [trackIds] name out of the queue - last to first, so each removal
     * leaves the indices still to visit where they were.
     */
    private fun removeTracks(trackIds: LongArray) {
        for (index in exoPlayer.mediaItemCount - 1 downTo 0) {
            val trackId = exoPlayer.getMediaItemAt(index).mediaId.toLongOrNull() ?: continue
            if (trackId in trackIds) exoPlayer.removeMediaItem(index)
        }
    }

    /** Tells [trackFiles] which files the player holds a track of. */
    private fun holdTrackFiles() {
        trackFiles.hold("music", exoPlayer.heldFileUris())
    }

    /**
     * Keeps the queue what the library says it is, whatever changed under it: a track no longer in the library leaves
     * the queue, the next playing in its place, and every other shows its title, artist, album and cover as the library
     * now has them - what the notification, the lock screen and every other controller show.
     *
     * A file with a new address - moved or renamed - is opened there, the one playing going on from where it was.
     * Every other change is made in place, and all at once: the files are the same, so nothing that plays is
     * interrupted, and the queue changes once however many of its tracks did. A Private Folder item is no track of
     * the library's, and is left alone.
     *
     * An item is its track by id, or else by its file: one whose id went, with another's track now at that very
     * address, plays on as that track.
     */
    private fun followLibrary(tracksById: Map<Long, Track>) {
        val tracksByAddress by lazy { tracksById.values.associateBy { it.contentUri } }
        fun trackOf(queued: MediaItem): Track? {
            val trackId = queued.mediaId.toLongOrNull() ?: return null
            return tracksById[trackId] ?: tracksByAddress[queued.localConfiguration?.uri]
        }
        for (index in exoPlayer.mediaItemCount - 1 downTo 0) {
            val queued = exoPlayer.getMediaItemAt(index)
            if (queued.mediaId.toLongOrNull() != null && trackOf(queued) == null) exoPlayer.removeMediaItem(index)
        }
        val queue = List(exoPlayer.mediaItemCount, exoPlayer::getMediaItemAt)
        val refreshed = queue.map { queued ->
            val current = trackOf(queued)?.toMediaItem(queued.playbackParent)
            val isUnchanged = current == null ||
                (current.mediaId == queued.mediaId && current.hasAddressOf(queued) && current.mediaMetadata.isShownAs(queued.mediaMetadata))
            if (isUnchanged) queued else current
        }
        reopenMovedItems(queue, refreshed)
        if (refreshed.indices.any { refreshed[it] !== queue[it] }) exoPlayer.replaceMediaItems(0, queue.size, refreshed)
    }

    /**
     * Opens each item of [refreshed] whose address is no longer the one in [queue] at its new one, one by one - the
     * player can change only those without touching the rest - keeping the order the queue plays in and, for the one
     * playing, where it was.
     */
    private fun reopenMovedItems(queue: List<MediaItem>, refreshed: List<MediaItem>) {
        val moved = refreshed.indices.filterNot { refreshed[it].hasAddressOf(queue[it]) }
        if (moved.isEmpty()) return
        val currentIndex = exoPlayer.currentMediaItemIndex
        val currentPosition = exoPlayer.currentPosition
        val shuffleOrder = if (exoPlayer.shuffleModeEnabled) playOrder() else null
        moved.forEach { exoPlayer.replaceMediaItem(it, refreshed[it]) }
        shuffleOrder?.let { exoPlayer.setShuffleOrder(QueueShuffleOrder.of(it.toIntArray(), ::dealShuffle)) }
        if (currentIndex in moved) exoPlayer.seekTo(currentIndex, currentPosition)
    }

    /** The queue's indices in the order it plays - the shuffle order while shuffling. */
    private fun playOrder(): MutableList<Int> {
        val timeline = exoPlayer.currentTimeline
        val shuffled = exoPlayer.shuffleModeEnabled
        val order = ArrayList<Int>(timeline.windowCount)
        var index = timeline.getFirstWindowIndex(shuffled)
        while (index != C.INDEX_UNSET) {
            order += index
            index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, shuffled)
        }
        return order
    }

    /**
     * Puts the tracks named by [trackIds] in the queue once each - right after the current track when
     * [playNext], at the end otherwise - in the order given.
     *
     * A track already queued moves there rather than playing twice, wherever its copy was, played or
     * not; the track playing now is left where it is. Done here, on the player itself, because only
     * the player knows the shuffle order that decides what "next" is.
     */
    private fun enqueue(trackIds: LongArray, playNext: Boolean) {
        val currentMediaId = exoPlayer.currentMediaItem?.mediaId
        val tracksById = libraryRepository.tracksById.value
        val tracks = trackIds.distinct()
            .mapNotNull { tracksById[it] }
            .filter { it.id.toString() != currentMediaId }
        if (tracks.isEmpty()) return

        val movingMediaIds = tracks.mapTo(HashSet()) { it.id.toString() }
        fun isMoving(index: Int) =
            index != exoPlayer.currentMediaItemIndex && exoPlayer.getMediaItemAt(index).mediaId in movingMediaIds
        // Last to first, in runs, so each removal leaves the indices still to visit untouched.
        var index = exoPlayer.mediaItemCount - 1
        while (index >= 0) {
            if (!isMoving(index)) {
                index--
                continue
            }
            val runEndExclusive = index + 1
            while (index >= 0 && isMoving(index)) index--
            exoPlayer.removeMediaItems(index + 1, runEndExclusive)
        }

        val insertionIndex = if (playNext) {
            exoPlayer.currentTimeline
                .getNextWindowIndex(exoPlayer.currentMediaItemIndex, Player.REPEAT_MODE_OFF, exoPlayer.shuffleModeEnabled)
                .takeUnless { it == C.INDEX_UNSET }
                ?: exoPlayer.mediaItemCount
        } else {
            exoPlayer.mediaItemCount
        }
        exoPlayer.addMediaItems(insertionIndex, tracks.map { it.toMediaItem() })
    }

    private fun toggleRepeatMode() {
        // Only the stored mode is written; the collector above puts it on the player and redraws
        // the notification, so this path is the same one the player screen takes.
        serviceScope.launch { playbackSettings.cycleRepeatMode() }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = mediaSession

    /**
     * Every post of the notification passes here. Swiped away while [PlaybackSettings.persistedPlaybackNotification] is
     * off, it stays away - whatever the player does in the meantime - until playback starts again, or Android requires it
     * shown, as for a media button's press. Media3 alone posts it again on the player's next change.
     */
    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) {
        if (session.player.playWhenReady || startInForegroundRequired) isNotificationDismissed = false
        if (isNotificationDismissed && !playbackSettings.persistedPlaybackNotification.value) return
        super.onUpdateNotification(session, startInForegroundRequired)
    }

    /** Left to Android's way - on while playing, gone once not - unless the user asked for it to stop with the app. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (playbackSettings.exitsOnClose.value) pauseAllPlayersAndStopSelf() else super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        unregisterReceiver(headsetReceiver)
        getSystemService(AudioManager::class.java).unregisterAudioDeviceCallback(audioDeviceCallback)
        crossfade.detach()
        playHistoryRecorder.detach()
        resumePositionRecorder.detach()
        playhead.detach()
        serviceScope.cancel()
        mediaSession.release()
        // Before the player, while the audio session the effect is attached to still exists.
        equalizer.release()
        exoPlayer.release()
        super.onDestroy()
    }

    private fun collectRuntimeSettings() {
        serviceScope.launch {
            combine(
                playbackSettings.rememberPause.flow,
                playbackSettings.rewindBeforeSkipBack.flow,
                videoSettings.doubleTapSeekSeconds.flow,
            ) { rememberPause, rewindBeforeSkipBack, seekSeconds ->
                PlaybackForwardingPlayer.Snapshot(rememberPause, rewindBeforeSkipBack, seekSeconds * 1000L)
            }.collect { forwardingSettings = it }
        }
        serviceScope.launch { playbackSettings.skipsSilence.flow.collect { exoPlayer.skipSilenceEnabled = it } }
        serviceScope.launch { playbackSettings.bluetoothAutoplay.flow.collect { bluetoothAutoplayEnabled = it } }
        serviceScope.launch { playbackSettings.swapsSkipButtons.flow.collect { swapsSkipButtons = it } }
        serviceScope.launch {
            combine(playbackSettings.volumeLevelling.flow, playbackSettings.volumeLevellingPreAmp.flow) { _, _ -> }.collect {
                levelVolume = levelOf(exoPlayer.currentTracks)
                applyVolume()
            }
        }
        // Offload hands the sound to the device as it is: nothing that reshapes it - the equalizer, skipping silence, a
        // crossfade - can be on with it, so it is used only while none of them is.
        serviceScope.launch {
            combine(
                playbackSettings.audioOffload.flow,
                equalizerSettings.choices.flow.map { it.enabled },
                playbackSettings.skipsSilence.flow,
                playbackSettings.crossfadeSeconds.flow,
            ) { offload, equalizes, skipsSilence, crossfadeSeconds ->
                offload && !equalizes && !skipsSilence && crossfadeSeconds == 0
            }.distinctUntilChanged().collect { offloads ->
                val mode = if (offloads) AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED else AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED
                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
                    .setAudioOffloadPreferences(
                        AudioOffloadPreferences.Builder().setAudioOffloadMode(mode).setIsGaplessSupportRequired(true).build(),
                    )
                    .build()
            }
        }
        serviceScope.launch {
            playbackSettings.repeatMode.flow.collect { mode ->
                // The mode changed from anywhere - the player, the notification - ends a count: the button is the mode's again.
                if (mode != repeatMode) repeatCounter.set(null)
                repeatMode = mode
                applyRepeatMode(mode)
                updateMediaButtons()
            }
        }
        serviceScope.launch {
            repeatCounter.count.collect { applyRepeatMode(repeatMode) }
        }
        serviceScope.launch {
            playbackSettings.headsetAutoplay.flow.collect { headsetAutoplayEnabled = it }
        }
        serviceScope.launch {
            playbackController.playbackState.map { it.opensNowPlaying }.distinctUntilChanged().collect { opensNowPlaying ->
                val entry = if (opensNowPlaying) AppEntry.NOW_PLAYING else AppEntry.AS_LEFT
                mediaSession.setSessionActivity(entry.pendingIntent(this@PlaybackService))
                // The notification takes its tap from the session as it is rebuilt.
                updateMediaButtons()
            }
        }
        // Only once it is read: a library not known yet says nothing of what the queue holds.
        serviceScope.launch { libraryRepository.loadedTracksById.collect { tracksById -> tracksById?.let(::followLibrary) } }
        serviceScope.launch {
            libraryRepository.favoriteTrackIds.collect {
                favoriteTrackIds = it
                updateMediaButtons()
            }
        }
    }

    /**
     * Puts a repeat mode on the player.
     *
     * `pauseAtEndOfMediaItems` is what separates "repeat this track" from "play it once more, then
     * stop" - media3 already knows how to pause at the end of an item, so unlike the reference app
     * this needs no hand-written seek-and-pause when the track comes round. A held track repeats whatever the mode, and so does
     * a song repeated a count of times - see [RepeatCounter] - pausing at the end of its last time where the count says so.
     */
    private fun applyRepeatMode(mode: RepeatMode) {
        val count = repeatCounter.count.value
        val pausesAtEnd = count?.pausesAtEnd == true
        // Its last time, played on, is the mode's: the song comes round again only as the mode says.
        val holdsTrack = isTrackHeld || count?.repeats == true || pausesAtEnd
        exoPlayer.repeatMode = if (holdsTrack) Player.REPEAT_MODE_ONE else mode.toPlayerRepeatMode()
        exoPlayer.pauseAtEndOfMediaItems = pausesAtEnd || (!holdsTrack && mode.stopsAfterCurrentTrack())
    }

    private fun registerHeadsetReceiver() {
        val filter = IntentFilter().apply {
            addAction(AudioManager.ACTION_HEADSET_PLUG)
            addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        }
        ContextCompat.registerReceiver(this, headsetReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
    }

    /** How loud the song of [tracks] plays, as volume levelling evens it out - see [levelledVolume]. */
    private fun levelOf(tracks: Tracks): Float = levelledVolume(
        gain = tracks.replayGain(),
        levelling = playbackSettings.volumeLevelling.value,
        preAmpDb = playbackSettings.volumeLevellingPreAmp.value,
        playsAlbum = playbackSettings.playbackParent.value is PlaybackParent.Album,
    )

    private fun applyVolume() {
        exoPlayer.volume = levelVolume * fadeVolume
    }

    /**
     * The player a crossfade plays the next song's opening on: as this one reads files and decodes, on its audio session so
     * the equalizer is heard on it too, and leaving audio focus to this one.
     */
    private fun newCrossfadeHelper(): ExoPlayer =
        ExoPlayer.Builder(this, sonaRenderersFactory(this))
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(exoPlayer.audioAttributes, /* handleAudioFocus = */ false)
            .build()
            .apply {
                audioSessionId = exoPlayer.audioSessionId
                trackSelectionParameters = exoPlayer.trackSelectionParameters
            }

    /** A headphone's skip - the other way where the user swapped them - through the session's player, as its commands allow. */
    private fun skipFromHeadphones(towardsNext: Boolean) {
        if (towardsNext) {
            if (forwardingPlayer.availableCommands.contains(Player.COMMAND_SEEK_TO_NEXT)) forwardingPlayer.seekToNext()
        } else if (forwardingPlayer.availableCommands.contains(Player.COMMAND_SEEK_TO_PREVIOUS)) {
            forwardingPlayer.seekToPrevious()
        }
    }

    private fun playFromHeadsetPlug() {
        // ACTION_HEADSET_PLUG fires once immediately on receiver registration with the current
        // plug state - drop that first call, otherwise a headset already plugged in when the
        // service starts would auto-resume playback unexpectedly (ported from Auxio's
        // `initialHeadsetPlugEventHandled` guard).
        if (headsetAutoplayEnabled && exoPlayer.currentMediaItem != null && initialHeadsetPlugEventHandled) {
            exoPlayer.play()
        }
    }

    private fun pauseFromHeadsetPlug() {
        // Unlike the resume-on-plug-in behavior above, pause-on-unplug/noisy is unconditional -
        // it is not gated by any setting, matching Auxio.
        if (exoPlayer.currentMediaItem != null) {
            exoPlayer.pause()
        }
    }

    private fun currentTrackId(): Long? = exoPlayer.currentMediaItem?.mediaId?.toLongOrNull()

    private fun toggleFavorite() {
        val trackId = currentTrackId() ?: return
        val isFavorite = trackId in favoriteTrackIds
        // Only the write happens here; the icon follows from the favorites flow re-emitting, the
        // same way the shuffle and repeat icons follow their player callbacks.
        serviceScope.launch { libraryRepository.setFavorite(trackId, !isFavorite) }
    }

    /**
     * The heart, always present and always in the same place.
     *
     * Ported from ArchiveTune's like button: it carries no slot, and is disabled rather than hidden
     * while nothing is loaded, matching `.setEnabled(currentSong.value != null)`.
     */
    private fun buildRepeatCommandButton(takesNextsPlace: Boolean): CommandButton =
        CommandButton.Builder(
            when (repeatMode) {
                RepeatMode.STOP_AFTER_CURRENT, RepeatMode.ONE -> CommandButton.ICON_REPEAT_ONE
                RepeatMode.ALL -> CommandButton.ICON_REPEAT_ALL
                RepeatMode.OFF -> CommandButton.ICON_REPEAT_OFF
            },
        )
            .setDisplayName(getString(repeatMode.labelRes))
            .setCustomIconResId(repeatMode.iconRes)
            .setSessionCommand(PlaybackSessionCommands.toggleRepeatModeCommand)
            .apply { if (takesNextsPlace) setSlots(CommandButton.SLOT_FORWARD) }
            .build()

    private fun buildShuffleCommandButton(): CommandButton {
        val isShuffled = exoPlayer.shuffleModeEnabled
        return CommandButton.Builder(if (isShuffled) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF)
            .setDisplayName(getString(if (isShuffled) R.string.playback_action_shuffle_off else R.string.playback_action_shuffle_on))
            .setCustomIconResId(if (isShuffled) CommonR.drawable.icon_shuffle_on else CommonR.drawable.icon_shuffle)
            .setSessionCommand(PlaybackSessionCommands.toggleShuffleCommand)
            .build()
    }

    private fun buildFavoriteCommandButton(): CommandButton {
        val trackId = currentTrackId()
        val isFavorite = trackId?.let { it in favoriteTrackIds } == true
        return CommandButton.Builder(if (isFavorite) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
            .setDisplayName(
                getString(
                    if (isFavorite) {
                        R.string.playback_action_remove_favorite
                    } else {
                        R.string.playback_action_add_favorite
                    },
                ),
            )
            .setSessionCommand(PlaybackSessionCommands.toggleFavoriteCommand)
            .setCustomIconResId(if (isFavorite) CommonR.drawable.icon_favorite else CommonR.drawable.icon_favorite_border)
            .setEnabled(trackId != null)
            .build()
    }

    companion object {
        const val ACTION_MEDIA_NOTIFICATION_DISMISSED =
            "com.lhacenmed.sona.playback.action.MEDIA_NOTIFICATION_DISMISSED"
        const val EXTRA_MEDIA_NOTIFICATION_DELETE_INTENT =
            "com.lhacenmed.sona.playback.extra.MEDIA_NOTIFICATION_DELETE_INTENT"
    }
}

private val SkipKeys = setOf(KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS)

/** The kinds of output a Bluetooth connection plays through - headphones, earbuds, speakers and cars alike. */
private val BluetoothOutputs = buildSet {
    add(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        add(AudioDeviceInfo.TYPE_BLE_HEADSET)
        add(AudioDeviceInfo.TYPE_BLE_SPEAKER)
    }
}
