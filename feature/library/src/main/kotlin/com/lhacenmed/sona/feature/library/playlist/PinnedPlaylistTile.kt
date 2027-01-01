package com.lhacenmed.sona.feature.library.playlist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.designsystem.component.SelectionState
import com.lhacenmed.sona.core.designsystem.component.SonaPlaylistCover
import com.lhacenmed.sona.core.designsystem.component.listRowMarks
import com.lhacenmed.sona.core.designsystem.component.selectableRow
import com.lhacenmed.sona.core.designsystem.component.title
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.designsystem.theme.roundedShape
import com.lhacenmed.sona.core.model.Playlist
import com.lhacenmed.sona.feature.library.selection.selectionKeyOf
import com.lhacenmed.sona.core.designsystem.R as DesignR

private val PinnedCoverSize = 48.dp
private val PinnedCoverPadding = 6.dp
private val PinnedCoverCornerRadius = 12.dp

/** Around its cover's corner. */
private val PinnedTileCornerRadius = PinnedCoverCornerRadius + PinnedCoverPadding

/** The gap between pinned tiles, across and down. */
private val PinnedTileSpacing = 8.dp

/**
 * A pinned playlist over the rest: its cover beside its name on a small tile, a shape no row and no grid tile has, so that it is seen to
 * be pinned in either. It is opened, held to select and marked playing as its row is; its options are the selection's.
 */
@Composable
internal fun PinnedPlaylistTile(
    playlist: Playlist,
    selection: SelectionState,
    isCurrent: () -> Boolean,
    isPlaying: () -> Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val current = isCurrent()
    val selectionKey = selectionKeyOf(playlist)
    val isSelected = selectionKey != null && selection.isSelected(selectionKey)
    Row(
        modifier = modifier
            .clip(roundedShape(PinnedTileCornerRadius))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .listRowMarks(current, isSelected)
            .selectableRow(selection, selectionKey, dragSelection = null, onClick = onClick)
            .heightIn(min = PinnedCoverSize + PinnedCoverPadding * 2)
            .padding(PinnedCoverPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SonaPlaylistCover(
            coverArtUris = playlist.coverArtUris,
            seed = playlist.coverSeed,
            layout = playlist.coverLayout,
            isCurrent = current,
            isPlaying = isPlaying(),
            isSelected = isSelected,
            size = PinnedCoverSize,
            cornerRadius = PinnedCoverCornerRadius,
        )
        Text(
            text = playlist.title,
            style = MaterialTheme.typography.titleSmall,
            color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = SonaComponentStyle.ItemSpacing),
        )
        Icon(
            imageVector = SonaIcons.PushPin,
            contentDescription = stringResource(DesignR.string.list_row_pinned),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = PinnedCoverPadding).size(16.dp),
        )
    }
}

/** One row of pinned [tiles], each as wide as the rest however few of [columns] there are. */
@Composable
internal fun PinnedTileRow(tiles: List<Playlist>, columns: Int, isLast: Boolean, tile: @Composable (Playlist, Modifier) -> Unit) {
    Row(
        modifier = Modifier.padding(
            start = SonaComponentStyle.ContentHorizontalPadding,
            end = SonaComponentStyle.ContentHorizontalPadding,
            bottom = if (isLast) SonaComponentStyle.ContentHorizontalPadding else PinnedTileSpacing,
        ),
        horizontalArrangement = Arrangement.spacedBy(PinnedTileSpacing),
    ) {
        tiles.forEach { tile(it, Modifier.weight(1f)) }
        repeat(columns - tiles.size) { Spacer(Modifier.weight(1f)) }
    }
}
