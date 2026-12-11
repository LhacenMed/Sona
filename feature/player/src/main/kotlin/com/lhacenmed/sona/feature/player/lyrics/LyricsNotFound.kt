@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.lhacenmed.sona.feature.player.lyrics

import com.lhacenmed.sona.feature.player.R
import com.lhacenmed.sona.feature.player.title
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.annotation.StringRes
import com.lhacenmed.sona.core.model.UnknownNames
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupScope
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.designsystem.theme.buttonPressShapes
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.feature.tageditor.rememberFileChangeRequest
import kotlinx.coroutines.flow.first

/**
 * The ways to find lyrics not found: looked for again - which writes them into the file, so whatever Android asks before a
 * file is changed is asked first - and, where the app offers it, the web searched for them in its own browser - see
 * [LocalLyricsWebSearch]. One group of buttons, answering each other's presses.
 */
@Composable
internal fun FindLyricsButtons(
    track: Track,
    lyricsViewModel: LyricsViewModel,
    modifier: Modifier = Modifier,
) {
    val requestFileChange = rememberFileChangeRequest(onGranted = { lyricsViewModel.findLyrics(track) })
    val searchWeb = LocalLyricsWebSearch.current
    val webQuery = stringResource(R.string.player_lyrics_web_query, track.lyricsSearchName())
    ButtonGroup(
        overflowIndicator = {},
        // Halves of one width, as Play and Shuffle are: a label too long for its half is cut short, never wrapped.
        modifier = modifier.fillMaxWidth(),
        expandedRatio = SonaComponentStyle.PressedExpandedRatio,
        horizontalArrangement = Arrangement.spacedBy(SonaComponentStyle.ItemSpacing),
    ) {
        lyricsSearchButton(SonaIcons.Search, R.string.player_lyrics_search) { requestFileChange(listOf(track)) }
        if (searchWeb != null) lyricsSearchButton(SonaIcons.Language, R.string.player_lyrics_search_web) { searchWeb(webQuery) }
    }
}

/** One of [FindLyricsButtons]' buttons: [icon] beside its label, widening as it is pressed. */
private fun ButtonGroupScope.lyricsSearchButton(icon: ImageVector, @StringRes labelRes: Int, onClick: () -> Unit) = customItem(
    buttonGroupContent = {
        val interactionSource = remember { MutableInteractionSource() }
        FilledTonalButton(
            onClick = onClick,
            shapes = buttonPressShapes(),
            interactionSource = interactionSource,
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
            modifier = Modifier
                .weight(1f)
                .animateWidth(interactionSource),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(
                text = stringResource(labelRes),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    },
    menuContent = {},
)

/** Where the web is searched for lyrics not found - the app's browser - or null where it is not offered: a Private Folder item's. */
internal val LocalLyricsWebSearch = staticCompositionLocalOf<((query: String) -> Unit)?> { null }

/** What the web is searched for [this] song's lyrics by: its artist and title - the title alone, for an artist unknown. */
private fun Track.lyricsSearchName(): String = if (artist == UnknownNames.ARTIST) title else "$artist $title"

/**
 * No lines to show: being looked for on the web, or none found - offering to look for them again. The search and its end
 * cross-fade in place: found lyrics replace the whole pane once written. Both versions show it.
 */
@Composable
internal fun LyricsNotFound(
    track: Track,
    isFindingLyrics: Boolean,
    textColor: Color,
    lyricsViewModel: LyricsViewModel,
) {
    Crossfade(targetState = isFindingLyrics, modifier = Modifier.fillMaxSize(), label = "lyricsFinding") { isFinding ->
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (isFinding) {
                CircularWavyProgressIndicator(
                    color = textColor,
                    trackColor = textColor.copy(alpha = 0.2f),
                    modifier = Modifier.size(48.dp),
                )
                Text(
                    text = stringResource(R.string.player_lyrics_finding),
                    style = MaterialTheme.typography.titleMedium,
                    color = textColor,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 20.dp),
                )
                Text(
                    text = stringResource(R.string.player_lyrics_finding_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = textColor.copy(alpha = 0.6f),
                    textAlign = TextAlign.Center,
                )
            } else {
                Text(
                    text = stringResource(R.string.player_lyrics_not_found),
                    style = MaterialTheme.typography.bodyLarge,
                    color = textColor.copy(alpha = 0.6f),
                    textAlign = TextAlign.Center,
                )
                FindLyricsButtons(
                    track = track,
                    lyricsViewModel = lyricsViewModel,
                    modifier = Modifier.padding(top = 16.dp),
                )
            }
        }
    }
}

// ──────────────────────────────────────────────────────────────────────
// Main Composable
// ──────────────────────────────────────────────────────────────────────
