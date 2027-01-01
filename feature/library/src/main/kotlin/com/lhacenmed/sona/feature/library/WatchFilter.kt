package com.lhacenmed.sona.feature.library

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.lhacenmed.sona.core.data.LibraryContent
import com.lhacenmed.sona.core.designsystem.R as DesignR
import com.lhacenmed.sona.core.designsystem.component.actionButton
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaDialog
import com.lhacenmed.sona.core.designsystem.component.dialog.SonaDialogOption
import com.lhacenmed.sona.core.designsystem.icon.SonaIcons
import com.lhacenmed.sona.core.model.LibraryRow
import com.lhacenmed.sona.core.model.Track

/**
 * Which of its videos a list shows, by whether they were watched - and, but for [ALL], those alone. What is shown is what the
 * list then plays and selects. Kept while its screen is open and no longer, so no video is ever missed for a filter forgotten.
 */
enum class WatchFilter(@StringRes internal val labelRes: Int, @StringRes internal val emptyTitleRes: Int) {
    ALL(R.string.watch_filter_all, R.string.library_no_videos_found),
    UNWATCHED(R.string.watch_filter_unwatched, R.string.watch_filter_no_unwatched),
    WATCHED(R.string.watch_filter_watched, R.string.watch_filter_no_watched),
    ;

    fun shows(track: Track, watchedVideoIds: Set<Long>): Boolean = when (this) {
        ALL -> true
        UNWATCHED -> track.isVideo && track.id !in watchedVideoIds
        WATCHED -> track.isVideo && track.id in watchedVideoIds
    }
}

/** This list as [filter] leaves it - "still loading" as it is. */
internal fun LibraryContent<Track>.filteredBy(filter: WatchFilter, watchedVideoIds: Set<Long>): LibraryContent<Track> =
    if (filter == WatchFilter.ALL) this else filterItems { filter.shows(it, watchedVideoIds) }

/** These rows as [filter] leaves them: a playlist grouped stands for those of its videos it shows, and for none, is not listed. */
internal fun LibraryContent<LibraryRow>.showing(filter: WatchFilter, watchedVideoIds: Set<Long>): LibraryContent<LibraryRow> {
    if (filter == WatchFilter.ALL || this !is LibraryContent.Ready) return this
    return LibraryContent.Ready(
        items.mapNotNull { row ->
            val shown = row.tracks.filter { filter.shows(it, watchedVideoIds) }
            when {
                shown.isEmpty() -> null
                row is LibraryRow.Group -> row.copy(tracks = shown)
                else -> row
            }
        },
    )
}

/** Choosing a list's [WatchFilter]: picked, it applies at once. */
@Composable
internal fun WatchFilterDialog(selected: WatchFilter, onSelect: (WatchFilter) -> Unit, onDismiss: () -> Unit) {
    val cancelLabel = stringResource(DesignR.string.confirmation_dialog_cancel)
    SonaDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.watch_filter_action),
        icon = SonaIcons.FilterList,
        buttons = { actionButton(label = cancelLabel, onClick = onDismiss) },
    ) {
        Column(modifier = Modifier.selectableGroup()) {
            WatchFilter.entries.forEach { filter ->
                SonaDialogOption(
                    label = stringResource(filter.labelRes),
                    selected = filter == selected,
                    onClick = {
                        onSelect(filter)
                        onDismiss()
                    },
                )
            }
        }
    }
}
