package com.lhacenmed.sona.core.data

import com.lhacenmed.sona.core.model.LibraryRow
import com.lhacenmed.sona.core.model.Track

/**
 * [tracks], already as their tab sorts them, in rows: each of [groups] one row in the place [sort] gives it, and every track in
 * none of them a row of its own - so each is listed once, alone or grouped. One in two playlists is in both their rows.
 */
internal fun groupedRows(tracks: List<Track>, groups: List<LibraryRow.Group>, sort: (List<LibraryRow>) -> List<LibraryRow>): List<LibraryRow> {
    val listed = tracks.associateBy { it.id }
    val shown = groups.mapNotNull { group -> group.tracks.filter { it.id in listed }.takeIf { it.isNotEmpty() }?.let { group.copy(tracks = it) } }
    if (shown.isEmpty()) return tracks.map(LibraryRow::Single)
    val grouped = shown.flatMapTo(HashSet()) { group -> group.tracks.map { it.id } }
    return sort(shown + tracks.filterNot { it.id in grouped }.map(LibraryRow::Single))
}
