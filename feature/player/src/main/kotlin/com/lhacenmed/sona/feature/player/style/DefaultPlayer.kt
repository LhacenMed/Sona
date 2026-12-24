@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.lhacenmed.sona.feature.player.style

import androidx.compose.foundation.layout.safeDrawing
import com.lhacenmed.sona.core.designsystem.component.tooltip
import com.lhacenmed.sona.feature.player.controls.watchOnHold
import com.lhacenmed.sona.feature.player.lyrics.Lyrics
import com.lhacenmed.sona.feature.player.lyrics.LyricsSheet
import com.lhacenmed.sona.feature.player.title
import com.lhacenmed.sona.core.designsystem.component.favoriteLabel
import com.lhacenmed.sona.core.designsystem.component.FavoriteGlyph
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import com.lhacenmed.sona.core.designsystem.component.bottomSystemBarHeight
import com.lhacenmed.sona.core.designsystem.player.CountGlyph
import com.lhacenmed.sona.core.designsystem.player.isOn
import com.lhacenmed.sona.core.designsystem.component.longPress
import com.lhacenmed.sona.feature.player.controls.RepeatCountDialog
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.feature.player.PlayerBarEdgeGap
import android.content.res.Configuration
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ButtonGroupScope
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.IconToggleButtonColors
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lhacenmed.sona.core.datastore.PlayerAppearance
import com.lhacenmed.sona.core.datastore.PlayerSliderStyle
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.player.PlayerButtonGroup
import com.lhacenmed.sona.core.designsystem.player.PlayerControls
import com.lhacenmed.sona.core.designsystem.player.PlayerTimes
import com.lhacenmed.sona.core.designsystem.player.PlayerTransport
import com.lhacenmed.sona.core.designsystem.player.PlayerTransportColors
import com.lhacenmed.sona.core.designsystem.player.playerButton
import com.lhacenmed.sona.core.designsystem.player.transportIcon
import com.lhacenmed.sona.core.designsystem.theme.iconTogglePressShapes
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.feature.playback.PlaybackUiState
import com.lhacenmed.sona.feature.player.controls.INACTIVE_TOGGLE_ALPHA
import com.lhacenmed.sona.feature.player.lyrics.LyricsPillSlot
import com.lhacenmed.sona.feature.player.controls.NowPlayingHeader
import com.lhacenmed.sona.feature.player.PlayerBarButtonSize
import com.lhacenmed.sona.feature.player.PlayerBarIconSize
import com.lhacenmed.sona.feature.player.PlayerGapAboveSeekBar
import com.lhacenmed.sona.feature.player.PlayerGlyphRowPadding
import com.lhacenmed.sona.feature.player.PlayerHorizontalPadding
import com.lhacenmed.sona.feature.player.PlayerSectionGap
import com.lhacenmed.sona.feature.player.lyrics.PlayerLyricsState
import com.lhacenmed.sona.feature.player.PlayerPlayButtonSize
import com.lhacenmed.sona.feature.player.PlayerSeekBarHeight
import com.lhacenmed.sona.feature.player.PlayerSeekThumbSize
import com.lhacenmed.sona.feature.player.PlayerSeekTimeGap
import com.lhacenmed.sona.feature.player.controls.PlayerSlider
import com.lhacenmed.sona.feature.player.controls.PlayerTitleActions
import com.lhacenmed.sona.feature.player.controls.PlayerTitleSection
import com.lhacenmed.sona.feature.player.PlayerUiState
import com.lhacenmed.sona.feature.player.PlayerViewModel
import com.lhacenmed.sona.feature.player.R
import com.lhacenmed.sona.feature.player.cover.Thumbnail
import com.lhacenmed.sona.feature.player.background.PlayerColors
import com.lhacenmed.sona.feature.player.controls.favoriteIcon
import com.lhacenmed.sona.feature.player.lyrics.lyricsPane
import com.lhacenmed.sona.feature.player.controls.playPauseIcon

/** The sheet the default player is drawn on: the app theme's own surface, black under a black theme. */
internal object DefaultPlayerColors {
    val sheet: Color
        @Composable get() = MaterialTheme.colorScheme.surface
}

/**
 * The default player, laid out as the video player is: a header along the top, the artwork with the title and the line
 * playing beneath it, then the seek bar and its times, the transport, and the queue bar along the foot - the artwork beside
 * the rest in landscape. Both `PlayerStyle.DEFAULT` and `IMMERSIVE` are drawn with it, told apart by where their [lyrics]
 * open.
 *
 * Lyrics that open in a sheet of their own - the default style's - leave the player as it is under them: the sheet draws
 * the same seek bar, transport and queue bar in the same places - see `LyricsSheet`. Beneath the title in portrait, their
 * line playing - [lyricsPreview], unless the settings leave it out - opens them; landscape has no room for it beside the
 * seek bar and transport. A press on the artwork opens them, wherever they open.
 *
 * Lyrics that open in the player - the immersive style's - show their line in a pill above the seek bar, and grow from it
 * over the header and the artwork, which recede: in portrait the title goes with them, and the seek bar and transport glide
 * down into the room the queue bar leaves; in landscape they stay beside the lyrics. Shuffle becomes the lyrics' menu and
 * repeat their close, in place. With the player controls hidden under the lyrics, the seek bar and the middle of the
 * transport fade, and the lyrics take their room too.
 */
@Composable
internal fun DefaultPlayer(
    track: Track,
    uiState: PlayerUiState,
    appearance: PlayerAppearance,
    colors: PlayerColors,
    isLoading: Boolean,
    isPlayerExpanded: Boolean,
    sliderPosition: Long?,
    position: Long,
    duration: Long,
    queueBarHeight: Dp,
    titleActions: PlayerTitleActions,
    lyrics: PlayerLyricsState,
    lyricsPreview: (@Composable (Modifier) -> Unit)?,
    onMenuClick: () -> Unit,
    onCollapse: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenPlayingFrom: (() -> Unit)?,
    viewModel: PlayerViewModel,
    onSliderValueChange: (Long) -> Unit,
    onSliderValueChangeFinished: () -> Unit,
) {
    val contentColor = colors.content
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val hidesControls = !lyrics.showsPlayerControls
    val density = LocalDensity.current
    val playingFrom by viewModel.playingFrom.collectAsStateWithLifecycle()
    // The touch target everything but the player's own bars keeps - the line playing's search among them.
    val defaultTouchTarget = LocalMinimumInteractiveComponentSize.current

    // Portrait only: how far the seek bar and transport glide down - the queue bar's room above the navigation bar.
    val bottomInset = bottomSystemBarHeight
    val glidePx = if (isLandscape) 0f else with(density) { (queueBarHeight - bottomInset).toPx() }
    var seekBarHeightPx by remember { mutableIntStateOf(0) }
    SideEffect {
        lyrics.paneExtensionPx = if (isLandscape) 0f else glidePx + if (hidesControls) seekBarHeightPx.toFloat() else 0f
    }

    val coverRecede =
        Modifier.graphicsLayer {
            val recede = lyrics.phase(0f, 0.6f)
            alpha = 1f - recede
            translationY = -40.dp.toPx() * recede
            scaleX = lerp(1f, 0.88f, recede)
            scaleY = scaleX
        }
    val titleRecede =
        Modifier.graphicsLayer {
            val recede = lyrics.phase(0f, 0.35f)
            alpha = 1f - recede
            translationY = -14.dp.toPx() * recede
        }
    val glide = Modifier.graphicsLayer { translationY = glidePx * lyrics.phase(0f, 0.8f) }
    val seekBarModifier =
        glide
            .graphicsLayer { alpha = if (hidesControls) 1f - lyrics.phase(0f, 0.3f) else 1f }
            .onSizeChanged { seekBarHeightPx = it.height }

    val header: @Composable (Modifier) -> Unit = { modifier ->
        NowPlayingHeader(
            playingFrom = playingFrom,
            queue = uiState.queue,
            contentColor = contentColor,
            onCollapse = onCollapse,
            onOpenEqualizer = onOpenEqualizer,
            // Only what the library still holds: a collection gone since leaves nowhere to go.
            onOpenPlayingFrom = onOpenPlayingFrom.takeIf { playingFrom != null },
            modifier = modifier,
        )
    }
    val titleRow: @Composable (Modifier) -> Unit = { modifier ->
        DefaultTitleRow(
            track = track,
            isFavorite = uiState.isCurrentTrackFavorite,
            onToggleFavorite = viewModel::onToggleFavorite.takeIf { uiState.canFavorite },
            colors = colors,
            titleActions = titleActions,
            onMenuClick = onMenuClick,
            modifier = modifier,
        )
    }
    val thumbnail: @Composable (Modifier) -> Unit = { modifier ->
        Thumbnail(
            uiState = uiState,
            textBackgroundColor = contentColor,
            hideThumbnail = appearance.hideThumbnail,
            swipeToChangeTrack = appearance.swipeToChangeTrack,
            isPlayerExpanded = isPlayerExpanded,
            onTap = lyrics::open,
            viewModel = viewModel,
            modifier = modifier,
        )
    }
    // The seek bar and its times, then the transport.
    val seekBarAndTransport: @Composable (Modifier) -> Unit = { transportModifier ->
        Column {
            DefaultSeekBar(
                sliderStyle = appearance.sliderStyle,
                isPlaying = uiState.playback.isPlaying,
                colors = colors,
                sliderPosition = sliderPosition,
                position = position,
                duration = duration,
                onSliderValueChange = onSliderValueChange,
                onSliderValueChangeFinished = onSliderValueChangeFinished,
                viewModel = viewModel,
                modifier = seekBarModifier,
            )
            Spacer(Modifier.height(PlayerSectionGap))
            DefaultTransportControls(
                track = track,
                playback = uiState.playback,
                isLoading = isLoading,
                colors = colors,
                lyrics = lyrics,
                hidesControls = hidesControls,
                viewModel = viewModel,
                modifier = transportModifier,
            )
        }
    }

    // The bars' buttons are their own touch targets: Material would otherwise pad each out past the player's keyline.
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides PlayerBarButtonSize) {
        if (isLandscape) {
            Row(
                modifier =
                    Modifier
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                        .padding(bottom = queueBarHeight),
            ) {
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .lyricsPane(lyrics),
                ) {
                    header(coverRecede)
                    thumbnail(Modifier.weight(1f).fillMaxWidth().then(coverRecede))
                }
                Column(
                    verticalArrangement = Arrangement.Center,
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .statusBarsPadding(),
                ) {
                    // Centred on the cover beside it, which lies under the header - as far as there is the height for it.
                    Spacer(Modifier.weight(1f, fill = false).height(PlayerBarEdgeGap + PlayerBarButtonSize))
                    titleRow(Modifier)
                    // Only lyrics that open in the player have a pill; their sheet is opened from the queue bar.
                    if (lyrics.opensInPlayer) {
                        Spacer(Modifier.height(PlayerSectionGap))
                        LyricsPillSlot(lyrics, Modifier.padding(horizontal = PlayerHorizontalPadding))
                    }
                    Spacer(Modifier.height(PlayerGapAboveSeekBar))
                    seekBarAndTransport(Modifier)
                }
            }
        } else {
            Column(
                modifier =
                    Modifier
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                        .padding(bottom = queueBarHeight),
            ) {
                // Everything the open lyrics are drawn over: the header, the artwork, the title and the pill - or, for
                // lyrics in a sheet, the line playing, whose faded top and bottom keep it clear of the title and the seek bar.
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .lyricsPane(lyrics),
                ) {
                    header(coverRecede)
                    thumbnail(Modifier.weight(1f).fillMaxWidth().then(coverRecede))
                    titleRow(titleRecede)
                    // The pill, or the line playing, midway between the title and the seek bar's thumb.
                    Spacer(Modifier.height(PlayerSectionGap))
                    if (lyrics.opensInPlayer) {
                        LyricsPillSlot(lyrics, Modifier.padding(horizontal = PlayerHorizontalPadding))
                    } else if (lyricsPreview != null) {
                        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides defaultTouchTarget) {
                            lyricsPreview(Modifier)
                        }
                    }
                    Spacer(Modifier.height(PlayerGapAboveSeekBar))
                }

                seekBarAndTransport(glide)

                // As far above the queue bar's buttons as beneath the times: the queue bar keeps its own edge gap above them.
                Spacer(Modifier.height(PlayerSectionGap - PlayerBarEdgeGap))
            }
        }
    }
}

/**
 * The title and artist, with the favourite and the track's options together beside them - the favourite on, squared and
 * filled, while the track is one.
 */
@Composable
private fun DefaultTitleRow(
    track: Track,
    isFavorite: Boolean,
    /** Null for a track that cannot be a favourite, which leaves its button out. */
    onToggleFavorite: (() -> Unit)?,
    colors: PlayerColors,
    titleActions: PlayerTitleActions,
    onMenuClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val likeLabel = favoriteLabel(isFavorite)
    val moreLabel = stringResource(DesignR.string.list_row_more_options)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            modifier
                .fillMaxWidth()
                // The buttons' glyphs, not their touch targets, end on the keyline - as the title starts on it.
                .padding(start = PlayerHorizontalPadding, end = PlayerGlyphRowPadding),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            PlayerTitleSection(
                track = track,
                textBackgroundColor = colors.content,
                titleActions = titleActions,
            )
        }

        Spacer(modifier = Modifier.width(12.dp))
        PlayerButtonGroup {
            if (onToggleFavorite != null) {
                playerButton(favoriteIcon(isFavorite), likeLabel, colors.content, onToggleFavorite, checked = isFavorite) {
                    FavoriteGlyph(isFavorite, likeLabel, it)
                }
            }
            playerButton(SonaIcons.MoreVert, moreLabel, colors.content, onMenuClick)
        }
    }
}

/** The seek bar, with its times beneath its thumb - the player's, and its lyrics sheet's in the same place. */
@Composable
internal fun DefaultSeekBar(
    sliderStyle: PlayerSliderStyle,
    isPlaying: Boolean,
    colors: PlayerColors,
    sliderPosition: Long?,
    position: Long,
    duration: Long,
    onSliderValueChange: (Long) -> Unit,
    onSliderValueChangeFinished: () -> Unit,
    viewModel: PlayerViewModel,
    modifier: Modifier = Modifier,
) {
    val showsTotalDuration by viewModel.showsTotalDuration.collectAsStateWithLifecycle()
    Box(modifier = modifier.fillMaxWidth()) {
        PlayerSlider(
            sliderStyle = sliderStyle,
            sliderPosition = sliderPosition,
            position = position,
            duration = duration,
            isPlaying = isPlaying,
            textButtonColor = colors.button,
            onValueChange = onSliderValueChange,
            onValueChangeFinished = onSliderValueChangeFinished,
        )

        // Beneath the thumb, not the touch target it is centred in.
        PlayerTimes(
            positionMs = sliderPosition ?: position,
            durationMs = duration,
            showsTotalDuration = showsTotalDuration,
            onToggleEndTime = viewModel::onToggleEndTime,
            color = colors.content,
            modifier = Modifier
                .padding(top = (PlayerSeekBarHeight + PlayerSeekThumbSize.height) / 2 + PlayerSeekTimeGap)
                .padding(horizontal = PlayerHorizontalPadding),
        )
    }
}

/**
 * Shuffle at the start and repeat at the end, each on while on, either side of previous, play/pause and next - all five one
 * button group, answering each other's presses, as far apart as the row allows - see [PlayerControls.transportGap].
 *
 * While the [lyrics] are open in the player, shuffle is their menu and repeat their close; with [hidesControls], the three
 * in the middle fade, leaving the two corners to the lyrics. The lyrics sheet draws it too, in the same place.
 */
@Composable
internal fun DefaultTransportControls(
    track: Track,
    playback: PlaybackUiState,
    isLoading: Boolean,
    colors: PlayerColors,
    lyrics: PlayerLyricsState,
    hidesControls: Boolean,
    viewModel: PlayerViewModel,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val areMiddleControlsAway = hidesControls && lyrics.isOpenInPlayer
    val withHaptic = { action: () -> Unit ->
        {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            action()
        }
    }
    val shuffleLabel = stringResource(DesignR.string.action_shuffle)
    val repeatLabel = stringResource(R.string.player_repeat)
    val lyricsMenuLabel = stringResource(DesignR.string.list_row_more_options)
    val lyricsCloseLabel = stringResource(DesignR.string.fab_menu_close)
    var isPickingRepeatTimes by remember { mutableStateOf(false) }
    if (isPickingRepeatTimes) {
        RepeatCountDialog(viewModel, onDismiss = { isPickingRepeatTimes = false })
    }

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = PlayerHorizontalPadding)
                .height(PlayerPlayButtonSize),
    ) {
        val gap = PlayerControls.transportGap(maxWidth, hasCorners = true, LocalDensity.current)

        PlayerTransport(
            playIcon = playback.playPauseIcon(),
            playLabel = stringResource(if (playback.isPlaying) DesignR.string.action_pause else DesignR.string.action_play),
            isPaused = !playback.isPlaying,
            onPlayPause = withHaptic(viewModel::onTogglePlayPause),
            playModifier = if (areMiddleControlsAway) Modifier else watchOnHold(track, viewModel::onWatchVideo),
            onPrevious = withHaptic(viewModel::onSkipPrevious),
            onNext = withHaptic(viewModel::onSkipNext),
            colors = PlayerTransportColors(content = colors.content, playContainer = colors.button, playContent = colors.onButton),
            isLoading = isLoading,
            enabled = !areMiddleControlsAway,
            spacing = gap,
            controlsModifier = Modifier.graphicsLayer { alpha = if (hidesControls) 1f - lyrics.phase(0f, 0.3f) else 1f },
            leading = {
                lyricsCorner(
                    lyrics = lyrics,
                    colors = colors,
                    playerIcon = SonaIcons.Shuffle,
                    playerContentDescription = shuffleLabel,
                    isPlayerToggleOn = playback.shuffleEnabled,
                    lyricsIcon = SonaIcons.MoreVert,
                    lyricsContentDescription = lyricsMenuLabel,
                    turnsIn = false,
                    onPlayerClick = viewModel::onToggleShuffle,
                    onLyricsClick = lyrics::showMenu,
                )
            },
            trailing = {
                lyricsCorner(
                    lyrics = lyrics,
                    colors = colors,
                    playerIcon = playback.repeatMode.transportIcon(),
                    playerContentDescription = repeatLabel,
                    isPlayerToggleOn = playback.repeatMode.isOn(playback.repeatCount),
                    playerCount = playback.repeatCount?.left ?: 0,
                    // Held: how many more times the song plays, before repeat goes back to what it was.
                    onPlayerLongPress = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        isPickingRepeatTimes = true
                    },
                    lyricsIcon = SonaIcons.Close,
                    lyricsContentDescription = lyricsCloseLabel,
                    turnsIn = true,
                    onPlayerClick = viewModel::onCycleRepeatMode,
                    onLyricsClick = lyrics::close,
                )
            },
        )
    }
}

/** A [LyricsCornerButton] in the transport's group, pressing with the rest of it. */
private fun ButtonGroupScope.lyricsCorner(
    lyrics: PlayerLyricsState,
    colors: PlayerColors,
    playerIcon: ImageVector,
    playerContentDescription: String,
    isPlayerToggleOn: Boolean,
    lyricsIcon: ImageVector,
    lyricsContentDescription: String,
    turnsIn: Boolean,
    onPlayerClick: () -> Unit,
    onLyricsClick: () -> Unit,
    playerCount: Int = 0,
    onPlayerLongPress: (() -> Unit)? = null,
) = customItem(
    buttonGroupContent = {
        val interactionSource = remember { MutableInteractionSource() }
        LyricsCornerButton(
            lyrics = lyrics,
            colors = colors,
            playerIcon = playerIcon,
            playerContentDescription = playerContentDescription,
            isPlayerToggleOn = isPlayerToggleOn,
            lyricsIcon = lyricsIcon,
            lyricsContentDescription = lyricsContentDescription,
            turnsIn = turnsIn,
            onPlayerClick = onPlayerClick,
            onLyricsClick = onLyricsClick,
            playerCount = playerCount,
            onPlayerLongPress = onPlayerLongPress,
            interactionSource = interactionSource,
            modifier = Modifier.animateWidth(interactionSource),
        )
    },
    // The transport always has the room for all five.
    menuContent = {},
)

/**
 * A transport corner that is a player toggle - shuffle, repeat - squared in the player's checked colours while on, and,
 * while the [lyrics] are open in the player, one of theirs in its place: the toggle's glyph shrinks away as the lyrics'
 * grows in. [turnsIn] turns the lyrics' glyph into place as it comes - the way out of them. The toggle's [playerCount] is
 * written in its glyph's place - see [CountGlyph] - and held, it does [onPlayerLongPress], where there is one.
 */
@Composable
private fun LyricsCornerButton(
    lyrics: PlayerLyricsState,
    colors: PlayerColors,
    playerIcon: ImageVector,
    playerContentDescription: String,
    isPlayerToggleOn: Boolean,
    lyricsIcon: ImageVector,
    lyricsContentDescription: String,
    turnsIn: Boolean,
    onPlayerClick: () -> Unit,
    onLyricsClick: () -> Unit,
    playerCount: Int,
    onPlayerLongPress: (() -> Unit)?,
    interactionSource: MutableInteractionSource,
    modifier: Modifier = Modifier,
) {
    val isLyricsOpen = lyrics.isOpenInPlayer
    // On only as the player's toggle: in the lyrics' place it is theirs, and never on.
    val isOn = isPlayerToggleOn && !isLyricsOpen
    IconToggleButton(
        checked = isOn,
        onCheckedChange = { if (isLyricsOpen) onLyricsClick() else onPlayerClick() },
        shapes = iconTogglePressShapes(),
        colors = IconToggleButtonColors(
            containerColor = Color.Transparent,
            contentColor = colors.content,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = colors.content,
            checkedContainerColor = colors.checked.container,
            checkedContentColor = colors.checked.content,
        ),
        interactionSource = interactionSource,
        modifier = modifier.size(PlayerBarButtonSize).then(
            // Held, it says its name, but for the player's own where its hold does something.
            onPlayerLongPress?.takeIf { !isLyricsOpen }?.let { Modifier.longPress(it).semantics { onLongClick { it(); true } } }
                ?: Modifier.tooltip(if (isLyricsOpen) lyricsContentDescription else playerContentDescription),
        ),
    ) {
        Box(contentAlignment = Alignment.Center) {
            CountGlyph(
                icon = playerIcon,
                count = playerCount,
                contentDescription = if (isLyricsOpen) null else playerContentDescription,
                tint = if (isOn) colors.checked.content else colors.content.copy(alpha = INACTIVE_TOGGLE_ALPHA),
                modifier =
                    Modifier
                        .size(PlayerBarIconSize)
                        .graphicsLayer {
                            val swap = lyrics.phase(0.12f, 0.6f)
                            alpha = 1f - swap
                            scaleX = lerp(1f, 0.6f, swap)
                            scaleY = scaleX
                        },
            )
            Icon(
                imageVector = lyricsIcon,
                contentDescription = if (isLyricsOpen) lyricsContentDescription else null,
                tint = colors.content,
                modifier =
                    Modifier
                        .size(PlayerBarIconSize)
                        .graphicsLayer {
                            val swap = lyrics.phase(0.12f, 0.6f)
                            alpha = swap
                            scaleX = lerp(0.6f, 1f, swap)
                            scaleY = scaleX
                            if (turnsIn) rotationZ = lerp(-60f, 0f, swap)
                        },
            )
        }
    }
}
