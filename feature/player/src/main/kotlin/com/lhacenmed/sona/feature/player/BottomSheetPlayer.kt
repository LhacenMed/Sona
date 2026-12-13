package com.lhacenmed.sona.feature.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.only
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.lhacenmed.sona.core.datastore.PlayerAppearance
import com.lhacenmed.sona.core.designsystem.component.LaunchMiniPlayerRise
import com.lhacenmed.sona.core.designsystem.component.LaunchOrder
import com.lhacenmed.sona.core.designsystem.component.MiniPlayerSeekBarRequests
import com.lhacenmed.sona.core.designsystem.component.bottomSystemBarHeight
import com.lhacenmed.sona.core.designsystem.component.launchEntrance
import com.lhacenmed.sona.core.designsystem.effect.rememberDeviceMusicVolumeController
import com.lhacenmed.sona.core.model.PlaybackParent
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.feature.playback.SleepTimerState
import com.lhacenmed.sona.feature.player.background.PlayerBackground
import com.lhacenmed.sona.feature.player.background.playerColors
import com.lhacenmed.sona.feature.player.controls.rememberPlayerTitleActions
import com.lhacenmed.sona.feature.player.lyrics.LocalLyricsWebSearch
import com.lhacenmed.sona.feature.player.lyrics.Lyrics
import com.lhacenmed.sona.feature.player.lyrics.LyricsMenuSheet
import com.lhacenmed.sona.feature.player.lyrics.LyricsPreview
import com.lhacenmed.sona.feature.player.lyrics.LyricsSheet
import com.lhacenmed.sona.feature.player.lyrics.LyricsSheetTransition
import com.lhacenmed.sona.feature.player.lyrics.LyricsViewModel
import com.lhacenmed.sona.feature.player.lyrics.PlayerLyrics
import com.lhacenmed.sona.feature.player.lyrics.rememberPlayerLyricsState
import com.lhacenmed.sona.feature.player.lyrics.rememberTrackLyrics
import com.lhacenmed.sona.feature.player.miniplayer.MiniPlayer
import com.lhacenmed.sona.feature.player.miniplayer.MiniPlayerSeekBarState
import com.lhacenmed.sona.feature.player.queue.Queue
import com.lhacenmed.sona.feature.player.queue.SleepTimerDialog
import com.lhacenmed.sona.feature.player.style.ExpandedPlayer
import com.lhacenmed.sona.feature.player.style.lyricsPresentation
import com.lhacenmed.sona.feature.player.style.sheetColor
import dev.chrisbanes.haze.HazeState
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.isActive

private const val SEEKBAR_SETTLE_TOLERANCE_MS = 1_500L
private const val POSITION_POLL_INTERVAL_MS = 100L
private const val KEYBOARD_SEEK_STEP_MS = 5_000L
private const val KEYBOARD_VOLUME_STEP = 0.05f

/**
 * The full player: the mini player as the sheet's collapsed content, expanding into the chosen player
 * style over its queue. Ported from ArchiveTune's `BottomSheetPlayer`.
 *
 * Everything here is shared by every style - the sheets, seeking, keyboard control, the lyrics - opened in
 * the player or in a sheet of their own, as the style's `lyricsPresentation` says - and their menu, the sleep
 * timer and the track menu. What a style draws is looked up in `style/PlayerStyles.kt`.
 */
@Composable
internal fun BottomSheetPlayer(
    state: BottomSheetState,
    uiState: PlayerUiState,
    appearance: PlayerAppearance,
    sleepTimer: SleepTimerState,
    viewModel: PlayerViewModel,
    miniPlayerSeekBarRequests: MiniPlayerSeekBarRequests,
    onGoToAlbum: ((Long) -> Unit)?,
    onGoToArtist: ((Long) -> Unit)?,
    onGoToPlayingFrom: ((PlaybackParent?) -> Unit)?,
    onOpenEqualizer: () -> Unit,
    onOpenLyricsSettings: () -> Unit,
    onEditLyrics: ((trackId: Long) -> Unit)?,
    trackOptionsSheet: @Composable (track: Track, onDismissRequest: () -> Unit) -> Unit,
    /** The screen beneath, for the mini player's see-through backgrounds. */
    hazeState: HazeState,
    modifier: Modifier = Modifier,
    lyricsViewModel: LyricsViewModel = hiltViewModel(),
) {
    val playback = uiState.playback
    val track = uiState.currentTrack
    val playerStyle = appearance.style
    val playerColors = playerColors()

    val deviceMusicVolumeController = rememberDeviceMusicVolumeController()

    val duration = track?.durationMs?.takeIf { it > 0L } ?: playback.durationMs
    val latestDuration by rememberUpdatedState(duration)
    var position by remember(track?.id) { mutableLongStateOf(viewModel.currentPositionMs()) }
    val lyricsOffsetsMs by viewModel.lyricsOffsetsMs.collectAsStateWithLifecycle()
    val lyricsSyncOffset = track?.let { lyricsOffsetsMs[it.id] } ?: 0
    var sliderPosition by remember(track?.id) { mutableStateOf<Long?>(null) }
    var isUserSeeking by remember(track?.id) { mutableStateOf(false) }

    // Track loading state: when buffering or when user is seeking
    val isLoading = playback.isBuffering || sliderPosition != null

    // Followed only while the activity is started: a player in an activity left behind in the back stack
    // has nothing to show and nobody to show it to.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(track?.id, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                val currentPlayerPosition = viewModel.currentPositionMs()
                position = currentPlayerPosition
                if (!isUserSeeking) {
                    sliderPosition?.let { targetPosition ->
                        val clampedTargetPosition =
                            if (latestDuration > 0L) {
                                targetPosition.coerceIn(0L, latestDuration)
                            } else {
                                targetPosition.coerceAtLeast(0L)
                            }
                        if (abs(currentPlayerPosition - clampedTargetPosition) <= SEEKBAR_SETTLE_TOLERANCE_MS) {
                            sliderPosition = null
                        }
                    }
                }
                delay(POSITION_POLL_INTERVAL_MS.milliseconds)
            }
        }
    }

    val dismissedBound = QueuePeekHeight + bottomSystemBarHeight

    val queueSheetState =
        rememberBottomSheetState(
            dismissedBound = dismissedBound,
            expandedBound = state.expandedBound,
            collapsedBound = dismissedBound,
            initialAnchor = DISMISSED_ANCHOR,
        )

    val lyrics = rememberPlayerLyricsState(lyricsViewModel, presentation = playerStyle.lyricsPresentation)
    val currentTrack by rememberUpdatedState(track)
    // Opened by the user: left open as the player was, across recreation, is not opening them.
    LaunchedEffect(lyrics) {
        snapshotFlow { lyrics.isOpen }.drop(1).filter { it }.collect { currentTrack?.let(lyricsViewModel::onLyricsOpened) }
    }

    // Asked from the queue bar and from the lyrics' menu alike: a running timer is stopped, otherwise one is set.
    var isSleepTimerDialogShown by remember { mutableStateOf(false) }
    val onSleepTimerClick = {
        if (sleepTimer.isActive) viewModel.onClearSleepTimer() else isSleepTimerDialogShown = true
    }

    BackHandler(
        enabled =
            queueSheetState.isExpandedOrExpanding ||
                state.isExpandedOrExpanding,
    ) {
        when {
            queueSheetState.isExpandedOrExpanding -> queueSheetState.collapseSoft()
            state.isExpandedOrExpanding -> state.collapseSoft()
        }
    }

    var menuTrack by remember { mutableStateOf<Track?>(null) }

    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(state.isExpanded) {
        if (state.isExpanded) {
            focusRequester.requestFocus()
        }
    }

    // Both the expanded player's seek bar and the mini player's move through the track this way.
    val onSliderValueChange: (Long) -> Unit = {
        isUserSeeking = true
        sliderPosition = it
    }
    val onSliderValueChangeFinished: () -> Unit = {
        sliderPosition?.let {
            viewModel.onSeek(it)
            position = it
        }
        isUserSeeking = false
    }

    // Read once for the player's every view of them - its line, the lyrics it opens, their menu - so the menu opens on
    // what is already read, at its full height, rather than growing as the rows that depend on them come in.
    val trackLyrics = track?.let { rememberTrackLyrics(it, duration, lyricsViewModel) }
    // The lyrics take a moment to lay out: kept laid out while closed in the open player, so they open at once.
    val keepsLyricsReady = state.isExpandedOrExpanding

    BottomSheet(
        state = state,
        // A swipe up anywhere on the open player raises the queue, not only one begun on its bar - save over
        // its lyrics, which the swipe scrolls.
        swipeUpSheet = queueSheetState.takeUnless { lyrics.isOpen },
        modifier =
            modifier
                .focusRequester(focusRequester)
                .focusable()
                .onKeyEvent { keyEvent ->
                    if (keyEvent.type != KeyEventType.KeyDown || state.isCollapsed) return@onKeyEvent false

                    when (keyEvent.key) {
                        Key.DirectionLeft -> {
                            viewModel.onSeek((viewModel.currentPositionMs() - KEYBOARD_SEEK_STEP_MS).coerceAtLeast(0))
                            true
                        }

                        Key.DirectionRight -> {
                            viewModel.onSeek((viewModel.currentPositionMs() + KEYBOARD_SEEK_STEP_MS).coerceAtMost(duration))
                            true
                        }

                        Key.DirectionUp -> {
                            deviceMusicVolumeController.setVolumeFraction(
                                (deviceMusicVolumeController.volumeFraction + KEYBOARD_VOLUME_STEP).coerceAtMost(1f),
                            )
                            true
                        }

                        Key.DirectionDown -> {
                            deviceMusicVolumeController.setVolumeFraction(
                                (deviceMusicVolumeController.volumeFraction - KEYBOARD_VOLUME_STEP).coerceAtLeast(0f),
                            )
                            true
                        }

                        Key.Spacebar -> {
                            viewModel.onTogglePlayPause()
                            true
                        }

                        Key.N -> {
                            if (keyEvent.isShiftPressed) {
                                viewModel.onSkipNext()
                                true
                            } else {
                                false
                            }
                        }

                        Key.P -> {
                            if (keyEvent.isShiftPressed) {
                                viewModel.onSkipPrevious()
                                true
                            } else {
                                false
                            }
                        }

                        Key.L -> {
                            viewModel.onToggleFavorite()
                            true
                        }

                        else -> {
                            false
                        }
                    }
                },
        // Faded in by the sheet as it opens, as it is drawn - read here, every frame of a drag would compose the player again.
        backgroundColor = playerStyle.sheetColor(),
        onDismiss = viewModel::onStopAndClearQueue,
        collapsedContent = {
            // The last of the library to arrive as the app opens, rising into place - see LaunchEntrance.
            Box(modifier = Modifier.launchEntrance(LaunchOrder.MINI_PLAYER, rise = LaunchMiniPlayerRise)) {
            MiniPlayer(
                track = track,
                playback = playback,
                isFavorite = uiState.isCurrentTrackFavorite,
                canFavorite = uiState.canFavorite,
                position = position,
                duration = duration,
                appearance = appearance,
                hazeState = hazeState,
                viewModel = viewModel,
                seekBar = miniPlayerSeekBarRequests.action?.let { action ->
                    MiniPlayerSeekBarState(
                        sliderPosition = sliderPosition,
                        onSeek = onSliderValueChange,
                        onSeekFinished = onSliderValueChangeFinished,
                        action = action,
                    )
                },
                isAtRest = state.isCollapsed,
            )
            }
        },
    ) {

        PlayerBackground(
            style = appearance.background,
            coverArtUri = track?.coverArtUri,
            customBackground = appearance.customBackground,
        )

        if (track != null && trackLyrics != null) {
            val artistsById by viewModel.artistsById.collectAsState()
            val creditedArtists = remember(track, artistsById) { track.artistIds.mapNotNull(artistsById::get) }
            val titleActions = rememberPlayerTitleActions(track, creditedArtists, onGoToAlbum, onGoToArtist)
            val onMenuClick = { menuTrack = track }

            playerStyle.ExpandedPlayer(
                track = track,
                uiState = uiState,
                appearance = appearance,
                colors = playerColors,
                isLoading = isLoading,
                isPlayerExpanded = state.isExpanded,
                sliderPosition = sliderPosition,
                position = position,
                duration = duration,
                queueBarHeight = queueSheetState.collapsedBound,
                titleActions = titleActions,
                lyrics = lyrics,
                lyricsPreview = if (!appearance.showsLyricsPreview) null else { previewModifier ->
                    LyricsPreview(
                        lyrics = trackLyrics,
                        playhead = viewModel::playhead,
                        sliderPositionProvider = { sliderPosition },
                        lyricsSyncOffset = lyricsSyncOffset,
                        textColor = playerColors.content,
                        onOpen = lyrics::open,
                        lyricsViewModel = lyricsViewModel,
                        modifier = previewModifier,
                    )
                },
                onMenuClick = onMenuClick,
                onCollapse = state::collapseSoft,
                // Nothing the player opens collapses it first: a screen opens over it, as the browser does, so the
                // player is left as it was beneath, without a slide down into the screen's opening. Only arriving at a
                // tab of the library, beneath the player, collapses it - see PlayerOverlay's collapseKey.
                onOpenEqualizer = onOpenEqualizer,
                onOpenPlayingFrom = onGoToPlayingFrom?.let { goToPlayingFrom -> { goToPlayingFrom(playback.parent) } },
                viewModel = viewModel,
                onSliderValueChange = onSliderValueChange,
                onSliderValueChangeFinished = onSliderValueChangeFinished,
            )
        }

        // Back closes the open lyrics before the player, wherever they open. Composed in the sheet, and only while it can
        // answer, so it is registered after the sheet's own back - which the sheet registers as it expands - and is asked
        // first; the queue's, registered as the queue rises over them, is asked before it.
        if (lyrics.isOpen && state.isExpandedOrExpanding) {
            BackHandler(onBack = lyrics::close)
        }

        // Lyrics in the player are drawn under the queue; their sheet covers it, as it does the whole player.
        if (track != null && trackLyrics != null && lyrics.opensInPlayer) {
            PlayerLyrics(
                state = lyrics,
                track = track,
                lyrics = trackLyrics,
                contentColor = playerColors.content,
                playhead = viewModel::playhead,
                sliderPositionProvider = { sliderPosition },
                seekBarPositionMs = { sliderPosition ?: position },
                lyricsSyncOffset = lyricsSyncOffset,
                onSeek = viewModel::onSeek,
                lyricsViewModel = lyricsViewModel,
                keepsReady = keepsLyricsReady,
            )
        }

        Queue(
            state = queueSheetState,
            playerBottomSheetState = state,
            uiState = uiState,
            playerStyle = playerStyle,
            barColors = playerColors,
            sleepTimer = sleepTimer,
            durationMs = duration,
            backgroundColor = MaterialTheme.colorScheme.surfaceContainer,
            onBackgroundColor = MaterialTheme.colorScheme.onSurface,
            onMenuClick = { menuTrack = it },
            onSleepTimerClick = onSleepTimerClick,
            lyrics = lyrics,
            viewModel = viewModel,
        )

        if (track != null && trackLyrics != null && !lyrics.opensInPlayer) {
            LyricsSheetTransition(isOpen = lyrics.isOpen, keepsReady = keepsLyricsReady) { isShown ->
                LyricsSheet(
                    track = track,
                    lyrics = trackLyrics,
                    playback = playback,
                    appearance = appearance,
                    lyricsState = lyrics,
                    isLoading = isLoading,
                    sliderPosition = sliderPosition,
                    position = position,
                    duration = duration,
                    lyricsSyncOffset = lyricsSyncOffset,
                    onSliderValueChange = onSliderValueChange,
                    onSliderValueChangeFinished = onSliderValueChangeFinished,
                    viewModel = viewModel,
                    lyricsViewModel = lyricsViewModel,
                    isShown = isShown,
                )
            }
        }
    }

    if (track != null && lyrics.isMenuShown) {
        val entries = trackLyrics?.timeline?.entries.orEmpty()
        LyricsMenuSheet(
            track = track,
            isFavorite = uiState.isCurrentTrackFavorite,
            onToggleFavorite = if (uiState.canFavorite) viewModel::onToggleFavorite else null,
            onOpenQueue = {
                // The queue rises over lyrics in the player, but under their sheet - which makes way for it.
                if (!lyrics.opensInPlayer) lyrics.close()
                queueSheetState.expandSoft()
            },
            onSleepTimerClick = onSleepTimerClick,
            lyricsSyncOffset = lyricsSyncOffset,
            onLyricsSyncOffsetChange = { viewModel.onLyricsOffsetChange(track.id, it) },
            showPlayerControls = lyrics.showsPlayerControls,
            onShowPlayerControlsChange = lyricsViewModel::setShowLyricsPlayerControls,
            onOpenLyricsSettings = onOpenLyricsSettings,
            onEditLyrics = onEditLyrics?.let { editLyrics -> { editLyrics(track.id) } },
            // Sent out to be translated only where its words may go online - as the web is searched for them.
            onTranslateLyrics = if (entries.any { it.text.isNotBlank() } && LocalLyricsWebSearch.current != null) ({ language -> lyricsViewModel.translateLyrics(track, entries, language) }) else null,
            onRemoveTranslation = if (entries.any { it.translatedText != null }) ({ lyricsViewModel.removeTranslation(track) }) else null,
            onDismissRequest = lyrics::hideMenu,
        )
    }

    if (isSleepTimerDialogShown) {
        SleepTimerDialog(
            onDismiss = { isSleepTimerDialogShown = false },
            onConfirm = { minutes ->
                isSleepTimerDialogShown = false
                viewModel.onStartSleepTimer(minutes)
            },
            onEndOfSong = {
                isSleepTimerDialogShown = false
                viewModel.onStartSleepTimerAtEndOfTrack()
            },
        )
    }

    menuTrack?.let { menuFor ->
        trackOptionsSheet(menuFor) { menuTrack = null }
    }
}
