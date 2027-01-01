package com.lhacenmed.sona.feature.library

import com.lhacenmed.sona.core.designsystem.component.listRowMarks
import com.lhacenmed.sona.core.designsystem.component.ListRowShape
import androidx.annotation.PluralsRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.CoverArtDefaults
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.designsystem.component.selectableRow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.BoxWithConstraints
import com.lhacenmed.sona.core.designsystem.component.INFO_SEPARATOR
import com.lhacenmed.sona.core.designsystem.component.SelectionState
import com.lhacenmed.sona.core.designsystem.component.SonaAlbumCover
import com.lhacenmed.sona.core.designsystem.component.SonaArtistCover
import com.lhacenmed.sona.core.designsystem.component.SonaFolderCover
import com.lhacenmed.sona.core.designsystem.component.SonaGenreCover
import com.lhacenmed.sona.core.designsystem.component.SonaIconButton
import com.lhacenmed.sona.core.designsystem.component.SonaListRow
import com.lhacenmed.sona.core.designsystem.component.SonaTrackRow
import com.lhacenmed.sona.core.designsystem.component.SonaVideoGroupCover
import com.lhacenmed.sona.core.designsystem.component.SonaVideoRow
import com.lhacenmed.sona.core.designsystem.component.icon
import com.lhacenmed.sona.core.designsystem.component.SonaPlaylistCover
import com.lhacenmed.sona.core.designsystem.component.title
import com.lhacenmed.sona.core.designsystem.theme.SonaComponentStyle
import com.lhacenmed.sona.core.model.Album
import com.lhacenmed.sona.core.model.Artist
import com.lhacenmed.sona.core.model.CollageLayout
import com.lhacenmed.sona.core.model.Folder
import com.lhacenmed.sona.core.model.Genre
import com.lhacenmed.sona.core.model.LibraryRow
import com.lhacenmed.sona.core.model.Playlist
import com.lhacenmed.sona.core.model.Track
import com.lhacenmed.sona.feature.library.R
import com.lhacenmed.sona.feature.library.selection.selectionKeyOf

/*
 * The rows of the library's lists, laid out as Auxio's: a track as its `item_song`, and an album,
 * artist, genre, playlist or folder as its `item_parent`. The two layouts are the same - cover, title
 * over a line of detail, the row's own overflow button - and differ only in their cover, so every row
 * here is a [SonaListRow] given its own.
 *
 * Every row also marks itself when it is the one playing: its cover shows the playing indicator and its
 * title takes the accent, which is Auxio's `sel_selectable_text_primary` on a selected row. What counts
 * as playing is [LibraryPlayback]'s to decide, not any row's.
 */

/** How strongly a selected row is tinted with the primary colour: Auxio's `sel_item_activated_bg`. */
private const val SELECTED_ROW_TINT_ALPHA = 0.12f

/** How long that tint takes to fade in and out: Auxio's `anim_fade_enter_duration` and exit duration. */
private const val SELECTED_ROW_FADE_IN_MILLIS = 200
private const val SELECTED_ROW_FADE_OUT_MILLIS = 100

/** The touch target a drag handle is centred in: Auxio's `size_touchable_small`. */
private val DragHandleTouchSize = 48.dp

/**
 * A track row: cover art, title over "artist - album" - or, for a video, the video row, its cover showing
 * how far it was watched from [resumePositionMs], faded once [isWatched].
 *
 * [isCurrent] and [isPlaying] are lambdas, not values, on purpose. Passed as `Boolean`s, every row in
 * the list recomposes whenever the playing track changes, because each row's parameters changed.
 * Read inside the row's own composition, only the row that was marked and the row that now is do any
 * work. Every row here takes them the same way, for the same reason.
 */
@Composable
internal fun TrackRow(
    track: Track,
    isCurrent: () -> Boolean,
    isPlaying: () -> Boolean,
    selection: SelectionState,
    onClick: () -> Unit,
    onOpenOptions: (() -> Unit)?,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    resumePositionMs: () -> Long = { 0L },
    isWatched: () -> Boolean = { false },
) {
    if (track.isVideo) {
        SonaVideoRow(
            video = track,
            resumePositionMs = resumePositionMs,
            isWatched = isWatched,
            isCurrent = isCurrent,
            isPlaying = isPlaying,
            selection = selection,
            selectionKey = selectionKeyOf(track),
            onClick = onClick,
            onOpenOptions = onOpenOptions,
            modifier = modifier,
        )
        return
    }
    SonaTrackRow(
        track = track,
        isCurrent = isCurrent,
        isPlaying = isPlaying,
        selection = selection,
        selectionKey = selectionKeyOf(track),
        onClick = onClick,
        onOpenOptions = onOpenOptions,
        modifier = modifier,
        subtitle = subtitle,
    )
}

/**
 * A playlist standing as one among songs or videos - see [LibraryRow.Group]: told from them by its cover, its songs' piled up or
 * the first of its videos over the rest, and by its line, what it is and how many of them it holds.
 */
@Composable
internal fun PlaylistGroupRow(
    group: LibraryRow.Group,
    isCurrent: () -> Boolean,
    isPlaying: () -> Boolean,
    selection: SelectionState,
    onClick: () -> Unit,
    onOpenOptions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val current = isCurrent()
    val isVideo = group.tracks.first().isVideo
    SonaListRow(
        title = group.playlist.title,
        subtitle = stringResource(R.string.options_type_playlist) + INFO_SEPARATOR + mediaCountLabel(group.tracks),
        selection = selection,
        selectionKey = selectionKeyOf(group),
        onClick = onClick,
        onOpenOptions = onOpenOptions,
        modifier = modifier,
        isCurrent = current,
    ) { isSelected ->
        if (isVideo) {
            SonaVideoGroupCover(group.tracks.first().coverArtUri, group.tracks.size, isCurrent = current, isPlaying = isPlaying(), isSelected = isSelected)
        } else {
            SonaPlaylistCover(
                coverArtUris = group.playlist.coverArtUris,
                seed = group.playlist.coverSeed,
                layout = group.playlist.coverLayout,
                isCurrent = current,
                isPlaying = isPlaying(),
                isSelected = isSelected,
                size = CoverArtDefaults.ListSize,
            )
        }
    }
}

/** An album row: its cover, title over its artist - or over [subtitle], where every row shares the artist. */
@Composable
internal fun AlbumRow(
    album: Album,
    // Null where the row cannot join a selection - see [SonaListRow].
    selection: SelectionState?,
    isCurrent: () -> Boolean,
    isPlaying: () -> Boolean,
    onClick: () -> Unit,
    onOpenOptions: (() -> Unit)?,
    modifier: Modifier = Modifier,
    subtitle: String = album.artistName,
    trailing: (@Composable () -> Unit)? = null,
) {
    val current = isCurrent()
    SonaListRow(
        title = album.title,
        subtitle = subtitle,
        selection = selection,
        selectionKey = selectionKeyOf(album),
        onClick = onClick,
        onOpenOptions = onOpenOptions,
        modifier = modifier,
        isCurrent = current,
        trailing = trailing,
    ) { isSelected ->
        SonaAlbumCover(
            coverArtUri = album.coverArtUri,
            isCurrent = current,
            isPlaying = isPlaying(),
            isSelected = isSelected,
        )
    }
}

/** An artist row: its scattered covers, name over "albums • tracks". */
@Composable
internal fun ArtistRow(
    artist: Artist,
    selection: SelectionState?,
    isCurrent: () -> Boolean,
    isPlaying: () -> Boolean,
    onClick: () -> Unit,
    onOpenOptions: (() -> Unit)?,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val current = isCurrent()
    SonaListRow(
        title = artist.name,
        subtitle = countLabel(R.plurals.library_albums, artist.albumCount) + INFO_SEPARATOR +
            countLabel(R.plurals.library_tracks, artist.trackCount),
        selection = selection,
        selectionKey = selectionKeyOf(artist),
        onClick = onClick,
        onOpenOptions = onOpenOptions,
        modifier = modifier,
        isCurrent = current,
        trailing = trailing,
    ) { isSelected ->
        SonaArtistCover(
            coverArtUris = artist.coverArtUris,
            seed = artist.id.hashCode(),
            isCurrent = current,
            isPlaying = isPlaying(),
            isSelected = isSelected,
        )
    }
}

/** A genre row: its gallery of covers, name over "artists • tracks". */
@Composable
internal fun GenreRow(
    genre: Genre,
    selection: SelectionState?,
    isCurrent: () -> Boolean,
    isPlaying: () -> Boolean,
    onClick: () -> Unit,
    onOpenOptions: (() -> Unit)?,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val current = isCurrent()
    SonaListRow(
        title = genre.name,
        subtitle = countLabel(R.plurals.library_artists, genre.artistCount) + INFO_SEPARATOR +
            countLabel(R.plurals.library_tracks, genre.trackCount),
        selection = selection,
        selectionKey = selectionKeyOf(genre),
        onClick = onClick,
        onOpenOptions = onOpenOptions,
        modifier = modifier,
        isCurrent = current,
        trailing = trailing,
    ) { isSelected ->
        SonaGenreCover(
            coverArtUris = genre.coverArtUris,
            seed = genre.id.hashCode(),
            isCurrent = current,
            isPlaying = isPlaying(),
            isSelected = isSelected,
        )
    }
}

/**
 * A playlist row: its cover, name over how many tracks and videos it holds. Where [showsPin] - the Playlists
 * list, the one place pinning orders - a pinned playlist carries its pin; elsewhere it is a playlist like any other.
 */
@Composable
internal fun PlaylistRow(
    playlist: Playlist,
    selection: SelectionState?,
    isCurrent: () -> Boolean,
    isPlaying: () -> Boolean,
    onClick: () -> Unit,
    onOpenOptions: (() -> Unit)?,
    modifier: Modifier = Modifier,
    showsPin: Boolean = false,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    trailing: (@Composable () -> Unit)? = null,
) {
    val current = isCurrent()
    SonaListRow(
        title = playlist.title,
        subtitle = playlist.infoLabel(),
        selection = selection,
        selectionKey = selectionKeyOf(playlist),
        onClick = onClick,
        onOpenOptions = onOpenOptions,
        modifier = modifier,
        isCurrent = current,
        containerColor = containerColor,
        isPinned = showsPin && playlist.isPinned,
        trailing = trailing,
    ) { isSelected ->
        SonaPlaylistCover(
            coverArtUris = playlist.coverArtUris,
            seed = playlist.coverSeed,
            layout = playlist.coverLayout,
            isCurrent = current,
            isPlaying = isPlaying(),
            isSelected = isSelected,
        )
    }
}

/** What a playlist's row says of it: how much it holds - or, while it is still being downloaded, how much of it is saved. */
@Composable
internal fun Playlist.infoLabel(): String =
    downloading?.let { stringResource(R.string.playlists_saved_count, it.savedCount, it.totalCount) } ?: mediaCountLabel(trackCount, videoCount)

/** What a folder of [count] playlists says of itself. */
@Composable
internal fun playlistFolderLabel(count: Int): String =
    stringResource(R.string.options_type_folder) + INFO_SEPARATOR + countLabel(R.plurals.delete_playlists_count, count)

/** A row for a folder of [playlistCount] playlists, opened by a tap. It is no playlist, so no [selection] gathers it: while one runs, a tap does nothing. */
@Composable
internal fun PlaylistFolderRow(
    name: String,
    playlistCount: Int,
    selection: SelectionState,
    isCurrent: () -> Boolean,
    isPlaying: () -> Boolean,
    onClick: () -> Unit,
    containerColor: Color = MaterialTheme.colorScheme.surface,
) {
    val current = isCurrent()
    SonaListRow(
        title = name,
        subtitle = playlistFolderLabel(playlistCount),
        selection = selection,
        selectionKey = null,
        onClick = onClick,
        onOpenOptions = null,
        isCurrent = current,
        containerColor = containerColor,
        trailing = { OpensGlyph() },
    ) {
        SonaFolderCover(coverArtUris = emptyList(), seed = 0, isCurrent = current, isPlaying = isPlaying())
    }
}

/** A folder row: its stacked covers, name over how many tracks it holds. */
@Composable
internal fun FolderRow(
    folder: Folder,
    selection: SelectionState?,
    isCurrent: () -> Boolean,
    isPlaying: () -> Boolean,
    onClick: () -> Unit,
    onOpenOptions: (() -> Unit)?,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    val current = isCurrent()
    SonaListRow(
        title = folder.name,
        subtitle = folder.itemCountLabel(),
        selection = selection,
        selectionKey = selectionKeyOf(folder),
        onClick = onClick,
        onOpenOptions = onOpenOptions,
        modifier = modifier,
        isCurrent = current,
        trailing = trailing,
    ) { isSelected ->
        SonaFolderCover(
            coverArtUris = folder.coverArtUris,
            seed = folder.path.hashCode(),
            isCurrent = current,
            isPlaying = isPlaying(),
            isSelected = isSelected,
        )
    }
}

/** What ends a row with no options that a tap opens, where the options button would be. */
@Composable
private fun OpensGlyph() {
    Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
        Icon(SonaIcons.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * The shape every library row shares: [cover], [title] over [subtitle], and the row's own overflow button
 * - with a drag handle beside that button in a list that can be reordered.
 *
 * [selection] is null where the row cannot join a selection - Recent and Most played, which are not
 * music of their own. [selectionKey] is null for a collection with no tracks, which Auxio refuses to
 * select since it stands for nothing to act on: while a selection runs, tapping it does nothing. [cover]
 * is told whether the row is selected, which its badge shows; [isCurrent] accents the title, the way
 * Auxio accents the row playback came from.
 *
 * The overflow button stays through a selection: the row keeps one shape whatever state it is in.
 */
/** "1 track", "12 tracks" - a count of [noun], Auxio's count plurals, as the language counts. */
@Composable
internal fun countLabel(@PluralsRes noun: Int, count: Int): String = pluralStringResource(noun, count, count)

/** A count of tracks, or Auxio's `def_song_count` for a list that holds none yet. */
@Composable
internal fun trackCountLabel(count: Int): String =
    if (count == 0) stringResource(R.string.library_no_tracks) else countLabel(R.plurals.library_tracks, count)

/**
 * How many tracks a list holds, [videoCount] of [trackCount] being videos: "12 tracks", "3 videos" or
 * "12 tracks • 3 videos" - or [trackCountLabel]'s "No tracks", for one that holds none yet.
 */
@Composable
internal fun mediaCountLabel(trackCount: Int, videoCount: Int): String {
    val musicCount = trackCount - videoCount
    return when {
        videoCount == 0 -> trackCountLabel(trackCount)
        musicCount == 0 -> countLabel(R.plurals.library_videos, videoCount)
        else -> countLabel(R.plurals.library_tracks, musicCount) + INFO_SEPARATOR + countLabel(R.plurals.library_videos, videoCount)
    }
}

/** [mediaCountLabel] of [tracks]. */
@Composable
internal fun mediaCountLabel(tracks: List<Track>): String = mediaCountLabel(tracks.size, remember(tracks) { tracks.count { it.isVideo } })

/** A folder's count: of its tracks, or - for one of the Videos tab - of its videos. */
@Composable
internal fun Folder.itemCountLabel(): String = mediaCountLabel(trackCount, videoCount = if (isVideo) trackCount else 0)

/** A folder row's key: one path can hold music and videos alike, and is then listed once for each. */
internal val Folder.rowKey: String get() = if (isVideo) "video:$path" else path

/** The space around a grid tile's cover and lines, which with the screen's own makes its edge [SonaComponentStyle.ContentHorizontalPadding]. */
internal val GridTilePadding = 8.dp

/**
 * A playlist or - [isFolder] - a folder of playlists, in a grid: its cover as wide as the tile, title over [subtitle], beside its pin and its options
 * button. It is selected, opened and marked playing as its row is - see [SonaListRow] - only laid out as a cover first.
 * [selectionKey] is null for a tile that cannot join a selection, as a folder cannot.
 */
@Composable
internal fun PlaylistTile(
    title: String,
    subtitle: String,
    coverArtUris: List<String>,
    seed: Int,
    isPinned: Boolean,
    selection: SelectionState?,
    selectionKey: Any?,
    isCurrent: () -> Boolean,
    isPlaying: () -> Boolean,
    onClick: () -> Unit,
    onOpenOptions: (() -> Unit)?,
    modifier: Modifier = Modifier,
    isFolder: Boolean = false,
    coverLayout: CollageLayout = CollageLayout.STACKED,
) {
    val current = isCurrent()
    val isSelected = selectionKey != null && selection?.isSelected(selectionKey) == true
    Column(
        modifier = modifier
            .clip(ListRowShape)
            .listRowMarks(current, isSelected)
            .then(if (selection != null) Modifier.selectableRow(selection, selectionKey, dragSelection = null, onClick = onClick) else Modifier.clickable(onClick = onClick))
            .padding(GridTilePadding),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            if (isFolder) {
                SonaFolderCover(coverArtUris, seed, isCurrent = current, isPlaying = isPlaying(), size = maxWidth)
            } else {
                SonaPlaylistCover(
                    coverArtUris = coverArtUris,
                    seed = seed,
                    layout = coverLayout,
                    isCurrent = current,
                    isPlaying = isPlaying(),
                    isSelected = isSelected,
                    size = maxWidth,
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f).padding(top = GridTilePadding)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (isPinned) {
                Icon(
                    imageVector = SonaIcons.PushPin,
                    contentDescription = stringResource(DesignR.string.list_row_pinned),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = GridTilePadding).size(16.dp),
                )
            }
            onOpenOptions?.let { open ->
                SonaIconButton(onClick = open, icon = SonaIcons.MoreVert, contentDescription = stringResource(DesignR.string.list_row_more_options))
            }
        }
    }
}
