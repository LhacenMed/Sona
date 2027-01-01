package com.lhacenmed.sona.feature.library.playlist

import androidx.annotation.StringRes
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.CoverArtDefaults
import com.lhacenmed.sona.core.designsystem.component.SonaConnectedChoice
import com.lhacenmed.sona.core.designsystem.component.SonaPlaylistCover
import com.lhacenmed.sona.core.designsystem.component.listRowClip
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.designsystem.theme.buttonPressShapes
import com.lhacenmed.sona.core.model.CollageLayout
import com.lhacenmed.sona.core.model.MIN_COLLAGE_COVERS
import com.lhacenmed.sona.core.model.PlaylistCover
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.core.model.collageSeed
import com.lhacenmed.sona.feature.library.R

/** What a playlist's cover is made of, asked before anything about it. */
enum class PlaylistCoverKind(@get:StringRes val labelRes: Int) {
    ONE(R.string.edit_playlist_cover_kind_one),
    SEVERAL(R.string.edit_playlist_cover_kind_several),
    PHOTO(R.string.edit_playlist_cover_kind_photo),
}

private val PlaylistCover.kind: PlaylistCoverKind
    get() = when (this) {
        is PlaylistCover.Collage -> PlaylistCoverKind.SEVERAL
        is PlaylistCover.Image -> PlaylistCoverKind.PHOTO
        else -> PlaylistCoverKind.ONE
    }

private val LayoutCoverSize = 64.dp
private val LayoutCoverRingGap = 4.dp

/** Choosing a playlist's [cover]: first its kind, then only what that kind has to choose. */
@Composable
internal fun PlaylistCoverChoices(
    cover: PlaylistCover,
    collage: PlaylistCover.Collage,
    playlistId: Long,
    coverCount: Int,
    coverArtUrisOf: (PlaylistCover) -> List<String>,
    firstTitle: String?,
    lastTitle: String?,
    chosenTrack: Track?,
    onKind: (PlaylistCoverKind) -> Unit,
    onSelect: (PlaylistCover) -> Unit,
    onChooseTrack: () -> Unit,
    onShuffle: () -> Unit,
    onPickCovers: () -> Unit,
    onPickImage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        SonaConnectedChoice(
            options = PlaylistCoverKind.entries,
            selected = cover.kind,
            onSelect = onKind,
            label = { stringResource(it.labelRes) },
            icon = {
                when (it) {
                    PlaylistCoverKind.ONE -> SonaIcons.Song
                    PlaylistCoverKind.SEVERAL -> SonaIcons.GridLayout
                    PlaylistCoverKind.PHOTO -> SonaIcons.Image
                }
            },
            showsCheck = false,
            modifier = Modifier.fillMaxWidth().padding(horizontal = SonaComponentStyle.ContentHorizontalPadding),
        )
        when (cover.kind) {
            PlaylistCoverKind.ONE -> Column(modifier = Modifier.selectableGroup()) {
                val nothing = stringResource(R.string.edit_playlist_no_tracks)
                CoverOptionRow(
                    label = stringResource(R.string.edit_playlist_cover_first),
                    description = firstTitle ?: nothing,
                    coverArtUris = coverArtUrisOf(PlaylistCover.FirstTrack),
                    selected = cover == PlaylistCover.FirstTrack,
                    onClick = { onSelect(PlaylistCover.FirstTrack) },
                )
                CoverOptionRow(
                    label = stringResource(R.string.edit_playlist_cover_last),
                    description = lastTitle ?: nothing,
                    coverArtUris = coverArtUrisOf(PlaylistCover.LastTrack),
                    selected = cover == PlaylistCover.LastTrack,
                    onClick = { onSelect(PlaylistCover.LastTrack) },
                )
                // Chosen already, it is selected again; choosing another is a tap more.
                val isTrackSelected = cover is PlaylistCover.OfTrack
                CoverOptionRow(
                    label = stringResource(R.string.edit_playlist_cover_track),
                    description = chosenTrack?.title ?: stringResource(R.string.edit_playlist_cover_track_summary),
                    coverArtUris = listOfNotNull(chosenTrack?.coverArtUri),
                    selected = isTrackSelected,
                    onClick = { if (isTrackSelected || chosenTrack == null) onChooseTrack() else onSelect(PlaylistCover.OfTrack(chosenTrack.id)) },
                )
            }
            PlaylistCoverKind.SEVERAL -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .selectableGroup()
                        .padding(horizontal = SonaComponentStyle.ContentHorizontalPadding - LayoutCoverRingGap),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    CollageLayout.entries.forEach { layout ->
                        val option = collage.copy(layout = layout)
                        LayoutOption(layout, coverArtUrisOf(option), option.collageSeed(playlistId), isSelected = layout == collage.layout) { onSelect(option) }
                    }
                }
                val hasEnough = coverCount >= MIN_COLLAGE_COVERS
                Buttons {
                    CoverButton(SonaIcons.Shuffle, stringResource(DesignR.string.action_shuffle), onShuffle, enabled = hasEnough)
                    CoverButton(SonaIcons.GridLayout, stringResource(R.string.edit_playlist_covers_choose), onPickCovers, enabled = hasEnough)
                }
                if (!hasEnough) {
                    Text(
                        text = stringResource(R.string.edit_playlist_covers_few),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = SonaComponentStyle.ContentHorizontalPadding),
                    )
                }
            }
            PlaylistCoverKind.PHOTO -> Buttons {
                CoverButton(SonaIcons.Image, stringResource(R.string.edit_playlist_cover_image_change), onPickImage)
            }
        }
    }
}

@Composable
private fun Buttons(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = SonaComponentStyle.ContentHorizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RowScope.CoverButton(icon: ImageVector, label: String, onClick: () -> Unit, enabled: Boolean = true) {
    OutlinedButton(
        onClick = onClick,
        shapes = buttonPressShapes(),
        enabled = enabled,
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
        modifier = Modifier.weight(1f),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** One way to lay the covers out: this playlist's own, laid out so, ringed while it is the one chosen. */
@Composable
private fun LayoutOption(layout: CollageLayout, coverArtUris: List<String>, seed: Int, isSelected: Boolean, onClick: () -> Unit) {
    val ringShape = RoundedCornerShape(CoverArtDefaults.ListCornerRadius + LayoutCoverRingGap)
    Column(
        modifier = Modifier
            .width(LayoutCoverSize + LayoutCoverRingGap * 2)
            .clip(ringShape)
            .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        SonaPlaylistCover(
            coverArtUris = coverArtUris,
            seed = seed,
            layout = layout,
            size = LayoutCoverSize,
            modifier = Modifier
                .border(2.dp, if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent, ringShape)
                .padding(LayoutCoverRingGap),
        )
        Text(
            text = stringResource(layout.labelRes),
            style = MaterialTheme.typography.labelMedium,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(bottom = 4.dp),
        )
    }
}

private val CollageLayout.labelRes: Int
    @StringRes get() = when (this) {
        CollageLayout.STACKED -> R.string.edit_playlist_cover_stacked
        CollageLayout.SCATTERED -> R.string.edit_playlist_cover_scattered
        CollageLayout.FRAMED -> R.string.edit_playlist_cover_framed
        CollageLayout.GRID -> R.string.edit_playlist_cover_grid
        CollageLayout.SLANTED -> R.string.edit_playlist_cover_slanted
    }

/** One item whose cover the playlist can take: its cover, which it is, and whether it is the one chosen. */
@Composable
private fun CoverOptionRow(label: String, description: String, coverArtUris: List<String>, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .listRowClip()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = SonaComponentStyle.ContentHorizontalPadding, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SonaPlaylistCover(coverArtUris = coverArtUris, seed = 0, size = CoverArtDefaults.ListSize)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        RadioButton(selected = selected, onClick = null)
    }
}
