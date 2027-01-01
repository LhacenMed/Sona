package com.lhacenmed.sona.feature.library.playlist

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.designsystem.component.ListRowCornerRadius
import com.lhacenmed.sona.core.designsystem.component.ListRowInset
import com.lhacenmed.sona.core.designsystem.component.LocalBottomContentPadding
import com.lhacenmed.sona.core.designsystem.component.LocalCoverGround
import com.lhacenmed.sona.core.designsystem.component.LocalDragSelection
import com.lhacenmed.sona.core.designsystem.component.SelectionState
import com.lhacenmed.sona.core.designsystem.component.dragSelection
import com.lhacenmed.sona.core.designsystem.component.fastscroll.FastScroller
import com.lhacenmed.sona.core.designsystem.component.listRowBounds
import com.lhacenmed.sona.core.designsystem.component.rememberDragSelection
import com.lhacenmed.sona.core.designsystem.component.section.SectionListState
import com.lhacenmed.sona.core.designsystem.component.section.section
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.designsystem.theme.roundedRadius
import com.lhacenmed.sona.core.model.Playlist
import com.lhacenmed.sona.feature.library.GridTilePadding
import com.lhacenmed.sona.feature.library.R
import com.lhacenmed.sona.feature.library.selection.SelectionKey
import com.lhacenmed.sona.feature.library.selection.selectionKeyOf
import java.text.NumberFormat
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.CoverArtDefaults

/** A row of the playlists: a folder of them, or one. */
internal sealed interface PlaylistsRow {
    data class OfFolder(val name: String, val playlists: List<Playlist>) : PlaylistsRow

    data class OfPlaylist(val playlist: Playlist) : PlaylistsRow
}

/** What tells [this] apart in a list - its key, wherever it is laid out. */
internal val PlaylistsRow.key: String
    get() = when (this) {
        is PlaylistsRow.OfFolder -> "folder-$name"
        is PlaylistsRow.OfPlaylist -> "playlist-${playlist.id}"
    }

/**
 * Where a playlist not pinned stands on the playlists screen, each in one place only - see [shelvesOf]. Those the user [MADE] are
 * what the screen is for, and stand on it under no heading: [titleRes] names their own screen alone.
 */
internal enum class PlaylistShelf(@StringRes val titleRes: Int) {
    MADE(R.string.playlists_made),
    DOWNLOADED(R.string.playlists_downloaded),
    CHANNELS(R.string.playlists_channels),
}

/**
 * [playlists], in their order, on the shelves of those there are any for: one put in a folder in that folder, which stands before the
 * playlists the user made; and the rest where they came from. The pinned are on none: they stand over them all.
 */
internal fun shelvesOf(playlists: List<Playlist>): Map<PlaylistShelf, List<PlaylistsRow>> {
    val loose = playlists.filter { !it.isPinned && it.folder == null }.groupBy { playlist ->
        when {
            playlist.isChannel -> PlaylistShelf.CHANNELS
            playlist.isDownloaded -> PlaylistShelf.DOWNLOADED
            else -> PlaylistShelf.MADE
        }
    }
    return PlaylistShelf.entries.associateWith { shelf ->
        (if (shelf == PlaylistShelf.MADE) foldersOf(playlists) else emptyList()) + loose[shelf].orEmpty().map(PlaylistsRow::OfPlaylist)
    }.filterValues { it.isNotEmpty() }
}

/** The folders [playlists] were put in, by name, each with all it holds - its pinned ones too. */
internal fun foldersOf(playlists: List<Playlist>): List<PlaylistsRow.OfFolder> = playlists
    .filter { it.folder != null }
    .groupBy { it.folder.orEmpty() }
    .map { (name, held) -> PlaylistsRow.OfFolder(name, held) }
    .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })

/** This list with [part] of it, put in a new order, in the places that part has. */
internal fun <T> List<T>.withReordered(part: List<T>): List<T> {
    val moved = part.toSet()
    val next = part.iterator()
    return map { if (it in moved) next.next() else it }
}

/** How many rows a shelf shows before the way to them all - the user's own a row more; laid out as a grid, how many rows of tiles. */
private const val ROWS_PER_SHELF = 3
private const val ROWS_MADE = 4
private const val TILE_ROWS_PER_SHELF = 2

/** What the screen shows of [rows] on [this] shelf: the first of them. */
internal fun PlaylistShelf.shown(rows: List<PlaylistsRow>, gridColumns: Int?): List<PlaylistsRow> =
    rows.take(gridColumns?.times(TILE_ROWS_PER_SHELF) ?: if (this == PlaylistShelf.MADE) ROWS_MADE else ROWS_PER_SHELF)

/** How far a shelf's card stands in from the sides - as the mini player does - and how round it is: around its rows' own corners. */
private val ShelfCardInset = 12.dp
private val ShelfCardCornerRadius = ListRowCornerRadius + ListRowInset
private val ShelfCardPadding = 4.dp

/**
 * The playlists: every one of the [pinned] as a [pinnedTile] of its own shape, [columns] across, over the [shelves], each a card of its
 * first rows - or, with [isGrid], as many tiles across - and the way to them all. A playlist pinned, let go or put in a folder fades
 * from one place into another while the rest glide into theirs, as a section's rows do.
 */
@Composable
internal fun PlaylistShelvesList(
    pinned: List<Playlist>,
    shelves: Map<PlaylistShelf, List<PlaylistsRow>>,
    sections: SectionListState,
    columns: Int,
    isGrid: Boolean,
    selection: SelectionState,
    onSeeAll: (PlaylistShelf) -> Unit,
    pinnedTile: @Composable (Playlist, Modifier) -> Unit,
    row: @Composable (PlaylistsRow, containerColor: Color) -> Unit,
    tile: @Composable (PlaylistsRow, Modifier) -> Unit,
) {
    val listState = rememberLazyListState()
    val gridColumns = columns.takeIf { isGrid }
    val titles = PlaylistShelf.entries.associateWith { stringResource(it.titleRes) }
    val cardColor = MaterialTheme.colorScheme.surfaceContainer
    val coverGround = MaterialTheme.colorScheme.surfaceContainerHighest
    val dragSelection = rememberDragSelection(
        selection,
        listState,
        // A pinned tile is held to select it alone: they lie side by side, where a drag runs down the list.
        remember(shelves, gridColumns, sections.collapsedKeys) { shownKeys(emptyList(), shelves, sections, gridColumns) },
    )
    FastScroller(listState = listState, modifier = Modifier.fillMaxSize()) { overscrollEffect ->
        CompositionLocalProvider(LocalDragSelection provides dragSelection.takeIf { gridColumns == null }) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().then(if (gridColumns == null) Modifier.dragSelection(dragSelection) else Modifier),
                contentPadding = PaddingValues(bottom = LocalBottomContentPadding.current),
                overscrollEffect = overscrollEffect,
            ) {
                if (pinned.isNotEmpty()) {
                    section {
                        val tileRows = pinned.chunked(columns)
                        itemsIndexed(tileRows, key = { _, tiles -> "pinned-${tiles.first().id}" }) { index, tiles ->
                            PinnedTileRow(tiles, columns, isLast = index == tileRows.lastIndex, pinnedTile)
                        }
                    }
                }
                shelves.forEach { (shelf, rows) ->
                    val shown = shelf.shown(rows, gridColumns)
                    val seeAll = { onSeeAll(shelf) }.takeIf { rows.size > shown.size }
                    // Under no heading, the way to them all is at their foot instead.
                    val footSeeAll = seeAll.takeIf { shelf == PlaylistShelf.MADE }
                    val content: LazyListScope.() -> Unit = {
                        if (gridColumns != null) {
                            itemsIndexed(shown.chunked(gridColumns), key = { _, tiles -> tiles.first().key }) { _, tiles -> PlaylistTileRow(tiles, gridColumns, tile = tile) }
                        } else {
                            itemsIndexed(shown, key = { _, playlist -> playlist.key }) { index, playlist ->
                                CompositionLocalProvider(LocalCoverGround provides coverGround) {
                                    Box(Modifier.shelfCard(isFirst = index == 0, isLast = index == shown.lastIndex && footSeeAll == null, cardColor)) { row(playlist, cardColor) }
                                }
                            }
                        }
                        if (footSeeAll != null) {
                            item(key = "see-all-${shelf.name}") {
                                Box(if (gridColumns == null) Modifier.shelfCard(isFirst = false, isLast = true, cardColor) else Modifier) {
                                    SeeAllRow(rows.size, footSeeAll, textStart = if (gridColumns == null) CoverArtDefaults.CollectionListSize + SonaComponentStyle.ContentHorizontalPadding else 0.dp)
                                }
                            }
                        }
                    }
                    if (shelf == PlaylistShelf.MADE) section(content) else section(shelf.name, titles.getValue(shelf), sections, count = rows.size, onSeeAll = seeAll, content = content)
                }
            }
        }
    }
}

/** The keys of all that is shown, in its order: the [pinned], and the rows of [shelves] - those of one folded away are out of sight, and never selected with the rest. */
internal fun shownKeys(pinned: List<Playlist>, shelves: Map<PlaylistShelf, List<PlaylistsRow>>, sections: SectionListState, gridColumns: Int?): List<SelectionKey> =
    pinned.mapNotNull(::selectionKeyOf) + shelves.filterKeys { it == PlaylistShelf.MADE || !sections.isCollapsed(it.name) }
        .flatMap { (shelf, rows) -> shelf.shown(rows, gridColumns) }
        .mapNotNull { (it as? PlaylistsRow.OfPlaylist)?.playlist?.let(::selectionKeyOf) }

/** The foot of the user's own playlists: opens all [count] of them. Its text starts [textStart] in, under their names. */
@Composable
private fun SeeAllRow(count: Int, onClick: () -> Unit, textStart: Dp) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .listRowBounds()
            .clickable(onClick = onClick)
            .heightIn(min = 48.dp)
            // Its arrow ends where the rows' own do.
            .padding(start = SonaComponentStyle.ContentHorizontalPadding - ListRowInset + textStart, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SonaComponentStyle.ItemSpacing),
    ) {
        Text(stringResource(DesignR.string.section_see_all), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
        Text(
            text = NumberFormat.getIntegerInstance().format(count),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Icon(SonaIcons.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** One row of a grid of playlists: [tiles], each as wide as the rest however few of [columns] there are. */
@Composable
internal fun PlaylistTileRow(tiles: List<PlaylistsRow>, columns: Int, modifier: Modifier = Modifier, tile: @Composable (PlaylistsRow, Modifier) -> Unit) {
    Row(modifier = modifier.padding(horizontal = SonaComponentStyle.ContentHorizontalPadding - GridTilePadding)) {
        tiles.forEach { tile(it, Modifier.weight(1f)) }
        repeat(columns - tiles.size) { Spacer(modifier = Modifier.weight(1f)) }
    }
}

/** A shelf's row, on its part of the card all of them share - each its own item of the list, so that each can come, go and move. */
@Composable
private fun Modifier.shelfCard(isFirst: Boolean, isLast: Boolean, color: Color): Modifier {
    val corner = roundedRadius(ShelfCardCornerRadius)
    val top = if (isFirst) corner else 0.dp
    val bottom = if (isLast) corner else 0.dp
    return padding(start = ShelfCardInset, end = ShelfCardInset, bottom = if (isLast) SonaComponentStyle.ItemSpacing else 0.dp)
        .clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
        .background(color)
        .padding(top = if (isFirst) ShelfCardPadding else 0.dp, bottom = if (isLast) ShelfCardPadding else 0.dp)
}
