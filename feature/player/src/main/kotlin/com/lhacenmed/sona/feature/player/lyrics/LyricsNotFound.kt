@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.lhacenmed.sona.feature.player.lyrics

import com.lhacenmed.sona.feature.player.R
import com.lhacenmed.sona.core.designsystem.theme.iconButtonPressShapes
import androidx.compose.ui.graphics.luminance
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.BorderStroke
import com.lhacenmed.sona.feature.player.title
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.model.UnknownNames
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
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
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.feature.tageditor.rememberFileChangeRequest
import kotlinx.coroutines.flow.first

/**
 * The ways to find lyrics not found, as Lark Player offers them: two round buttons, the web searched for them in the
 * app's own browser - where it offers it, see [LocalLyricsWebSearch] - and, filled as the one most reached for, looked
 * for again - which writes them into the file, so whatever Android asks before a file is changed is asked first.
 */
@Composable
internal fun FindLyricsButtons(
    track: Track,
    textColor: Color,
    lyricsViewModel: LyricsViewModel,
    modifier: Modifier = Modifier,
) {
    val requestFileChange = rememberFileChangeRequest(onGranted = { lyricsViewModel.findLyrics(track) })
    val searchWeb = LocalLyricsWebSearch.current
    val webQuery = stringResource(R.string.player_lyrics_web_query, track.lyricsSearchName())
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(SonaComponentStyle.ItemSpacing * 2)) {
        if (searchWeb != null) {
            OutlinedIconButton(
                onClick = { searchWeb(webQuery) },
                shapes = iconButtonPressShapes(),
                border = BorderStroke(1.dp, textColor.copy(alpha = 0.4f)),
                colors = IconButtonDefaults.outlinedIconButtonColors(contentColor = textColor),
                modifier = Modifier.size(FindLyricsButtonSize),
            ) {
                Icon(SonaIcons.Language, contentDescription = stringResource(R.string.player_lyrics_search_web))
            }
        }
        FilledIconButton(
            onClick = { requestFileChange(listOf(track)) },
            shapes = iconButtonPressShapes(),
            colors =
                IconButtonDefaults.filledIconButtonColors(
                    containerColor = textColor,
                    contentColor = if (textColor.luminance() > 0.5f) Color.Black else Color.White,
                ),
            modifier = Modifier.size(FindLyricsButtonSize),
        ) {
            Icon(SonaIcons.Search, contentDescription = stringResource(R.string.player_lyrics_search))
        }
    }
}

/** Material's large icon button. */
private val FindLyricsButtonSize = 64.dp

/** The lyrics' own icon, standing for the lyrics missing - large and faint, as Lark Player draws it. */
private val NoLyricsIconSize = 120.dp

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
                Box(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            SonaIcons.Lyrics,
                            contentDescription = null,
                            tint = textColor.copy(alpha = 0.12f),
                            modifier = Modifier.size(NoLyricsIconSize),
                        )
                        Text(
                            text = stringResource(R.string.player_lyrics_not_found),
                            style = MaterialTheme.typography.titleMedium,
                            color = textColor.copy(alpha = 0.6f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 24.dp),
                        )
                    }
                    FindLyricsButtons(
                        track = track,
                        textColor = textColor,
                        lyricsViewModel = lyricsViewModel,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 64.dp),
                    )
                }
            }
        }
    }
}

// ──────────────────────────────────────────────────────────────────────
// Main Composable
// ──────────────────────────────────────────────────────────────────────
