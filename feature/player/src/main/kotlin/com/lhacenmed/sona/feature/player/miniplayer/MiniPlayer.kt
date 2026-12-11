package com.lhacenmed.sona.feature.player.miniplayer

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.feature.player.background.rememberCoverGradientColors
import com.lhacenmed.sona.feature.player.background.isFromCover
import com.lhacenmed.sona.feature.player.background.MiniPlayerBackgroundPalette
import com.lhacenmed.sona.feature.player.background.MiniPlayerBackground
import androidx.compose.ui.graphics.Color
import dev.chrisbanes.haze.HazeState
import com.lhacenmed.sona.feature.player.MiniPlayerHeight
import com.lhacenmed.sona.feature.player.PlayerViewModel
import com.lhacenmed.sona.feature.player.R
import com.lhacenmed.sona.feature.player.controls.favoriteIcon
import com.lhacenmed.sona.feature.player.title
import com.lhacenmed.sona.core.designsystem.component.favoriteLabel
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.res.stringResource
import com.lhacenmed.sona.core.datastore.MiniPlayerButton
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.player.transportIcon
import com.lhacenmed.sona.core.model.RepeatMode
import com.lhacenmed.sona.core.datastore.PlayerAppearance
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.feature.playback.PlaybackUiState
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.absoluteOffset

/**
 * The collapsed player: artwork ringed by progress, title and artist, and play beside the button [appearance] chooses,
 * over the background it chooses - see [MiniPlayerBackground]. Swiping it sideways changes track, while [appearance] allows it - and stretches it
 * either way. Ported from ArchiveTune's `MiniPlayer`.
 *
 * Given a [seekBar] - while the screen beneath asks for it, see `ShowMiniPlayerSeekBar` - it shows where the
 * track is and a slider to move through it in place of the names, at the same height, and holds still under
 * the finger rather than swiping to another track.
 *
 * [isAtRest] while the sheet stands collapsed, so its swipe's tip shows only on a player fully in view.
 */
@Composable
internal fun MiniPlayer(
    track: Track?,
    playback: PlaybackUiState,
    isFavorite: Boolean,
    canFavorite: Boolean,
    position: Long,
    duration: Long,
    appearance: PlayerAppearance,
    hazeState: HazeState,
    viewModel: PlayerViewModel,
    seekBar: MiniPlayerSeekBarState?,
    isAtRest: Boolean,
    modifier: Modifier = Modifier,
) {
    val coroutineScope = rememberCoroutineScope()
    val backgroundStyle = appearance.miniPlayerBackground
    val coverColors = rememberCoverGradientColors(coverArtUri = track?.coverArtUri, enabled = backgroundStyle.isFromCover)
    val palette = remember(coverColors) { MiniPlayerBackgroundPalette.from(coverColors) }
    val contentColors = rememberMiniPlayerContentColors(overCover = backgroundStyle.isFromCover && palette != null)
    // Glass bends light along a rounded rectangle's corners: the theme's own large shape, as one.
    val themeShape = MaterialTheme.shapes.extraLarge
    val shape = remember(themeShape) { themeShape as? RoundedCornerShape ?: RoundedCornerShape(MiniPlayerCornerRadius) }
    val action = when (appearance.miniPlayerButton) {
        MiniPlayerButton.SKIP_NEXT -> MiniPlayerAction(SonaIcons.SkipNext, stringResource(R.string.player_next), viewModel::onSkipNext)
        MiniPlayerButton.REPEAT -> MiniPlayerAction(
            icon = playback.repeatMode.transportIcon(),
            label = stringResource(R.string.player_repeat),
            onClick = viewModel::onCycleRepeatMode,
            checked = playback.repeatMode != RepeatMode.OFF,
        )
        MiniPlayerButton.SHUFFLE -> MiniPlayerAction(
            icon = SonaIcons.Shuffle,
            label = stringResource(DesignR.string.action_shuffle),
            onClick = viewModel::onToggleShuffle,
            checked = playback.shuffleEnabled,
        )
        MiniPlayerButton.FAVORITE -> MiniPlayerAction(
            icon = favoriteIcon(isFavorite),
            label = favoriteLabel(isFavorite),
            onClick = viewModel::onToggleFavorite.takeIf { canFavorite },
            checked = isFavorite,
            fills = true,
        )
    }

    SwipeableMiniPlayerBox(
        canSkip = appearance.swipeToChangeTrack && seekBar == null,
        isAtRest = isAtRest && track != null,
        onSwipeToPrevious = viewModel::onSkipToPreviousTrack,
        onSwipeToNext = viewModel::onSkipNext,
        coroutineScope = coroutineScope,
        modifier = modifier,
    ) { offsetX ->
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(MiniPlayerHeight)
                    .absoluteOffset { IntOffset(offsetX.roundToInt(), 0) }
                    .clip(shape),
        ) {
            MiniPlayerBackground(
                style = backgroundStyle,
                palette = palette,
                hazeState = hazeState,
                shape = shape,
                modifier = Modifier.fillMaxSize(),
            )
            MiniPlayerContent(
                track = track,
                playback = playback,
                position = position,
                duration = duration,
                viewModel = viewModel,
                colors = contentColors,
                seekBar = seekBar,
                sliderStyle = appearance.sliderStyle,
                action = action,
            )
        }
    }
}

/**
 * The mini player's colours: white over the cover's colours, which are drawn dark - see [MiniPlayerBackground] - and the
 * theme's own over the rest, each drawn in the theme's surface. Play keeps the player's own colours over every one.
 */
@Composable
private fun rememberMiniPlayerContentColors(overCover: Boolean): MiniPlayerContentColors {
    val colorScheme = MaterialTheme.colorScheme
    return remember(colorScheme, overCover) {
        if (overCover) {
            MiniPlayerContentColors(
                title = Color.White,
                secondary = Color.White.copy(alpha = 0.72f),
                progress = Color.White,
                progressTrack = Color.White.copy(alpha = 0.24f),
                artworkContainer = Color.White.copy(alpha = 0.14f),
                artworkBorder = Color.White.copy(alpha = 0.22f),
                secondaryButtonContainer = Color.Black.copy(alpha = 0.22f),
                buttonIcon = Color.White,
            )
        } else {
            MiniPlayerContentColors(
                title = colorScheme.onSurface,
                secondary = colorScheme.onSurfaceVariant,
                progress = colorScheme.primary,
                progressTrack = colorScheme.outline.copy(alpha = 0.18f),
                artworkContainer = colorScheme.surfaceVariant,
                artworkBorder = colorScheme.outline.copy(alpha = 0.2f),
                secondaryButtonContainer = colorScheme.surfaceContainerHighest,
                buttonIcon = colorScheme.onSurface,
            )
        }
    }
}

/** Material's extra large corner, should the theme's large shape not be a rounded rectangle. */
private val MiniPlayerCornerRadius = 28.dp
