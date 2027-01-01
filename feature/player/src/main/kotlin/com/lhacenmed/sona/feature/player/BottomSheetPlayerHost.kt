package com.lhacenmed.sona.feature.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.key
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import com.lhacenmed.sona.core.datastore.PlayerAppearance
import com.lhacenmed.sona.core.navigation.stack.Layer
import com.lhacenmed.sona.core.navigation.stack.LayerCallEffect
import com.lhacenmed.sona.core.navigation.stack.ScreenStack
import com.lhacenmed.sona.feature.player.background.seesThrough
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import dev.chrisbanes.haze.hazeSource
import com.lhacenmed.sona.feature.player.lyrics.LocalLyricsWebSearch
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.designsystem.component.LocalBottomContentPadding
import com.lhacenmed.sona.core.designsystem.component.LocalMiniPlayerSeekBarRequests
import com.lhacenmed.sona.core.designsystem.component.LocalPlayerSheetHeight
import com.lhacenmed.sona.core.designsystem.component.MiniPlayerSeekBarRequests
import com.lhacenmed.sona.core.designsystem.component.PlayerSheetHeight
import com.lhacenmed.sona.core.designsystem.component.bottomSystemBarHeight
import com.lhacenmed.sona.core.designsystem.motion.LocalScreenAway
import com.lhacenmed.sona.core.designsystem.player.LocalPlayerCheckedColors
import com.lhacenmed.sona.core.model.PlaybackParent
import com.lhacenmed.sona.feature.player.background.playerColors
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.feature.playback.PlaybackSpace

/** How far above the mini player the screen starts fading under it, and how far it fades by the screen's foot. */
private val MiniPlayerScrimRise = 32.dp
private const val MINI_PLAYER_SCRIM_ALPHA = 0.85f

/** What the player over a window offers, beyond playing: where its links lead, and the options of its tracks. */
class PlayerLinks(
    val onOpenEqualizer: () -> Unit,
    val onOpenLyricsSettings: () -> Unit,
    val trackOptionsSheet: @Composable (track: Track, onDismissRequest: () -> Unit) -> Unit,
    // What only the library's tracks have, offered where given: an album and an artist to go to, the list the queue plays
    // from, lyrics to edit, and the web to search for lyrics not found.
    val onGoToAlbum: ((Long) -> Unit)? = null,
    val onGoToArtist: ((Long) -> Unit)? = null,
    /** A video's own: the channel it came from. */
    val onGoToChannel: ((name: String) -> Unit)? = null,
    val onGoToPlayingFrom: ((PlaybackParent?) -> Unit)? = null,
    val onEditLyrics: ((trackId: Long) -> Unit)? = null,
    val onSearchWeb: ((query: String) -> Unit)? = null,
)

/** The player as [BottomSheetPlayerHost] gives it to its content: [player], to lay over the screens, drawn with [screens]. */
class PlayerLayer(
    /** On the screens beneath: the source the mini player's see-through backgrounds draw - only while one is chosen. */
    val screens: Modifier,
    /** How far it is open over them, 0 to 1: they are set back by it. */
    val open: () -> Float,
    val player: @Composable () -> Unit,
)

/**
 * The one player of a window, over all its screens: a mini player along the bottom that expands into the full player and its
 * queue. The screens open, close and move beneath it, and it stays - the sheet rises when a track arrives and goes when the
 * queue is emptied, and holds still while neither is known yet.
 *
 * [content] lays it over the screens, all told through [LocalBottomContentPadding] how much of their bottom the mini player
 * covers as it comes and goes, and the gap to keep above it, and through [LocalPlayerSheetHeight] how high the player reaches
 * up over them at every moment.
 *
 * It plays [space]'s tracks alone - see [PlayerViewModel] - and is another player, from the start, as that changes. While it is
 * not [isShown], for a screen that takes the window's foot for its own controls, it slides out of the way with its track.
 *
 * It opens out and steps aside as [stack] asks: for a screen opened from it, it makes way.
 */
@Composable
fun BottomSheetPlayerHost(
    space: PlaybackSpace,
    isShown: Boolean,
    stack: ScreenStack,
    links: PlayerLinks,
    content: @Composable (PlayerLayer) -> Unit,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val sheet = key(space) { rememberPlayerSheet(space, stack, expandedBound = maxHeight) }
        val state = sheet.state
        val hazeState = rememberHazeState()
        val shownFraction = animateFloatAsState(if (isShown) 1f else 0f, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "playerShown")

        // Read by the screens where they lay out or draw, so following every frame of a drag recomposes nothing.
        val sheetHeight = remember(state) { PlayerSheetHeight(current = { state.value * shownFraction.value }, collapsed = state.collapsedBound) }
        val miniPlayerSeekBarRequests = remember { MiniPlayerSeekBarRequests() }

        // As much as the mini player covers, as it covers it: it grows as the mini player slides in and shrinks to the
        // navigation bar alone as it is swiped away, frame by frame with it - and holds still while the player opens
        // above it, so nothing recomposes for a drag of the open player.
        val bottomInset = bottomSystemBarHeight
        val bottomContentPadding by remember(state, bottomInset) {
            derivedStateOf {
                val presence = (state.value / state.collapsedBound).coerceIn(0f, 1f)
                bottomInset + (state.collapsedBound - bottomInset + MiniPlayerContentSpacing) * presence
            }
        }
        CompositionLocalProvider(
            LocalBottomContentPadding provides bottomContentPadding,
            LocalPlayerSheetHeight provides sheetHeight,
            LocalMiniPlayerSeekBarRequests provides miniPlayerSeekBarRequests,
        ) {
            content(
                PlayerLayer(
                    screens = if (sheet.appearance.miniPlayerBackground.seesThrough) Modifier.hazeSource(hazeState) else Modifier,
                    open = { state.revealFraction },
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize().layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            layout(placeable.width, placeable.height) {
                                // Out of the way it is not placed at all, and takes no touch.
                                if (shownFraction.value > 0f) {
                                    placeable.placeWithLayer(0, 0) { translationY = state.collapsedBound.toPx() * (1f - shownFraction.value) }
                                }
                            }
                        },
                    ) {
                        key(space) { PlayerOverScreens(sheet, hazeState, miniPlayerSeekBarRequests, links) }
                    }
                },
            )
        }
    }
}

/** The player of one space as it stands, and the sheet it lies in. */
private class PlayerSheet(
    val viewModel: PlayerViewModel,
    val uiState: PlayerUiState,
    val appearance: PlayerAppearance,
    val state: BottomSheetState,
)

@Composable
private fun rememberPlayerSheet(space: PlaybackSpace, stack: ScreenStack, expandedBound: Dp): PlayerSheet {
    val viewModel = hiltViewModel<PlayerViewModel, PlayerViewModel.Factory>(key = space.name, creationCallback = { it.create(space) })
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val appearance by viewModel.appearance.collectAsStateWithLifecycle()
    // Null until the playback and the library have both loaded: a process started again by the system
    // knows of no track for its first moments, and taking that as none would dismiss the sheet the
    // restored activity put back.
    val hasTrack = if (uiState.isResolved) uiState.currentTrack != null else null
    // Asked for as the window opened, it is open from the first frame, where its track is known by then.
    val opensAtOnce = remember { stack.isCalled(Layer.PLAYER) }
    val state =
        rememberBottomSheetState(
            dismissedBound = 0.dp,
            collapsedBound = bottomSystemBarHeight + MiniPlayerBottomSpacing + MiniPlayerHeight,
            expandedBound = expandedBound,
            initialAnchor = when {
                hasTrack != true -> DISMISSED_ANCHOR
                opensAtOnce -> EXPANDED_ANCHOR
                else -> COLLAPSED_ANCHOR
            },
        )

    // Asked to open with no track yet, it rises into it once there is one.
    var isExpandPending by rememberSaveable { mutableStateOf(false) }

    // Read from where the sheet is going rather than where it is, so a track arriving while the sheet
    // is still sliding away brings it back instead of being missed.
    // Where the sheet belongs for the track as it is: slid there, or put there at once.
    val settle = { animate: Boolean ->
        when (hasTrack) {
            true -> if (isExpandPending) {
                if (animate) state.expandSoft() else state.jumpTo(EXPANDED_ANCHOR)
                isExpandPending = false
            } else if (state.isDismissedOrDismissing) {
                if (animate) state.collapseSoft() else state.jumpTo(COLLAPSED_ANCHOR)
            }
            false -> if (!state.isDismissedOrDismissing) {
                if (animate) state.dismiss() else state.jumpTo(DISMISSED_ANCHOR)
            }
            null -> Unit
        }
    }
    // A track that came or went while the window was away is shown as it now is on its return, not slid in or out:
    // settled as the frame is applied, before it is laid out and drawn - an effect would start only after it.
    val screenAway = LocalScreenAway.current
    SideEffect { if (screenAway.isAway) settle(false) }
    // The track the app was left with was there all along: its mini player is put in place, and only one that comes later slides in.
    var isTrackKnown by remember { mutableStateOf(false) }
    LaunchedEffect(hasTrack, isExpandPending) {
        if (!screenAway.isAway) settle(isTrackKnown || isExpandPending)
        isTrackKnown = hasTrack != null
    }

    LayerCallEffect(
        stack = stack,
        layer = Layer.PLAYER,
        onOpen = { isExpandPending = !state.isExpandedOrExpanding },
        onStepAside = {
            isExpandPending = false
            if (state.isExpandedOrExpanding) state.collapseSoft()
        },
    )
    return PlayerSheet(viewModel, uiState, appearance, state)
}

/** The player itself, over the screens fading out beneath its mini player. */
@Composable
private fun BoxScope.PlayerOverScreens(sheet: PlayerSheet, hazeState: HazeState, miniPlayerSeekBarRequests: MiniPlayerSeekBarRequests, links: PlayerLinks) {
    val state = sheet.state
    val sleepTimer by sheet.viewModel.sleepTimer.collectAsStateWithLifecycle()
    // The screen fading into its own colour beneath the mini player, from its foot up past its top - faintly, so the
    // mini player reads as standing above the screen rather than cut into it. Drawn only: it takes no touch, and it
    // goes with the mini player - as the sheet leaves, and as it opens over it.
    val screenColor = MaterialTheme.colorScheme.surface
    Box(
        modifier =
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(state.collapsedBound + MiniPlayerScrimRise)
                .drawBehind {
                    val presence = (state.value / state.collapsedBound).coerceIn(0f, 1f) * (1f - state.revealFraction)
                    if (presence > 0f) {
                        drawRect(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                1f to screenColor.copy(alpha = MINI_PLAYER_SCRIM_ALPHA * presence),
                            ),
                        )
                    }
                },
    )

    // Every control within it - the player's, its lyrics sheet's and its queue bar's - is on in the one second accent.
    CompositionLocalProvider(LocalPlayerCheckedColors provides playerColors().checked, LocalLyricsWebSearch provides links.onSearchWeb) {
        BottomSheetPlayer(
            state = state,
            uiState = sheet.uiState,
            appearance = sheet.appearance,
            hazeState = hazeState,
            sleepTimer = sleepTimer,
            viewModel = sheet.viewModel,
            miniPlayerSeekBarRequests = miniPlayerSeekBarRequests,
            links = links,
        )
    }
}
